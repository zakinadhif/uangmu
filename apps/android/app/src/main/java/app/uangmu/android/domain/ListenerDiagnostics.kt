package app.uangmu.android.domain

data class ListenerHealthSnapshot(
    val notificationAccessEnabled: Boolean,
    val listenerConnected: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val standbyBucket: String,
    val deviceModel: String,
    val sdkInt: Int,
    val appVersion: String,
    val lastConnectedAt: String?,
    val lastDisconnectedAt: String?,
    val lastNotifReceivedAt: String?,
    val lastRebindRequestedAt: String?,
    val lastHealthCheckAt: String?
)

object ListenerDiagnostics {
    const val FLAG_GROUP_SUMMARY = 0x00000200
    const val FLAG_AUTOGROUP_SUMMARY = 0x00000400

    fun isGroupSummaryFlags(flags: Int): Boolean =
        (flags and (FLAG_GROUP_SUMMARY or FLAG_AUTOGROUP_SUMMARY)) != 0

    fun formatExitReason(reason: Int): String = when (reason) {
        1 -> "EXIT_SELF"
        2 -> "SIGNALED"
        3 -> "LOW_MEMORY"
        4 -> "CRASH"
        5 -> "CRASH_NATIVE"
        6 -> "ANR"
        7 -> "INITIALIZATION_FAILURE"
        8 -> "PERMISSION_CHANGE"
        9 -> "EXCESSIVE_RESOURCE_USAGE"
        10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"
        12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "UNKNOWN($reason)"
    }

    fun exitReasonLevel(reason: Int): String = when (reason) {
        3, 4, 5, 6, 7, 9 -> "error"
        2, 8, 11, 12, 13, 14 -> "warn"
        else -> "info"
    }

    fun formatStandbyBucket(bucket: Int): String = when (bucket) {
        5 -> "EXEMPTED"
        10 -> "ACTIVE"
        20 -> "WORKING_SET"
        30 -> "FREQUENT"
        40 -> "RARE"
        45 -> "RESTRICTED"
        50 -> "NEVER"
        else -> "UNKNOWN($bucket)"
    }

    fun shouldThrottleRebind(
        lastRequestedMs: Long,
        nowMs: Long,
        force: Boolean,
        throttleWindowMs: Long = 15_000L
    ): Boolean = !force && lastRequestedMs > 0L && (nowMs - lastRequestedMs) < throttleWindowMs

    fun shouldCatchUpNotification(
        postTimeMs: Long,
        dedupInitializedAtMs: Long,
        alreadyProcessed: Boolean
    ): Boolean = !alreadyProcessed && dedupInitializedAtMs > 0L && postTimeMs >= dedupInitializedAtMs

    fun formatDiagnosticsReport(
        snapshot: ListenerHealthSnapshot,
        logs: List<DiagnosticLogEntry>,
        limit: Int = 50
    ): String = buildString {
        appendLine("Uangmu Listener Diagnostics")
        appendLine("App: ${snapshot.appVersion}")
        appendLine("Device: ${snapshot.deviceModel} (API ${snapshot.sdkInt})")
        appendLine("Notification access: ${if (snapshot.notificationAccessEnabled) "enabled" else "disabled"}")
        appendLine("Listener connected: ${if (snapshot.listenerConnected) "yes" else "no"}")
        appendLine("Battery opt ignored: ${if (snapshot.batteryOptimizationIgnored) "yes" else "no"}")
        appendLine("Standby bucket: ${snapshot.standbyBucket}")
        appendLine("Last connected: ${snapshot.lastConnectedAt ?: "-"}")
        appendLine("Last disconnected: ${snapshot.lastDisconnectedAt ?: "-"}")
        appendLine("Last notif received: ${snapshot.lastNotifReceivedAt ?: "-"}")
        appendLine("Last rebind requested: ${snapshot.lastRebindRequestedAt ?: "-"}")
        appendLine("Last health check: ${snapshot.lastHealthCheckAt ?: "-"}")
        appendLine()
        appendLine("Recent logs (showing up to $limit):")
        if (logs.isEmpty()) {
            appendLine("(none)")
        } else {
            logs.take(limit).forEach { entry ->
                append("[${entry.createdAt}] [${entry.level.uppercase()}] ${entry.eventType}: ${entry.message}")
                if (!entry.details.isNullOrBlank()) {
                    append(" | ${entry.details}")
                }
                appendLine()
            }
        }
    }.trimEnd()
}
