package app.uangmu.android.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.uangmu.android.data.IngestionRepository
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.RawNotificationInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * In-process Android NotificationListenerService.
 * Parses, reconciles, updates the Home Screen Widget, and fires optional reality-check
 * notifications directly in Kotlin even when Uangmu's UI is closed or swiped away.
 */
class UangmuNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in HandlerRegistry.allAndroidPackages()) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()

        if (title.isEmpty() && text.isEmpty() && bigText.isNullOrBlank()) return

        val input = RawNotificationInput(
            id = "${sbn.key ?: UUID.randomUUID()}-${sbn.postTime}",
            packageName = pkg,
            title = title,
            text = text,
            bigText = bigText?.takeIf { it.isNotBlank() },
            subText = subText?.takeIf { it.isNotBlank() },
            postedAt = IdrAndWib.formatIsoUtc(sbn.postTime)
        )

        val repo = IngestionRepository(applicationContext)
        serviceScope.launch {
            runCatching { repo.ingestNotification(input) }
        }
    }
}
