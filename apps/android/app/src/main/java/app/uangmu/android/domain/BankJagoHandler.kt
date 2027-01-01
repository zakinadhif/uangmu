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
    override val role: HandlerRole = HandlerRole.PRIMARY_ACCOUNT
    override val partnerRailAliases: Set<String> = setOf("jago", "bank jago")
    override val emailSenderAddresses: List<String> = listOf("noreply@jago.com")
    override val androidPackageNames: List<String> = listOf(
        "com.jago.digitalBanking",
        "com.jago.digitalBanking.syariah"
    )
    override val archetypes: List<HandlerArchetypeSpec> = listOf(
        // Android Notifications
        HandlerArchetypeSpec(
            id = "bank_jago.notif.paid_to_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Pembayaran ke merchant (EN)",
            description = "Notifikasi pembayaran atau transfer keluar langsung ke merchant/penerima dalam bahasa Inggris. Top-up e-wallet/kantong diklasifikasikan sebagai TRANSFER.",
            templateExample = "You have paid Rp 25.000 to Warung Sembako.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.paid_to_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Pembayaran ke merchant (ID)",
            description = "Notifikasi pembayaran atau transfer keluar langsung ke merchant/penerima dalam bahasa Indonesia.",
            templateExample = "Pembayaran Rp 18.500 ke Warteg Bahari.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.via_partner_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Transaksi via partner terhubung (EN)",
            description = "Transaksi menggunakan kantong Bank Jago lewat kanal partner seperti GoPay. Nama partner disimpan sebagai paymentRail dan label awal berprioritas rendah agar bisa diperkaya oleh struk atau catatan manual.",
            templateExample = "You've made a transaction of Rp33.300 via GoPay.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP,
                "what" to FieldPriority.RAIL_FALLBACK
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.via_partner_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Transaksi via partner terhubung (ID)",
            description = "Versi bahasa Indonesia untuk transaksi lewat kanal partner terhubung (mis. GoPay). Menandai entri agar dapat ditambah keterangan.",
            templateExample = "Kamu telah melakukan transaksi sebesar Rp33.300 via GoPay.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP,
                "what" to FieldPriority.RAIL_FALLBACK
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.at_merchant_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Transaksi di merchant (EN)",
            description = "Pembayaran kartu atau QRIS dengan pola \"at <Merchant>\" (menolak stempel waktu seperti \"at 14:30\").",
            templateExample = "You've made a transaction of Rp 50.000 at INDOMARET.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.at_merchant_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "expense",
            title = "Transaksi di merchant (ID)",
            description = "Pembayaran kartu atau QRIS dengan pola \"di <Merchant>\" dalam bahasa Indonesia.",
            templateExample = "Transaksi sebesar Rp 50.000 di INDOMARET berhasil.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.pocket_move_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "transfer",
            title = "Pindah antar kantong (EN)",
            description = "Perpindahan saldo internal antar Kantong Jago. Dicatat sebagai TRANSFER dan tidak dihitung sebagai pengeluaran.",
            templateExample = "Rp 100.000 has been moved from Main Pocket to Spending Pocket.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "sourcePocket" to FieldPriority.NOTIF_FACT,
                "destinationPocket" to FieldPriority.NOTIF_FACT
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.pocket_move_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "transfer",
            title = "Pindah antar kantong (ID)",
            description = "Perpindahan saldo internal antar Kantong Jago dalam bahasa Indonesia.",
            templateExample = "Rp 100.000 dipindahkan dari Kantong Utama ke Kantong Harian.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "sourcePocket" to FieldPriority.NOTIF_FACT,
                "destinationPocket" to FieldPriority.NOTIF_FACT
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.incoming_en",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "income",
            title = "Uang masuk (EN)",
            description = "Transfer masuk ke Kantong Jago. Dicatat di log dan bisa ditautkan untuk melunasi piutang/talangan.",
            templateExample = "Your Main Pocket has received Rp 250.000 from GoPay.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT
            )
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.notif.incoming_id",
            channel = InputChannel.ANDROID_NOTIFICATION,
            outcome = "income",
            title = "Uang masuk (ID)",
            description = "Transfer masuk ke Kantong Jago dalam bahasa Indonesia.",
            templateExample = "Kamu menerima Rp 250.000 dari GoPay.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT
            )
        ),
        // Emails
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
            id = "bank_jago.email.pocket_move_id",
            channel = InputChannel.EMAIL,
            outcome = "transfer",
            title = "Email pindah kantong (ID)",
            description = "Konfirmasi perpindahan saldo antar Kantong Jago dalam bahasa Indonesia.",
            templateExample = "Halo JOHN DOE, Rp 75.000 berhasil dipindahkan dari Kantong Utama ke Kantong Jajan.",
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
        ),
        HandlerArchetypeSpec(
            id = "bank_jago.email.incoming_id",
            channel = InputChannel.EMAIL,
            outcome = "income",
            title = "Email uang masuk (ID)",
            description = "Konfirmasi penerimaan dana ke Kantong Jago dalam bahasa Indonesia.",
            templateExample = "Halo JOHN DOE, kamu berhasil menerima Rp 120.000 dari akun Alice.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_RECEIPT_FACT,
                "what" to FieldPriority.BANK_RECEIPT_FACT
            )
        )
    )

    private val EWALLET_OR_POCKET_PATTERN = Regex(
        """\b(?:gopay|go-pay|ovo|dana|shopeepay|shopee\s*pay|linkaja|isaku|top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TOPUP_OR_POCKET_PATTERN = Regex(
        """\b(?:top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_PLATFORM_PATTERN = Regex(
        """^(?:gojek|go-jek|grab|tokopedia|shopee|blibli|lazada|bukalapak|traveloka|tiket\.?com)$""",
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
    private val NUMERIC_PAN_PATTERN = Regex("""^\d{10,}$""")

    // Optional boilerplate prefixes/suffixes for 100% anchored Bank Jago templates
    private const val HELP_EN = """(?:\s*Need help\?\s*Contact Tanya Jago at 1500\s*746\.?)?"""
    private const val HELP_ID = """(?:\s*Butuh bantuan\?\s*Hubungi Tanya Jago di 1500\s*746\.?)?"""
    private const val GREETING_PREFIX = """(?:(?:Assalamu['’]?alaikum|Hello|Hi|Halo|Dear|Yth\.?)\s+[^,]+,\s*)?"""
    private const val AMT = """(?:Rp|IDR)\.?\s*([\d.,]+)"""

    // 100% anchored notification templates (^...$) — zero loose substring fallbacks
    private val NOTIF_POCKET_MOVE_EN_1 = Regex(
        """^(?:You(?:'ve| have)?\s+)?(?:moved|transferred)\s+$AMT\s+from\s+(?:your\s+)?(.+?)\s+(?:Pocket\s+)?to\s+(?:your\s+)?(.+?)(?:\s+Pocket)?\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_POCKET_MOVE_EN_2 = Regex(
        """^$AMT\s+(?:has\s+been\s+|was\s+)?(?:moved|transferred)\s+from\s+(?:your\s+)?(.+?)\s+(?:Pocket\s+)?to\s+(?:your\s+)?(.+?)(?:\s+Pocket)?\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_POCKET_MOVE_ID_1 = Regex(
        """^(?:Kamu\s+(?:telah\s+)?)?(?:memindahkan|dipindahkan|pindah)\s+$AMT\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_POCKET_MOVE_ID_2 = Regex(
        """^$AMT\s+(?:telah\s+|berhasil\s+)?(?:dipindahkan|berpindah|pindah)\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_INCOMING_EN = Regex(
        """^(?:Your\s+.+?\s+Pocket\s+has\s+received|You(?:'ve| have)?\s+received)\s+$AMT\s+from\s+(?:a\s+|an\s+)?(.+?)(?:\s+account)?\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_INCOMING_ID = Regex(
        """^(?:Kamu|Anda|Kantong\s+.+?)\s+(?:telah\s+|berhasil\s+)?menerima\s+$AMT\s+dari\s+(?:akun\s+)?(.+?)\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_VIA_PARTNER_EN = Regex(
        """^(?:You(?:'ve| have)?\s+made\s+a\s+)?(?:transaction|payment|purchase|debit|spent|paid)\s+(?:of\s+)?$AMT\s+(?:from\s+(?:your\s+)?(.+?)\s+)?(?:via|through|using)\s+([^.!?\n]+?)(?:\s+(?:was\s+successful|is\s+successful|has\s+been\s+completed))?\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_VIA_PARTNER_ID = Regex(
        """^(?:(?:Kamu|Anda)\s+(?:telah\s+|berhasil\s+)?(?:melakukan\s+)?)?(?:transaksi|bertransaksi|pembayaran|membayar|bayar)\s+(?:sebesar\s+)?$AMT\s+(?:dari\s+(?:Kantong\s+)?(.+?)\s+)?(?:via|melalui|lewat)\s+([^.!?\n]+?)(?:\s+(?:berhasil|sukses))?\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_PAID_TO_EN = Regex(
        """^(?:You(?:'ve| have)?\s+)?(?:paid|sent)\s+$AMT\s+to\s+(.+?)\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_PAID_TO_ID = Regex(
        """^(?:(?:Kamu|Anda)\s+(?:telah\s+)?)?(?:Pembayaran|membayar|bayar|dibayar|mengirim|transfer)\s+$AMT\s+ke\s+(.+?)\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_AT_MERCHANT_EN = Regex(
        """^(?:You(?:'ve| have)?\s+made\s+a\s+)?(?:transaction|payment|purchase|debit|spent|paid)\s+(?:of\s+)?$AMT\s+at\s+(?!\d{1,2}[:.]\d{2}\b)([^.!?\n]+?)(?:\s+(?:was\s+successful|is\s+successful|has\s+been\s+completed))?\.?$HELP_EN$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTIF_AT_MERCHANT_ID = Regex(
        """^(?:(?:Kamu|Anda)\s+(?:telah\s+|berhasil\s+)?(?:melakukan\s+)?)?(?:transaksi|bertransaksi|pembayaran|membayar|bayar)\s+(?:sebesar\s+)?$AMT\s+di\s+(?!\d{1,2}[:.]\d{2}\b)([^.!?\n]+?)(?:\s+(?:berhasil|sukses))?\.?$HELP_ID$""",
        RegexOption.IGNORE_CASE
    )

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
        """^$GREETING_PREFIX$AMT\s+has\s+been\s+moved\s+from\s+your\s+(.+?)\s+Pocket\s+to\s+your\s+(.+?)\s+Pocket\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_MOVED_ID = Regex(
        """^$GREETING_PREFIX$AMT\s+(?:telah|berhasil)\s+dipindahkan\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RECEIVED_EN = Regex(
        """^$GREETING_PREFIX(?:Your\s+Jago\s+Pocket\s+has\s+received)\s+$AMT\s+from\s+(?:a\s+|an\s+)?(.+?)(?:\s+account)?\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RECEIVED_ID = Regex(
        """^$GREETING_PREFIX(?:kamu|anda)\s+(?:telah|berhasil)\s+menerima\s+$AMT\s+dari\s+(?:akun\s+)?(.+?)\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val SUBJECT_SENDER_PATTERN = Regex(
        """(?:received\s+some\s+money\s+from|menerima\s+(?:sejumlah\s+)?(?:uang|dana)\s+dari)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val SUCCESS_STATUSES = setOf("successful", "success", "berhasil", "sukses")

    private fun cleanMerchant(raw: String): String =
        raw
            .replace(Regex("""\s+(?:dari|from|via|melalui)\s+(?:kantong|pocket).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:pukul|at|on|pada)\s+\d{1,2}[:.]\d{2}.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\.\s*$"""), "")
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

        // 1. Structured Transaction Summary table (EN & ID) — requires mandatory keys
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

            val toLines = getSummaryValue(summaryRows, listOf("to", "ke", "penerima", "merchant")).orEmpty()
            val merchant = toLines.firstOrNull()?.trim()
            if (merchant.isNullOrBlank()) {
                return HandlerParseResult.Unparsed("Gagal membaca nama merchant/penerima dari tabel transaksi")
            }

            val merchantPan = toLines.getOrNull(1)?.trim()?.takeIf { NUMERIC_PAN_PATTERN.matches(it) }
            val fromPocket = getSummaryValue(summaryRows, listOf("from", "dari"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val terminalId = getSummaryValue(summaryRows, listOf("terminal id", "id terminal"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val externalTxId = getSummaryValue(
                summaryRows,
                listOf("transaction id", "id transaksi", "reference", "no. referensi", "terminal id")
            )?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val acquirer = getSummaryValue(summaryRows, listOf("acquirer name", "acquirer", "nama acquirer"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val merchantLocation = getSummaryValue(summaryRows, listOf("merchant location", "lokasi merchant"))
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val rawTip = getSummaryValue(summaryRows, listOf("tip amount", "tip", "jumlah tip"))
                ?.firstOrNull()
            val tipAmount = rawTip?.let {
                RP_AMOUNT_PATTERN.find(it)?.groupValues?.getOrNull(1)?.let { n -> IdrAndWib.parseIdrAmountString(n) }
            }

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
            val p = FieldPriority.BANK_RECEIPT_FACT
            val claims = EvidenceClaims(
                amount = FieldClaim(amount, p),
                occurredAt = FieldClaim(occurredAt, p),
                what = FieldClaim(merchant, merchantPriority(merchant, p)),
                sourcePocket = fromPocket?.let { FieldClaim(it, p) },
                externalTxId = externalTxId?.let { FieldClaim(it, p) },
                merchantPan = merchantPan?.let { FieldClaim(it, p) },
                terminalId = terminalId?.let { FieldClaim(it, p) },
                acquirer = acquirer?.let { FieldClaim(it, p) },
                merchantLocation = merchantLocation?.let { FieldClaim(it, p) },
                tipAmount = tipAmount?.let { FieldClaim(it, p) }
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

        // 2. Pocket-to-Pocket transfer (EN & ID) — 100% anchored sentence match
        val paramSpans = PARAM_SPAN_PATTERN.findAll(html)
            .map { IdrAndWib.stripHtmlTags(it.groupValues[1]) }
            .filter { it.isNotEmpty() }
            .toList()

        val movedEn = matchBodySentences(combinedText, EMAIL_MOVED_EN)
        val movedId = if (movedEn == null) matchBodySentences(combinedText, EMAIL_MOVED_ID) else null
        val movedMatch = movedEn ?: movedId
        if (movedMatch != null) {
            val amount = IdrAndWib.parseIdrAmountString(movedMatch.groupValues[1])
            if (amount == null || amount <= 0L) {
                return HandlerParseResult.Unparsed("Nominal pindah kantong Bank Jago tidak valid")
            }
            val fromPocket = if (paramSpans.size >= 2) paramSpans[0] else movedMatch.groupValues[2].trim()
            val toPocket = if (paramSpans.size >= 2) paramSpans[1] else movedMatch.groupValues[3].trim()
            val occurredAt = resolveEmailTimestamp(email)
            val archetypeId = if (movedEn != null) "bank_jago.email.pocket_move_en" else "bank_jago.email.pocket_move_id"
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
                    archetypeId = archetypeId,
                    claims = EvidenceClaims(
                        amount = FieldClaim(amount, p),
                        occurredAt = FieldClaim(occurredAt, p),
                        what = FieldClaim("$fromPocket → $toPocket", p),
                        sourcePocket = FieldClaim(fromPocket, p),
                        destinationPocket = FieldClaim(toPocket, p)
                    )
                )
            )
        }

        // 3. Incoming Transfer (EN & ID) — 100% anchored sentence match
        val receivedEn = matchBodySentences(combinedText, EMAIL_RECEIVED_EN)
        val receivedId = if (receivedEn == null) matchBodySentences(combinedText, EMAIL_RECEIVED_ID) else null
        val receivedMatch = receivedEn ?: receivedId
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
            val archetypeId = if (receivedEn != null) "bank_jago.email.incoming_en" else "bank_jago.email.incoming_id"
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
                    archetypeId = archetypeId,
                    claims = EvidenceClaims(
                        amount = FieldClaim(amount, p),
                        occurredAt = FieldClaim(occurredAt, p),
                        what = FieldClaim(merchant, p)
                    )
                )
            )
        }

        return HandlerParseResult.Unparsed("Format email Bank Jago tidak dikenali")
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
            return if (NON_TX_PATTERN.containsMatchIn(combined)) {
                HandlerParseResult.Ignored("Notifikasi non-transaksi (keamanan/promo/info)")
            } else {
                HandlerParseResult.Ignored("Tidak ada nominal rupiah pada notifikasi Bank Jago")
            }
        }

        if (FAILED_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi transaksi gagal/dibatalkan")
        }

        // 1. Pocket-to-pocket transfer (EN & ID) — 100% anchored
        val pocketEn = NOTIF_POCKET_MOVE_EN_1.matchEntire(body) ?: NOTIF_POCKET_MOVE_EN_2.matchEntire(body)
        val pocketId = if (pocketEn == null) {
            NOTIF_POCKET_MOVE_ID_1.matchEntire(body) ?: NOTIF_POCKET_MOVE_ID_2.matchEntire(body)
        } else null
        val pocketMatch = pocketEn ?: pocketId
        if (pocketMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(pocketMatch.groupValues[1]) ?: amount
            val fromPocket = cleanMerchant(pocketMatch.groupValues[2])
            val toPocket = cleanMerchant(pocketMatch.groupValues[3])
            val merchant = "$fromPocket → $toPocket"
            val archetypeId = if (pocketEn != null) "bank_jago.notif.pocket_move_en" else "bank_jago.notif.pocket_move_id"
            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    amount = matchAmount,
                    direction = TransactionDirection.OUT,
                    kind = TransactionKind.TRANSFER,
                    merchant = merchant,
                    occurredAt = notif.postedAt,
                    sourcePocket = fromPocket,
                    destinationPocket = toPocket,
                    rawSummary = rawSummary,
                    rawPayload = rawPayload,
                    archetypeId = archetypeId,
                    claims = EvidenceClaims(
                        amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                        occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                        what = FieldClaim(merchant, FieldPriority.NOTIF_FACT),
                        sourcePocket = FieldClaim(fromPocket, FieldPriority.NOTIF_FACT),
                        destinationPocket = FieldClaim(toPocket, FieldPriority.NOTIF_FACT)
                    )
                )
            )
        }

        // 2. Incoming transfer / money received (EN & ID) — 100% anchored
        val incEn = NOTIF_INCOMING_EN.matchEntire(body)
        val incId = if (incEn == null) NOTIF_INCOMING_ID.matchEntire(body) else null
        val incMatch = incEn ?: incId
        if (incMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(incMatch.groupValues[1]) ?: amount
            val sender = cleanMerchant(incMatch.groupValues[2])
            val archetypeId = if (incEn != null) "bank_jago.notif.incoming_en" else "bank_jago.notif.incoming_id"
            return HandlerParseResult.Parsed(
                ParsedSignal(
                    handlerId = id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    amount = matchAmount,
                    direction = TransactionDirection.IN,
                    kind = TransactionKind.INCOME,
                    merchant = sender,
                    occurredAt = notif.postedAt,
                    rawSummary = rawSummary,
                    rawPayload = rawPayload,
                    archetypeId = archetypeId,
                    claims = EvidenceClaims(
                        amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                        occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                        what = FieldClaim(sender, FieldPriority.NOTIF_FACT)
                    )
                )
            )
        }

        // 3. Partner-channel transaction ("via <Partner>", e.g. linked GoPay purchase) — 100% anchored
        val viaEn = NOTIF_VIA_PARTNER_EN.matchEntire(body)
        val viaId = if (viaEn == null) NOTIF_VIA_PARTNER_ID.matchEntire(body) else null
        val viaMatch = viaEn ?: viaId
        if (viaMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(viaMatch.groupValues[1]) ?: amount
            val sourcePocket = viaMatch.groupValues[2].trim().takeIf { it.isNotEmpty() }?.let(::cleanMerchant)
            val partner = cleanMerchant(viaMatch.groupValues[3])
            if (partner.isNotBlank() && !Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE).containsMatchIn(partner)) {
                val kind = if (
                    TOPUP_OR_POCKET_PATTERN.containsMatchIn(partner) ||
                    Regex("""\b(?:top\s*up|top-up|isi\s+saldo)\b""", RegexOption.IGNORE_CASE).containsMatchIn(body)
                ) {
                    TransactionKind.TRANSFER
                } else {
                    TransactionKind.EXPENSE
                }
                val archetypeId = if (viaEn != null) "bank_jago.notif.via_partner_en" else "bank_jago.notif.via_partner_id"
                return HandlerParseResult.Parsed(
                    ParsedSignal(
                        handlerId = id,
                        channel = EvidenceChannel.ANDROID_NOTIFICATION,
                        amount = matchAmount,
                        direction = TransactionDirection.OUT,
                        kind = kind,
                        merchant = partner,
                        occurredAt = notif.postedAt,
                        sourcePocket = sourcePocket,
                        rawSummary = rawSummary,
                        rawPayload = rawPayload,
                        archetypeId = archetypeId,
                        claims = EvidenceClaims(
                            amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                            occurredAt = FieldClaim(notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                            what = FieldClaim(partner, FieldPriority.RAIL_FALLBACK),
                            paymentRail = FieldClaim(partner, FieldPriority.NOTIF_FACT),
                            sourcePocket = sourcePocket?.let { FieldClaim(it, FieldPriority.NOTIF_FACT) }
                        )
                    )
                )
            }
        }

        // 4. Outgoing paid-to / sent-to (EN & ID) — 100% anchored
        val paidEn = NOTIF_PAID_TO_EN.matchEntire(body)
        val paidId = if (paidEn == null) NOTIF_PAID_TO_ID.matchEntire(body) else null
        val paidMatch = paidEn ?: paidId
        if (paidMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(paidMatch.groupValues[1]) ?: amount
            val merchant = cleanMerchant(paidMatch.groupValues[2])
            if (merchant.isNotBlank() && !Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE).containsMatchIn(merchant)) {
                val kind = if (EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)) {
                    TransactionKind.TRANSFER
                } else {
                    TransactionKind.EXPENSE
                }
                val archetypeId = if (paidEn != null) "bank_jago.notif.paid_to_en" else "bank_jago.notif.paid_to_id"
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
                            what = FieldClaim(merchant, merchantPriority(merchant, FieldPriority.NOTIF_FACT))
                        )
                    )
                )
            }
        }

        // 5. Outgoing transaction at/di merchant (EN & ID) — 100% anchored
        val atEn = NOTIF_AT_MERCHANT_EN.matchEntire(body)
        val atId = if (atEn == null) NOTIF_AT_MERCHANT_ID.matchEntire(body) else null
        val atMatch = atEn ?: atId
        if (atMatch != null) {
            val matchAmount = IdrAndWib.parseIdrAmountString(atMatch.groupValues[1]) ?: amount
            val merchant = cleanMerchant(atMatch.groupValues[2])
            if (merchant.isNotBlank() && !Regex("^(?:your|kantong|pocket)\\b", RegexOption.IGNORE_CASE).containsMatchIn(merchant)) {
                val kind = if (EWALLET_OR_POCKET_PATTERN.containsMatchIn(merchant)) {
                    TransactionKind.TRANSFER
                } else {
                    TransactionKind.EXPENSE
                }
                val archetypeId = if (atEn != null) "bank_jago.notif.at_merchant_en" else "bank_jago.notif.at_merchant_id"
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
                            what = FieldClaim(merchant, merchantPriority(merchant, FieldPriority.NOTIF_FACT))
                        )
                    )
                )
            }
        }

        if (NON_TX_PATTERN.containsMatchIn(combined)) {
            return HandlerParseResult.Ignored("Notifikasi non-transaksi (keamanan/promo/info)")
        }

        return HandlerParseResult.Unparsed("Format notifikasi Bank Jago belum cocok dengan arketipe yang dikenali")
    }
}
