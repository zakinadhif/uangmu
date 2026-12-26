package app.uangmu.android.domain

import java.util.Locale

data class GmailForwardingVerificationInfo(
    val requestingEmail: String?,
    val destinationEmail: String?,
    val confirmationCode: String?,
    val confirmationUrl: String?
)

object GmailForwardingHelper {
    const val GMAIL_FORWARDING_NOREPLY = "forwarding-noreply@google.com"

    private val EMAIL_ADDR_REGEX = Regex("""[a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val EXPLICIT_REQUESTER_PATTERNS = listOf(
        Regex("""(?:Menerima Email dari|Receive Mail from)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})""", RegexOption.IGNORE_CASE),
        Regex("""([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})\s+(?:telah meminta untuk meneruskan|has requested to automatically forward)""", RegexOption.IGNORE_CASE),
        Regex("""(?:Untuk mengizinkan|To allow)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})""", RegexOption.IGNORE_CASE)
    )
    private val DEST_PATTERN = Regex(
        """(?:ke alamat email Anda|to your email address)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})""",
        RegexOption.IGNORE_CASE
    )
    private val SUBJECT_CODE_PATTERN = Regex("""\(#\s*(\d{6,12})\s*\)""")
    private val BODY_CODE_PATTERN = Regex(
        """(?:Confirmation code|Kode konfirmasi|Kode verifikasi)\s*:\s*(\d{6,12})""",
        RegexOption.IGNORE_CASE
    )
    private val CONFIRMATION_URL_PATTERN = Regex(
        """https://(?:[a-z0-9-]+\.)*google\.com/mail/vf-[^\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )

    fun isGmailForwardingVerificationEmail(fromAddress: String?): Boolean {
        val from = fromAddress?.trim()?.lowercase(Locale.US).orEmpty()
        return from.contains(GMAIL_FORWARDING_NOREPLY)
    }

    fun extractGmailForwardingVerification(email: RawEmailInput): GmailForwardingVerificationInfo? {
        if (!isGmailForwardingVerificationEmail(email.fromAddress)) return null

        val subject = email.subject.orEmpty()
        val textBody = email.textBody.orEmpty()
        val htmlBody = email.htmlBody.orEmpty()
        val strippedHtml = if (htmlBody.isNotBlank()) IdrAndWib.stripHtmlTags(htmlBody) else ""
        val combinedText = "$subject\n$textBody\n$strippedHtml"

        var requestingEmail: String? = null
        for (pattern in EXPLICIT_REQUESTER_PATTERNS) {
            val hit = pattern.find(combinedText)?.groupValues?.getOrNull(1)?.trim()?.lowercase(Locale.US)
            if (!hit.isNullOrBlank()) {
                requestingEmail = hit
                break
            }
        }

        val toAddressClean = EMAIL_ADDR_REGEX.find(email.toAddress)?.value?.lowercase(Locale.US)

        if (requestingEmail == null) {
            for (match in EMAIL_ADDR_REGEX.findAll(combinedText)) {
                val addr = match.value.lowercase(Locale.US)
                if (
                    addr == GMAIL_FORWARDING_NOREPLY ||
                    addr.endsWith("@google.com") ||
                    addr == toAddressClean ||
                    addr.startsWith("receipts@") ||
                    addr.startsWith("ingest@") ||
                    addr.startsWith("receipts+") ||
                    addr.startsWith("ingest+") ||
                    addr.endsWith("@uangmu.test") ||
                    addr == "user@example.com"
                ) {
                    continue
                }
                requestingEmail = addr
                break
            }
        }

        val destinationEmail = DEST_PATTERN.find(combinedText)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
            ?: toAddressClean

        val confirmationCode = BODY_CODE_PATTERN.find(combinedText)?.groupValues?.getOrNull(1)
            ?: SUBJECT_CODE_PATTERN.find(subject)?.groupValues?.getOrNull(1)

        val rawCombinedForUrl = "$textBody\n${IdrAndWib.decodeHtmlEntities(htmlBody)}"
        val confirmationUrl = CONFIRMATION_URL_PATTERN.find(rawCombinedForUrl)?.value
            ?.replace(Regex("[.,;)>]+$"), "")

        return GmailForwardingVerificationInfo(
            requestingEmail = requestingEmail,
            destinationEmail = destinationEmail,
            confirmationCode = confirmationCode,
            confirmationUrl = confirmationUrl
        )
    }

    fun formatGmailForwardingStatusMessage(info: GmailForwardingVerificationInfo): String {
        val parts = mutableListOf("Verifikasi penerusan Gmail")
        if (!info.requestingEmail.isNullOrBlank()) {
            parts.add("untuk ${info.requestingEmail}")
        }
        if (!info.confirmationCode.isNullOrBlank()) {
            parts.add("(Kode: ${info.confirmationCode})")
        }
        return parts.joinToString(" ")
    }

    private fun escapeXmlAttribute(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    fun normalizeGmailFilterSenders(senderAddresses: List<String>): List<String> =
        senderAddresses
            .flatMap { it.split(Regex("[\\s,;]+")) }
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() && it != "or" }
            .distinct()

    fun buildGmailFilterFromValue(senderAddresses: List<String>): String =
        normalizeGmailFilterSenders(senderAddresses).joinToString(" OR ")

    fun buildGmailFilterSearchQuery(senderAddresses: List<String>): String {
        val fromValue = buildGmailFilterFromValue(senderAddresses)
        return if (fromValue.isEmpty()) "" else "from:($fromValue)"
    }

    fun buildGmailFilterXml(
        senderAddresses: List<String>,
        forwardTo: String,
        shouldNeverSpam: Boolean = true,
        shouldAlwaysMarkAsImportant: Boolean = false,
        updatedAt: String = IdrAndWib.nowIsoUtc()
    ): String {
        val fromValue = buildGmailFilterFromValue(senderAddresses)
        require(fromValue.isNotEmpty()) {
            "Tidak dapat membuat XML filter Gmail: minimal satu alamat pengirim diperlukan."
        }
        val normalizedForwardTo = forwardTo.trim().lowercase(Locale.US)
        require(normalizedForwardTo.isNotEmpty()) {
            "Tidak dapat membuat XML filter Gmail: alamat forwardTo wajib diisi."
        }

        val properties = buildList {
            add("""    <apps:property name="from" value="${escapeXmlAttribute(fromValue)}"/>""")
            add("""    <apps:property name="forwardTo" value="${escapeXmlAttribute(normalizedForwardTo)}"/>""")
            if (shouldNeverSpam) {
                add("""    <apps:property name="shouldNeverSpam" value="true"/>""")
            }
            if (shouldAlwaysMarkAsImportant) {
                add("""    <apps:property name="shouldAlwaysMarkAsImportant" value="true"/>""")
            }
        }

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:apps="http://schemas.google.com/apps/2006">""")
            appendLine("  <title>Uangmu Receipt Auto-Forwarding Filter</title>")
            appendLine("  <updated>${escapeXmlAttribute(updatedAt)}</updated>")
            appendLine("  <entry>")
            appendLine("""    <category term="filter"></category>""")
            appendLine("    <title>Uangmu Receipt Auto-Forwarding</title>")
            appendLine("    <content></content>")
            properties.forEach { appendLine(it) }
            appendLine("  </entry>")
            appendLine("</feed>")
        }
    }
}
