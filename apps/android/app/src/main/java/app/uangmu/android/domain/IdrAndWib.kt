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
