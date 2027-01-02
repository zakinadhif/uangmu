package app.uangmu.android.domain

/**
 * Pure-Kotlin exporter for signal & listener diagnostic logs (JSON and plain text).
 * Zero external or Android framework dependencies so JVM unit tests run identically.
 */
object LogExporter {
    private fun escapeJson(value: String): String = buildString(value.length + 12) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
    }

    private fun jsonStr(value: String?): String =
        if (value == null) "null" else "\"${escapeJson(value)}\""

    private fun appendSignalLogJson(sb: StringBuilder, log: HandlerSignalLog, indent: String) {
        val inner = "$indent  "
        sb.append(indent).append("{\n")
        sb.append(inner).append("\"id\": ").append(jsonStr(log.id)).append(",\n")
        sb.append(inner).append("\"handlerId\": ").append(jsonStr(log.handlerId)).append(",\n")
        sb.append(inner).append("\"channel\": ").append(jsonStr(log.channel.value)).append(",\n")
        sb.append(inner).append("\"outcome\": ").append(jsonStr(log.outcome)).append(",\n")
        sb.append(inner).append("\"amount\": ").append(log.amount?.toString() ?: "null").append(",\n")
        sb.append(inner).append("\"merchant\": ").append(jsonStr(log.merchant)).append(",\n")
        sb.append(inner).append("\"reason\": ").append(jsonStr(log.reason)).append(",\n")
        sb.append(inner).append("\"rawSummary\": ").append(jsonStr(log.rawSummary)).append(",\n")
        sb.append(inner).append("\"rawPayload\": ").append(jsonStr(log.rawPayload)).append(",\n")
        sb.append(inner).append("\"linkedEntryId\": ").append(jsonStr(log.linkedEntryId)).append(",\n")
        sb.append(inner).append("\"occurredAt\": ").append(jsonStr(log.occurredAt)).append(",\n")
        sb.append(inner).append("\"createdAt\": ").append(jsonStr(log.createdAt)).append("\n")
        sb.append(indent).append("}")
    }

    fun buildSingleSignalSpecimenJson(log: HandlerSignalLog): String = buildString {
        appendSignalLogJson(this, log, "")
    }

    fun buildDebugExportJson(
        health: ListenerHealthSnapshot,
        signalLogs: List<HandlerSignalLog>,
        diagnosticLogs: List<DiagnosticLogEntry>,
        exportedAt: String = IdrAndWib.nowIsoUtc()
    ): String = buildString {
        append("{\n")
        append("  \"exportedAt\": ").append(jsonStr(exportedAt)).append(",\n")
        append("  \"listenerHealth\": {\n")
        append("    \"appVersion\": ").append(jsonStr(health.appVersion)).append(",\n")
        append("    \"deviceModel\": ").append(jsonStr(health.deviceModel)).append(",\n")
        append("    \"sdkInt\": ").append(health.sdkInt).append(",\n")
        append("    \"notificationAccessEnabled\": ").append(health.notificationAccessEnabled).append(",\n")
        append("    \"listenerConnected\": ").append(health.listenerConnected).append(",\n")
        append("    \"batteryOptimizationIgnored\": ").append(health.batteryOptimizationIgnored).append(",\n")
        append("    \"standbyBucket\": ").append(jsonStr(health.standbyBucket)).append(",\n")
        append("    \"lastConnectedAt\": ").append(jsonStr(health.lastConnectedAt)).append(",\n")
        append("    \"lastDisconnectedAt\": ").append(jsonStr(health.lastDisconnectedAt)).append(",\n")
        append("    \"lastNotifReceivedAt\": ").append(jsonStr(health.lastNotifReceivedAt)).append(",\n")
        append("    \"lastRebindRequestedAt\": ").append(jsonStr(health.lastRebindRequestedAt)).append(",\n")
        append("    \"lastHealthCheckAt\": ").append(jsonStr(health.lastHealthCheckAt)).append("\n")
        append("  },\n")
        append("  \"signalLogs\": [")
        if (signalLogs.isNotEmpty()) append("\n")
        signalLogs.forEachIndexed { idx, log ->
            appendSignalLogJson(this, log, "    ")
            append(if (idx < signalLogs.lastIndex) "," else "").append("\n")
        }
        append(if (signalLogs.isNotEmpty()) "  ],\n" else "],\n")
        append("  \"diagnosticLogs\": [")
        if (diagnosticLogs.isNotEmpty()) append("\n")
        diagnosticLogs.forEachIndexed { idx, entry ->
            append("    {\n")
            append("      \"id\": ").append(jsonStr(entry.id)).append(",\n")
            append("      \"eventType\": ").append(jsonStr(entry.eventType)).append(",\n")
            append("      \"level\": ").append(jsonStr(entry.level)).append(",\n")
            append("      \"message\": ").append(jsonStr(entry.message)).append(",\n")
            append("      \"details\": ").append(jsonStr(entry.details)).append(",\n")
            append("      \"createdAt\": ").append(jsonStr(entry.createdAt)).append("\n")
            append("    }").append(if (idx < diagnosticLogs.lastIndex) "," else "").append("\n")
        }
        append(if (diagnosticLogs.isNotEmpty()) "  ]\n" else "]\n")
        append("}")
    }

    fun buildDebugExportText(
        health: ListenerHealthSnapshot,
        signalLogs: List<HandlerSignalLog>,
        diagnosticLogs: List<DiagnosticLogEntry>,
        exportedAt: String = IdrAndWib.nowIsoUtc()
    ): String = buildString {
        appendLine("Exported at: $exportedAt")
        appendLine()
        appendLine(ListenerDiagnostics.formatDiagnosticsReport(health, diagnosticLogs, limit = 200))
        appendLine()
        appendLine("Signal logs (${signalLogs.size}):")
        if (signalLogs.isEmpty()) {
            appendLine("(none)")
        } else {
            signalLogs.forEach { log ->
                append("[${log.occurredAt}] [${log.outcome.uppercase()}] [${log.handlerId}/${log.channel.value}] ${log.rawSummary}")
                if (log.amount != null) append(" | amount=${log.amount}")
                if (!log.merchant.isNullOrBlank()) append(" | merchant=${log.merchant}")
                if (!log.reason.isNullOrBlank()) append(" | reason=${log.reason}")
                if (!log.linkedEntryId.isNullOrBlank()) append(" | entry=${log.linkedEntryId}")
                appendLine()
                appendLine("  payload: ${log.rawPayload.replace("\n", " ")}")
            }
        }
    }.trimEnd()
}
