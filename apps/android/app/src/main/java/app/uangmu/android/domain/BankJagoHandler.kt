package app.uangmu.android.domain

object BankJagoHandler : SpendHandler {
    override val id: String = "bank-jago"
    override val name: String = "Bank Jago"
    override val description: String =
        "Melacak notifikasi Android & email struk Bank Jago (QRIS, transfer, pindah kantong) dalam Bahasa Indonesia dan Inggris."
    override val emailSenderAddresses: List<String> = listOf("noreply@jago.com")
    override val androidPackageNames: List<String> = listOf(
        "com.jago.digitalBanking",
        "com.jago.digitalBanking.syariah"
    )

    private val EWALLET_OR_POCKET_PATTERN = Regex(
        """\b(?:gopay|go-pay|ovo|dana|shopeepay|shopee\s*pay|linkaja|isaku|top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    private val NON_TX_PATTERN = Regex(
        """\b(?:otp|kode\s+verifikasi|verification\s+code|login|masuk\s+dari\s+perangkat|perangkat\s+baru|new\s+device|pin\s+(?:berubah|diubah|changed)|password|kata\s+sandi|promo|cashback\s+hingga|diskon\s+hingga|undang\s+teman|invite\s+friends|bunga|interest\s+rate)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FAILED_PATTERN = Regex(
        """\b(?:gagal|failed|ditolak|declined|dibatalkan|cancelled)\b""",
        RegexOption.IGNORE_CASE
    )
    private val RP_AMOUNT_PATTERN = Regex("""(?:Rp|IDR)\.?\s*([\d.,]+)""", RegexOption.IGNORE_CASE)

    private val POCKET_MOVE_EN = Regex(
        """(?:(?:moved|transferred)\s+(?:Rp|IDR)\.?\s*[\d.,]+|(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:has\s+been\s+|was\s+)?(?:moved|transferred))\s+from\s+(?:your\s+)?(.+?)\s+(?:Pocket\s+)?to\s+(?:your\s+)?(.+?)(?:\s+Pocket)?(?:\.|$)""",
        RegexOption.IGNORE_CASE
    )
    private val POCKET_MOVE_ID = Regex(
        """(?:(?:memindahkan|dipindahkan|pindah)\s+(?:Rp|IDR)\.?\s*[\d.,]+|(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:telah\s+|berhasil\s+)?(?:dipindahkan|berpindah|pindah))\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)(?:\.|$)""",
        RegexOption.IGNORE_CASE
    )
    private val POCKET_MOVE_HINT = Regex(
        """\b(?:money\s+moved\s+between|pindah\s+kantong|antar\s+kantong|moved\s+to\s+.+\s+pocket|dipindahkan\s+ke\s+kantong)\b""",
        RegexOption.IGNORE_CASE
    )
    private val INCOMING_HINT = Regex(
        """\b(?:received|uang\s+masuk|menerima|dana\s+masuk|added\s+to|ditambahkan\s+ke|refund|cashback\s+masuk)\b""",
        RegexOption.IGNORE_CASE
    )
    private val INCOMING_FROM = Regex(
        """(?:from|dari)\s+(?:a\s+|an\s+|akun\s+)?([^\n.!]+?)(?:\s+(?:to|ke|account)\b|[.!]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val OUTGOING_PATTERNS = listOf(
        Regex("""(?:paid|sent|dibayar|mengirim)\s+(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:to|ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)""", RegexOption.IGNORE_CASE),
        Regex("""(?:payment\s+to|pembayaran\s+ke|bayar\s+ke|transfer\s+ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:to|ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)""", RegexOption.IGNORE_CASE)
    )

    private fun cleanMerchant(raw: String): String =
        raw
            .replace(Regex("""\s+(?:dari|from|via|melalui)\s+(?:kantong|pocket).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:pukul|at|on|pada)\s+\d{1,2}[:.]\d{2}.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\.\s*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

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
        val body = (notif.bigText?.takeIf { it.isNotBlank() } ?: notif.text).trim()
        val combined = "$title\n$body".trim()
        val rawPayload = buildPayload(notif)
        val rawSummary = if (body.isNotEmpty()) "$title — $body".take(140) else title.take(140)

        if (combined.isEmpty()) {
            return HandlerParseResult.Ignored("Notifikasi kosong")
        }

        val amount = RP_AMOUNT_PATTERN.find(combined)?.groupValues?.getOrNull(1)
            ?.let { IdrAndWib.parseIdrAmountString(it) }
        if (amount == null || amount <= 0L) {
            return if (NON_TX_PATTERN.containsMatchIn(combined)) {
                HandlerParseResult.Ignored("Notifikasi non-transaksi (keamanan/promo/info)")
            } else {
                HandlerParseResult.Ignored("Tidak ada nominal rupiah pada notifikasi Bank Jago")
            }
        }

        if (FAILED_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi transaksi gagal/dibatalkan")
        }

        // 1. Pocket-to-pocket transfer (EN & ID)
        val pocketMoveMatch = POCKET_MOVE_EN.find(combined) ?: POCKET_MOVE_ID.find(combined)
        if (pocketMoveMatch != null || POCKET_MOVE_HINT.containsMatchIn(combined)) {
            val fromPocket = pocketMoveMatch?.groupValues?.getOrNull(1)?.let(::cleanMerchant)
            val toPocket = pocketMoveMatch?.groupValues?.getOrNull(2)?.let(::cleanMerchant)
            val merchant = if (!fromPocket.isNullOrBlank() && !toPocket.isNullOrBlank()) {
                "$fromPocket → $toPocket"
            } else {
                title.ifBlank { "Pindah Kantong Jago" }
            }
            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    amount = amount,
                    direction = TransactionDirection.OUT,
                    kind = TransactionKind.TRANSFER,
                    merchant = merchant,
                    occurredAt = notif.postedAt,
                    sourcePocket = fromPocket,
                    destinationPocket = toPocket,
                    rawSummary = rawSummary,
                    rawPayload = rawPayload
                )
            )
        }

        // 2. Incoming transfer / money received (EN & ID)
        if (INCOMING_HINT.containsMatchIn(combined)) {
            val merchant = INCOMING_FROM.find(combined)?.groupValues?.getOrNull(1)
                ?.let(::cleanMerchant)
                ?.takeIf { it.isNotBlank() }
                ?: "Transfer Masuk"
            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    amount = amount,
                    direction = TransactionDirection.IN,
                    kind = TransactionKind.INCOME,
                    merchant = merchant,
                    occurredAt = notif.postedAt,
                    rawSummary = rawSummary,
                    rawPayload = rawPayload
                )
            )
        }

        // 3. Outgoing payment / QRIS / transfer (EN & ID)
        var merchant = ""
        for (pattern in OUTGOING_PATTERNS) {
            val match = pattern.find(body) ?: pattern.find(title)
            val candidate = match?.groupValues?.getOrNull(1)?.let(::cleanMerchant).orEmpty()
            if (candidate.isNotBlank() && !Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE).containsMatchIn(candidate)) {
                merchant = candidate
                break
            }
        }
        if (merchant.isBlank()) {
            return HandlerParseResult.Unparsed("Nominal ditemukan, namun nama merchant tidak dapat diekstrak")
        }

        val kind = if (EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)) {
            TransactionKind.TRANSFER
        } else {
            TransactionKind.EXPENSE
        }

        return HandlerParseResult.Parsed(
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = amount,
                direction = TransactionDirection.OUT,
                kind = kind,
                merchant = merchant,
                occurredAt = notif.postedAt,
                rawSummary = rawSummary,
                rawPayload = rawPayload
            )
        )
    }
}
