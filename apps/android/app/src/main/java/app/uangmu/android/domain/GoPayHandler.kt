package app.uangmu.android.domain

object GoPayHandler : SpendHandler {
    override val id: String = "gopay"
    override val name: String = "GoPay"
    override val description: String =
        "Melacak notifikasi pembayaran, top-up, dan uang masuk GoPay berdasarkan arketipe pesan nyata yang telah terverifikasi."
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
            id = "gopay.notif.topup_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "transfer",
            title = "Top up GoPay (ID)",
            description = "Notifikasi top up saldo GoPay dalam bahasa Indonesia. Dicatat sebagai TRANSFER dan tidak dihitung sebagai pengeluaran.",
            templateExample = "Top up Rp92.000 via BNI udah masuk.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "gopay.notif.incoming_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "income",
            title = "Uang masuk GoPay (ID)",
            description = "Notifikasi penerimaan dana atau transfer masuk ke GoPay dalam bahasa Indonesia.",
            templateExample = "Anda telah menerima Tabungan by Jago sebanyak Rp92.000.",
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
        """\bgopay\s+coins?\b|\bkedaluwarsa\b|\bhangus\b|\b\d+\s*(?:rb|k|jt)?\s*coins?\b""",
        RegexOption.IGNORE_CASE
    )
    private val NON_TX_PATTERN = Regex(
        """\b(?:otp|kode\s+verifikasi|verification\s+code|login|masuk\s+dari\s+perangkat|perangkat\s+baru|new\s+device|pin\s+(?:berubah|diubah|changed)|password|kata\s+sandi|promo|cashback|discounts?|diskon|bonus|voucher|hemat\s+hingga|potongan\s+harga|tap\s+to\s+get|get\s+up\s+to|cek\s+promonya|turun\s+harga|gratis\s+ongkir|undang\s+teman|invite\s+friends|bunga|interest\s+rate|gratis(?:\s+biaya\s+admin)?|klaim|hadiah|berhadiah|kartu\s+gosok|gopay\s+later|gopay\s+pinjam|learn\s+more\s+to\s+stay\s+in\s+control|spent\s+on\s+\d+\s+categor|ringkasan\s+pengeluaran|laporan\s+bulanan)\b""",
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

    // 100% anchored notification templates (^...$) — observed formats only
    private val NOTIF_PAID_AT_ID = Regex(
        """^Hore,\s+kamu\s+berhasil\s+membayar\s+$AMT\s+di\s+(?!\d{1,2}[:.]\d{2}\b)([^!\n]+?)[.!]*$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_TOPUP_ID = Regex(
        """^Top\s+up\s+$AMT\s+via\s+([^.!?\n]+?)\s+udah\s+masuk\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_INCOMING_ID = Regex(
        """^Anda\s+telah\s+menerima\s+([^.!?\n]+?)\s+sebanyak\s+$AMT\.?$""",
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

        // 1. Direct payment (ID — observed)
        val paidMatch = NOTIF_PAID_AT_ID.matchEntire(body)
        if (paidMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(paidMatch.groupValues[1]) ?: amount
            val merchant = cleanMerchant(paidMatch.groupValues[2])
            if (merchant.isNotBlank()) {
                val kind = if (EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)) {
                    TransactionKind.TRANSFER
                } else {
                    TransactionKind.EXPENSE
                }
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
                        archetypeId = "gopay.notif.paid_at_id",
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

        // 2. Top-up (ID — observed)
        val topupMatch = NOTIF_TOPUP_ID.matchEntire(body)
        if (topupMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(topupMatch.groupValues[1]) ?: amount
            val source = cleanMerchant(topupMatch.groupValues[2])
            if (source.isNotBlank() && !NON_TX_PATTERN.containsMatchIn(source) && !GOPAY_COINS_PATTERN.containsMatchIn(source)) {
                val merchant = "Top up via $source"
                return HandlerParseResult.Parsed(
                    ParsedSignal(
                        handlerId = id,
                        channel = EvidenceChannel.ANDROID_NOTIFICATION,
                        amount = matchAmount,
                        direction = TransactionDirection.IN,
                        kind = TransactionKind.TRANSFER,
                        merchant = merchant,
                        occurredAt = notif.postedAt,
                        rawSummary = rawSummary,
                        rawPayload = rawPayload,
                        archetypeId = "gopay.notif.topup_id",
                        claims = EvidenceClaims(
                            amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                            occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                            what = FieldClaim(merchant, FieldPriority.NOTIF_FACT),
                            paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT)
                        )
                    )
                )
            }
        }

        // 3. Incoming credit (ID — observed)
        val incMatch = NOTIF_INCOMING_ID.matchEntire(body)
        if (incMatch != null) {
            val source = cleanMerchant(incMatch.groupValues[1])
            val matchAmount = IdrAndWib.parseIdrAmountString(incMatch.groupValues[2]) ?: amount
            if (source.isNotBlank() && !NON_TX_PATTERN.containsMatchIn(source) && !GOPAY_COINS_PATTERN.containsMatchIn(source)) {
                return HandlerParseResult.Parsed(
                    ParsedSignal(
                        handlerId = id,
                        channel = EvidenceChannel.ANDROID_NOTIFICATION,
                        amount = matchAmount,
                        direction = TransactionDirection.IN,
                        kind = TransactionKind.INCOME,
                        merchant = source,
                        occurredAt = notif.postedAt,
                        rawSummary = rawSummary,
                        rawPayload = rawPayload,
                        archetypeId = "gopay.notif.incoming_id",
                        claims = EvidenceClaims(
                            amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                            occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                            what = FieldClaim(source, FieldPriority.NOTIF_FACT),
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
