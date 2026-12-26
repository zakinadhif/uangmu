package app.uangmu.android

import app.uangmu.android.data.PairedInboxState
import app.uangmu.android.domain.BankJagoHandler
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.HandlerParseResult
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.RawEmailInput
import app.uangmu.android.domain.RawNotificationInput
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwayHealthState
import app.uangmu.android.domain.SpendHandler
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTests {
    @Test
    fun formatsAndParsesIdrAndWibDates() {
        assertEquals(22900L, IdrAndWib.parseIdrAmountString("22.900"))
        assertEquals(1250000L, IdrAndWib.parseIdrAmountString("1.250.000,00"))
        assertEquals("Rp 50.000", IdrAndWib.formatIdr(50000))
        assertEquals("-Rp 2.200", IdrAndWib.formatIdr(-2200))
        assertEquals("+Rp 1.500", IdrAndWib.formatIdr(1500, signed = true))
        assertEquals("Rp 25rb", IdrAndWib.formatIdr(25000, compact = true))
        assertEquals("Rp 1,5jt", IdrAndWib.formatIdr(1500000, compact = true))

        assertEquals("2026-10-30", IdrAndWib.getWibDateKey("2026-10-29T17:30:00.000Z"))
        assertEquals(24, IdrAndWib.diffWibDays("2026-10-01", "2026-10-25"))
        assertEquals("Hari ini", IdrAndWib.formatWibDateLabel("2026-10-30", "2026-10-30"))
        assertEquals("Kemarin", IdrAndWib.formatWibDateLabel("2026-10-29", "2026-10-30"))
        assertEquals("24 Okt", IdrAndWib.formatWibDateLabel("2026-10-24", "2026-10-30"))
    }

    @Test
    fun parsesBankJagoNotificationsEnAndId() {
        val en = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "1",
                packageName = "com.jago.digitalBanking",
                title = "Payment successful",
                text = "You paid Rp 25.000 to KOPI KENANGAN.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(en is HandlerParseResult.Parsed)
        val enSig = (en as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, enSig.kind)
        assertEquals(25000L, enSig.amount)
        assertEquals("KOPI KENANGAN", enSig.merchant)

        val id = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "2",
                packageName = "com.jago.digitalBanking",
                title = "Pembayaran berhasil",
                text = "Pembayaran Rp 18.500 ke WARTEG BAHARI.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        val idSig = (id as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, idSig.kind)
        assertEquals(18500L, idSig.amount)
        assertEquals("WARTEG BAHARI", idSig.merchant)

        val pocket = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "3",
                packageName = "com.jago.digitalBanking",
                title = "Uang berpindah",
                text = "Rp 100.000 dipindahkan dari Kantong Utama ke Kantong Harian.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertEquals(TransactionKind.TRANSFER, (pocket as HandlerParseResult.Parsed).signal.kind)

        val otp = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "4",
                packageName = "com.jago.digitalBanking",
                title = "Kode OTP",
                text = "Jangan bagikan kode verifikasi 123456.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(otp is HandlerParseResult.Ignored)
        assertNotNull(HandlerRegistry.findForNotification(
            RawNotificationInput("5", "com.jago.digitalBanking", "x", "y", postedAt = "2026-10-30T05:00:00.000Z")
        ))
    }

    @Test
    fun reconcilesDelayedEmailNonTimingAndNeverSameChannel() {
        val existing = SpendingEntry(
            id = "e1",
            cycleId = "c1",
            handlerId = "bank-jago",
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            status = EntryStatus.ACTIVE,
            amount = 25000L,
            merchant = "Kopi Kenangan",
            occurredAt = "2026-10-30T05:00:00.000Z",
            occurredDateKey = "2026-10-30",
            externalTxId = null,
            userEdited = false,
            note = null,
            createdAt = "2026-10-30T05:00:00.000Z",
            updatedAt = "2026-10-30T05:00:00.000Z",
            evidences = listOf(
                EntryEvidence(
                    id = "ev1",
                    entryId = "e1",
                    handlerId = "bank-jago",
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    externalTxId = null,
                    amount = 25000L,
                    merchant = "Kopi Kenangan",
                    occurredAt = "2026-10-30T05:00:00.000Z",
                    rawSummary = "Notif",
                    rawPayload = "{}",
                    createdAt = "2026-10-30T05:00:00.000Z"
                )
            )
        )

        val delayedEmail = ParsedSignal(
            handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL,
            amount = 25000L,
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            merchant = "KOPI KENANGAN RUKO",
            occurredAt = "2026-10-31T10:00:00.000Z",
            rawSummary = "Email",
            rawPayload = "{}"
        )
        val match = Reconciler.findMatchingEntry("c1", delayedEmail, listOf(existing))
        assertEquals("e1", match?.entry?.id)
        assertEquals("attribute_fingerprint", match?.reason)

        val duplicateNotif = delayedEmail.copy(channel = EvidenceChannel.ANDROID_NOTIFICATION)
        assertNull(Reconciler.findMatchingEntry("c1", duplicateNotif, listOf(existing)))

        assertEquals(
            "KOPI KENANGAN RUKO",
            Reconciler.resolveMergedMerchant(
                "Kopi Kenangan",
                listOf(EvidenceChannel.ANDROID_NOTIFICATION),
                "KOPI KENANGAN RUKO",
                EvidenceChannel.EMAIL,
                userEdited = false
            )
        )
    }

    @Test
    fun computesRunwaySmoothingAndTargetTabungan() {
        val cycle = CycleConfig(
            id = "c1",
            startDateKey = "2026-10-01",
            paydayDateKey = "2026-10-11",
            totalFunds = 1_000_000L,
            savingsTarget = 200_000L,
            isActive = true,
            createdAt = "2026-10-01T00:00:00.000Z",
            updatedAt = "2026-10-01T00:00:00.000Z"
        )
        fun mk(id: String, amount: Long, date: String, kind: TransactionKind = TransactionKind.EXPENSE, status: EntryStatus = EntryStatus.ACTIVE) =
            SpendingEntry(id, "c1", "bank-jago", TransactionDirection.OUT, kind, status, amount, "M", "${date}T05:00:00.000Z", date, null, false, null, "${date}T05:00:00.000Z", "${date}T05:00:00.000Z")

        val snap = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(
                mk("1", 180_000L, "2026-10-01"),
                mk("2", 500_000L, "2026-10-01", kind = TransactionKind.TRANSFER),
                mk("3", 300_000L, "2026-10-01", kind = TransactionKind.INCOME),
                mk("4", 999_000L, "2026-10-01", status = EntryStatus.DISPUTED)
            ),
            todayDateKey = "2026-10-01"
        )
        assertEquals(800_000L, snap.spendablePool)
        assertEquals(80_000L, snap.baselineDaily)
        assertEquals(-100_000L, snap.safeToSpendToday)
        assertEquals(RunwayHealthState.SMOOTHING, snap.health)

        val eating = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(mk("1", 850_000L, "2026-10-05")),
            todayDateKey = "2026-10-05"
        )
        assertEquals(50_000L, eating.eatingIntoSavings)
        assertEquals(150_000L, eating.remainingSavingsTarget)
        assertEquals(RunwayHealthState.EATING_SAVINGS, eating.health)

        val payday = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(mk("1", 720_000L, "2026-10-04")),
            todayDateKey = "2026-10-11"
        )
        assertTrue(payday.isPaydayReached)
        assertEquals(280_000L, payday.actualSaved)
        assertEquals(RunwayHealthState.PAYDAY, payday.health)
    }

    private fun loadEmailFixture(name: String): RawEmailInput {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/emails/$name")) {
            "Missing fixture: $name"
        }
        val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val normalized = raw.replace("\r\n", "\n")
        val splitIdx = normalized.indexOf("\n\n")
        require(splitIdx >= 0) { "Invalid EML fixture: $name" }
        val headersBlock = normalized.substring(0, splitIdx)
        val htmlBody = normalized.substring(splitIdx + 2)
        val headers = mutableMapOf<String, String>()
        for (line in headersBlock.lines()) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }
        val fromHeader = headers["from"].orEmpty()
        val fromAddr = Regex("<([^>]+)>").find(fromHeader)?.groupValues?.getOrNull(1) ?: fromHeader
        val subject = headers["subject"]?.let { IdrAndWib.decodeHtmlEntities(it) }
        return RawEmailInput(
            id = "fixture-$name",
            messageId = headers["message-id"] ?: "<$name@test>",
            fromAddress = fromAddr.lowercase(),
            toAddress = headers["to"] ?: "user@example.com",
            subject = subject,
            emailDate = headers["date"],
            textBody = null,
            htmlBody = htmlBody,
            receivedAt = "2026-10-30T05:00:00.000Z"
        )
    }

    @Test
    fun parsesBankJagoEmailFixturesEn() {
        val qrisEmail = loadEmailFixture("jago_qris-payment.eml")
        assertTrue(BankJagoHandler.matchesEmail(qrisEmail))
        assertNotNull(HandlerRegistry.findForEmail(qrisEmail))
        val qrisRes = BankJagoHandler.parseEmail(qrisEmail)
        assertTrue(qrisRes is HandlerParseResult.Parsed)
        val qrisSig = (qrisRes as HandlerParseResult.Parsed).signal
        assertEquals(EvidenceChannel.EMAIL, qrisSig.channel)
        assertEquals(TransactionDirection.OUT, qrisSig.direction)
        assertEquals(TransactionKind.EXPENSE, qrisSig.kind)
        assertEquals(3000L, qrisSig.amount)
        assertEquals("PRATAMA Photocopy & Print", qrisSig.merchant)
        assertEquals("339907724", qrisSig.externalTxId)
        assertEquals("500000000001", qrisSig.sourcePocket)
        assertEquals("2026-10-30T01:16:00.000Z", qrisSig.occurredAt)

        val pocketEmail = loadEmailFixture("jago_pocket-transfer.eml")
        val pocketRes = BankJagoHandler.parseEmail(pocketEmail)
        assertTrue(pocketRes is HandlerParseResult.Parsed)
        val pocketSig = (pocketRes as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, pocketSig.kind)
        assertEquals(100_000L, pocketSig.amount)
        assertEquals("Main Pocket → GoPay Tabungan", pocketSig.merchant)
        assertEquals("Main Pocket", pocketSig.sourcePocket)
        assertEquals("GoPay Tabungan", pocketSig.destinationPocket)

        val incomingEmail = loadEmailFixture("jago_incoming-transfer.eml")
        val incomingRes = BankJagoHandler.parseEmail(incomingEmail)
        assertTrue(incomingRes is HandlerParseResult.Parsed)
        val incomingSig = (incomingRes as HandlerParseResult.Parsed).signal
        assertEquals(TransactionDirection.IN, incomingSig.direction)
        assertEquals(TransactionKind.INCOME, incomingSig.kind)
        assertEquals(250_000L, incomingSig.amount)
        assertEquals("GoPay", incomingSig.merchant)
    }

    @Test
    fun parsesIndonesianBankJagoEmailsAndFailedStatus() {
        val selfTransfer = RawEmailInput(
            id = "id-1",
            messageId = "<id-1@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Pembayaran berhasil",
            htmlBody = """
                <p>Halo JOHN DOE,</p>
                <table>
                  <tr><td><p class="transfer-table-title">Dari</p></td><td><p class="transfer-table-content">Kantong Utama</p></td></tr>
                  <tr><td><p class="transfer-table-title">Ke</p></td><td><p class="transfer-table-content">John Doe</p></td></tr>
                  <tr><td><p class="transfer-table-title">Jumlah</p></td><td><p class="transfer-table-content">Rp 50.000</p></td></tr>
                  <tr><td><p class="transfer-table-title">Status Transaksi</p></td><td><p class="transfer-table-content">Berhasil</p></td></tr>
                  <tr><td><p class="transfer-table-title">Tanggal Transaksi</p></td><td><p class="transfer-table-content">30 Oktober 2026, 09.15 WIB</p></td></tr>
                </table>
            """.trimIndent(),
            receivedAt = "2026-10-30T02:20:00.000Z"
        )
        val selfRes = BankJagoHandler.parseEmail(selfTransfer) as HandlerParseResult.Parsed
        assertEquals(TransactionKind.TRANSFER, selfRes.signal.kind)
        assertEquals(50_000L, selfRes.signal.amount)
        assertEquals("2026-10-30T02:15:00.000Z", selfRes.signal.occurredAt)

        val failed = selfTransfer.copy(
            id = "id-2",
            htmlBody = selfTransfer.htmlBody!!.replace("Berhasil", "Gagal")
        )
        assertTrue(BankJagoHandler.parseEmail(failed) is HandlerParseResult.Ignored)

        val movedId = RawEmailInput(
            id = "id-3",
            messageId = "<id-3@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Uang dipindahkan",
            textBody = "Halo JOHN DOE, Rp 75.000 berhasil dipindahkan dari Kantong Utama ke Kantong Jajan.",
            receivedAt = "2026-10-30T03:00:00.000Z"
        )
        val movedRes = BankJagoHandler.parseEmail(movedId) as HandlerParseResult.Parsed
        assertEquals(TransactionKind.TRANSFER, movedRes.signal.kind)
        assertEquals(75_000L, movedRes.signal.amount)
        assertEquals("Utama → Jajan", movedRes.signal.merchant)

        val incomingId = RawEmailInput(
            id = "id-4",
            messageId = "<id-4@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Kamu menerima sejumlah uang dari Alice",
            textBody = "Halo JOHN DOE, kamu berhasil menerima Rp 120.000 dari akun Alice.",
            receivedAt = "2026-10-30T04:00:00.000Z"
        )
        val incRes = BankJagoHandler.parseEmail(incomingId) as HandlerParseResult.Parsed
        assertEquals(TransactionKind.INCOME, incRes.signal.kind)
        assertEquals(TransactionDirection.IN, incRes.signal.direction)
        assertEquals(120_000L, incRes.signal.amount)
        assertEquals("Alice", incRes.signal.merchant)
    }

    @Test
    fun extractsGmailForwardingVerificationEnAndId() {
        val en = RawEmailInput(
            id = "g-1",
            messageId = "<g-1@google.com>",
            fromAddress = "forwarding-noreply@google.com",
            toAddress = "receipts+abcd@finci.web.id",
            subject = "Gmail Forwarding Confirmation (#987654321)",
            textBody = "alice@example.com has requested to automatically forward mail to your email address receipts+abcd@finci.web.id.\nConfirmation code: 987654321\nhttps://mail-settings.google.com/mail/vf-abc123",
            receivedAt = "2026-10-30T04:00:00.000Z"
        )
        val enInfo = GmailForwardingHelper.extractGmailForwardingVerification(en)
        assertNotNull(enInfo)
        assertEquals("alice@example.com", enInfo?.requestingEmail)
        assertEquals("receipts+abcd@finci.web.id", enInfo?.destinationEmail)
        assertEquals("987654321", enInfo?.confirmationCode)
        assertEquals("https://mail-settings.google.com/mail/vf-abc123", enInfo?.confirmationUrl)

        val id = RawEmailInput(
            id = "g-2",
            messageId = "<g-2@google.com>",
            fromAddress = "forwarding-noreply@google.com",
            toAddress = "receipts+abcd@finci.web.id",
            subject = "Konfirmasi Penerusan Gmail (#11223344)",
            textBody = "alice@example.com telah meminta untuk meneruskan email ke alamat email Anda receipts+abcd@finci.web.id. Kode konfirmasi: 11223344",
            receivedAt = "2026-10-30T04:00:00.000Z"
        )
        val idInfo = GmailForwardingHelper.extractGmailForwardingVerification(id)
        assertNotNull(idInfo)
        assertEquals("alice@example.com", idInfo?.requestingEmail)
        assertEquals("11223344", idInfo?.confirmationCode)
        assertEquals("from:(noreply@jago.com)", GmailForwardingHelper.buildGmailFilterSearchQuery(listOf("noreply@jago.com")))
    }

    @Test
    fun checksHandlerChannelCapabilitiesAndOperationalStatus() {
        assertEquals(
            setOf(InputChannel.ANDROID_NOTIFICATION, InputChannel.EMAIL),
            BankJagoHandler.supportedChannels
        )
        assertFalse(HandlerRegistry.isOperational(BankJagoHandler, emptySet()))
        assertTrue(HandlerRegistry.isOperational(BankJagoHandler, setOf(InputChannel.ANDROID_NOTIFICATION)))
        assertTrue(HandlerRegistry.isOperational(BankJagoHandler, setOf(InputChannel.EMAIL)))

        assertEquals(
            listOf("noreply@jago.com"),
            HandlerRegistry.allEmailSendersFor(setOf("bank-jago"))
        )
        assertTrue(HandlerRegistry.allEmailSendersFor(emptySet()).isEmpty())

        val notifOnly = object : SpendHandler {
            override val id = "notif-only"
            override val name = "Notif Only"
            override val description = "Synthetic"
            override val supportedChannels = setOf(InputChannel.ANDROID_NOTIFICATION)
        }
        assertTrue(HandlerRegistry.isOperational(notifOnly, setOf(InputChannel.ANDROID_NOTIFICATION)))
        assertFalse(HandlerRegistry.isOperational(notifOnly, setOf(InputChannel.EMAIL)))
        assertFalse(
            notifOnly.matchesEmail(
                RawEmailInput("1", "<1@test>", "a@example.com", toAddress = "b@example.com", receivedAt = "2026-10-30T00:00:00.000Z")
            )
        )

        val emailOnly = object : SpendHandler {
            override val id = "email-only"
            override val name = "Email Only"
            override val description = "Synthetic"
            override val supportedChannels = setOf(InputChannel.EMAIL)
        }
        assertTrue(HandlerRegistry.isOperational(emailOnly, setOf(InputChannel.EMAIL)))
        assertFalse(HandlerRegistry.isOperational(emailOnly, setOf(InputChannel.ANDROID_NOTIFICATION)))
        assertFalse(
            emailOnly.matchesNotification(
                RawNotificationInput("1", "com.example", "T", "B", postedAt = "2026-10-30T00:00:00.000Z")
            )
        )
    }

    @Test
    fun buildsGmailFilterXmlAndDetectsFilterDrift() {
        val xml = GmailForwardingHelper.buildGmailFilterXml(
            senderAddresses = listOf("NoReply@Jago.com", "bca@bca.co.id", "noreply@jago.com"),
            forwardTo = "receipts+a&b@finci.web.id",
            updatedAt = "2026-10-30T00:00:00.000Z"
        )
        assertTrue(xml.contains("""xmlns:apps="http://schemas.google.com/apps/2006""""))
        assertTrue(xml.contains("""<apps:property name="from" value="noreply@jago.com OR bca@bca.co.id"/>"""))
        assertTrue(xml.contains("""<apps:property name="forwardTo" value="receipts+a&amp;b@finci.web.id"/>"""))
        assertTrue(xml.contains("""<apps:property name="shouldNeverSpam" value="true"/>"""))

        val base = PairedInboxState(
            workerBaseUrl = "https://finci.web.id",
            inboxId = "id-1",
            aliasEmail = "receipts+abcd@finci.web.id",
            lastSyncIso = null,
            gmailFilterQuery = "from:(noreply@jago.com)",
            gmailFilterSenders = listOf("noreply@jago.com"),
            ackedGmailFilterSignature = null,
            lastVerificationCode = null,
            hasToken = true,
            relayEnabled = true
        )
        assertFalse(base.isGmailFilterOutdated)

        val acked = base.copy(ackedGmailFilterSignature = base.currentGmailFilterSignature)
        assertFalse(acked.isGmailFilterOutdated)

        val sendersChanged = acked.copy(
            gmailFilterQuery = "from:(noreply@jago.com OR bca@bca.co.id)",
            gmailFilterSenders = listOf("noreply@jago.com", "bca@bca.co.id")
        )
        assertTrue(sendersChanged.isGmailFilterOutdated)

        val aliasChanged = acked.copy(aliasEmail = "receipts+efgh@finci.web.id")
        assertTrue(aliasChanged.isGmailFilterOutdated)

        val paused = sendersChanged.copy(relayEnabled = false)
        assertFalse(paused.isGmailFilterOutdated)
    }
}
