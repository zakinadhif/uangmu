package app.uangmu.android.domain

object GoPayHandler : SpendHandler {
    override val id: String = "gopay"
    override val name: String = "GoPay"
    override val description: String =
        "Melacak notifikasi pembayaran GoPay untuk mencatat pengeluaran langsung dan memperkaya nama merchant transaksi via GoPay."
    override val supportedChannels: Set<InputChannel> = setOf(
        InputChannel.ANDROID_NOTIFICATION
    )
    override val role: HandlerRole = HandlerRole.PRIMARY_ACCOUNT
    override val partnerRailAliases: Set<String> = setOf("gopay", "go-pay", "gojek")
    override val androidPackageNames: List<String> = listOf("com.gojek.gopay")
    override val archetypes: List<HandlerArchetypeSpec> = listOf(
        HandlerArchetypeSpec(
            id = "gopay.notif.paid_at_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Pembayaran GoPay (ID)",
            description = "Notifikasi pembayaran GoPay dalam bahasa Indonesia. Akhiran \"- gopay\" dibersihkan agar nama merchant tetap akurat dan tidak salah diklasifikasikan sebagai transfer.",
            templateExample = "Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "gopay.notif.paid_at_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Pembayaran GoPay (EN)",
            description = "Notifikasi pembayaran GoPay dalam bahasa Inggris.",
            templateExample = "You've paid Rp42.200 at Indomaret.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        )
    )

    private val EWALLET_OR_POCKET_PATTERN = Regex(
        """\b(?:gopay|go-pay|ovo|dana|shopeepay|shopee\s*pay|linkaja|isaku|top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_PLATFORM_PATTERN = Regex(
        """^(?:gojek|go-jek|grab|tokopedia|shopee|blibli|lazada|bukalapak|traveloka|tiket\.?com)$""",
        RegexOption.IGNORE_CASE
    )
    private val GOPAY_COINS_PATTERN = Regex(
        """\bgopay\s+coins?\b|\bkedaluwarsa\b|\bhangus\b""",
        RegexOption.IGNORE_CASE
    )
    private val NON_TX_PATTERN = Regex(
        """\b(?:otp|kode\s+verifikasi|verification\s+code|login|masuk\s+dari\s+perangkat|perangkat\s+baru|new\s+device|pin\s+(?:berubah|diubah|changed)|password|kata\s+sandi|promo|cashback|discounts?|diskon|bonus|voucher|hemat\s+hingga|potongan\s+harga|tap\s+to\s+get|get\s+up\s+to|cek\s+promonya|turun\s+harga|gratis\s+ongkir|undang\s+teman|invite\s+friends|bunga|interest\s+rate)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FAILED_PATTERN = Regex(
        """\b(?:gagal|failed|ditolak|declined|dibatalkan|cancelled)\b""",
        RegexOption.IGNORE_CASE
    )
    private val RP_AMOUNT_PATTERN = Regex(
        """(?:Rp|IDR)\.?\s*([\d.,]+)(?!(?:[a-zA-Z]|\s*(?:rb|ribu|jt|juta|k)\b))""",
        RegexOption.IGNORE_CASE
    )

    private const val AMT = """(?:Rp|IDR)\.?\s*([\d.,]+)(?!(?:[a-zA-Z]|\s*(?:rb|ribu|jt|juta|k)\b))"""

    private val NOTIF_PAID_AT_ID = Regex(
        """^(?:(?:Hore|Yeay|Yay|Berhasil)[,!]?\s+)?(?:Kamu|Anda)\s+(?:telah\s+|berhasil\s+)?(?:membayar|bayar)\s+$AMT\s+(?:di|ke)\s+(?!\d{1,2}[:.]\d{2}\b)([^!\n]+?)[.!]*$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_PAID_AT_EN = Regex(
        """^(?:(?:Yay|Hooray|Woohoo|Success)[,!]?\s+)?You(?:'ve| have)?\s+(?:successfully\s+)?paid\s+$AMT\s+(?:at|to)\s+(?!\d{1,2}[:.]\d{2}\b)([^!\n]+?)[.!]*$""",
        RegexOption.IGNORE_CASE
    )

    private fun cleanMerchant(raw: String): String =
        raw
            .replace(Regex("""\s*[-–—]\s*go-?pay\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:pukul|at|on|pada)\s+\d{1,2}[:.]\d{2}.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[.!\s]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun merchantPriority(merchant: String, basePriority: Int): Int =
        if (GENERIC_PLATFORM_PATTERN.matches(merchant.trim())) {
            FieldPriority.PLATFORM_GENERIC
        } else {
            basePriority
        }

    private fun escapeJson(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")

    private fun buildPayload(notif: RawNotificationInput): String = buildString {
        append("{\n")
        append("  \"packageName\": \"").append(escapeJson(notif.packageName)).append("\",\n")
        append("  \"title\": \"").append(escapeJson(notif.title)).append("\",\n")
        append("  \"text\": \"").append(escapeJson(notif.text)).append("\",\n")
        append("  \"bigText\": ").append(notif.bigText?.let { "\"${escapeJson(it)}\"" } ?: "null").append(",\n")
        append("  \"postedAt\": \"").append(escapeJson(notif.postedAt)).append("\"\n")
        append("}")
    }

    override fun matchesNotification(notif: RawNotificationInput): Boolean =
        androidPackageNames.contains(notif.packageName.trim())

    override fun parseNotification(notif: RawNotificationInput): HandlerParseResult {
        val title = notif.title.trim()
        val body = (notif.bigText?.takeIf { it.isNotBlank() } ?: notif.text)
            .replace(Regex("\\s+"), " ")
            .trim()
        val combined = "$title\n$body".trim()
        val rawPayload = buildPayload(notif)
        val rawSummary = if (body.isNotEmpty()) "$title — $body".take(140) else title.take(140)

        if (combined.isEmpty()) {
            return HandlerParseResult.Ignored("Notifikasi kosong")
        }

        val amount = RP_AMOUNT_PATTERN.find(combined)?.groupValues?.getOrNull(1)
            ?.let { IdrAndWib.parseIdrAmountString(it) }
        if (amount == null || amount <= 0L) {
            return when {
                GOPAY_COINS_PATTERN.containsMatchIn(combined) ->
                    HandlerParseResult.Ignored("Notifikasi GoPay Coins (non-transaksi)")
                NON_TX_PATTERN.containsMatchIn(combined) ->
                    HandlerParseResult.Ignored("Notifikasi non-transaksi (keamanan/promo/info)")
                else ->
                    HandlerParseResult.Ignored("Tidak ada nominal rupiah pada notifikasi GoPay")
            }
        }

        if (FAILED_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi transaksi gagal/dibatalkan")
        }

        val idMatch = NOTIF_PAID_AT_ID.matchEntire(body)
        val enMatch = if (idMatch == null) NOTIF_PAID_AT_EN.matchEntire(body) else null
        val match = idMatch ?: enMatch
        if (match != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(match.groupValues[1]) ?: amount
            val merchant = cleanMerchant(match.groupValues[2])
            if (merchant.isNotBlank()) {
                val kind = if (EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)) {
                    TransactionKind.TRANSFER
                } else {
                    TransactionKind.EXPENSE
                }
                val archetypeId = if (idMatch != null) "gopay.notif.paid_at_id" else "gopay.notif.paid_at_en"
                return HandlerParseResult.Parsed(
                    ParsedSignal(
                        handlerId = id,
                        channel = EvidenceChannel.ANDROID_NOTIFICATION,
                        amount = matchAmount,
                        direction = TransactionDirection.OUT,
                        kind = kind,
                        merchant = merchant,
                        occurredAt = notif.postedAt,
                        rawSummary = rawSummary,
                        rawPayload = rawPayload,
                        archetypeId = archetypeId,
                        claims = EvidenceClaims(
                            amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                            occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                            what = FieldClaim(merchant, merchantPriority(merchant, FieldPriority.NOTIF_FACT)),
                            paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT)
                        )
                    )
                )
            }
        }

        if (GOPAY_COINS_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi GoPay Coins (non-transaksi)")
        }

        if (NON_TX_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi non-transaksi (keamanan/promo/info)")
        }

        return HandlerParseResult.Unparsed("Format notifikasi GoPay belum cocok dengan arketipe yang dikenali")
    }
}
