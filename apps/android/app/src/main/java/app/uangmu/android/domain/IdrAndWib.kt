package app.uangmu.android.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

object IdrAndWib {
    private const val WIB_OFFSET_MS = 7L * 60L * 60L * 1000L
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private val ID_MONTHS_SHORT = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
        "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    )
    private val MONTH_INDEX: Map<String, Int> = mapOf(
        "jan" to 0, "january" to 0, "januari" to 0,
        "feb" to 1, "february" to 1, "februari" to 1,
        "mar" to 2, "march" to 2, "maret" to 2,
        "apr" to 3, "april" to 3,
        "may" to 4, "mei" to 4,
        "jun" to 5, "june" to 5, "juni" to 5,
        "jul" to 6, "july" to 6, "juli" to 6,
        "aug" to 7, "agu" to 7, "ags" to 7, "august" to 7, "agustus" to 7,
        "sep" to 8, "sept" to 8, "september" to 8,
        "oct" to 9, "okt" to 9, "october" to 9, "oktober" to 9,
        "nov" to 10, "november" to 10,
        "dec" to 11, "des" to 11, "december" to 11, "desember" to 11
    )
    private val EMAIL_DATE_PATTERNS = arrayOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy HH:mm:ss z",
        "dd MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss z",
        "d MMM yyyy HH:mm:ss z"
    )

    fun decodeHtmlEntities(input: String): String =
        input
            .replace(Regex("&nbsp;", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("&amp;", RegexOption.IGNORE_CASE), "&")
            .replace(Regex("&lt;", RegexOption.IGNORE_CASE), "<")
            .replace(Regex("&gt;", RegexOption.IGNORE_CASE), ">")
            .replace(Regex("&quot;", RegexOption.IGNORE_CASE), "\"")
            .replace("&#39;", "'")
            .replace(Regex("&#x27;", RegexOption.IGNORE_CASE), "'")

    fun stripHtmlTags(html: String): String =
        decodeHtmlEntities(
            html
                .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<[^>]+>"), " ")
        )
            .replace(Regex("\\s+"), " ")
            .trim()

    fun normalizePersonName(name: String?): String {
        if (name.isNullOrBlank()) return ""
        return name
            .replace(Regex("""\b(?:bpk|ibu|sdr|sdri|mr|mrs|ms|dr|drs|ir)\b\.?""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[^a-zA-Z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.US)
    }

    fun parseWibDateTime(
        year: Int,
        monthName: String,
        day: Int,
        hours: Int = 12,
        minutes: Int = 0,
        seconds: Int = 0
    ): String? {
        val monthIdx = MONTH_INDEX[monthName.lowercase(Locale.US)] ?: return null
        if (day !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(year, monthIdx, day, hours, minutes, seconds)
        val utcMs = cal.timeInMillis - WIB_OFFSET_MS
        return formatIsoUtc(utcMs)
    }

    fun parseEmailHeaderDate(emailDate: String?): String? {
        if (emailDate.isNullOrBlank()) return null
        val trimmed = emailDate.trim()
        parseIsoToEpochMs(trimmed)?.let { return formatIsoUtc(it) }
        val normalized = trimmed.replace(Regex("\\s+\\([^)]*\\)\\s*$"), "")
        for (pattern in EMAIL_DATE_PATTERNS) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US)
                val parsed = fmt.parse(normalized)
                if (parsed != null) return formatIsoUtc(parsed.time)
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    fun matchesSenderOrForwarded(
        email: RawEmailInput,
        addresses: List<String>,
        domains: List<String> = emptyList(),
        bodyMarkers: List<String> = addresses
    ): Boolean {
        val fromAddr = email.fromAddress.trim().lowercase(Locale.US)
        if (addresses.any { fromAddr == it.lowercase(Locale.US) }) return true
        for (domain in domains) {
            val suffix = if (domain.startsWith("@")) domain.lowercase(Locale.US) else "@${domain.lowercase(Locale.US)}"
            if (fromAddr.endsWith(suffix)) return true
        }
        val bodyCombined = "${email.textBody.orEmpty()}\n${email.htmlBody.orEmpty()}".lowercase(Locale.US)
        return bodyMarkers.any { bodyCombined.contains(it.lowercase(Locale.US)) }
    }

    const val EXACT_RP_AMOUNT_REGEX_SOURCE =
        """(?:Rp|IDR)\.?\s*(\d+(?:[.,]\d+)*)(?!(?:[0-9a-zA-Z]|[.,]\d|\s*(?:rb|ribu|jt|juta|k)\b))"""

    private val EXACT_RP_AMOUNT_PATTERN = Regex(
        EXACT_RP_AMOUNT_REGEX_SOURCE,
        RegexOption.IGNORE_CASE
    )

    fun extractExactIdrAmount(text: String, allowZero: Boolean = false): Long? {
        for (match in EXACT_RP_AMOUNT_PATTERN.findAll(text)) {
            val parsed = parseIdrAmountString(match.groupValues[1])
            if (parsed != null && (if (allowZero) parsed >= 0L else parsed > 0L)) return parsed
        }
        return null
    }

    fun hasExactIdrAmount(text: String): Boolean = extractExactIdrAmount(text) != null

    fun parseIdrAmountString(rawNumeric: String): Long? {
        val cleaned = rawNumeric.trim().replace(Regex("\\s+"), "")
        if (cleaned.isEmpty()) return null
        val withoutDecimals = cleaned.replace(Regex("[.,]\\d{1,2}$"), "")
        val digitsOnly = withoutDecimals.replace(Regex("[.,]"), "")
        if (!digitsOnly.matches(Regex("^\\d+$"))) return null
        return digitsOnly.toLongOrNull()
    }

    fun formatIdr(amount: Long, signed: Boolean = false, compact: Boolean = false): String {
        val absVal = abs(amount)
        val sign = when {
            amount < 0 -> "-"
            signed && amount > 0 -> "+"
            else -> ""
        }
        if (compact) {
            if (absVal >= 1_000_000L) {
                val jt = absVal.toDouble() / 1_000_000.0
                val text = if (jt % 1.0 == 0.0) {
                    jt.toLong().toString()
                } else {
                    String.format(Locale.US, "%.1f", jt).replace('.', ',')
                }
                return "${sign}Rp ${text}jt"
            }
            if (absVal >= 1_000L) {
                val rb = (absVal.toDouble() / 1_000.0).roundToLong()
                return "${sign}Rp ${rb}rb"
            }
        }
        val digits = absVal.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            if (count > 0 && count % 3 == 0) sb.append('.')
            sb.append(digits[i])
            count++
        }
        return "${sign}Rp ${sb.reverse()}"
    }

    fun nowIsoUtc(): String = formatIsoUtc(System.currentTimeMillis())

    fun formatIsoUtc(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    fun parseIsoToEpochMs(iso: String): Long? {
        val patterns = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
        )
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'")) {
                    fmt.timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(iso.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    fun getWibDateKey(epochMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = epochMs + WIB_OFFSET_MS
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun getWibDateKey(iso: String): String {
        val epoch = parseIsoToEpochMs(iso) ?: return if (iso.length >= 10) iso.substring(0, 10) else getWibDateKey()
        return getWibDateKey(epoch)
    }

    private fun dateKeyToUtcMs(dateKey: String): Long {
        val parts = dateKey.split("-")
        require(parts.size == 3) { "Invalid WIB date key: $dateKey" }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
        return cal.timeInMillis
    }

    fun diffWibDays(fromKey: String, toKey: String): Int =
        ((dateKeyToUtcMs(toKey) - dateKeyToUtcMs(fromKey)).toDouble() / DAY_MS.toDouble()).roundToLong().toInt()

    fun addWibDays(dateKey: String, deltaDays: Int): String {
        val ms = dateKeyToUtcMs(dateKey) + deltaDays * DAY_MS
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = ms
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun formatWibTime(iso: String): String {
        val epoch = parseIsoToEpochMs(iso) ?: return "--:--"
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = epoch + WIB_OFFSET_MS
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE)
        )
    }

    fun formatWibDateLabel(dateKey: String, todayKey: String = getWibDateKey()): String {
        val delta = diffWibDays(dateKey, todayKey)
        if (delta == 0) return "Hari ini"
        if (delta == 1) return "Kemarin"
        val parts = dateKey.split("-")
        if (parts.size != 3) return dateKey
        val monthIdx = parts[1].toIntOrNull()?.minus(1) ?: return dateKey
        val day = parts[2].toIntOrNull() ?: return dateKey
        val label = if (monthIdx in ID_MONTHS_SHORT.indices) ID_MONTHS_SHORT[monthIdx] else parts[1]
        return "$day $label"
    }
}
