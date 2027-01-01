package app.uangmu.android.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.uangmu.android.data.IngestionRepository
import app.uangmu.android.data.UangmuDatabase
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.ListenerDiagnostics
import app.uangmu.android.domain.RawNotificationInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * In-process Android NotificationListenerService.
 * Parses, reconciles, updates the Home Screen Widget, and fires optional reality-check
 * notifications directly in Kotlin even when Uangmu's UI is closed or swiped away.
 */
class UangmuNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NotificationListenerHealth.logEventAsync(
            context = applicationContext,
            eventType = "LISTENER_CREATED",
            level = "info",
            message = "Service pendengar notifikasi dibuat"
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val trackedPackages = HandlerRegistry.allAndroidPackages()
        val activeList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
        val trackedActive = activeList.filter {
            it.packageName in trackedPackages &&
                !ListenerDiagnostics.isGroupSummaryFlags(it.notification?.flags ?: 0)
        }
        NotificationListenerHealth.markConnected(applicationContext, trackedActive.size)

        if (trackedActive.isNotEmpty()) {
            val appContext = applicationContext
            serviceScope.launch {
                val db = UangmuDatabase.getInstance(appContext)
                val dedupInitMs = NotificationListenerHealth.ensureDedupInitialized(db)
                for (sbn in trackedActive) {
                    val notifId = buildNotificationId(sbn)
                    val alreadyProcessed = runCatching { db.hasProcessedNotification(notifId) }.getOrDefault(false)
                    if (ListenerDiagnostics.shouldCatchUpNotification(sbn.postTime, dedupInitMs, alreadyProcessed)) {
                        processStatusBarNotification(sbn, fromCatchup = true)
                    }
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NotificationListenerHealth.markDisconnected(applicationContext, "onListenerDisconnected")
        NotificationListenerHealth.requestRebindIfNeeded(
            context = applicationContext,
            source = "onListenerDisconnected",
            force = true
        )
    }

    override fun onDestroy() {
        NotificationListenerHealth.markDisconnected(applicationContext, "onDestroy")
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        processStatusBarNotification(sbn, fromCatchup = false)
    }

    private fun buildNotificationId(sbn: StatusBarNotification): String =
        "${sbn.key ?: UUID.randomUUID()}-${sbn.postTime}"

    private fun processStatusBarNotification(sbn: StatusBarNotification?, fromCatchup: Boolean) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in HandlerRegistry.allAndroidPackages()) return
        val notifFlags = sbn.notification?.flags ?: 0
        if (ListenerDiagnostics.isGroupSummaryFlags(notifFlags)) return

        NotificationListenerHealth.recordNotificationReceived(applicationContext, pkg)

        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val rawBigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val textLinesFallback = if (rawText.isEmpty() && rawBigText.isNullOrBlank()) {
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { line -> line.isNotEmpty() } }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val text = rawText.ifEmpty { textLinesFallback.orEmpty() }
        val bigText = rawBigText?.takeIf { it.isNotBlank() } ?: textLinesFallback
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()

        if (extras == null || (title.isEmpty() && text.isEmpty() && bigText.isNullOrBlank())) {
            NotificationListenerHealth.logEventAsync(
                context = applicationContext,
                eventType = "NOTIF_DROPPED",
                level = "warn",
                message = "Notifikasi $pkg dilewati (judul & isi kosong)",
                details = "pkg=$pkg, hasExtras=${extras != null}, flags=$notifFlags, catchup=$fromCatchup"
            )
            return
        }

        val input = RawNotificationInput(
            id = buildNotificationId(sbn),
            packageName = pkg,
            title = title,
            text = text,
            bigText = bigText?.takeIf { it.isNotBlank() },
            subText = subText?.takeIf { it.isNotBlank() },
            postedAt = IdrAndWib.formatIsoUtc(sbn.postTime)
        )

        val appContext = applicationContext
        serviceScope.launch {
            withContext(NonCancellable) {
                try {
                    IngestionRepository(appContext).ingestNotification(input, fromCatchup = fromCatchup)
                } catch (t: Throwable) {
                    NotificationListenerHealth.logEvent(
                        context = appContext,
                        eventType = "INGEST_ERROR",
                        level = "error",
                        message = "Gagal memproses notifikasi $pkg: ${t.javaClass.simpleName}",
                        details = "pkg=$pkg, catchup=$fromCatchup, err=${t.message?.take(240)}"
                    )
                }
            }
        }
    }
}
