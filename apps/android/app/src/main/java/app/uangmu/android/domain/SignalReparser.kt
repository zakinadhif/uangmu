package app.uangmu.android.domain

sealed interface SignalReparseOutcome {
    data class Parsed(val signal: ParsedSignal) : SignalReparseOutcome
    data class Ignored(val reason: String) : SignalReparseOutcome
    data class StillUnparsed(val reason: String) : SignalReparseOutcome
}

/**
 * Pure-Kotlin serializer, reconstructor, and reparsing engine for historical
 * and newly captured `handler_signal_logs` entries (zero external dependencies).
 */
object SignalReparser {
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

    fun encodeNotificationPayload(notif: RawNotificationInput): String = buildString {
        append("{")
        append("\"packageName\":").append(jsonStr(notif.packageName)).append(",")
        append("\"title\":").append(jsonStr(notif.title)).append(",")
        append("\"text\":").append(jsonStr(notif.text)).append(",")
        append("\"bigText\":").append(jsonStr(notif.bigText)).append(",")
        append("\"subText\":").append(jsonStr(notif.subText)).append(",")
        append("\"postedAt\":").append(jsonStr(notif.postedAt))
        append("}")
    }

    fun encodeEmailPayload(email: RawEmailInput, maxBodyChars: Int = 65_536): String = buildString {
        append("{")
        append("\"from\":").append(jsonStr(email.fromAddress)).append(",")
        append("\"to\":").append(jsonStr(email.toAddress)).append(",")
        append("\"subject\":").append(jsonStr(email.subject)).append(",")
        append("\"emailDate\":").append(jsonStr(email.emailDate)).append(",")
        append("\"textBody\":").append(jsonStr(email.textBody?.take(maxBodyChars))).append(",")
        append("\"htmlBody\":").append(jsonStr(email.htmlBody?.take(maxBodyChars))).append(",")
        append("\"receivedAt\":").append(jsonStr(email.receivedAt))
        append("}")
    }

    fun reconstructNotification(
        log: HandlerSignalLog,
        defaultPackageName: String? = null
    ): RawNotificationInput? {
        val parsed = parseFlatStringMap(log.rawPayload)
        val fallbackPkg = defaultPackageName
            ?: HandlerRegistry.findById(log.handlerId)?.androidPackageNames?.firstOrNull().orEmpty()

        val packageName = parsed?.get("packageName")?.takeIf { it.isNotBlank() } ?: fallbackPkg
        var title = parsed?.get("title")
        var text = parsed?.get("text")
        val bigText = parsed?.get("bigText")?.takeIf { it.isNotBlank() }
        val subText = parsed?.get("subText")?.takeIf { it.isNotBlank() }
        val postedAt = parsed?.get("postedAt")?.takeIf { it.isNotBlank() } ?: log.occurredAt

        // Lenient fallback for legacy rows whose JSON lacked proper escaping
        if (title == null && text == null) {
            val regexTitle = Regex("\"title\"\\s*:\\s*\"([\\s\\S]*?)\"\\s*,\\s*\"text\"").find(log.rawPayload)
            val regexText = Regex("\"text\"\\s*:\\s*\"([\\s\\S]*?)\"\\s*\\}").find(log.rawPayload)
            title = regexTitle?.groupValues?.getOrNull(1)
            text = regexText?.groupValues?.getOrNull(1)
        }

        // Final fallback: split rawSummary ("Title — Text")
        if (title.isNullOrBlank() && text.isNullOrBlank() && bigText.isNullOrBlank()) {
            val summary = log.rawSummary.trim()
            if (summary.isEmpty()) return null
            val sep = " — "
            val idx = summary.indexOf(sep)
            if (idx >= 0) {
                title = summary.substring(0, idx).trim()
                text = summary.substring(idx + sep.length).trim()
            } else {
                title = ""
                text = summary
            }
        }

        return RawNotificationInput(
            id = "reparse-${log.id}",
            packageName = packageName,
            title = title.orEmpty(),
            text = text.orEmpty(),
            bigText = bigText,
            subText = subText,
            postedAt = postedAt
        )
    }

    fun reconstructEmail(log: HandlerSignalLog): RawEmailInput? {
        val parsed = parseFlatStringMap(log.rawPayload) ?: return null
        val textBody = parsed["textBody"]?.takeIf { it.isNotBlank() }
        val htmlBody = parsed["htmlBody"]?.takeIf { it.isNotBlank() }
        if (textBody == null && htmlBody == null) return null

        val fromAddress = parsed["from"]?.takeIf { it.isNotBlank() } ?: return null
        val toAddress = parsed["to"].orEmpty()
        val subject = parsed["subject"]?.takeIf { it.isNotBlank() }
        val emailDate = parsed["emailDate"]?.takeIf { it.isNotBlank() }
        val receivedAt = parsed["receivedAt"]?.takeIf { it.isNotBlank() } ?: log.occurredAt

        return RawEmailInput(
            id = "reparse-${log.id}",
            messageId = "<reparse-${log.id}@uangmu.local>",
            fromAddress = fromAddress,
            toAddress = toAddress,
            subject = subject,
            emailDate = emailDate,
            textBody = textBody,
            htmlBody = htmlBody,
            receivedAt = receivedAt
        )
    }

    fun hasExactIdrAmount(log: HandlerSignalLog): Boolean {
        if (log.amount != null && log.amount > 0L) return true
        return when (log.channel) {
            EvidenceChannel.ANDROID_NOTIFICATION -> {
                val input = reconstructNotification(log)
                if (input != null) {
                    val body = input.bigText?.takeIf { it.isNotBlank() } ?: input.text
                    IdrAndWib.hasExactIdrAmount("${input.title}\n$body")
                } else {
                    IdrAndWib.hasExactIdrAmount(log.rawSummary)
                }
            }
            EvidenceChannel.EMAIL -> {
                val email = reconstructEmail(log)
                if (email != null) {
                    val body = email.textBody?.takeIf { it.isNotBlank() }
                        ?: IdrAndWib.stripHtmlTags(email.htmlBody.orEmpty())
                    IdrAndWib.hasExactIdrAmount("${email.subject.orEmpty()}\n$body")
                } else {
                    IdrAndWib.hasExactIdrAmount(log.rawSummary)
                }
            }
            EvidenceChannel.MANUAL -> IdrAndWib.hasExactIdrAmount(log.rawSummary)
        }
    }

    fun selectNonNominalUnparsedLogIdsToPrune(
        logs: List<HandlerSignalLog>,
        nowEpochMs: Long,
        maxAgeDays: Int = 7,
        maxCount: Int = 50
    ): List<String> {
        val cutoffMs = nowEpochMs - maxAgeDays.toLong() * 24L * 60L * 60L * 1000L
        val nonNominal = logs
            .filter { it.outcome == "unparsed" && !hasExactIdrAmount(it) }
            .sortedByDescending { IdrAndWib.parseIsoToEpochMs(it.createdAt) ?: Long.MIN_VALUE }
        return nonNominal.mapIndexedNotNull { idx, log ->
            val createdMs = IdrAndWib.parseIsoToEpochMs(log.createdAt)
            val isTooOld = createdMs != null && createdMs < cutoffMs
            val isOverCap = idx >= maxCount
            if (isTooOld || isOverCap) log.id else null
        }
    }

    fun reparse(log: HandlerSignalLog): SignalReparseOutcome {
        return when (log.channel) {
            EvidenceChannel.ANDROID_NOTIFICATION -> {
                val input = reconstructNotification(log)
                    ?: return SignalReparseOutcome.StillUnparsed("Payload notifikasi tidak dapat direkonstruksi")
                val handler = HandlerRegistry.findById(log.handlerId)
                    ?: HandlerRegistry.findForNotification(input)
                    ?: return SignalReparseOutcome.StillUnparsed("Handler \"${log.handlerId}\" tidak ditemukan")
                when (val res = handler.parseNotification(input)) {
                    is HandlerParseResult.Parsed -> SignalReparseOutcome.Parsed(res.signal)
                    is HandlerParseResult.Ignored -> SignalReparseOutcome.Ignored(res.reason)
                    is HandlerParseResult.Unparsed -> SignalReparseOutcome.StillUnparsed(res.reason)
                }
            }
            EvidenceChannel.EMAIL -> {
                val input = reconstructEmail(log)
                    ?: return SignalReparseOutcome.StillUnparsed("Payload email lama tidak menyimpan isi email untuk di-parse ulang")
                val handler = HandlerRegistry.findById(log.handlerId)
                    ?: HandlerRegistry.findForEmail(input)
                    ?: return SignalReparseOutcome.StillUnparsed("Belum ada handler untuk pengirim \"${input.fromAddress}\"")
                when (val res = handler.parseEmail(input)) {
                    is HandlerParseResult.Parsed -> SignalReparseOutcome.Parsed(res.signal)
                    is HandlerParseResult.Ignored -> SignalReparseOutcome.Ignored(res.reason)
                    is HandlerParseResult.Unparsed -> SignalReparseOutcome.StillUnparsed(res.reason)
                }
            }
            EvidenceChannel.MANUAL -> SignalReparseOutcome.StillUnparsed("Sinyal manual tidak dapat di-parse ulang")
        }
    }

    private fun parseFlatStringMap(json: String?): Map<String, String?>? {
        if (json.isNullOrBlank()) return null
        return try {
            val parser = FlatJsonParser(json)
            parser.parseObject()
        } catch (_: Exception) {
            null
        }
    }

    private class FlatJsonParser(private val input: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseObject(): Map<String, String?>? {
            skipWs()
            if (pos >= input.length || input[pos] != '{') return null
            pos++
            val map = linkedMapOf<String, String?>()
            skipWs()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (pos < input.length) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                if (pos >= input.length || input[pos] != ':') return null
                pos++
                skipWs()
                val value = when {
                    pos >= input.length -> return null
                    input[pos] == '"' -> parseString()
                    input.startsWith("null", pos) -> {
                        pos += 4
                        null
                    }
                    else -> return null
                }
                map[key] = value
                skipWs()
                if (pos >= input.length) return null
                when (input[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseString(): String? {
            skipWs()
            if (pos >= input.length || input[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) return null
                        when (val esc = input[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (pos + 4 > input.length) return null
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }
    }
}
