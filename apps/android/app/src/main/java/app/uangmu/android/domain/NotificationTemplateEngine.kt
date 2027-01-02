package app.uangmu.android.domain

/**
 * Shared normalization, classification, and JSON helpers used across spend handlers.
 */
object SpendHandlerSupport {
    val EWALLET_OR_POCKET_PATTERN = Regex(
        """\b(?:gopay|go-pay|ovo|dana|shopeepay|shopee\s*pay|linkaja|isaku|top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    val TOPUP_OR_POCKET_PATTERN = Regex(
        """\b(?:top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    val GENERIC_PLATFORM_PATTERN = Regex(
        """^(?:gojek|go-jek|grab|tokopedia|shopee|blibli|lazada|bukalapak|traveloka|tiket\.?com)$""",
        RegexOption.IGNORE_CASE
    )

    fun isEwalletOrPocket(value: String): Boolean = EWALLET_OR_POCKET_PATTERN.containsMatchIn(value)

    fun isTopupOrPocket(value: String): Boolean = TOPUP_OR_POCKET_PATTERN.containsMatchIn(value)

    fun isGenericPlatform(value: String): Boolean = GENERIC_PLATFORM_PATTERN.matches(value.trim())

    fun merchantPriority(merchant: String, basePriority: Int): Int =
        if (isGenericPlatform(merchant)) FieldPriority.PLATFORM_GENERIC else basePriority

    fun cleanMerchant(raw: String, stripGoPaySuffix: Boolean = false): String {
        var cleaned = raw
        if (stripGoPaySuffix) {
            cleaned = cleaned.replace(Regex("""\s*[-–—]\s*go-?pay\s*$""", RegexOption.IGNORE_CASE), "")
        } else {
            cleaned = cleaned.replace(
                Regex("""\s+(?:dari|from|via|melalui)\s+(?:kantong|pocket).*$""", RegexOption.IGNORE_CASE),
                ""
            )
        }
        return cleaned
            .replace(Regex("""\s+(?:pukul|at|on|pada)\s+\d{1,2}[:.]\d{2}.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[.!\s]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun cleanPocketName(raw: String): String =
        cleanMerchant(raw)
            .replace(Regex("""^Kantong\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+Pocket$""", RegexOption.IGNORE_CASE), "")
            .trim()

    fun escapeJson(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")

    fun buildNotificationPayload(notif: RawNotificationInput): String = buildString {
        append("{\n")
        append("  \"packageName\": \"").append(escapeJson(notif.packageName)).append("\",\n")
        append("  \"title\": \"").append(escapeJson(notif.title)).append("\",\n")
        append("  \"text\": \"").append(escapeJson(notif.text)).append("\",\n")
        append("  \"bigText\": ").append(notif.bigText?.let { "\"${escapeJson(it)}\"" } ?: "null").append(",\n")
        append("  \"postedAt\": \"").append(escapeJson(notif.postedAt)).append("\"\n")
        append("}")
    }
}

/**
 * A compiled, strictly anchored (`^...$`) notification template with named typed slots.
 */
class CompiledSlotTemplate internal constructor(
    val source: String,
    private val regex: Regex,
    val slotOrder: List<String>
) {
    fun match(body: String): Map<String, String>? {
        val hit = regex.matchEntire(body) ?: return null
        return buildMap(slotOrder.size) {
            for (i in slotOrder.indices) {
                put(slotOrder[i], hit.groupValues[i + 1])
            }
        }
    }
}

/**
 * Compiles human-readable slot templates like:
 * `"You have paid {amount} to {merchant}.{jago_help?}"`
 * into anchored regexes backed by one shared typed slot registry.
 */
object SlotTemplateCompiler {
    private val TOKEN_PATTERN = Regex("""\{([a-zA-Z_][a-zA-Z0-9_]*\??)\}""")

    private val VALUE_SLOTS: Map<String, String> = mapOf(
        "amount" to IdrAndWib.EXACT_RP_AMOUNT_REGEX_SOURCE,
        "merchant" to """(?!\d{1,2}[:.]\d{2}\b)((?:(?!\.\s)[^!?\n])+?)""",
        "partner" to """([^.!?\n]+?)""",
        "pocket" to """([^.!?\n]+?)""",
        "source" to """([^.!?\n]+?)"""
    )

    private fun escapeLiteral(text: String, allowTrailingPunctuation: Boolean): String {
        if (text.isEmpty()) return ""
        var working = text
        var trailingRegex = ""
        if (allowTrailingPunctuation) {
            when {
                working.endsWith(".") -> {
                    working = working.dropLast(1)
                    trailingRegex = """\.?"""
                }
                working.endsWith("!") -> {
                    working = working.dropLast(1)
                    trailingRegex = """[.!]*"""
                }
            }
        }
        val escaped = if (working.isEmpty()) {
            ""
        } else {
            val parts = working.split(Regex("\\s+"))
            parts.joinToString("""\s+""") { part ->
                if (part.isEmpty()) "" else Regex.escape(part)
            }
        }
        return escaped + trailingRegex
    }

    private fun escapeFragment(fragment: String): String {
        val trimmed = fragment.trim()
        require(trimmed.isNotEmpty()) { "Optional fragment cannot be blank" }
        return escapeLiteral(trimmed, allowTrailingPunctuation = true)
    }

    fun compile(template: String, fragments: Map<String, String> = emptyMap()): CompiledSlotTemplate {
        require(template.isNotBlank()) { "Template cannot be blank" }

        val tokens = TOKEN_PATTERN.findAll(template).toList()
        val slotOrder = mutableListOf<String>()
        val seenSlots = mutableSetOf<String>()
        val pattern = StringBuilder("^")
        var cursor = 0

        for (token in tokens) {
            val rawLiteral = template.substring(cursor, token.range.first)
            val tokenName = token.groupValues[1]
            val isOptionalFragment = tokenName.endsWith("?")
            val remainingAfter = template.substring(token.range.last + 1)
            val isEndOrBeforeOptionalTail =
                remainingAfter.isEmpty() ||
                    (isOptionalFragment && TOKEN_PATTERN.replace(remainingAfter, "").isBlank())

            val literalForEmit = if (isOptionalFragment) rawLiteral.trimEnd() else rawLiteral
            pattern.append(
                escapeLiteral(
                    literalForEmit,
                    allowTrailingPunctuation = isEndOrBeforeOptionalTail
                )
            )

            if (isOptionalFragment) {
                val fragKey = tokenName.dropLast(1)
                val fragText = requireNotNull(fragments[fragKey]) {
                    "Unknown optional fragment '{$tokenName}' in template: $template"
                }
                pattern.append("""(?:\s*""").append(escapeFragment(fragText)).append(")?")
            } else {
                val slotRegex = requireNotNull(VALUE_SLOTS[tokenName]) {
                    "Unknown slot '{$tokenName}' in template: $template"
                }
                require(seenSlots.add(tokenName)) {
                    "Duplicate slot '{$tokenName}' in template: $template"
                }
                pattern.append(slotRegex)
                slotOrder.add(tokenName)
            }

            cursor = token.range.last + 1
        }

        if (cursor < template.length) {
            pattern.append(
                escapeLiteral(
                    template.substring(cursor),
                    allowTrailingPunctuation = true
                )
            )
        }
        pattern.append("$")

        return CompiledSlotTemplate(
            source = template,
            regex = Regex(pattern.toString(), RegexOption.IGNORE_CASE),
            slotOrder = slotOrder
        )
    }
}

data class NotificationMatchContext(
    val handlerId: String,
    val notif: RawNotificationInput,
    val title: String,
    val body: String,
    val fallbackAmount: Long,
    val rawSummary: String,
    val rawPayload: String
) {
    fun slotAmount(slots: Map<String, String>, key: String = "amount"): Long =
        slots[key]?.let(IdrAndWib::parseIdrAmountString) ?: fallbackAmount
}

/**
 * Single source of truth for an observed Android notification archetype:
 * compiles its templates for parsing and exports its [HandlerArchetypeSpec] for UI/tests.
 */
class NotificationArchetype(
    val id: String,
    val outcome: String,
    val title: String,
    val description: String,
    val templates: List<String>,
    val templateExample: String,
    val fieldPriorities: List<Pair<String, Int>>,
    fragments: Map<String, String> = emptyMap(),
    private val buildSignal: (NotificationMatchContext, Map<String, String>) -> ParsedSignal?
) {
    private val compiledTemplates: List<CompiledSlotTemplate> =
        templates.map { SlotTemplateCompiler.compile(it, fragments) }

    fun matchAndBuild(ctx: NotificationMatchContext): ParsedSignal? {
        for (compiled in compiledTemplates) {
            val slots = compiled.match(ctx.body) ?: continue
            val signal = buildSignal(ctx, slots)
            if (signal != null) return signal
        }
        return null
    }

    fun toSpec(): HandlerArchetypeSpec = HandlerArchetypeSpec(
        id = id,
        channel = InputChannel.ANDROID_NOTIFICATION,
        outcome = outcome,
        title = title,
        description = description,
        templateExample = templateExample,
        fieldPriorities = fieldPriorities
    )
}

/**
 * Runs a binary (`Parsed` | `Unparsed`) match over declared [NotificationArchetype]s.
 */
object NotificationArchetypeEngine {
    fun parse(
        handlerId: String,
        handlerName: String,
        notif: RawNotificationInput,
        archetypes: List<NotificationArchetype>
    ): HandlerParseResult {
        val title = notif.title.trim()
        val body = (notif.bigText?.takeIf { it.isNotBlank() } ?: notif.text)
            .replace(Regex("\\s+"), " ")
            .trim()
        val combined = "$title\n$body".trim()

        if (combined.isEmpty()) {
            return HandlerParseResult.Unparsed("Notifikasi kosong")
        }

        val amount = IdrAndWib.extractExactIdrAmount(combined)
            ?: return HandlerParseResult.Unparsed("Tidak ada nominal rupiah pada notifikasi $handlerName")

        val ctx = NotificationMatchContext(
            handlerId = handlerId,
            notif = notif,
            title = title,
            body = body,
            fallbackAmount = amount,
            rawSummary = if (body.isNotEmpty()) "$title — $body".take(140) else title.take(140),
            rawPayload = SpendHandlerSupport.buildNotificationPayload(notif)
        )

        for (archetype in archetypes) {
            val signal = archetype.matchAndBuild(ctx)
            if (signal != null) return HandlerParseResult.Parsed(signal)
        }

        return HandlerParseResult.Unparsed("Format notifikasi $handlerName belum cocok dengan arketipe yang dikenali")
    }
}
