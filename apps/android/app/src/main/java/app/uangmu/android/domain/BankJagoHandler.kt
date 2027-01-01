package app.uangmu.android.domain

import java.util.Locale

object BankJagoHandler : SpendHandler {
    override val id: String = "bank-jago"
    override val name: String = "Bank Jago"
    override val description: String =
        "Melacak notifikasi Android & email struk Bank Jago (QRIS, transfer, pindah kantong) dalam Bahasa Indonesia dan Inggris."
    override val supportedChannels: Set<InputChannel> = setOf(
        InputChannel.ANDROID_NOTIFICATION,
        InputChannel.EMAIL
    )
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

    // Email patterns
    private val GREETING_NAME_PATTERN = Regex(
        """\b(?:Assalamu['’]?alaikum|Hello|Hi|Halo|Dear|Yth\.?)\s+([A-Za-z][A-Za-z0-9 .'-]{1,60}?)\s*,""",
        RegexOption.IGNORE_CASE
    )
    private val TX_DATE_PATTERN = Regex(
        """\b(\d{1,2})\s+([A-Za-z]+)\s+(\d{4})(?:[,\s]+(\d{1,2})[:.](\d{2}))?"""
    )
    private val TR_PATTERN = Regex("""<tr\b[^>]*>((?:(?!<tr\b)[\s\S])*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TABLE_TITLE_PATTERN = Regex(
        """<p[^>]*class=["'][^"']*transfer-table-title[^"']*["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val TABLE_CONTENT_PATTERN = Regex(
        """<p[^>]*class=["'][^"']*transfer-table-content[^"']*["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val PARAM_SPAN_PATTERN = Regex(
        """<span[^>]*class=["'][^"']*param[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_MOVED_EN = Regex(
        """(?:Rp|IDR)\.?\s*([\d.,]+)\s+has\s+been\s+moved\s+from\s+your\s+(.+?)\s+Pocket\s+to\s+your\s+(.+?)\s+Pocket""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_MOVED_ID = Regex(
        """(?:Rp|IDR)\.?\s*([\d.,]+)\s+(?:telah|berhasil)\s+dipindahkan\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)(?:\.|Anda|Kamu|$)""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RECEIVED_EN = Regex(
        """has\s+received\s+(?:Rp|IDR)\.?\s*([\d.,]+)\s+from\s+(?:a\s+|an\s+)?(.+?)(?:\s+account)?(?:\.|You\s+can|$)""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RECEIVED_ID = Regex(
        """(?:telah|berhasil)\s+menerima\s+(?:Rp|IDR)\.?\s*([\d.,]+)\s+dari\s+(?:akun\s+)?(.+?)(?:\.|Kamu\s+bisa|Anda\s+dapat|$)""",
        RegexOption.IGNORE_CASE
    )
    private val SUBJECT_SENDER_PATTERN = Regex(
        """(?:received\s+some\s+money\s+from|menerima\s+(?:sejumlah\s+)?(?:uang|dana)\s+dari)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val SUCCESS_STATUSES = setOf("successful", "success", "berhasil", "sukses")

    // Notification patterns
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
    private val TOPUP_OR_POCKET_PATTERN = Regex(
        """\b(?:top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    private val VIA_TRANSACTION_PATTERN = Regex(
        """(?:transaction|payment|purchase|debit|spent|paid|transaksi|bertransaksi|pembayaran|membayar|bayar)\s+(?:(?:of|sebesar)\s+)?(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:(?:from|dari)\s+(?:your\s+)?[^.!?\n]{1,40}?\s+)?(?:via|through|using|melalui|lewat)\s+([^\n!]+?)(?:\s+(?:was\s+successful|is\s+successful|has\s+been\s+completed|berhasil|sukses)\b|\.\s|\.$|!|\n|$)""",
        RegexOption.IGNORE_CASE
    )
    private val OUTGOING_PATTERNS = listOf(
        Regex("""(?:paid|sent|dibayar|mengirim)\s+(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:to|ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)""", RegexOption.IGNORE_CASE),
        Regex("""(?:payment\s+to|pembayaran\s+ke|bayar\s+ke|transfer\s+ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)""", RegexOption.IGNORE_CASE),
        Regex(
            """(?:transaction|payment|purchase|debit|spent|paid|transaksi|bertransaksi|pembayaran|membayar|bayar)\s+(?:(?:of|sebesar)\s+)?(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:at|di)\s+(?!\d{1,2}[:.]\d{2}\b)([^\n!]+?)(?:\s+(?:was\s+successful|is\s+successful|has\s+been\s+completed|berhasil|sukses)\b|\.\s|\.$|!|\n|$)""",
            RegexOption.IGNORE_CASE
        ),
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

    private fun buildEmailRawPayload(email: RawEmailInput): String {
        val body = (email.textBody?.takeIf { it.isNotBlank() } ?: IdrAndWib.stripHtmlTags(email.htmlBody.orEmpty()))
            .take(1800)
        val date = email.emailDate ?: email.receivedAt
        return buildString {
            append("{\n")
            append("  \"from\": \"").append(escapeJson(email.fromAddress)).append("\",\n")
            append("  \"subject\": \"").append(escapeJson(email.subject.orEmpty())).append("\",\n")
            append("  \"date\": \"").append(escapeJson(date)).append("\",\n")
            append("  \"snippet\": \"").append(escapeJson(body)).append("\"\n")
            append("}")
        }
    }

    private fun extractJagoGreetingName(html: String, text: String): String? {
        val combined = "${IdrAndWib.stripHtmlTags(html)}\n$text"
        return GREETING_NAME_PATTERN.find(combined)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun parseJagoTransactionDate(rawDate: String?): String? {
        if (rawDate.isNullOrBlank()) return null
        val match = TX_DATE_PATTERN.find(rawDate) ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val monthName = match.groupValues[2]
        val year = match.groupValues[3].toIntOrNull() ?: return null
        val hours = match.groupValues[4].toIntOrNull() ?: 12
        val minutes = match.groupValues[5].toIntOrNull() ?: 0
        return IdrAndWib.parseWibDateTime(year, monthName, day, hours, minutes, 0)
    }

    private fun extractSummaryRows(html: String): Map<String, List<String>> {
        val rows = mutableMapOf<String, List<String>>()
        for (trMatch in TR_PATTERN.findAll(html)) {
            val rowHtml = trMatch.groupValues[1]
            val titleMatch = TABLE_TITLE_PATTERN.find(rowHtml) ?: continue
            val key = IdrAndWib.stripHtmlTags(titleMatch.groupValues[1]).lowercase(Locale.US)
            val contents = TABLE_CONTENT_PATTERN.findAll(rowHtml)
                .map { IdrAndWib.stripHtmlTags(it.groupValues[1]) }
                .filter { it.isNotEmpty() }
                .toList()
            if (key.isNotEmpty() && contents.isNotEmpty()) {
                rows[key] = contents
            }
        }
        return rows
    }

    private fun getSummaryValue(rows: Map<String, List<String>>, keys: List<String>): List<String>? {
        for (k in keys) {
            val hit = rows[k]
            if (!hit.isNullOrEmpty()) return hit
        }
        return null
    }

    private fun resolveEmailTimestamp(email: RawEmailInput): String =
        IdrAndWib.parseEmailHeaderDate(email.emailDate)
            ?: IdrAndWib.parseEmailHeaderDate(email.receivedAt)
            ?: IdrAndWib.nowIsoUtc()

    override fun matchesEmail(email: RawEmailInput): Boolean =
        IdrAndWib.matchesSenderOrForwarded(
            email = email,
            addresses = emailSenderAddresses,
            domains = listOf("jago.com")
        )

    override fun parseEmail(email: RawEmailInput): HandlerParseResult {
        val html = email.htmlBody.orEmpty()
        val text = email.textBody.orEmpty()

        if (html.isBlank() && text.isBlank()) {
            return HandlerParseResult.Unparsed("Email Bank Jago tidak memiliki isi teks maupun HTML")
        }

        val holderNorm = IdrAndWib.normalizePersonName(extractJagoGreetingName(html, text))
        val rawPayload = buildEmailRawPayload(email)

        // 1. Structured Transaction Summary table (EN & ID)
        val summaryRows = extractSummaryRows(html)
        if (summaryRows.isNotEmpty()) {
            val status = getSummaryValue(summaryRows, listOf("transaction status", "status transaksi", "status"))
                ?.firstOrNull()
            if (status != null && !SUCCESS_STATUSES.contains(status.trim().lowercase(Locale.US))) {
                return HandlerParseResult.Ignored("Status transaksi \"$status\" (bukan transaksi berhasil)")
            }

            val rawAmount = getSummaryValue(summaryRows, listOf("amount", "jumlah", "nominal"))
                ?.firstOrNull().orEmpty()
            val amount = RP_AMOUNT_PATTERN.find(rawAmount)?.groupValues?.getOrNull(1)
                ?.let { IdrAndWib.parseIdrAmountString(it) }
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Gagal membaca nominal dari \"$rawAmount\"")
            }

            val merchant = getSummaryValue(summaryRows, listOf("to", "ke", "penerima", "merchant"))
                ?.firstOrNull()?.trim()
            if (merchant.isNullOrBlank()) {
                return HandlerParseResult.Unparsed("Gagal membaca nama merchant/penerima dari tabel transaksi")
            }

            val fromPocket = getSummaryValue(summaryRows, listOf("from", "dari"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val externalTxId = getSummaryValue(
                summaryRows,
                listOf("transaction id", "id transaksi", "reference", "no. referensi", "terminal id")
            )?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

            val merchantNorm = IdrAndWib.normalizePersonName(merchant)
            val isSelfRecipient = holderNorm.length >= 3 && merchantNorm == holderNorm
            val isEwalletOrPocketTopup = EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)
            val kind = if (isSelfRecipient || isEwalletOrPocketTopup) {
                TransactionKind.TRANSFER
            } else {
                TransactionKind.EXPENSE
            }

            val rawDate = getSummaryValue(summaryRows, listOf("transaction date", "tanggal transaksi", "tanggal"))
                ?.firstOrNull()
            val occurredAt = parseJagoTransactionDate(rawDate) ?: resolveEmailTimestamp(email)

            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.EMAIL,
                    amount = amount,
                    direction = TransactionDirection.OUT,
                    kind = kind,
                    merchant = merchant,
                    occurredAt = occurredAt,
                    externalTxId = externalTxId,
                    sourcePocket = fromPocket,
                    rawSummary = email.subject?.trim()?.takeIf { it.isNotEmpty() } ?: "Pembayaran ke $merchant",
                    rawPayload = rawPayload
                )
            )
        }

        val combinedText = "${IdrAndWib.stripHtmlTags(html)}\n$text"

        // 2. Pocket-to-Pocket transfer (EN & ID)
        val paramSpans = PARAM_SPAN_PATTERN.findAll(html)
            .map { IdrAndWib.stripHtmlTags(it.groupValues[1]) }
            .filter { it.isNotEmpty() }
            .toList()

        val movedMatch = EMAIL_MOVED_EN.find(combinedText) ?: EMAIL_MOVED_ID.find(combinedText)
        if (movedMatch != null) {
            val amount = IdrAndWib.parseIdrAmountString(movedMatch.groupValues[1])
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Nominal pindah kantong Bank Jago tidak valid")
            }
            val fromPocket = if (paramSpans.size >= 2) paramSpans[0] else movedMatch.groupValues[2].trim()
            val toPocket = if (paramSpans.size >= 2) paramSpans[1] else movedMatch.groupValues[3].trim()

            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.EMAIL,
                    amount = amount,
                    direction = TransactionDirection.OUT,
                    kind = TransactionKind.TRANSFER,
                    merchant = "$fromPocket → $toPocket",
                    occurredAt = resolveEmailTimestamp(email),
                    sourcePocket = fromPocket,
                    destinationPocket = toPocket,
                    rawSummary = email.subject?.trim()?.takeIf { it.isNotEmpty() } ?: "Pindah kantong $fromPocket → $toPocket",
                    rawPayload = rawPayload
                )
            )
        }

        // 3. Incoming Transfer (EN & ID)
        val receivedMatch = EMAIL_RECEIVED_EN.find(combinedText) ?: EMAIL_RECEIVED_ID.find(combinedText)
        if (receivedMatch != null) {
            val amount = IdrAndWib.parseIdrAmountString(receivedMatch.groupValues[1])
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Nominal uang masuk Bank Jago tidak valid")
            }
            val subjectSender = SUBJECT_SENDER_PATTERN.find(email.subject.orEmpty())?.groupValues?.getOrNull(1)
            val merchant = (subjectSender ?: receivedMatch.groupValues[2]).trim()
            val senderNorm = IdrAndWib.normalizePersonName(merchant)
            val isSelfSender = holderNorm.length >= 3 && senderNorm == holderNorm
            val kind = if (isSelfSender) TransactionKind.TRANSFER else TransactionKind.INCOME

            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.EMAIL,
                    amount = amount,
                    direction = TransactionDirection.IN,
                    kind = kind,
                    merchant = merchant,
                    occurredAt = resolveEmailTimestamp(email),
                    rawSummary = email.subject?.trim()?.takeIf { it.isNotEmpty() } ?: "Uang masuk dari $merchant",
                    rawPayload = rawPayload
                )
            )
        }

        return HandlerParseResult.Unparsed("Format email Bank Jago tidak dikenali")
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

        // 2b. Partner-channel transaction ("via <Partner>", e.g. linked GoPay purchase)
        val viaMatch = VIA_TRANSACTION_PATTERN.find(body) ?: VIA_TRANSACTION_PATTERN.find(title)
        val viaCandidate = viaMatch?.groupValues?.getOrNull(1)?.let(::cleanMerchant).orEmpty()
        if (viaCandidate.isNotBlank() && !Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE).containsMatchIn(viaCandidate)) {
            val kind = if (
                TOPUP_OR_POCKET_PATTERN.containsMatchIn(viaCandidate) ||
                Regex("""\b(?:top\s*up|top-up|isi\s+saldo)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined)
            ) {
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
                    merchant = viaCandidate,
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
