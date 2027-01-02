package app.uangmu.android.domain

import java.util.Locale

object BankJagoHandler : SpendHandler {
    override val id: String = "bank-jago"
    override val name: String = "Bank Jago"
    override val description: String =
        "Melacak notifikasi Android & email struk Bank Jago (QRIS, transfer, pindah kantong) berdasarkan arketipe pesan nyata yang telah terverifikasi."
    override val supportedChannels: Set<InputChannel> = setOf(
        InputChannel.ANDROID_NOTIFICATION,
        InputChannel.EMAIL
    )
    override val role: HandlerRole = HandlerRole.PRIMARY_ACCOUNT
    override val partnerRailAliases: Set<String> = setOf("jago", "bank jago")
    override val emailSenderAddresses: List<String> = listOf("noreply@jago.com")
    override val androidPackageNames: List<String> = listOf(
        "com.jago.digitalBanking",
        "com.jago.digitalBanking.syariah"
    )

    private val FRAGMENTS = mapOf(
        "jago_help" to "Need help? Contact Tanya Jago at 1500 746."
    )

    private val INVALID_MERCHANT_PREFIX = Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE)
    private val TOPUP_KEYWORD_PATTERN = Regex("""\b(?:top\s*up|top-up|isi\s+saldo)\b""", RegexOption.IGNORE_CASE)

    private val notificationArchetypes: List<NotificationArchetype> = listOf(
        NotificationArchetype(
            id = "bank_jago.notif.pocket_out_en",
            outcome = "transfer",
            title = "Keluar dari kantong (EN)",
            description = "Notifikasi perpindahan saldo keluar dari satu Kantong Jago dalam bahasa Inggris. Dicatat sebagai TRANSFER.",
            templates = listOf(
                "You've moved {amount} out of your {pocket} Pocket.{jago_help?}",
                "You have moved {amount} out of your {pocket} Pocket.{jago_help?}"
            ),
            templateExample = "You've moved Rp104.000 out of your GoPay Tabungan Pocket.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "sourcePocket" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            ),
            fragments = FRAGMENTS
        ) { ctx, slots ->
            val matchAmount = ctx.slotAmount(slots)
            val pocketName = SpendHandlerSupport.cleanPocketName(slots["pocket"].orEmpty())
            if (pocketName.isBlank()) return@NotificationArchetype null
            val merchant = "Dari $pocketName"
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.OUT,
                kind = TransactionKind.TRANSFER,
                merchant = merchant,
                occurredAt = ctx.notif.postedAt,
                sourcePocket = pocketName,
                destinationPocket = null,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "bank_jago.notif.pocket_out_en",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(merchant, FieldPriority.NOTIF_FACT),
                    sourcePocket = FieldClaim(pocketName, FieldPriority.NOTIF_FACT),
                    kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
                )
            )
        },
        NotificationArchetype(
            id = "bank_jago.notif.via_partner_en",
            outcome = "expense",
            title = "Transaksi via partner terhubung (EN)",
            description = "Transaksi menggunakan kantong Bank Jago lewat kanal partner seperti GoPay. Nama partner disimpan sebagai paymentRail dan label awal berprioritas rendah agar bisa diperkaya oleh struk atau catatan manual.",
            templates = listOf(
                "You've made a transaction of {amount} via {partner}.{jago_help?}",
                "You have made a transaction of {amount} via {partner}.{jago_help?}"
            ),
            templateExample = "You've made a transaction of Rp33.300 via GoPay.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP,
                "what" to FieldPriority.RAIL_FALLBACK
            ),
            fragments = FRAGMENTS
        ) { ctx, slots ->
            val matchAmount = ctx.slotAmount(slots)
            val partner = SpendHandlerSupport.cleanMerchant(slots["partner"].orEmpty())
            if (partner.isBlank() || INVALID_MERCHANT_PREFIX.containsMatchIn(partner)) {
                return@NotificationArchetype null
            }
            val kind = if (
                SpendHandlerSupport.isTopupOrPocket(partner) ||
                TOPUP_KEYWORD_PATTERN.containsMatchIn(ctx.body)
            ) {
                TransactionKind.TRANSFER
            } else {
                TransactionKind.EXPENSE
            }
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.OUT,
                kind = kind,
                merchant = partner,
                occurredAt = ctx.notif.postedAt,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "bank_jago.notif.via_partner_en",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(partner, FieldPriority.RAIL_FALLBACK),
                    paymentRail = FieldClaim(partner, FieldPriority.NOTIF_FACT),
                    kind = FieldClaim(kind.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
                )
            )
        },
        NotificationArchetype(
            id = "bank_jago.notif.paid_to_en",
            outcome = "expense",
            title = "Pembayaran ke merchant (EN)",
            description = "Notifikasi pembayaran atau transfer keluar langsung ke merchant/penerima dalam bahasa Inggris. Top-up e-wallet/kantong diklasifikasikan sebagai TRANSFER.",
            templates = listOf(
                "You have paid {amount} to {merchant}.{jago_help?}",
                "You've paid {amount} to {merchant}.{jago_help?}",
                "You've transferred {amount} to {merchant}.{jago_help?}",
                "You have transferred {amount} to {merchant}.{jago_help?}"
            ),
            templateExample = "You have paid Rp 12.000 to RM MITRA QR. / You've transferred Rp75.000 to John Doe.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            ),
            fragments = FRAGMENTS
        ) { ctx, slots ->
            val matchAmount = ctx.slotAmount(slots)
            val merchant = SpendHandlerSupport.cleanMerchant(slots["merchant"].orEmpty())
            if (merchant.isBlank() || INVALID_MERCHANT_PREFIX.containsMatchIn(merchant)) {
                return@NotificationArchetype null
            }
            val kind = if (SpendHandlerSupport.isEwalletOrPocket(merchant)) {
                TransactionKind.TRANSFER
            } else {
                TransactionKind.EXPENSE
            }
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.OUT,
                kind = kind,
                merchant = merchant,
                occurredAt = ctx.notif.postedAt,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "bank_jago.notif.paid_to_en",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(merchant, SpendHandlerSupport.merchantPriority(merchant, FieldPriority.NOTIF_FACT)),
                    kind = FieldClaim(kind.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
                )
            )
        }
    )

    private val emailArchetypes: List<HandlerArchetypeSpec> = listOf(
        HandlerArchetypeSpec(
            id = "bank_jago.email.tx_summary",
            channel = InputChannel.EMAIL,
            outcome = "expense",
            title = "Email ringkasan transaksi (HTML)",
            description = "Struk tabel HTML terstruktur dari noreply@jago.com. Mengekstrak nominal, tanggal, kantong asal, ID transaksi, QRIS MPAN, terminal ID, acquirer, lokasi, dan tip.",
            templateExample = "From · To · Amount · Transaction Status · MPAN · Terminal ID · Acquirer · Location · Tip",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_RECEIPT_FACT,
                "occurredAt" to FieldPriority.BANK_RECEIPT_FACT,
                "what" to FieldPriority.BANK_RECEIPT_FACT,
                "sourcePocket" to FieldPriority.BANK_RECEIPT_FACT,
                "externalTxId" to FieldPriority.BANK_RECEIPT_FACT,
                "merchantPan" to FieldPriority.BANK_RECEIPT_FACT
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.email.pocket_move_en",
            channel = InputChannel.EMAIL,
            outcome = "transfer",
            title = "Email pindah kantong (EN)",
            description = "Konfirmasi perpindahan saldo antar Kantong Jago dalam bahasa Inggris.",
            templateExample = "Hello JOHN DOE, Rp100.000 has been moved from your Main Pocket Pocket to your Savings Pocket.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_RECEIPT_FACT,
                "sourcePocket" to FieldPriority.BANK_RECEIPT_FACT,
                "destinationPocket" to FieldPriority.BANK_RECEIPT_FACT
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.email.incoming_en",
            channel = InputChannel.EMAIL,
            outcome = "income",
            title = "Email uang masuk (EN)",
            description = "Konfirmasi penerimaan dana ke Kantong Jago dalam bahasa Inggris.",
            templateExample = "Your Jago Pocket has received Rp250.000 from a GoPay account.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_RECEIPT_FACT,
                "what" to FieldPriority.BANK_RECEIPT_FACT
            )
        )
    )

    override val archetypes: List<HandlerArchetypeSpec> =
        notificationArchetypes.map { it.toSpec() } + emailArchetypes

    private val NUMERIC_PAN_PATTERN = Regex("""^\d{10,}$""")

    // Optional boilerplate prefix for 100% anchored Bank Jago email templates
    private const val GREETING_PREFIX = """(?:(?:Assalamu['’]?alaikum|Hello|Hi|Halo|Dear|Yth\.?)\s+[^,]+,\s*)?"""
    private const val AMT = IdrAndWib.EXACT_RP_AMOUNT_REGEX_SOURCE

    // Email patterns — observed formats only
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
        """^$GREETING_PREFIX$AMT\s+has\s+been\s+moved\s+from\s+your\s+(.+?)\s+Pocket\s+to\s+your\s+(.+?)\s+Pocket\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RECEIVED_EN = Regex(
        """^$GREETING_PREFIX(?:Your\s+Jago\s+Pocket\s+has\s+received)\s+$AMT\s+from\s+(?:a\s+|an\s+)?(.+?)(?:\s+account)?\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val SUBJECT_SENDER_PATTERN = Regex(
        """received\s+some\s+money\s+from\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val SUCCESS_STATUSES = setOf("successful", "success")

    private fun buildEmailRawPayload(email: RawEmailInput): String {
        val body = (email.textBody?.takeIf { it.isNotBlank() } ?: IdrAndWib.stripHtmlTags(email.htmlBody.orEmpty()))
            .take(1800)
        val date = email.emailDate ?: email.receivedAt
        return buildString {
            append("{\n")
            append("  \"from\": \"").append(SpendHandlerSupport.escapeJson(email.fromAddress)).append("\",\n")
            append("  \"subject\": \"").append(SpendHandlerSupport.escapeJson(email.subject.orEmpty())).append("\",\n")
            append("  \"date\": \"").append(SpendHandlerSupport.escapeJson(date)).append("\",\n")
            append("  \"snippet\": \"").append(SpendHandlerSupport.escapeJson(body)).append("\"\n")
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

    private fun matchBodySentences(combinedText: String, pattern: Regex): MatchResult? {
        val normalized = combinedText.replace(Regex("\\s+"), " ").trim()
        val sentences = normalized.split(Regex("(?<=\\.)\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        for (s in sentences) {
            val hit = pattern.matchEntire(s)
            if (hit != null) return hit
        }
        return null
    }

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

        // 1. Structured Transaction Summary table (EN — observed)
        val summaryRows = extractSummaryRows(html)
        if (summaryRows.isNotEmpty()) {
            val status = getSummaryValue(summaryRows, listOf("transaction status", "status"))
                ?.firstOrNull()
            if (status != null && !SUCCESS_STATUSES.contains(status.trim().lowercase(Locale.US))) {
                return HandlerParseResult.Ignored("Status transaksi \"$status\" (bukan transaksi berhasil)")
            }

            val rawAmount = getSummaryValue(summaryRows, listOf("amount"))
                ?.firstOrNull().orEmpty()
            val amount = IdrAndWib.extractExactIdrAmount(rawAmount)
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Gagal membaca nominal dari \"$rawAmount\"")
            }

            val toLines = getSummaryValue(summaryRows, listOf("to")).orEmpty()
            val merchant = toLines.firstOrNull()?.trim()
            if (merchant.isNullOrBlank()) {
                return HandlerParseResult.Unparsed("Gagal membaca nama merchant/penerima dari tabel transaksi")
            }

            val merchantPan = toLines.getOrNull(1)?.trim()?.takeIf { NUMERIC_PAN_PATTERN.matches(it) }
            val fromPocket = getSummaryValue(summaryRows, listOf("from"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val terminalId = getSummaryValue(summaryRows, listOf("terminal id"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val externalTxId = getSummaryValue(
                summaryRows,
                listOf("transaction id", "reference", "terminal id")
            )?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val acquirer = getSummaryValue(summaryRows, listOf("acquirer name", "acquirer"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val merchantLocation = getSummaryValue(summaryRows, listOf("merchant location"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val rawTip = getSummaryValue(summaryRows, listOf("tip amount", "tip"))
                ?.firstOrNull()
            val tipAmount = rawTip?.let { IdrAndWib.extractExactIdrAmount(it, allowZero = true) }

            val merchantNorm = IdrAndWib.normalizePersonName(merchant)
            val isSelfRecipient = holderNorm.length >= 3 && merchantNorm == holderNorm
            val kind = if (isSelfRecipient || SpendHandlerSupport.isEwalletOrPocket(merchant)) {
                TransactionKind.TRANSFER
            } else {
                TransactionKind.EXPENSE
            }

            val rawDate = getSummaryValue(summaryRows, listOf("transaction date"))
                ?.firstOrNull()
            val occurredAt = parseJagoTransactionDate(rawDate) ?: resolveEmailTimestamp(email)
            val p = FieldPriority.BANK_RECEIPT_FACT
            val claims = EvidenceClaims(
                amount = FieldClaim(amount, p),
                occurredAt = FieldClaim(occurredAt, p),
                what = FieldClaim(merchant, SpendHandlerSupport.merchantPriority(merchant, p)),
                sourcePocket = fromPocket?.let { FieldClaim(it, p) },
                externalTxId = externalTxId?.let { FieldClaim(it, p) },
                merchantPan = merchantPan?.let { FieldClaim(it, p) },
                terminalId = terminalId?.let { FieldClaim(it, p) },
                acquirer = acquirer?.let { FieldClaim(it, p) },
                merchantLocation = merchantLocation?.let { FieldClaim(it, p) },
                tipAmount = tipAmount?.let { FieldClaim(it, p) },
                kind = FieldClaim(kind.value, p),
                direction = FieldClaim(TransactionDirection.OUT.value, p)
            )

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
                    rawPayload = rawPayload,
                    archetypeId = "bank_jago.email.tx_summary",
                    claims = claims
                )
            )
        }

        val bodyHtml = html.replace(Regex("<head[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), " ")
        val combinedText = "${IdrAndWib.stripHtmlTags(bodyHtml)}\n$text"

        // 2. Pocket-to-Pocket transfer (EN — observed)
        val paramSpans = PARAM_SPAN_PATTERN.findAll(html)
            .map { IdrAndWib.stripHtmlTags(it.groupValues[1]) }
            .filter { it.isNotEmpty() }
            .toList()

        val movedMatch = matchBodySentences(combinedText, EMAIL_MOVED_EN)
        if (movedMatch != null) {
            val amount = IdrAndWib.parseIdrAmountString(movedMatch.groupValues[1])
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Nominal pindah kantong Bank Jago tidak valid")
            }
            val fromPocket = if (paramSpans.size >= 2) paramSpans[0] else movedMatch.groupValues[2].trim()
            val toPocket = if (paramSpans.size >= 2) paramSpans[1] else movedMatch.groupValues[3].trim()
            val occurredAt = resolveEmailTimestamp(email)
            val p = FieldPriority.BANK_RECEIPT_FACT

            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.EMAIL,
                    amount = amount,
                    direction = TransactionDirection.OUT,
                    kind = TransactionKind.TRANSFER,
                    merchant = "$fromPocket → $toPocket",
                    occurredAt = occurredAt,
                    sourcePocket = fromPocket,
                    destinationPocket = toPocket,
                    rawSummary = email.subject?.trim()?.takeIf { it.isNotEmpty() } ?: "Pindah kantong $fromPocket → $toPocket",
                    rawPayload = rawPayload,
                    archetypeId = "bank_jago.email.pocket_move_en",
                    claims = EvidenceClaims(
                        amount = FieldClaim(amount, p),
                        occurredAt = FieldClaim(occurredAt, p),
                        what = FieldClaim("$fromPocket → $toPocket", p),
                        sourcePocket = FieldClaim(fromPocket, p),
                        destinationPocket = FieldClaim(toPocket, p),
                        kind = FieldClaim(TransactionKind.TRANSFER.value, p),
                        direction = FieldClaim(TransactionDirection.OUT.value, p)
                    )
                )
            )
        }

        // 3. Incoming Transfer (EN — observed)
        val receivedMatch = matchBodySentences(combinedText, EMAIL_RECEIVED_EN)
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
            val occurredAt = resolveEmailTimestamp(email)
            val p = FieldPriority.BANK_RECEIPT_FACT

            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.EMAIL,
                    amount = amount,
                    direction = TransactionDirection.IN,
                    kind = kind,
                    merchant = merchant,
                    occurredAt = occurredAt,
                    rawSummary = email.subject?.trim()?.takeIf { it.isNotEmpty() } ?: "Uang masuk dari $merchant",
                    rawPayload = rawPayload,
                    archetypeId = "bank_jago.email.incoming_en",
                    claims = EvidenceClaims(
                        amount = FieldClaim(amount, p),
                        occurredAt = FieldClaim(occurredAt, p),
                        what = FieldClaim(merchant, p),
                        kind = FieldClaim(kind.value, p),
                        direction = FieldClaim(TransactionDirection.IN.value, p)
                    )
                )
            )
        }

        return HandlerParseResult.Unparsed("Format email Bank Jago tidak dikenali")
    }

    override fun matchesNotification(notif: RawNotificationInput): Boolean =
        androidPackageNames.contains(notif.packageName.trim())

    override fun parseNotification(notif: RawNotificationInput): HandlerParseResult =
        NotificationArchetypeEngine.parse(id, name, notif, notificationArchetypes)
}
