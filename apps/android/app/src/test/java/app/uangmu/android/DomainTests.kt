package app.uangmu.android

import app.uangmu.android.data.PairedInboxState
import app.uangmu.android.domain.BankJagoHandler
import app.uangmu.android.domain.ClaimsCodec
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.DiagnosticLogEntry
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryProjector
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.EvidenceClaims
import app.uangmu.android.domain.FieldClaim
import app.uangmu.android.domain.FieldPriority
import app.uangmu.android.domain.GmailForwardingHelper
import app.uangmu.android.domain.GoPayHandler
import app.uangmu.android.domain.HandlerParseResult
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.HandlerRole
import app.uangmu.android.domain.HandlerSignalLog
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.InlineMathEvaluator
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.ListenerDiagnostics
import app.uangmu.android.domain.ListenerHealthSnapshot
import app.uangmu.android.domain.LogExporter
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.RawEmailInput
import app.uangmu.android.domain.RawNotificationInput
import app.uangmu.android.domain.ReceivableMatcher
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwayHealthState
import app.uangmu.android.domain.SignalReparseOutcome
import app.uangmu.android.domain.SignalReparser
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
    fun parsesBankJagoViaPartnerNotificationArchetype() {
        val postedAt = "2026-10-30T05:00:00.000Z"

        // 1. EN screenshot format
        val enVia = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-1",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp33.300 via GoPay. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(enVia is HandlerParseResult.Parsed)
        val enViaSig = (enVia as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, enViaSig.kind)
        assertEquals(TransactionDirection.OUT, enViaSig.direction)
        assertEquals(33300L, enViaSig.amount)
        assertEquals("GoPay", enViaSig.merchant)

        // 2. Second EN amount in bigText
        val enBigText = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-2",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction...",
                bigText = "You've made a transaction of Rp85.490 via GoPay. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(enBigText is HandlerParseResult.Parsed)
        val enBigSig = (enBigText as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, enBigSig.kind)
        assertEquals(85490L, enBigSig.amount)
        assertEquals("GoPay", enBigSig.merchant)

        // 3. ID variants
        val idVia1 = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-3",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "Kamu telah melakukan transaksi sebesar Rp33.300 via GoPay. Butuh bantuan? Hubungi Tanya Jago di 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(idVia1 is HandlerParseResult.Parsed)
        val idVia1Sig = (idVia1 as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, idVia1Sig.kind)
        assertEquals(33300L, idVia1Sig.amount)
        assertEquals("GoPay", idVia1Sig.merchant)

        val idVia2 = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-4",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "Transaksi sebesar Rp42.500 melalui GoPay berhasil.",
                postedAt = postedAt
            )
        )
        assertTrue(idVia2 is HandlerParseResult.Parsed)
        val idVia2Sig = (idVia2 as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, idVia2Sig.kind)
        assertEquals(42500L, idVia2Sig.amount)
        assertEquals("GoPay", idVia2Sig.merchant)

        // 4. Optional source pocket clause
        val withPocket = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-5",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp 20.000 from Main Pocket via GoPay.",
                postedAt = postedAt
            )
        )
        assertTrue(withPocket is HandlerParseResult.Parsed)
        val withPocketSig = (withPocket as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, withPocketSig.kind)
        assertEquals(20000L, withPocketSig.amount)
        assertEquals("GoPay", withPocketSig.merchant)

        // 5. Top-up regression check
        val topUp = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-6",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You have paid Rp 100.000 to GoPay. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(topUp is HandlerParseResult.Parsed)
        val topUpSig = (topUp as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, topUpSig.kind)
        assertEquals(100000L, topUpSig.amount)
        assertEquals("GoPay", topUpSig.merchant)

        // 6. "at" merchant phrasing and timestamp rejection
        val atMerchant = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-7",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp 50.000 at INDOMARET. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(atMerchant is HandlerParseResult.Parsed)
        val atMerchantSig = (atMerchant as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, atMerchantSig.kind)
        assertEquals(50000L, atMerchantSig.amount)
        assertEquals("INDOMARET", atMerchantSig.merchant)

        val atTime = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-8",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You paid Rp 25.000 at 14:30.",
                postedAt = postedAt
            )
        )
        assertTrue(atTime is HandlerParseResult.Unparsed)

        // 7. Standard paid-to phrasing with Jago footer
        val paidTo = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-9",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You have paid Rp 6.000 to Warung Sembako. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(paidTo is HandlerParseResult.Parsed)
        val paidToSig = (paidTo as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, paidToSig.kind)
        assertEquals(6000L, paidToSig.amount)
        assertEquals("Warung Sembako", paidToSig.merchant)
        assertEquals("bank_jago.notif.paid_to_en", paidToSig.archetypeId)
        assertEquals(FieldPriority.NOTIF_FACT, paidToSig.claims.what?.priority)
        assertEquals("bank_jago.notif.via_partner_en", enViaSig.archetypeId)
        assertEquals(FieldPriority.RAIL_FALLBACK, enViaSig.claims.what?.priority)
        assertEquals("GoPay", enViaSig.claims.paymentRail?.value)
        assertEquals(FieldPriority.NOTIF_FACT, enViaSig.claims.paymentRail?.priority)
    }

    @Test
    fun rejectsLooseSubstringFalsePositivesAndPreservesEmailClaims() {
        val postedAt = "2026-10-30T05:00:00.000Z"

        val promoTo = BankJagoHandler.parseNotification(
            RawNotificationInput("fp-1", "com.jago.digitalBanking", "Jago", "Promo cashback Rp 50.000 to claim now.", postedAt = postedAt)
        )
        assertTrue(promoTo is HandlerParseResult.Ignored)

        val bonusReceived = BankJagoHandler.parseNotification(
            RawNotificationInput("fp-2", "com.jago.digitalBanking", "Jago", "Bonus Rp 10.000 received soon if you invite.", postedAt = postedAt)
        )
        assertTrue(bonusReceived is HandlerParseResult.Ignored)

        val shorthandPromo = BankJagoHandler.parseNotification(
            RawNotificationInput(
                "fp-3",
                "com.jago.digitalBanking",
                "Want shopping discounts abroad?",
                "Tap to get up to a Rp500K bonus to spend overseas",
                postedAt = postedAt
            )
        )
        assertTrue(shorthandPromo is HandlerParseResult.Ignored)

        val legitBonusMerchant = BankJagoHandler.parseNotification(
            RawNotificationInput(
                "fp-4",
                "com.jago.digitalBanking",
                "Jago",
                "You have paid Rp 15.000 to Toko Bonus.",
                postedAt = postedAt
            )
        )
        assertTrue(legitBonusMerchant is HandlerParseResult.Parsed)
        val legitSig = (legitBonusMerchant as HandlerParseResult.Parsed).signal
        assertEquals(15_000L, legitSig.amount)
        assertEquals("Toko Bonus", legitSig.merchant)

        val qrisEmail = loadEmailFixture("jago_qris-payment.eml")
        val qrisSig = (BankJagoHandler.parseEmail(qrisEmail) as HandlerParseResult.Parsed).signal
        assertEquals("bank_jago.email.tx_summary", qrisSig.archetypeId)
        assertEquals("9360000000000000088", qrisSig.claims.merchantPan?.value)
        assertEquals("339907724", qrisSig.claims.terminalId?.value)
        assertEquals("DANA", qrisSig.claims.acquirer?.value)
        assertEquals("Kab. Bandung", qrisSig.claims.merchantLocation?.value)
        assertEquals(0L, qrisSig.claims.tipAmount?.value)
        assertEquals(FieldPriority.BANK_RECEIPT_FACT, qrisSig.claims.amount?.priority)
    }

    @Test
    fun encodesDecodesClaimsAndProjectsByFieldPriority() {
        val original = EvidenceClaims(
            amount = FieldClaim(80_000L, FieldPriority.BANK_RECEIPT_FACT),
            occurredAt = FieldClaim("2026-10-30T05:00:00.000Z", FieldPriority.BANK_RECEIPT_FACT),
            what = FieldClaim("GoFood \"Ayam\"\\Bensu\nPedas", FieldPriority.USER_EXPLICIT),
            paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
            sourcePocket = FieldClaim("500000000001", FieldPriority.BANK_RECEIPT_FACT),
            merchantPan = FieldClaim("9360000000000000088", FieldPriority.BANK_RECEIPT_FACT),
            tipAmount = FieldClaim(2_000L, FieldPriority.BANK_RECEIPT_FACT),
            note = FieldClaim("Traktir bareng", FieldPriority.USER_EXPLICIT)
        )
        val encoded = ClaimsCodec.encode(original)
        val decoded = ClaimsCodec.decode(encoded)
        assertEquals(original, decoded)
        assertTrue(ClaimsCodec.decode("not json").isEmpty())

        val base = mkEntry("p1", 80_000L, "2026-10-30")
        val notifEv = EntryEvidence(
            id = "ev-notif",
            entryId = "p1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            externalTxId = null,
            amount = 80_000L,
            merchant = "GoPay",
            occurredAt = "2026-10-30T05:00:00.000Z",
            rawSummary = "notif",
            rawPayload = "{}",
            createdAt = "2026-10-30T05:00:00.000Z",
            archetypeId = "bank_jago.notif.via_partner_en",
            claims = EvidenceClaims(
                amount = FieldClaim(80_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                occurredAt = FieldClaim("2026-10-30T05:00:00.000Z", FieldPriority.NOTIF_TIMESTAMP),
                what = FieldClaim("GoPay", FieldPriority.RAIL_FALLBACK),
                paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT)
            )
        )
        val afterNotif = EntryProjector.project(base, listOf(notifEv))
        assertTrue(afterNotif.needsContext)
        assertEquals("GoPay", afterNotif.merchant)
        assertEquals("GoPay", afterNotif.paymentRail)

        val receiptEv = EntryEvidence(
            id = "ev-receipt",
            entryId = "p1",
            handlerId = "gojek",
            channel = EvidenceChannel.EMAIL,
            externalTxId = null,
            amount = 78_000L,
            merchant = "GoFood · Ayam Geprek Bensu",
            occurredAt = "2026-10-30T05:01:00.000Z",
            rawSummary = "receipt",
            rawPayload = "{}",
            createdAt = "2026-10-30T05:01:00.000Z",
            archetypeId = "gojek.email.gofood_receipt",
            claims = EvidenceClaims(
                amount = FieldClaim(78_000L, FieldPriority.RECEIPT_ESTIMATE),
                what = FieldClaim("GoFood · Ayam Geprek Bensu", FieldPriority.RECEIPT_CONTEXT)
            )
        )
        val afterReceipt = EntryProjector.project(base, listOf(notifEv, receiptEv))
        assertFalse(afterReceipt.needsContext)
        assertEquals(80_000L, afterReceipt.amount) // bank notif (80) beats receipt estimate (50)
        assertEquals("GoFood · Ayam Geprek Bensu", afterReceipt.merchant) // receipt (85) beats rail fallback (10)

        // Sparse manual fortification only claims `what`
        val manualEv = EntryEvidence(
            id = "ev-manual",
            entryId = "p1",
            handlerId = "manual",
            channel = EvidenceChannel.MANUAL,
            externalTxId = null,
            amount = 80_000L,
            merchant = "Makan siang bareng",
            occurredAt = "2026-10-30T05:05:00.000Z",
            rawSummary = "manual",
            rawPayload = "{}",
            createdAt = "2026-10-30T05:05:00.000Z",
            archetypeId = "manual.fortification",
            claims = EvidenceClaims(
                what = FieldClaim("Makan siang bareng", FieldPriority.USER_EXPLICIT)
            )
        )
        val bankEmailEv = EntryEvidence(
            id = "ev-email",
            entryId = "p1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL,
            externalTxId = "TX-99",
            amount = 80_000L,
            merchant = "GoPay",
            occurredAt = "2026-10-30T04:59:00.000Z",
            rawSummary = "bank email",
            rawPayload = "{}",
            createdAt = "2026-10-30T07:00:00.000Z",
            archetypeId = "bank_jago.email.tx_summary",
            claims = EvidenceClaims(
                amount = FieldClaim(80_000L, FieldPriority.BANK_RECEIPT_FACT),
                occurredAt = FieldClaim("2026-10-30T04:59:00.000Z", FieldPriority.BANK_RECEIPT_FACT),
                what = FieldClaim("GoPay", FieldPriority.RAIL_FALLBACK),
                sourcePocket = FieldClaim("500000000001", FieldPriority.BANK_RECEIPT_FACT),
                externalTxId = FieldClaim("TX-99", FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val projectedAll = EntryProjector.project(base, listOf(notifEv, receiptEv, manualEv, bankEmailEv))
        assertEquals("Makan siang bareng", projectedAll.merchant)
        assertEquals("TX-99", projectedAll.externalTxId)
        assertEquals("500000000001", projectedAll.sourcePocket)
        assertEquals("2026-10-30T04:59:00.000Z", projectedAll.occurredAt)

        // Unmerging manualEv restores receiptEv's merchant cleanly
        val afterUnmerge = EntryProjector.project(base, listOf(notifEv, receiptEv, bankEmailEv))
        assertEquals("GoFood · Ayam Geprek Bensu", afterUnmerge.merchant)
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
    fun reconcilesCrossHandlerModesAndTightWordBoundaries() {
        // Word-boundary check: "dana" must NOT match "perdana", while prefixes & full words do
        assertFalse(Reconciler.merchantsMatch("dana", "perdana"))
        assertTrue(Reconciler.merchantsMatch("Kopi Kenangan", "KOPI KENANGAN RUKO"))
        assertTrue(Reconciler.merchantsMatch("Warung Sembako Madur", "Warung Sembako Madura"))

        val jagoNotifEv = EntryEvidence(
            id = "jago-ev-1",
            entryId = "gf1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            externalTxId = null,
            amount = 80_000L,
            merchant = "GoPay",
            occurredAt = "2026-10-30T05:00:00.000Z",
            rawSummary = "Jago via GoPay",
            rawPayload = "{}",
            createdAt = "2026-10-30T05:00:00.000Z",
            archetypeId = "bank_jago.notif.via_partner_en",
            claims = EvidenceClaims(
                amount = FieldClaim(80_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                occurredAt = FieldClaim("2026-10-30T05:00:00.000Z", FieldPriority.NOTIF_TIMESTAMP),
                what = FieldClaim("GoPay", FieldPriority.RAIL_FALLBACK),
                paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                merchantPan = FieldClaim("9360000000000000088", FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val jagoEntry = EntryProjector.project(mkEntry("gf1", 80_000L, "2026-10-30"), listOf(jagoNotifEv))

        // Mode A: merchantPan match
        val sameHandlerPan = ParsedSignal(
            handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL,
            amount = 80_000L,
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            merchant = "Completely Different Alias",
            occurredAt = "2026-10-30T08:00:00.000Z",
            rawSummary = "email",
            rawPayload = "{}",
            claims = EvidenceClaims(merchantPan = FieldClaim("9360000000000000088", FieldPriority.BANK_RECEIPT_FACT))
        )
        assertEquals("merchant_pan", Reconciler.findMatchingEntry("c1", sameHandlerPan, listOf(jagoEntry))?.reason)

        // Mode B: Linked-rail GoPay notification within 10 min matches; > 10 min rejected
        val gopayClose = ParsedSignal(
            handlerId = "gopay",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            amount = 80_000L,
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            merchant = "GoFood · Ayam Geprek Bensu",
            occurredAt = "2026-10-30T05:00:05.000Z",
            rawSummary = "GoPay",
            rawPayload = "{}",
            claims = EvidenceClaims(
                amount = FieldClaim(80_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                what = FieldClaim("GoFood · Ayam Geprek Bensu", FieldPriority.RECEIPT_CONTEXT)
            )
        )
        val modeB = Reconciler.findMatchingEntry(
            "c1", gopayClose, listOf(jagoEntry),
            incomingRole = HandlerRole.PRIMARY_ACCOUNT,
            incomingPartnerAliases = setOf("gopay", "gojek")
        )
        assertEquals("linked_rail_pair", modeB?.reason)
        assertEquals("gf1", modeB?.entry?.id)

        val gopayLate = gopayClose.copy(occurredAt = "2026-10-30T05:25:00.000Z")
        assertNull(
            Reconciler.findMatchingEntry(
                "c1", gopayLate, listOf(jagoEntry),
                incomingRole = HandlerRole.PRIMARY_ACCOUNT,
                incomingPartnerAliases = setOf("gopay", "gojek")
            )
        )

        // Mode C: Enrichment-only Gojek receipt with bounded fee/voucher tolerance
        val gojekReceipt = ParsedSignal(
            handlerId = "gojek",
            channel = EvidenceChannel.EMAIL,
            amount = 78_000L,
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            merchant = "GoFood · Ayam Geprek Bensu",
            occurredAt = "2026-10-30T05:02:00.000Z",
            rawSummary = "GoFood receipt",
            rawPayload = "{}",
            archetypeId = "gojek.email.gofood_receipt",
            claims = EvidenceClaims(
                amount = FieldClaim(78_000L, FieldPriority.RECEIPT_ESTIMATE),
                what = FieldClaim("GoFood · Ayam Geprek Bensu", FieldPriority.RECEIPT_CONTEXT)
            )
        )
        val modeC = Reconciler.findMatchingEntry(
            "c1", gojekReceipt, listOf(jagoEntry),
            incomingRole = HandlerRole.ENRICHMENT_ONLY,
            incomingPartnerAliases = setOf("gopay", "gojek")
        )
        assertEquals("enrichment_receipt", modeC?.reason)

        // Mode D: Manual-first binds only when unambiguous single candidate exists
        val manualEv1 = EntryEvidence(
            id = "m-ev-1", entryId = "m1", handlerId = "manual", channel = EvidenceChannel.MANUAL,
            externalTxId = null, amount = 25_000L, merchant = "Nasi Padang",
            occurredAt = "2026-10-30T05:00:00.000Z", rawSummary = "m", rawPayload = "{}",
            createdAt = "2026-10-30T05:00:00.000Z"
        )
        val manualEntry1 = mkEntry("m1", 25_000L, "2026-10-30").copy(handlerId = "manual", evidences = listOf(manualEv1))
        val bankLater = ParsedSignal(
            handlerId = "bank-jago", channel = EvidenceChannel.ANDROID_NOTIFICATION,
            amount = 25_000L, direction = TransactionDirection.OUT, kind = TransactionKind.EXPENSE,
            merchant = "Warung Padang", occurredAt = "2026-10-30T05:05:00.000Z",
            rawSummary = "b", rawPayload = "{}"
        )
        assertEquals("manual_first_bind", Reconciler.findMatchingEntry("c1", bankLater, listOf(manualEntry1))?.reason)

        val manualEv2 = manualEv1.copy(id = "m-ev-2", entryId = "m2")
        val manualEntry2 = manualEntry1.copy(id = "m2", evidences = listOf(manualEv2))
        assertNull(Reconciler.findMatchingEntry("c1", bankLater, listOf(manualEntry1, manualEntry2)))
    }

    private fun mkEntry(
        id: String,
        amount: Long,
        date: String,
        time: String = "05:00:00.000Z",
        kind: TransactionKind = TransactionKind.EXPENSE,
        status: EntryStatus = EntryStatus.ACTIVE
    ) = SpendingEntry(
        id = id,
        cycleId = "c1",
        handlerId = "bank-jago",
        direction = TransactionDirection.OUT,
        kind = kind,
        status = status,
        amount = amount,
        merchant = "M-$id",
        occurredAt = "${date}T$time",
        occurredDateKey = date,
        externalTxId = null,
        userEdited = false,
        note = null,
        createdAt = "${date}T$time",
        updatedAt = "${date}T$time"
    )

    @Test
    fun computesDerivedSavingsTargetAndClampsOverBudget() {
        assertEquals(200_000L, RunwayEngine.computeDerivedSavingsTarget(1_000_000L, 80_000L, 10))
        assertEquals(0L, RunwayEngine.computeDerivedSavingsTarget(1_000_000L, 120_000L, 10))
    }

    @Test
    fun optionA_underspendRollsOverIntoFutureDailyAllowance() {
        val cycle = CycleConfig(
            id = "c1",
            startDateKey = "2026-10-01",
            targetDateKey = "2026-10-11",
            totalFunds = 1_000_000L,
            dailyTarget = 80_000L,
            savingsTarget = 200_000L,
            isActive = true,
            createdAt = "2026-10-01T00:00:00.000Z",
            updatedAt = "2026-10-01T00:00:00.000Z"
        )
        val snap = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(mkEntry("1", 35_000L, "2026-10-01")),
            todayDateKey = "2026-10-02"
        )
        assertEquals(200_000L, snap.remainingSavingsTarget)
        assertEquals(0L, snap.eatingIntoSavings)
        // Day 1 saved 45_000 over 9 remaining days = +5_000/hari
        val day1 = snap.dailySummaries["2026-10-01"]!!
        assertEquals(45_000L, day1.underspendRollover)
        assertEquals(5_000L, day1.dailyPaceDelta)
        assertEquals(85_000L, day1.nextDayAllowance)
        // Day 2 starts with 85_000 allowance
        assertEquals(85_000L, snap.todayAllowance)
        assertEquals(85_000L, snap.safeToSpendToday)
        assertEquals(0L, snap.entryImpacts["1"]?.overspendPortion)
        assertEquals(RunwayHealthState.HEALTHY, snap.health)
    }

    @Test
    fun option2_overspendAbsorbsFromSavingsBeforeFutureAllowance() {
        val cycle = CycleConfig(
            id = "c1",
            startDateKey = "2026-10-01",
            targetDateKey = "2026-10-11",
            totalFunds = 1_000_000L,
            dailyTarget = 80_000L,
            savingsTarget = 200_000L,
            isActive = true,
            createdAt = "2026-10-01T00:00:00.000Z",
            updatedAt = "2026-10-01T00:00:00.000Z"
        )
        val snap = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(
                mkEntry("1", 180_000L, "2026-10-01"),
                mkEntry("2", 500_000L, "2026-10-01", kind = TransactionKind.TRANSFER),
                mkEntry("3", 300_000L, "2026-10-01", kind = TransactionKind.INCOME),
                mkEntry("4", 999_000L, "2026-10-01", status = EntryStatus.DISPUTED)
            ),
            todayDateKey = "2026-10-01"
        )
        assertEquals(800_000L, snap.spendablePool)
        assertEquals(80_000L, snap.dailyTarget)
        assertEquals(-100_000L, snap.safeToSpendToday)
        assertEquals(100_000L, snap.todayAbsorbedBySavings)
        assertEquals(0L, snap.todayFutureAllowanceHit)
        assertEquals(100_000L, snap.remainingSavingsTarget)
        // Tomorrow stays protected at 80_000/hari
        assertEquals(80_000L, snap.futureDailyPace)
        assertEquals(0L, snap.futureDailyDelta)
        assertEquals(RunwayHealthState.SMOOTHING, snap.health)

        val tx1Impact = snap.entryImpacts["1"]!!
        assertEquals(100_000L, tx1Impact.overspendPortion)
        assertEquals(100_000L, tx1Impact.absorbedBySavings)
        assertEquals(0L, tx1Impact.futureAllowanceHit)
        assertEquals(0L, tx1Impact.dailyAllowanceHit)
    }

    @Test
    fun partialCrossingTransactionAndSavingsExhaustionSpillover() {
        val cycle = CycleConfig(
            id = "c1",
            startDateKey = "2026-10-01",
            targetDateKey = "2026-10-06", // 5 days
            totalFunds = 500_000L,
            dailyTarget = 90_000L, // spendable 450_000, savings 50_000
            savingsTarget = 50_000L,
            isActive = true,
            createdAt = "2026-10-01T00:00:00.000Z",
            updatedAt = "2026-10-01T00:00:00.000Z"
        )
        // Day 1 allowance = 90_000, savings = 50_000, daysAfterDay = 4
        // Tx1 = 60_000 -> within allowance (0 overspend)
        // Tx2 = 100_000 -> cumulative 160_000, overspendPortion = 70_000 (50_000 absorbed by savings, 20_000 hits future = 5_000/hari)
        // Tx3 = 20_000 -> cumulative 180_000, overspendPortion = 20_000 (0 savings left, 20_000 hits future = 5_000/hari)
        val snap = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(
                mkEntry("tx1", 60_000L, "2026-10-01", "01:00:00.000Z"),
                mkEntry("tx2", 100_000L, "2026-10-01", "02:00:00.000Z"),
                mkEntry("tx3", 20_000L, "2026-10-01", "03:00:00.000Z")
            ),
            todayDateKey = "2026-10-01"
        )
        val i1 = snap.entryImpacts["tx1"]!!
        assertEquals(0L, i1.overspendPortion)

        val i2 = snap.entryImpacts["tx2"]!!
        assertEquals(70_000L, i2.overspendPortion)
        assertEquals(50_000L, i2.absorbedBySavings)
        assertEquals(20_000L, i2.futureAllowanceHit)
        assertEquals(5_000L, i2.dailyAllowanceHit)

        val i3 = snap.entryImpacts["tx3"]!!
        assertEquals(20_000L, i3.overspendPortion)
        assertEquals(0L, i3.absorbedBySavings)
        assertEquals(20_000L, i3.futureAllowanceHit)
        assertEquals(5_000L, i3.dailyAllowanceHit)

        assertEquals(0L, snap.remainingSavingsTarget)
        assertEquals(50_000L, snap.todayAbsorbedBySavings)
        assertEquals(40_000L, snap.todayFutureAllowanceHit)
        assertEquals(-10_000L, snap.dailySummaries["2026-10-01"]!!.dailyPaceDelta)
        assertEquals(80_000L, snap.futureDailyPace)
        assertEquals(RunwayHealthState.EATING_SAVINGS, snap.health)
    }

    @Test
    fun zeroSavingsTargetAndTargetDateReachedSummaries() {
        val cycle = CycleConfig(
            id = "c1",
            startDateKey = "2026-10-01",
            targetDateKey = "2026-10-06", // 5 days
            totalFunds = 250_000L,
            dailyTarget = 50_000L,
            savingsTarget = 0L,
            isActive = true,
            createdAt = "2026-10-01T00:00:00.000Z",
            updatedAt = "2026-10-01T00:00:00.000Z"
        )
        val day1Snap = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(mkEntry("a", 90_000L, "2026-10-01")),
            todayDateKey = "2026-10-01"
        )
        assertEquals(0L, day1Snap.todayAbsorbedBySavings)
        assertEquals(40_000L, day1Snap.todayFutureAllowanceHit)
        assertEquals(10_000L, day1Snap.entryImpacts["a"]!!.dailyAllowanceHit)
        assertEquals(40_000L, day1Snap.futureDailyPace)
        assertEquals(RunwayHealthState.EATING_SAVINGS, day1Snap.health)

        val reached = RunwayEngine.computeRunwaySnapshot(
            cycle,
            listOf(mkEntry("a", 200_000L, "2026-10-03")),
            todayDateKey = "2026-10-06"
        )
        assertTrue(reached.isTargetDateReached)
        assertEquals(50_000L, reached.actualSaved)
        assertEquals(RunwayHealthState.TARGET_REACHED, reached.health)
        assertNotNull(reached.dailySummaries["2026-10-05"])
        assertNotNull(reached.dailySummaries["2026-10-03"])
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

    @Test
    fun formatsListenerDiagnosticsAndThrottlingAndCatchupRules() {
        assertEquals("LOW_MEMORY", ListenerDiagnostics.formatExitReason(3))
        assertEquals("CRASH", ListenerDiagnostics.formatExitReason(4))
        assertEquals("ANR", ListenerDiagnostics.formatExitReason(6))
        assertEquals("EXCESSIVE_RESOURCE_USAGE", ListenerDiagnostics.formatExitReason(9))
        assertEquals("USER_REQUESTED", ListenerDiagnostics.formatExitReason(10))
        assertEquals("FREEZER", ListenerDiagnostics.formatExitReason(14))
        assertEquals("UNKNOWN(99)", ListenerDiagnostics.formatExitReason(99))

        assertEquals("error", ListenerDiagnostics.exitReasonLevel(3))
        assertEquals("error", ListenerDiagnostics.exitReasonLevel(4))
        assertEquals("error", ListenerDiagnostics.exitReasonLevel(6))
        assertEquals("error", ListenerDiagnostics.exitReasonLevel(9))
        assertEquals("warn", ListenerDiagnostics.exitReasonLevel(14))
        assertEquals("info", ListenerDiagnostics.exitReasonLevel(10))
        assertEquals("info", ListenerDiagnostics.exitReasonLevel(99))

        assertEquals("EXEMPTED", ListenerDiagnostics.formatStandbyBucket(5))
        assertEquals("ACTIVE", ListenerDiagnostics.formatStandbyBucket(10))
        assertEquals("WORKING_SET", ListenerDiagnostics.formatStandbyBucket(20))
        assertEquals("FREQUENT", ListenerDiagnostics.formatStandbyBucket(30))
        assertEquals("RARE", ListenerDiagnostics.formatStandbyBucket(40))
        assertEquals("RESTRICTED", ListenerDiagnostics.formatStandbyBucket(45))
        assertEquals("NEVER", ListenerDiagnostics.formatStandbyBucket(50))
        assertEquals("UNKNOWN(12)", ListenerDiagnostics.formatStandbyBucket(12))

        // Throttling rules
        assertFalse(ListenerDiagnostics.shouldThrottleRebind(0L, 10_000L, force = false))
        assertTrue(ListenerDiagnostics.shouldThrottleRebind(10_000L, 20_000L, force = false))
        assertFalse(ListenerDiagnostics.shouldThrottleRebind(10_000L, 25_000L, force = false))
        assertFalse(ListenerDiagnostics.shouldThrottleRebind(10_000L, 12_000L, force = true))

        // Catch-up rules
        assertFalse(ListenerDiagnostics.shouldCatchUpNotification(1000L, 0L, alreadyProcessed = false))
        assertFalse(ListenerDiagnostics.shouldCatchUpNotification(900L, 1000L, alreadyProcessed = false))
        assertFalse(ListenerDiagnostics.shouldCatchUpNotification(1500L, 1000L, alreadyProcessed = true))
        assertTrue(ListenerDiagnostics.shouldCatchUpNotification(1000L, 1000L, alreadyProcessed = false))
        assertTrue(ListenerDiagnostics.shouldCatchUpNotification(1500L, 1000L, alreadyProcessed = false))

        // Diagnostics report formatting
        val snapshot = ListenerHealthSnapshot(
            notificationAccessEnabled = true,
            listenerConnected = false,
            batteryOptimizationIgnored = false,
            standbyBucket = "RARE",
            deviceModel = "TestBrand TestPhone",
            sdkInt = 34,
            appVersion = "0.2.0 (2)",
            lastConnectedAt = "2026-10-30T01:00:00.000Z",
            lastDisconnectedAt = "2026-10-30T02:00:00.000Z",
            lastNotifReceivedAt = "2026-10-30T01:30:00.000Z",
            lastRebindRequestedAt = "2026-10-30T02:05:00.000Z",
            lastHealthCheckAt = "2026-10-30T02:15:00.000Z"
        )
        val logs = listOf(
            DiagnosticLogEntry(
                id = "d1",
                eventType = "PROCESS_EXIT",
                level = "error",
                message = "Proses sebelumnya berhenti: LOW_MEMORY",
                details = "importance=125",
                createdAt = "2026-10-30T02:01:00.000Z"
            )
        )
        val report = ListenerDiagnostics.formatDiagnosticsReport(snapshot, logs)
        assertTrue(report.contains("Uangmu Listener Diagnostics"))
        assertTrue(report.contains("Notification access: enabled"))
        assertTrue(report.contains("Listener connected: no"))
        assertTrue(report.contains("Battery opt ignored: no"))
        assertTrue(report.contains("Standby bucket: RARE"))
        assertTrue(report.contains("PROCESS_EXIT"))
        assertTrue(report.contains("importance=125"))
    }

    @Test
    fun splitsAndMatchesGroupNalanginAndRestoresRunwayOnRepayment() {
        // Equal split exact
        val (myExact, friendsExact) = ReceivableMatcher.computeEqualSplit(80_000L, 4)
        assertEquals(20_000L, myExact)
        assertEquals(listOf(20_000L, 20_000L, 20_000L), friendsExact)
        assertEquals(80_000L, myExact + friendsExact.sum())

        // Equal split with integer rounding remainder kept on user share
        val (myRem, friendsRem) = ReceivableMatcher.computeEqualSplit(100_000L, 3)
        assertEquals(33_334L, myRem)
        assertEquals(listOf(33_333L, 33_333L), friendsRem)
        assertEquals(100_000L, myRem + friendsRem.sum())

        val grouped = ReceivableRecord(
            id = "r-grp", cycleId = "c1", entryId = "gf1",
            counterparty = "GoFood · 3 teman", amountTotal = 60_000L, amountSettled = 0L,
            status = ReceivableStatus.ACTIVE, createdAt = "2026-10-01T05:00:00.000Z", updatedAt = "2026-10-01T05:00:00.000Z"
        )
        val friendBudi = ReceivableRecord(
            id = "r-budi", cycleId = "c1", entryId = "gf2",
            counterparty = "Budi", amountTotal = 20_000L, amountSettled = 0L,
            status = ReceivableStatus.ACTIVE, createdAt = "2026-10-01T05:01:00.000Z", updatedAt = "2026-10-01T05:01:00.000Z"
        )
        val matches = ReceivableMatcher.findCandidates(20_000L, listOf(grouped, friendBudi))
        assertEquals(2, matches.size)
        // Exact match ranks ahead of divisor hint
        assertEquals("r-budi", matches[0].receivable.id)
        assertTrue(matches[0].isExact)
        assertEquals("r-grp", matches[1].receivable.id)
        assertEquals(3, matches[1].divisorHint)

        // RunwayEngine conservation: Rp 80.000 fronted -> 20k repaid -> 20k repaid -> 20k forgiven (stays out)
        val cycle = CycleConfig(
            id = "c1", startDateKey = "2026-10-01", targetDateKey = "2026-10-11",
            totalFunds = 1_000_000L, dailyTarget = 80_000L, savingsTarget = 200_000L,
            isActive = true, createdAt = "2026-10-01T00:00:00.000Z", updatedAt = "2026-10-01T00:00:00.000Z"
        )
        val fronted = mkEntry("gf", 80_000L, "2026-10-01").copy(lentTotal = 60_000L, lentSettled = 0L, lentActive = 60_000L)
        val snap0 = RunwayEngine.computeRunwaySnapshot(cycle, listOf(fronted), todayDateKey = "2026-10-01")
        assertEquals(80_000L, snap0.totalSpent)

        val repaidTwo = fronted.copy(lentSettled = 40_000L, lentActive = 20_000L)
        val snap2 = RunwayEngine.computeRunwaySnapshot(cycle, listOf(repaidTwo), todayDateKey = "2026-10-01")
        assertEquals(40_000L, snap2.totalSpent)

        // Forgiving remaining 20k does NOT increase lentSettled, so spent stays 40k (20k meal + 20k Berbagi)
        val forgivenLast = fronted.copy(lentSettled = 40_000L, lentActive = 0L)
        val snap3 = RunwayEngine.computeRunwaySnapshot(cycle, listOf(forgivenLast), todayDateKey = "2026-10-01")
        assertEquals(40_000L, snap3.totalSpent)
    }

    @Test
    fun exportsDebugLogsAsValidJsonAndPlainText() {
        val health = ListenerHealthSnapshot(
            notificationAccessEnabled = true,
            listenerConnected = true,
            batteryOptimizationIgnored = true,
            standbyBucket = "EXEMPTED",
            deviceModel = "TestPhone",
            sdkInt = 35,
            appVersion = "0.2.0 (2)",
            lastConnectedAt = "2026-10-30T01:00:00.000Z",
            lastDisconnectedAt = null,
            lastNotifReceivedAt = "2026-10-30T02:00:00.000Z",
            lastRebindRequestedAt = null,
            lastHealthCheckAt = "2026-10-30T02:10:00.000Z"
        )
        val signal = HandlerSignalLog(
            id = "s1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Belum cocok \"arketipe\"\nbaris 2",
            rawSummary = "Jago — test\\slash",
            rawPayload = "{\"text\":\"hello\"}",
            linkedEntryId = null,
            occurredAt = "2026-10-30T02:00:00.000Z",
            createdAt = "2026-10-30T02:00:01.000Z"
        )
        val diag = DiagnosticLogEntry(
            id = "d1",
            eventType = "CONNECTED",
            level = "info",
            message = "Terhubung",
            details = "active=0",
            createdAt = "2026-10-30T01:00:00.000Z"
        )

        val json = LogExporter.buildDebugExportJson(health, listOf(signal), listOf(diag), "2026-10-30T03:00:00.000Z")
        assertTrue(json.contains("\"exportedAt\": \"2026-10-30T03:00:00.000Z\""))
        assertTrue(json.contains("\"reason\": \"Belum cocok \\\"arketipe\\\"\\nbaris 2\""))
        assertTrue(json.contains("\"rawSummary\": \"Jago — test\\\\slash\""))
        assertTrue(json.contains("\"rawPayload\": \"{\\\"text\\\":\\\"hello\\\"}\""))
        assertTrue(json.contains("\"standbyBucket\": \"EXEMPTED\""))

        val text = LogExporter.buildDebugExportText(health, listOf(signal), listOf(diag), "2026-10-30T03:00:00.000Z")
        assertTrue(text.contains("Uangmu Listener Diagnostics"))
        assertTrue(text.contains("Signal logs (1):"))
        assertTrue(text.contains("payload: {\"text\":\"hello\"}"))

        val emptyJson = LogExporter.buildDebugExportJson(health, emptyList(), emptyList(), "2026-10-30T03:00:00.000Z")
        assertTrue(emptyJson.contains("\"signalLogs\": []"))
        assertTrue(emptyJson.contains("\"diagnosticLogs\": []"))
    }

    @Test
    fun evaluatesInlineIdrMathExpressions() {
        assertEquals(25_000L, InlineMathEvaluator.evaluatePositiveIdr("25000"))
        assertFalse(InlineMathEvaluator.isMathExpression("25000"))

        assertEquals(24_500L, InlineMathEvaluator.evaluatePositiveIdr("22000 + 2500"))
        assertTrue(InlineMathEvaluator.isMathExpression("22000 + 2500"))
        assertEquals(22_000L, InlineMathEvaluator.evaluatePositiveIdr("25000 - 3000"))
        assertEquals(20_000L, InlineMathEvaluator.evaluatePositiveIdr("18000 + 8000/4"))
        assertEquals(36_000L, InlineMathEvaluator.evaluatePositiveIdr("(15000 + 3000) * 2"))
        assertEquals(30_000L, InlineMathEvaluator.evaluatePositiveIdr("15000 × 2"))
        assertEquals(20_000L, InlineMathEvaluator.evaluatePositiveIdr("80000 ÷ 4"))

        // Indonesian thousands separators and shorthand suffixes
        assertEquals(24_500L, InlineMathEvaluator.evaluatePositiveIdr("22.000 + 2.500"))
        assertEquals(1_000_000L, InlineMathEvaluator.evaluatePositiveIdr("1.250.000 - 250.000"))
        assertEquals(22_500L, InlineMathEvaluator.evaluatePositiveIdr("20k + 2.5k"))
        assertEquals(22_500L, InlineMathEvaluator.evaluatePositiveIdr("20rb + 2,5rb"))
        assertEquals(500_000L, InlineMathEvaluator.evaluatePositiveIdr("1,5jt / 3"))
        assertTrue(InlineMathEvaluator.isMathExpression("20k"))
        assertEquals(3_333L, InlineMathEvaluator.evaluatePositiveIdr("10000 / 3"))

        // Invalid / negative expressions
        assertNull(InlineMathEvaluator.evaluatePositiveIdr(""))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("10000 / 0"))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("20000 +"))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("(10000 + 5000"))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("abc"))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("5000 - 10000"))
        assertNull(InlineMathEvaluator.evaluatePositiveIdr("0"))
    }

    @Test
    fun exposesBankJagoHandlerArchetypeSpecs() {
        val specs = BankJagoHandler.archetypes
        assertTrue(specs.isNotEmpty())
        assertEquals(specs.size, specs.map { it.id }.toSet().size)
        assertTrue(specs.any { it.channel == InputChannel.ANDROID_NOTIFICATION })
        assertTrue(specs.any { it.channel == InputChannel.EMAIL })

        val viaPartner = specs.first { it.id == "bank_jago.notif.via_partner_en" }
        assertTrue(viaPartner.fieldPriorities.contains("what" to FieldPriority.RAIL_FALLBACK))
        assertTrue(viaPartner.fieldPriorities.contains("paymentRail" to FieldPriority.NOTIF_FACT))

        val txSummary = specs.first { it.id == "bank_jago.email.tx_summary" }
        assertTrue(txSummary.fieldPriorities.contains("amount" to FieldPriority.BANK_RECEIPT_FACT))
        assertTrue(txSummary.fieldPriorities.contains("merchantPan" to FieldPriority.BANK_RECEIPT_FACT))
    }

    @Test
    fun reparsesLegacyAndFullUnparsedSignals() {
        val postedAt = "2026-10-30T05:00:00.000Z"

        // 1. Legacy notification row without packageName/bigText
        val legacyNotif = HandlerSignalLog(
            id = "u1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Nominal ditemukan, namun nama merchant tidak dapat diekstrak",
            rawSummary = "Jago — You've made a transaction of Rp33.300 via GoPay.",
            rawPayload = """{"title":"Jago","text":"You've made a transaction of Rp33.300 via GoPay. Need help? Contact Tanya Jago at 1500 746."}""",
            linkedEntryId = null,
            occurredAt = postedAt,
            createdAt = postedAt
        )
        val legacyRes = SignalReparser.reparse(legacyNotif)
        assertTrue(legacyRes is SignalReparseOutcome.Parsed)
        val legacySig = (legacyRes as SignalReparseOutcome.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, legacySig.kind)
        assertEquals(33_300L, legacySig.amount)
        assertEquals("GoPay", legacySig.merchant)
        assertEquals("bank_jago.notif.via_partner_en", legacySig.archetypeId)

        // 2. Full encoded notification with bigText, quotes, and newlines
        val fullInput = RawNotificationInput(
            id = "n-full",
            packageName = "com.jago.digitalBanking",
            title = "Jago",
            text = "truncated...",
            bigText = "You've made a transaction of Rp85.490 via GoPay.\nNeed help? Contact Tanya Jago at 1500 746.",
            postedAt = postedAt
        )
        val fullLog = legacyNotif.copy(
            id = "u2",
            rawPayload = SignalReparser.encodeNotificationPayload(fullInput)
        )
        val fullRes = SignalReparser.reparse(fullLog)
        assertTrue(fullRes is SignalReparseOutcome.Parsed)
        assertEquals(85_490L, (fullRes as SignalReparseOutcome.Parsed).signal.amount)

        // 3. Malformed legacy JSON falls back to rawSummary
        val malformedLog = legacyNotif.copy(
            id = "u3",
            rawSummary = "Jago — You've made a transaction of Rp85.490 via GoPay. Need help? Contact Tanya Jago at 1500 746.",
            rawPayload = "{broken json"
        )
        val malformedRes = SignalReparser.reparse(malformedLog)
        assertTrue(malformedRes is SignalReparseOutcome.Parsed)
        assertEquals(85_490L, (malformedRes as SignalReparseOutcome.Parsed).signal.amount)

        // 4. Full encoded email round-trip vs legacy body-less email
        val fullEmail = loadEmailFixture("jago_qris-payment.eml")
        val fullEmailLog = HandlerSignalLog(
            id = "u4",
            handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "old error",
            rawSummary = fullEmail.subject.orEmpty(),
            rawPayload = SignalReparser.encodeEmailPayload(fullEmail),
            linkedEntryId = null,
            occurredAt = postedAt,
            createdAt = postedAt
        )
        val emailRes = SignalReparser.reparse(fullEmailLog)
        assertTrue(emailRes is SignalReparseOutcome.Parsed)
        assertEquals(3_000L, (emailRes as SignalReparseOutcome.Parsed).signal.amount)

        val bodylessEmailLog = fullEmailLog.copy(
            id = "u5",
            rawPayload = """{"from":"noreply@jago.com","subject":"You have made a payment"}"""
        )
        assertTrue(SignalReparser.reparse(bodylessEmailLog) is SignalReparseOutcome.StillUnparsed)

        // 5. Promo notification reparses to Ignored; truly unrecognized tx remains StillUnparsed
        val promoNotif = legacyNotif.copy(
            id = "u6",
            rawSummary = "Jago — Promo cashback Rp 50.000 to claim now.",
            rawPayload = """{"title":"Jago","text":"Promo cashback Rp 50.000 to claim now."}"""
        )
        assertTrue(SignalReparser.reparse(promoNotif) is SignalReparseOutcome.Ignored)

        val unknownNotif = legacyNotif.copy(
            id = "u7",
            rawSummary = "Jago — Transaksi debit Rp 50.000 selesai diproses.",
            rawPayload = """{"title":"Jago","text":"Transaksi debit Rp 50.000 selesai diproses."}"""
        )
        assertTrue(SignalReparser.reparse(unknownNotif) is SignalReparseOutcome.StillUnparsed)
    }

    @Test
    fun parsesGoPayNotificationsAndIgnoresCoinsAndPromos() {
        val postedAt = "2026-10-30T05:00:00.000Z"

        // Registry resolution & archetype specs
        val probe = RawNotificationInput("gp-probe", "com.gojek.gopay", "GoPay", "info", postedAt = postedAt)
        assertEquals(GoPayHandler, HandlerRegistry.findForNotification(probe))
        assertTrue(GoPayHandler.archetypes.isNotEmpty())
        assertEquals(GoPayHandler.archetypes.size, GoPayHandler.archetypes.map { it.id }.toSet().size)

        // ID real payment with trailing "- gopay" must be EXPENSE, not TRANSFER
        val idPaid = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-1",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!",
                postedAt = postedAt
            )
        )
        assertTrue(idPaid is HandlerParseResult.Parsed)
        val idSig = (idPaid as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, idSig.kind)
        assertEquals(TransactionDirection.OUT, idSig.direction)
        assertEquals(42_200L, idSig.amount)
        assertEquals("Indomaret", idSig.merchant)
        assertEquals("GoPay", idSig.claims.paymentRail?.value)
        assertEquals("gopay.notif.paid_at_id", idSig.archetypeId)
        assertEquals(FieldPriority.NOTIF_FACT, idSig.claims.what?.priority)

        // EN variant
        val enPaid = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-2",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "You've paid Rp 25.000 at Toko Kopi.",
                postedAt = postedAt
            )
        )
        assertTrue(enPaid is HandlerParseResult.Parsed)
        val enSig = (enPaid as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, enSig.kind)
        assertEquals(25_000L, enSig.amount)
        assertEquals("Toko Kopi", enSig.merchant)
        assertEquals("gopay.notif.paid_at_en", enSig.archetypeId)

        // Generic platform gets PLATFORM_GENERIC priority
        val genericPlatform = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-3",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Hore, kamu berhasil membayar Rp 30.000 di Gojek!",
                postedAt = postedAt
            )
        )
        assertTrue(genericPlatform is HandlerParseResult.Parsed)
        assertEquals(
            FieldPriority.PLATFORM_GENERIC,
            (genericPlatform as HandlerParseResult.Parsed).signal.claims.what?.priority
        )

        // Transfer to another e-wallet stays TRANSFER
        val walletTransfer = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-4",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Hore, kamu berhasil membayar Rp 50.000 ke OVO!",
                postedAt = postedAt
            )
        )
        assertTrue(walletTransfer is HandlerParseResult.Parsed)
        assertEquals(TransactionKind.TRANSFER, (walletTransfer as HandlerParseResult.Parsed).signal.kind)

        // GoPay Coins earned / expired ignored
        val coinsEarned = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-5",
                packageName = "com.gojek.gopay",
                title = "Criiing! Kamu dapet GoPay Coins",
                text = "Cihuy, kamu dapet 42 GoPay Coins! Klik buat liat detailnya.",
                postedAt = postedAt
            )
        )
        assertTrue(coinsEarned is HandlerParseResult.Ignored)

        val coinsExpired = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-6",
                packageName = "com.gojek.gopay",
                title = "GoPay Coins kamu kedaluwarsa",
                text = "3156 GoPay Coins yang kamu dapet di 2025 udah hangus.",
                postedAt = postedAt
            )
        )
        assertTrue(coinsExpired is HandlerParseResult.Ignored)

        // Promo with shorthand amount ignored
        val shorthandPromo = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-7",
                packageName = "com.gojek.gopay",
                title = "Promo Spesial",
                text = "Diskon hingga Rp 50rb pakai GoPay",
                postedAt = postedAt
            )
        )
        assertTrue(shorthandPromo is HandlerParseResult.Ignored)

        // Unrecognized GoPay notification with exact Rp amount stays Unparsed
        val unrecognized = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-8",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Saldo GoPay kamu berkurang Rp 12.000 untuk transaksi.",
                postedAt = postedAt
            )
        )
        assertTrue(unrecognized is HandlerParseResult.Unparsed)
    }

    @Test
    fun reconcilesBankJagoViaGoPayAndGoPayInBothArrivalOrders() {
        val jagoNotif = (BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "ord-jago",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp42.200 via GoPay. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = "2027-01-01T06:52:27.118Z"
            )
        ) as HandlerParseResult.Parsed).signal

        val gopayNotif = (GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "ord-gopay",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!",
                postedAt = "2027-01-01T06:52:27.120Z"
            )
        ) as HandlerParseResult.Parsed).signal

        fun toEvidence(entryId: String, evId: String, sig: ParsedSignal, createdAt: String) = EntryEvidence(
            id = evId,
            entryId = entryId,
            handlerId = sig.handlerId,
            channel = sig.channel,
            externalTxId = sig.externalTxId,
            amount = sig.amount,
            merchant = sig.merchant,
            occurredAt = sig.occurredAt,
            rawSummary = sig.rawSummary,
            rawPayload = sig.rawPayload,
            createdAt = createdAt,
            archetypeId = sig.archetypeId,
            claims = sig.claims
        )

        // Order 1: Bank Jago arrives first, then GoPay enriches merchant
        val jagoEv1 = toEvidence("e-order1", "ev-j1", jagoNotif, "2027-01-01T06:52:27.118Z")
        val entryOrder1 = EntryProjector.project(
            mkEntry("e-order1", 42_200L, "2027-01-01").copy(handlerId = "bank-jago"),
            listOf(jagoEv1)
        )
        assertTrue(entryOrder1.needsContext)

        val match1 = Reconciler.findMatchingEntry(
            cycleId = "c1",
            signal = gopayNotif,
            existingEntries = listOf(entryOrder1),
            incomingRole = GoPayHandler.role,
            incomingPartnerAliases = GoPayHandler.partnerRailAliases
        )
        assertEquals("linked_rail_pair", match1?.reason)
        assertEquals("e-order1", match1?.entry?.id)

        val gopayEv1 = toEvidence("e-order1", "ev-g1", gopayNotif, "2027-01-01T06:52:27.120Z")
        val projectedOrder1 = EntryProjector.project(entryOrder1, listOf(jagoEv1, gopayEv1))
        assertEquals("Indomaret", projectedOrder1.merchant)
        assertFalse(projectedOrder1.needsContext)

        // Order 2: GoPay arrives first, then Bank Jago notif merges, then Bank Jago email still matches via Mode A
        val gopayEv2 = toEvidence("e-order2", "ev-g2", gopayNotif, "2027-01-01T06:52:27.120Z")
        val entryOrder2 = EntryProjector.project(
            mkEntry("e-order2", 42_200L, "2027-01-01").copy(handlerId = "gopay"),
            listOf(gopayEv2)
        )

        val match2 = Reconciler.findMatchingEntry(
            cycleId = "c1",
            signal = jagoNotif,
            existingEntries = listOf(entryOrder2),
            incomingRole = BankJagoHandler.role,
            incomingPartnerAliases = BankJagoHandler.partnerRailAliases
        )
        assertEquals("linked_rail_pair", match2?.reason)
        assertEquals("e-order2", match2?.entry?.id)

        val jagoEv2 = toEvidence("e-order2", "ev-j2", jagoNotif, "2027-01-01T06:52:27.122Z")
        val mergedOrder2 = EntryProjector.project(entryOrder2, listOf(gopayEv2, jagoEv2))
        assertEquals("Indomaret", mergedOrder2.merchant)
        assertFalse(mergedOrder2.needsContext)

        val jagoEmail = ParsedSignal(
            handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL,
            amount = 42_200L,
            direction = TransactionDirection.OUT,
            kind = TransactionKind.EXPENSE,
            merchant = "GoPay",
            occurredAt = "2027-01-01T07:05:00.000Z",
            externalTxId = "JAGO-TX-42200",
            rawSummary = "You have made a payment",
            rawPayload = "{}",
            archetypeId = "bank_jago.email.tx_summary",
            claims = EvidenceClaims(
                amount = FieldClaim(42_200L, FieldPriority.BANK_RECEIPT_FACT),
                what = FieldClaim("GoPay", FieldPriority.RAIL_FALLBACK),
                externalTxId = FieldClaim("JAGO-TX-42200", FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val matchEmailModeA = Reconciler.findMatchingEntry(
            cycleId = "c1",
            signal = jagoEmail,
            existingEntries = listOf(mergedOrder2),
            incomingRole = BankJagoHandler.role,
            incomingPartnerAliases = BankJagoHandler.partnerRailAliases
        )
        assertEquals("attribute_fingerprint", matchEmailModeA?.reason)
        assertEquals("e-order2", matchEmailModeA?.entry?.id)
    }

    @Test
    fun detectsGroupSummaryNotificationFlags() {
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(1808)) // 0x710 from Samsung logs
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(ListenerDiagnostics.FLAG_GROUP_SUMMARY))
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(ListenerDiagnostics.FLAG_AUTOGROUP_SUMMARY))
        assertFalse(ListenerDiagnostics.isGroupSummaryFlags(16)) // FLAG_AUTO_CANCEL only
        assertFalse(ListenerDiagnostics.isGroupSummaryFlags(0))
    }
}
