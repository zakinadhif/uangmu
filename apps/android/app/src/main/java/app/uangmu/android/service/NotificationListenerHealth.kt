package app.uangmu.android.service

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import app.uangmu.android.BuildConfig
import app.uangmu.android.data.UangmuDatabase
import app.uangmu.android.domain.DiagnosticLogEntry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.ListenerDiagnostics
import app.uangmu.android.domain.ListenerHealthSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

object NotificationListenerHealth {
    const val TAG = "UangmuListener"

    private const val KEY_LAST_EXIT_TS = "diag_last_exit_timestamp"
    private const val KEY_LAST_CONNECTED_AT = "diag_last_listener_connected_at"
    private const val KEY_LAST_DISCONNECTED_AT = "diag_last_listener_disconnected_at"
    private const val KEY_LAST_NOTIF_AT = "diag_last_notif_received_at"
    private const val KEY_LAST_REBIND_AT = "diag_last_rebind_requested_at"
    private const val KEY_LAST_HEALTH_CHECK_AT = "diag_last_health_check_at"
    private const val KEY_NOTIF_DEDUP_INIT_MS = "notif_dedup_initialized_at_ms"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile
    private var lastRebindAttemptMs: Long = 0L

    fun isNotificationAccessEnabled(context: Context): Boolean =
        runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context.applicationContext)
                .contains(context.packageName)
        }.getOrDefault(false)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)

    fun getAppStandbyBucketName(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "N/A"
        return runCatching {
            val usm = context.applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@runCatching "N/A"
            ListenerDiagnostics.formatStandbyBucket(usm.appStandbyBucket)
        }.getOrDefault("UNKNOWN")
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(primary)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun ensureDedupInitialized(db: UangmuDatabase): Long {
        val existing = db.getSetting(KEY_NOTIF_DEDUP_INIT_MS)?.toLongOrNull()
        if (existing != null && existing > 0L) return existing
        val nowMs = System.currentTimeMillis()
        db.setSetting(KEY_NOTIF_DEDUP_INIT_MS, nowMs.toString())
        return nowMs
    }

    fun logEvent(
        context: Context,
        eventType: String,
        level: String,
        message: String,
        details: String? = null
    ) {
        val logLine = if (details.isNullOrBlank()) "$eventType: $message" else "$eventType: $message | $details"
        when (level) {
            "error" -> Log.e(TAG, logLine)
            "warn" -> Log.w(TAG, logLine)
            else -> Log.i(TAG, logLine)
        }
        runCatching {
            UangmuDatabase.getInstance(context.applicationContext).insertDiagnosticLog(
                DiagnosticLogEntry(
                    id = UUID.randomUUID().toString(),
                    eventType = eventType,
                    level = level,
                    message = message,
                    details = details,
                    createdAt = IdrAndWib.nowIsoUtc()
                )
            )
        }
    }

    fun logEventAsync(
        context: Context,
        eventType: String,
        level: String,
        message: String,
        details: String? = null
    ) {
        val appContext = context.applicationContext
        scope.launch {
            logEvent(appContext, eventType, level, message, details)
        }
    }

    fun markConnected(context: Context, activeTrackedCount: Int? = null) {
        val appContext = context.applicationContext
        _isConnected.value = true
        scope.launch {
            val now = IdrAndWib.nowIsoUtc()
            runCatching {
                UangmuDatabase.getInstance(appContext).setSetting(KEY_LAST_CONNECTED_AT, now)
            }
            val details = buildString {
                append("batteryOptIgnored=").append(isIgnoringBatteryOptimizations(appContext))
                append(", standby=").append(getAppStandbyBucketName(appContext))
                if (activeTrackedCount != null) {
                    append(", activeTracked=").append(activeTrackedCount)
                }
            }
            logEvent(
                context = appContext,
                eventType = "LISTENER_CONNECTED",
                level = "info",
                message = "Pendengar notifikasi terhubung",
                details = details
            )
        }
    }

    fun markDisconnected(context: Context, reason: String) {
        val appContext = context.applicationContext
        _isConnected.value = false
        scope.launch {
            val now = IdrAndWib.nowIsoUtc()
            runCatching {
                UangmuDatabase.getInstance(appContext).setSetting(KEY_LAST_DISCONNECTED_AT, now)
            }
            val details = "reason=$reason, notifAccess=${isNotificationAccessEnabled(appContext)}, " +
                "batteryOptIgnored=${isIgnoringBatteryOptimizations(appContext)}, " +
                "standby=${getAppStandbyBucketName(appContext)}"
            logEvent(
                context = appContext,
                eventType = "LISTENER_DISCONNECTED",
                level = "warn",
                message = "Pendengar notifikasi terputus ($reason)",
                details = details
            )
        }
    }

    fun recordNotificationReceived(context: Context, packageName: String) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                UangmuDatabase.getInstance(appContext).setSetting(KEY_LAST_NOTIF_AT, IdrAndWib.nowIsoUtc())
            }
        }
    }

    fun recordHealthCheckRun(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            UangmuDatabase.getInstance(appContext.applicationContext)
                .setSetting(KEY_LAST_HEALTH_CHECK_AT, IdrAndWib.nowIsoUtc())
        }
    }

    fun requestRebindIfNeeded(context: Context, source: String, force: Boolean = false): Boolean {
        val appContext = context.applicationContext
        if (!isNotificationAccessEnabled(appContext)) return false
        if (!force && _isConnected.value) return false

        val nowMs = System.currentTimeMillis()
        if (ListenerDiagnostics.shouldThrottleRebind(lastRebindAttemptMs, nowMs, force)) {
            return false
        }
        lastRebindAttemptMs = nowMs

        return try {
            val component = ComponentName(appContext, UangmuNotificationListenerService::class.java)
            NotificationListenerService.requestRebind(component)
            runCatching {
                UangmuDatabase.getInstance(appContext).setSetting(KEY_LAST_REBIND_AT, IdrAndWib.nowIsoUtc())
            }
            val details = "source=$source, force=$force, " +
                "batteryOptIgnored=${isIgnoringBatteryOptimizations(appContext)}, " +
                "standby=${getAppStandbyBucketName(appContext)}"
            logEvent(
                context = appContext,
                eventType = "REBIND_REQUESTED",
                level = "info",
                message = "Meminta sistem menghubungkan ulang pendengar notifikasi",
                details = details
            )
            true
        } catch (t: Throwable) {
            logEvent(
                context = appContext,
                eventType = "REBIND_FAILED",
                level = "error",
                message = "Gagal meminta rebind: ${t.javaClass.simpleName}",
                details = t.message?.take(240)
            )
            false
        }
    }

    fun onAppCreate(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                val db = UangmuDatabase.getInstance(appContext)
                ensureDedupInitialized(db)

                val accessEnabled = isNotificationAccessEnabled(appContext)
                val batteryIgnored = isIgnoringBatteryOptimizations(appContext)
                val standby = getAppStandbyBucketName(appContext)
                logEvent(
                    context = appContext,
                    eventType = "APP_START",
                    level = "info",
                    message = "Aplikasi dimulai (v${BuildConfig.VERSION_NAME})",
                    details = "versionCode=${BuildConfig.VERSION_CODE}, sdk=${Build.VERSION.SDK_INT}, " +
                        "device=${Build.MANUFACTURER} ${Build.MODEL}, notifAccess=$accessEnabled, " +
                        "batteryOptIgnored=$batteryIgnored, standby=$standby"
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val lastLoggedTs = db.getSetting(KEY_LAST_EXIT_TS)?.toLongOrNull() ?: 0L
                    val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    val reasons = am?.getHistoricalProcessExitReasons(appContext.packageName, 0, 5)
                        .orEmpty()
                        .filter { it.timestamp > lastLoggedTs }
                        .sortedBy { it.timestamp }

                    var newestTs = lastLoggedTs
                    for (info in reasons) {
                        val reasonName = ListenerDiagnostics.formatExitReason(info.reason)
                        val level = ListenerDiagnostics.exitReasonLevel(info.reason)
                        val exitTimeIso = IdrAndWib.formatIsoUtc(info.timestamp)
                        val desc = info.description?.take(200)?.takeIf { it.isNotBlank() }
                        val details = buildString {
                            append("exitAt=").append(exitTimeIso)
                            append(", importance=").append(info.importance)
                            append(", pss=").append(info.pss)
                            append("KB, rss=").append(info.rss).append("KB")
                            if (desc != null) {
                                append(", desc=").append(desc)
                            }
                        }
                        logEvent(
                            context = appContext,
                            eventType = "PROCESS_EXIT",
                            level = level,
                            message = "Proses sebelumnya berhenti: $reasonName",
                            details = details
                        )
                        if (info.timestamp > newestTs) {
                            newestTs = info.timestamp
                        }
                    }
                    if (newestTs > lastLoggedTs) {
                        db.setSetting(KEY_LAST_EXIT_TS, newestTs.toString())
                    }
                }

                if (accessEnabled && !_isConnected.value) {
                    requestRebindIfNeeded(appContext, source = "app_create")
                }
            }
        }
    }

    fun loadSnapshot(
        context: Context,
        notifAccessEnabled: Boolean,
        listenerConnected: Boolean,
        batteryOptIgnored: Boolean
    ): ListenerHealthSnapshot {
        val db = UangmuDatabase.getInstance(context.applicationContext)
        return ListenerHealthSnapshot(
            notificationAccessEnabled = notifAccessEnabled,
            listenerConnected = listenerConnected,
            batteryOptimizationIgnored = batteryOptIgnored,
            standbyBucket = getAppStandbyBucketName(context),
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            sdkInt = Build.VERSION.SDK_INT,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            lastConnectedAt = db.getSetting(KEY_LAST_CONNECTED_AT),
            lastDisconnectedAt = db.getSetting(KEY_LAST_DISCONNECTED_AT),
            lastNotifReceivedAt = db.getSetting(KEY_LAST_NOTIF_AT),
            lastRebindRequestedAt = db.getSetting(KEY_LAST_REBIND_AT),
            lastHealthCheckAt = db.getSetting(KEY_LAST_HEALTH_CHECK_AT)
        )
    }
}
