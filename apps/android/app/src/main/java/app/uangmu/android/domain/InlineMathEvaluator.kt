package app.uangmu.android.domain

import kotlin.math.roundToLong

/**
 * Pure-Kotlin recursive-descent arithmetic evaluator for Indonesian Rupiah inputs.
 * Supports `+`, `-`, `*` (`×`), `/` (`÷`), parentheses, unary `+/-`,
 * Indonesian thousands dots (`22.000`), decimals (`2.5` / `2,5`),
 * and shorthand suffixes (`k` / `rb` = ×1,000, `jt` = ×1,000,000).
 */
object InlineMathEvaluator {
    private val THOUSANDS_DOT_PATTERN = Regex("""^\d{1,3}(?:\.\d{3})+$""")
    private val MATH_INDICATOR_PATTERN = Regex("""[+\-*/×÷()]|(?:k|rb|jt)\b""", RegexOption.IGNORE_CASE)

    fun isMathExpression(raw: String): Boolean =
        MATH_INDICATOR_PATTERN.containsMatchIn(raw.trim())

    fun evaluateIdr(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val normalized = trimmed
            .replace('×', '*')
            .replace('÷', '/')
        val value = try {
            val parser = ExprParser(normalized)
            val result = parser.parseExpression()
            parser.skipWs()
            if (!parser.isAtEnd()) return null
            result
        } catch (_: Exception) {
            return null
        }
        if (value.isNaN() || value.isInfinite() || value < 0.0) return null
        return value.roundToLong()
    }

    fun evaluatePositiveIdr(raw: String): Long? =
        evaluateIdr(raw)?.takeIf { it > 0L }

    private class ExprParser(private val input: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= input.length

        fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipWs()
                if (pos >= input.length) break
                when (input[pos]) {
                    '+' -> {
                        pos++
                        left += parseTerm()
                    }
                    '-' -> {
                        pos++
                        left -= parseTerm()
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (true) {
                skipWs()
                if (pos >= input.length) break
                when (input[pos]) {
                    '*' -> {
                        pos++
                        left *= parseUnary()
                    }
                    '/' -> {
                        pos++
                        val right = parseUnary()
                        if (right == 0.0) throw IllegalArgumentException("Division by zero")
                        left /= right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseUnary(): Double {
            skipWs()
            if (pos >= input.length) throw IllegalArgumentException("Unexpected end of expression")
            return when (input[pos]) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-' -> {
                    pos++
                    -parseUnary()
                }
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): Double {
            skipWs()
            if (pos >= input.length) throw IllegalArgumentException("Unexpected end of expression")
            if (input[pos] == '(') {
                pos++
                val inner = parseExpression()
                skipWs()
                if (pos >= input.length || input[pos] != ')') {
                    throw IllegalArgumentException("Missing closing parenthesis")
                }
                pos++
                return inner
            }
            return parseNumber()
        }

        private fun parseNumber(): Double {
            skipWs()
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.' || input[pos] == ',')) {
                pos++
            }
            if (pos == start) throw IllegalArgumentException("Expected number")
            val token = input.substring(start, pos)

            var multiplier = 1.0
            skipWs()
            val restLower = input.substring(pos).lowercase()
            when {
                restLower.startsWith("rb") && !isLetterAt(pos + 2) -> {
                    multiplier = 1_000.0
                    pos += 2
                }
                restLower.startsWith("jt") && !isLetterAt(pos + 2) -> {
                    multiplier = 1_000_000.0
                    pos += 2
                }
                restLower.startsWith("k") && !isLetterAt(pos + 1) -> {
                    multiplier = 1_000.0
                    pos += 1
                }
            }

            val baseValue = when {
                THOUSANDS_DOT_PATTERN.matches(token) -> token.replace(".", "").toDouble()
                token.contains(',') && !token.contains('.') -> token.replace(',', '.').toDouble()
                else -> token.toDouble()
            }
            return baseValue * multiplier
        }

        private fun isLetterAt(index: Int): Boolean =
            index < input.length && input[index].isLetter()
    }
}
