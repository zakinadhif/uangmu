package app.uangmu.android

import app.uangmu.android.data.PairedInboxState
import app.uangmu.android.domain.BalanceCheckpoint
import app.uangmu.android.domain.BalanceReconciliation
import app.uangmu.android.domain.BalanceResolutionKind
import app.uangmu.android.domain.BankJagoHandler
import app.uangmu.android.domain.ClaimsCodec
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
import app.uangmu.android.domain.IncomeDisposition
import app.uangmu.android.domain.InlineMathEvaluator
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.LedgerConfig
import app.uangmu.android.domain.ListenerDiagnostics
import app.uangmu.android.domain.ListenerHealthSnapshot
import app.uangmu.android.domain.LogExporter
import app.uangmu.android.domain.PaceSetting
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.PayableOrigin
import app.uangmu.android.domain.PayableRecord
import app.uangmu.android.domain.PayableSettlement
import app.uangmu.android.domain.PayableStatus
import app.uangmu.android.domain.RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID
import app.uangmu.android.domain.RawEmailInput
import app.uangmu.android.domain.RawNotificationInput
import app.uangmu.android.domain.ReceivableMatcher
import app.uangmu.android.domain.ReceivableRecord
import app.uangmu.android.domain.ReceivableStatus
import app.uangmu.android.domain.ReconcileDecision
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwayHealthState
import app.uangmu.android.domain.SignalReparseOutcome
import app.uangmu.android.domain.SignalReparser
import app.uangmu.android.domain.SlotTemplateCompiler
import app.uangmu.android.domain.SpendHandler
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import app.uangmu.android.domain.UangmuEntry
import app.uangmu.android.domain.WalletBreakdownItem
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
    fun parsesBankJagoNotificationsEnAndRejectsUnobservedFormats() {
        val en = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "1",
                packageName = "com.jago.digitalBanking",
                title = "Payment successful",
                text = "You have paid Rp 25.000 to KOPI KENANGAN.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(en is HandlerParseResult.Parsed)
        val enSig = (en as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, enSig.kind)
        assertEquals(25000L, enSig.amount)
        assertEquals("KOPI KENANGAN", enSig.merchant)

        val unobservedIdPaid = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "2",
                packageName = "com.jago.digitalBanking",
                title = "Pembayaran berhasil",
                text = "Pembayaran Rp 18.500 ke WARTEG BAHARI.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(unobservedIdPaid is HandlerParseResult.Unparsed)

        val unobservedPocketId = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "3",
                packageName = "com.jago.digitalBanking",
                title = "Uang berpindah",
                text = "Rp 100.000 dipindahkan dari Kantong Utama ke Kantong Harian.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(unobservedPocketId is HandlerParseResult.Unparsed)

        val otp = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "4",
                packageName = "com.jago.digitalBanking",
                title = "Kode OTP",
                text = "Jangan bagikan kode verifikasi 123456.",
                postedAt = "2026-10-30T05:00:00.000Z"
            )
        )
        assertTrue(otp is HandlerParseResult.Unparsed)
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

        // 3. Unobserved ID variants stay Unparsed (no synthetic archetypes)
        val idVia1 = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-3",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "Kamu telah melakukan transaksi sebesar Rp33.300 via GoPay. Butuh bantuan? Hubungi Tanya Jago di 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(idVia1 is HandlerParseResult.Unparsed)

        val idVia2 = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-4",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "Transaksi sebesar Rp42.500 melalui GoPay berhasil.",
                postedAt = postedAt
            )
        )
        assertTrue(idVia2 is HandlerParseResult.Unparsed)

        // 4. Unobserved source pocket clause stays Unparsed
        val withPocket = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-5",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp 20.000 from Main Pocket via GoPay.",
                postedAt = postedAt
            )
        )
        assertTrue(withPocket is HandlerParseResult.Unparsed)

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

        // 6. Unobserved "at" merchant phrasing and timestamp stay Unparsed
        val atMerchant = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "via-7",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've made a transaction of Rp 50.000 at INDOMARET. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(atMerchant is HandlerParseResult.Unparsed)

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
        assertTrue(promoTo is HandlerParseResult.Unparsed)

        val bonusReceived = BankJagoHandler.parseNotification(
            RawNotificationInput("fp-2", "com.jago.digitalBanking", "Jago", "Bonus Rp 10.000 received soon if you invite.", postedAt = postedAt)
        )
        assertTrue(bonusReceived is HandlerParseResult.Unparsed)

        val shorthandPromo = BankJagoHandler.parseNotification(
            RawNotificationInput(
                "fp-3",
                "com.jago.digitalBanking",
                "Want shopping discounts abroad?",
                "Tap to get up to a Rp500K bonus to spend overseas",
                postedAt = postedAt
            )
        )
        assertTrue(shorthandPromo is HandlerParseResult.Unparsed)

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
        val existing = UangmuEntry(
            id = "e1",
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
        val match = Reconciler.findMatchingEntry(delayedEmail, listOf(existing)) as ReconcileDecision.AutoMerge
        assertEquals("e1", match.entry.id)
        assertEquals("attribute_fingerprint", match.reason)

        val duplicateNotif = delayedEmail.copy(channel = EvidenceChannel.ANDROID_NOTIFICATION)
        assertTrue(Reconciler.findMatchingEntry(duplicateNotif, listOf(existing)) is ReconcileDecision.NoMatch)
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
        val modeAMatch = Reconciler.findMatchingEntry(sameHandlerPan, listOf(jagoEntry)) as ReconcileDecision.AutoMerge
        assertEquals("merchant_pan", modeAMatch.reason)

        // Mode B: Linked-rail GoPay notification within 10 min matches; > 10 min suggests merge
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
            gopayClose, listOf(jagoEntry),
            incomingRole = HandlerRole.PRIMARY_ACCOUNT,
            incomingPartnerAliases = setOf("gopay", "gojek")
        ) as ReconcileDecision.AutoMerge
        assertEquals("linked_rail_pair", modeB.reason)
        assertEquals("gf1", modeB.entry.id)

        val gopayLate = gopayClose.copy(occurredAt = "2026-10-30T05:25:00.000Z")
        val modeBSuggest = Reconciler.findMatchingEntry(
            gopayLate, listOf(jagoEntry),
            incomingRole = HandlerRole.PRIMARY_ACCOUNT,
            incomingPartnerAliases = setOf("gopay", "gojek")
        )
        assertTrue(modeBSuggest is ReconcileDecision.SuggestMerge)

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
            gojekReceipt, listOf(jagoEntry),
            incomingRole = HandlerRole.ENRICHMENT_ONLY,
            incomingPartnerAliases = setOf("gopay", "gojek")
        ) as ReconcileDecision.AutoMerge
        assertEquals("enrichment_receipt", modeC.reason)

        // Mode D: Manual-first auto-merges single candidate, suggests merge when ambiguous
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
        val modeD = Reconciler.findMatchingEntry(bankLater, listOf(manualEntry1)) as ReconcileDecision.AutoMerge
        assertEquals("manual_first_bind", modeD.reason)

        val manualEv2 = manualEv1.copy(id = "m-ev-2", entryId = "m2")
        val manualEntry2 = manualEntry1.copy(id = "m2", evidences = listOf(manualEv2))
        val modeDAmbig = Reconciler.findMatchingEntry(bankLater, listOf(manualEntry1, manualEntry2))
        assertTrue(modeDAmbig is ReconcileDecision.SuggestMerge)
        assertEquals(2, (modeDAmbig as ReconcileDecision.SuggestMerge).candidates.size)
    }

    private fun mkEntry(
        id: String,
        amount: Long,
        date: String,
        time: String = "05:00:00.000Z",
        kind: TransactionKind = TransactionKind.EXPENSE,
        status: EntryStatus = EntryStatus.ACTIVE
    ) = UangmuEntry(
        id = id,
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

    private fun mkLedger(
        initialLiquidFunds: Long = 1_000_000L,
        initializedDateKey: String = "2026-10-01"
    ) = LedgerConfig(
        initialLiquidFunds = initialLiquidFunds,
        initializedAt = "${initializedDateKey}T00:00:00.000Z",
        initializedDateKey = initializedDateKey
    )

    private fun mkPace(
        dailyTarget: Long = 80_000L,
        targetDateKey: String? = "2026-10-11",
        effectiveDateKey: String = "2026-10-01",
        protectedReserve: Long = 0L,
        id: String = "pace-$effectiveDateKey",
        createdAt: String = "${effectiveDateKey}T00:00:00.000Z"
    ) = PaceSetting(
        id = id,
        effectiveDateKey = effectiveDateKey,
        dailyTarget = dailyTarget,
        targetDateKey = targetDateKey,
        protectedReserve = protectedReserve,
        createdAt = createdAt
    )

    @Test
    fun computesDerivedSavingsTargetAndClampsOverBudget() {
        assertEquals(200_000L, RunwayEngine.computeDerivedSavingsTarget(1_000_000L, 80_000L, 10))
        assertEquals(0L, RunwayEngine.computeDerivedSavingsTarget(1_000_000L, 120_000L, 10))
        assertEquals(100_000L, RunwayEngine.computeHorizonBuffer(1_000_000L, 80_000L, 10, protectedReserve = 100_000L))
    }

    @Test
    fun mode2_underspendGrowsBufferWithoutOptionACreep() {
        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11"))
        val snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = pace,
            entries = listOf(mkEntry("1", 35_000L, "2026-10-01")),
            todayDateKey = "2026-10-02"
        )
        // 1,000,000 - 35,000 = 965,000. Needed for 9 days at 80k = 720,000 -> buffer 245,000.
        assertEquals(965_000L, snap.ownedLiquidFunds)
        assertEquals(245_000L, snap.surplusBuffer)
        assertEquals(80_000L, snap.todayAllowance) // No Option A lifestyle creep!
        assertEquals(80_000L, snap.safeToSpendToday)
        val day1 = snap.dailySummaries["2026-10-01"]!!
        assertEquals(45_000L, day1.underspendRollover)
        assertEquals(0L, day1.dailyPaceDelta)
        assertEquals(80_000L, day1.nextDayAllowance)
        assertEquals(RunwayHealthState.HEALTHY, snap.health)
    }

    @Test
    fun mode2_overspendAbsorbsFromBufferBeforeTighteningPace() {
        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11"))
        val snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = pace,
            entries = listOf(
                mkEntry("1", 180_000L, "2026-10-01"),
                mkEntry("2", 500_000L, "2026-10-01", kind = TransactionKind.TRANSFER),
                mkEntry("3", 300_000L, "2026-10-01", kind = TransactionKind.INCOME),
                mkEntry("4", 999_000L, "2026-10-01", status = EntryStatus.DISPUTED)
            ),
            todayDateKey = "2026-10-01"
        )
        assertEquals(820_000L, snap.ownedLiquidFunds)
        assertEquals(80_000L, snap.dailyTarget)
        assertEquals(-100_000L, snap.safeToSpendToday)
        assertEquals(100_000L, snap.todayAbsorbedBySavings)
        assertEquals(0L, snap.todayFutureAllowanceHit)
        assertEquals(100_000L, snap.surplusBuffer)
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
    fun partialCrossingTransactionAndBufferExhaustionSpillover() {
        val ledger = mkLedger(500_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 90_000L, targetDateKey = "2026-10-06")) // 5 days
        val snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = pace,
            entries = listOf(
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

        assertEquals(0L, snap.surplusBuffer)
        assertEquals(50_000L, snap.todayAbsorbedBySavings)
        assertEquals(40_000L, snap.todayFutureAllowanceHit)
        assertEquals(-10_000L, snap.dailySummaries["2026-10-01"]!!.dailyPaceDelta)
        assertEquals(80_000L, snap.futureDailyPace)
        assertEquals(RunwayHealthState.EATING_SAVINGS, snap.health)
    }

    @Test
    fun zeroBufferAndTargetDateReachedContinuesLiveWithoutFreeze() {
        val ledger = mkLedger(250_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 50_000L, targetDateKey = "2026-10-06"))
        val day1Snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = pace,
            entries = listOf(mkEntry("a", 90_000L, "2026-10-01")),
            todayDateKey = "2026-10-01"
        )
        assertEquals(0L, day1Snap.todayAbsorbedBySavings)
        assertEquals(40_000L, day1Snap.todayFutureAllowanceHit)
        assertEquals(10_000L, day1Snap.entryImpacts["a"]!!.dailyAllowanceHit)
        assertEquals(40_000L, day1Snap.futureDailyPace)
        assertEquals(RunwayHealthState.EATING_SAVINGS, day1Snap.health)

        val reached = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = pace,
            entries = listOf(mkEntry("a", 200_000L, "2026-10-03")),
            todayDateKey = "2026-10-06",
            summaryDateKeys = setOf("2026-10-03", "2026-10-05")
        )
        assertTrue(reached.isTargetDateReached)
        assertTrue(reached.isOpenRunwayMode) // Continues live in Mode 1 without freeze!
        assertEquals(50_000L, reached.ownedLiquidFunds)
        assertEquals(50_000L, reached.todayAllowance)
        assertEquals(1, reached.runwayDays)
        assertEquals(RunwayHealthState.HEALTHY, reached.health)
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
    fun parsesBankJagoSelfTransferFailedStatusAndRejectsUnobservedIdEmails() {
        val selfTransfer = RawEmailInput(
            id = "en-1",
            messageId = "<en-1@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Transaction Successful",
            htmlBody = """
                <p>Hello JOHN DOE,</p>
                <table>
                  <tr><td><p class="transfer-table-title">From</p></td><td><p class="transfer-table-content">Main Pocket</p></td></tr>
                  <tr><td><p class="transfer-table-title">To</p></td><td><p class="transfer-table-content">John Doe</p></td></tr>
                  <tr><td><p class="transfer-table-title">Amount</p></td><td><p class="transfer-table-content">Rp 50.000</p></td></tr>
                  <tr><td><p class="transfer-table-title">Transaction Status</p></td><td><p class="transfer-table-content">Successful</p></td></tr>
                  <tr><td><p class="transfer-table-title">Transaction Date</p></td><td><p class="transfer-table-content">30 October 2026, 09.15 WIB</p></td></tr>
                </table>
            """.trimIndent(),
            receivedAt = "2026-10-30T02:20:00.000Z"
        )
        val selfRes = BankJagoHandler.parseEmail(selfTransfer) as HandlerParseResult.Parsed
        assertEquals(TransactionKind.TRANSFER, selfRes.signal.kind)
        assertEquals(50_000L, selfRes.signal.amount)
        assertEquals("2026-10-30T02:15:00.000Z", selfRes.signal.occurredAt)

        val failed = selfTransfer.copy(
            id = "en-2",
            htmlBody = selfTransfer.htmlBody!!.replace("Successful", "Failed")
        )
        assertTrue(BankJagoHandler.parseEmail(failed) is HandlerParseResult.Ignored)

        val unobservedMovedId = RawEmailInput(
            id = "id-3",
            messageId = "<id-3@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Uang dipindahkan",
            textBody = "Halo JOHN DOE, Rp 75.000 berhasil dipindahkan dari Kantong Utama ke Kantong Jajan.",
            receivedAt = "2026-10-30T03:00:00.000Z"
        )
        assertTrue(BankJagoHandler.parseEmail(unobservedMovedId) is HandlerParseResult.Unparsed)

        val unobservedIncomingId = RawEmailInput(
            id = "id-4",
            messageId = "<id-4@test>",
            fromAddress = "noreply@jago.com",
            toAddress = "receipts@finci.web.id",
            subject = "Kamu menerima sejumlah uang dari Alice",
            textBody = "Halo JOHN DOE, kamu berhasil menerima Rp 120.000 dari akun Alice.",
            receivedAt = "2026-10-30T04:00:00.000Z"
        )
        assertTrue(BankJagoHandler.parseEmail(unobservedIncomingId) is HandlerParseResult.Unparsed)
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
            id = "r-grp", entryId = "gf1",
            counterparty = "GoFood · 3 teman", amountTotal = 60_000L, amountSettled = 0L,
            status = ReceivableStatus.ACTIVE, createdAt = "2026-10-01T05:00:00.000Z", updatedAt = "2026-10-01T05:00:00.000Z"
        )
        val friendBudi = ReceivableRecord(
            id = "r-budi", entryId = "gf2",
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

        // RunwayEngine conservation: Rp 80.000 fronted (20k own meal + 60k lentActive) -> 40k repaid -> 20k forgiven
        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11"))
        val fronted = mkEntry("gf", 80_000L, "2026-10-01").copy(lentTotal = 60_000L, lentSettled = 0L, lentActive = 60_000L)
        val snap0 = RunwayEngine.computeRunwaySnapshot(ledger, pace, listOf(fronted), todayDateKey = "2026-10-01")
        assertEquals(920_000L, snap0.trackedLiquidFunds)
        assertEquals(920_000L, snap0.ownedLiquidFunds)
        assertEquals(20_000L, snap0.totalSpent)
        assertEquals(20_000L, snap0.spentToday)
        assertEquals(60_000L, snap0.safeToSpendToday) // 60k lent absorbed by buffer, doesn't blow today's 80k allowance
        assertEquals(140_000L, snap0.surplusBuffer)
        assertEquals(920_000L, snap0.dailySummaries["2026-10-01"]!!.remainingFundsAfter)

        val repaidTwo = fronted.copy(lentSettled = 40_000L, lentActive = 20_000L)
        val snap2 = RunwayEngine.computeRunwaySnapshot(ledger, pace, listOf(repaidTwo), todayDateKey = "2026-10-01")
        assertEquals(960_000L, snap2.trackedLiquidFunds)
        assertEquals(960_000L, snap2.ownedLiquidFunds)
        assertEquals(20_000L, snap2.totalSpent)

        // Forgiving remaining 20k moves it from lentActive into personal consumption (20k meal + 20k forgiven = 40k)
        val forgivenLast = fronted.copy(lentSettled = 40_000L, lentActive = 0L)
        val snap3 = RunwayEngine.computeRunwaySnapshot(ledger, pace, listOf(forgivenLast), todayDateKey = "2026-10-01")
        assertEquals(960_000L, snap3.trackedLiquidFunds)
        assertEquals(960_000L, snap3.ownedLiquidFunds)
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

        val specimen = LogExporter.buildSingleSignalSpecimenJson(signal)
        assertTrue(specimen.startsWith("{\n"))
        assertTrue(specimen.endsWith("\n}"))
        assertTrue(specimen.contains("  \"id\": \"s1\","))
        assertTrue(specimen.contains("  \"handlerId\": \"bank-jago\","))
        assertTrue(specimen.contains("  \"channel\": \"android_notification\","))
        assertTrue(specimen.contains("  \"outcome\": \"unparsed\","))
        assertTrue(specimen.contains("  \"reason\": \"Belum cocok \\\"arketipe\\\"\\nbaris 2\","))
        assertTrue(specimen.contains("  \"rawSummary\": \"Jago — test\\\\slash\","))
        assertTrue(specimen.contains("  \"rawPayload\": \"{\\\"text\\\":\\\"hello\\\"}\","))
        assertTrue(specimen.contains("  \"occurredAt\": \"2026-10-30T02:00:00.000Z\","))
        assertTrue(specimen.contains("  \"createdAt\": \"2026-10-30T02:00:01.000Z\""))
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

        // 5. Unmatched notifications (promo or unrecognized tx) remain StillUnparsed
        val promoNotif = legacyNotif.copy(
            id = "u6",
            rawSummary = "Jago — Promo cashback Rp 50.000 to claim now.",
            rawPayload = """{"title":"Jago","text":"Promo cashback Rp 50.000 to claim now."}"""
        )
        assertTrue(SignalReparser.reparse(promoNotif) is SignalReparseOutcome.StillUnparsed)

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

        // Unobserved EN variant stays Unparsed (no synthetic archetypes)
        val enPaid = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-2",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "You've paid Rp 25.000 at Toko Kopi.",
                postedAt = postedAt
            )
        )
        assertTrue(enPaid is HandlerParseResult.Unparsed)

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
                text = "Hore, kamu berhasil membayar Rp 50.000 di OVO!",
                postedAt = postedAt
            )
        )
        assertTrue(walletTransfer is HandlerParseResult.Parsed)
        assertEquals(TransactionKind.TRANSFER, (walletTransfer as HandlerParseResult.Parsed).signal.kind)

        // GoPay Coins earned / expired route to Unparsed (binary parser, no marketing denylist)
        val coinsEarned = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-5",
                packageName = "com.gojek.gopay",
                title = "Criiing! Kamu dapet GoPay Coins",
                text = "Cihuy, kamu dapet 42 GoPay Coins! Klik buat liat detailnya.",
                postedAt = postedAt
            )
        )
        assertTrue(coinsEarned is HandlerParseResult.Unparsed)

        val coinsExpired = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-6",
                packageName = "com.gojek.gopay",
                title = "GoPay Coins kamu kedaluwarsa",
                text = "3156 GoPay Coins yang kamu dapet di 2025 udah hangus.",
                postedAt = postedAt
            )
        )
        assertTrue(coinsExpired is HandlerParseResult.Unparsed)

        // Promo with shorthand amount routes to Unparsed (and lacks exact Rp amount)
        val shorthandPromo = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-7",
                packageName = "com.gojek.gopay",
                title = "Promo Spesial",
                text = "Diskon hingga Rp 50rb pakai GoPay",
                postedAt = postedAt
            )
        )
        assertTrue(shorthandPromo is HandlerParseResult.Unparsed)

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
            signal = gopayNotif,
            existingEntries = listOf(entryOrder1),
            incomingRole = GoPayHandler.role,
            incomingPartnerAliases = GoPayHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("linked_rail_pair", match1.reason)
        assertEquals("e-order1", match1.entry.id)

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
            signal = jagoNotif,
            existingEntries = listOf(entryOrder2),
            incomingRole = BankJagoHandler.role,
            incomingPartnerAliases = BankJagoHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("linked_rail_pair", match2.reason)
        assertEquals("e-order2", match2.entry.id)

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
            signal = jagoEmail,
            existingEntries = listOf(mergedOrder2),
            incomingRole = BankJagoHandler.role,
            incomingPartnerAliases = BankJagoHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("attribute_fingerprint", matchEmailModeA.reason)
        assertEquals("e-order2", matchEmailModeA.entry.id)
    }

    @Test
    fun detectsGroupSummaryNotificationFlags() {
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(1808)) // 0x710 from Samsung logs
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(ListenerDiagnostics.FLAG_GROUP_SUMMARY))
        assertTrue(ListenerDiagnostics.isGroupSummaryFlags(ListenerDiagnostics.FLAG_AUTOGROUP_SUMMARY))
        assertFalse(ListenerDiagnostics.isGroupSummaryFlags(16)) // FLAG_AUTO_CANCEL only
        assertFalse(ListenerDiagnostics.isGroupSummaryFlags(0))
    }

    @Test
    fun parsesBankJagoTransfersPocketOutAndRejectsSyntheticFormats() {
        val postedAt = "2027-01-01T15:17:47.984Z"

        // Outgoing transfer EN -> EXPENSE (observed)
        val transferEn = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "bj-tr-1",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've transferred Rp75.000 to JOHN DOE. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(transferEn is HandlerParseResult.Parsed)
        val trEnSig = (transferEn as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, trEnSig.kind)
        assertEquals(TransactionDirection.OUT, trEnSig.direction)
        assertEquals(75_000L, trEnSig.amount)
        assertEquals("JOHN DOE", trEnSig.merchant)
        assertEquals("bank_jago.notif.paid_to_en", trEnSig.archetypeId)

        // Outgoing transfer EN to e-wallet -> TRANSFER
        val transferEwallet = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "bj-tr-2",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've transferred Rp75.000 to GoPay.",
                postedAt = postedAt
            )
        )
        assertTrue(transferEwallet is HandlerParseResult.Parsed)
        assertEquals(TransactionKind.TRANSFER, (transferEwallet as HandlerParseResult.Parsed).signal.kind)

        // Pocket outflow EN (observed)
        val pocketOutEn = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "bj-pk-1",
                packageName = "com.jago.digitalBanking",
                title = "Jago",
                text = "You've moved Rp104.000 out of your GoPay Tabungan Pocket. Need help? Contact Tanya Jago at 1500 746.",
                postedAt = postedAt
            )
        )
        assertTrue(pocketOutEn is HandlerParseResult.Parsed)
        val pkOutEnSig = (pocketOutEn as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, pkOutEnSig.kind)
        assertEquals(TransactionDirection.OUT, pkOutEnSig.direction)
        assertEquals(104_000L, pkOutEnSig.amount)
        assertEquals("GoPay Tabungan", pkOutEnSig.sourcePocket)
        assertNull(pkOutEnSig.destinationPocket)
        assertEquals("Dari GoPay Tabungan", pkOutEnSig.merchant)
        assertEquals("bank_jago.notif.pocket_out_en", pkOutEnSig.archetypeId)

        // Unobserved formats must stay Unparsed (strict no-synthetic-archetype rule)
        val unobservedInputs = listOf(
            RawNotificationInput("bj-un-1", "com.jago.digitalBanking", "Jago", "Kamu telah mentransfer Rp75.000 ke JOHN DOE.", postedAt = postedAt),
            RawNotificationInput("bj-un-2", "com.jago.digitalBanking", "Jago", "You've moved Rp104.000 into your GoPay Tabungan Pocket.", postedAt = postedAt),
            RawNotificationInput("bj-un-3", "com.jago.digitalBanking", "Jago", "You've transferred Rp104.000 to your Main Pocket.", postedAt = postedAt),
            RawNotificationInput("bj-un-4", "com.jago.digitalBanking", "Jago", "Kamu telah memindahkan Rp104.000 keluar dari Kantong GoPay Tabungan.", postedAt = postedAt),
            RawNotificationInput("bj-un-5", "com.jago.digitalBanking", "Jago", "Rp104.000 telah dipindahkan ke Kantong GoPay Tabungan.", postedAt = postedAt)
        )
        for (input in unobservedInputs) {
            assertTrue("Expected Unparsed for ${input.id}", BankJagoHandler.parseNotification(input) is HandlerParseResult.Unparsed)
        }

        // Promo notification routes to Unparsed (no marketing denylist)
        val holyLandPromo = BankJagoHandler.parseNotification(
            RawNotificationInput(
                id = "bj-pr-1",
                packageName = "com.jago.digitalBanking",
                title = "Need cash in the Holy Land? 🏧",
                text = "Enjoy free cash withdrawals with your Jago or Jago Syariah Card. Tap to see how!",
                postedAt = postedAt
            )
        )
        assertTrue(holyLandPromo is HandlerParseResult.Unparsed)

        // Only observed Bank Jago archetypes registered
        assertEquals(
            setOf(
                "bank_jago.notif.paid_to_en",
                "bank_jago.notif.via_partner_en",
                "bank_jago.notif.pocket_out_en",
                "bank_jago.email.tx_summary",
                "bank_jago.email.pocket_move_en",
                "bank_jago.email.incoming_en"
            ),
            BankJagoHandler.archetypes.map { it.id }.toSet()
        )
    }

    @Test
    fun parsesGoPayTopUpIncomingIgnoresPromosAndRejectsSyntheticFormats() {
        val postedAt = "2027-01-01T15:01:52.340Z"

        // Top up ID with source bank (observed)
        val topupId = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-tu-1",
                packageName = "com.gojek.gopay",
                title = "Top up berhasil",
                text = "Top up Rp92.000 via BNI udah masuk.",
                postedAt = postedAt
            )
        )
        assertTrue(topupId is HandlerParseResult.Parsed)
        val tuIdSig = (topupId as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, tuIdSig.kind)
        assertEquals(TransactionDirection.IN, tuIdSig.direction)
        assertEquals(92_000L, tuIdSig.amount)
        assertEquals("Top up via BNI", tuIdSig.merchant)
        assertEquals("gopay.notif.topup_id", tuIdSig.archetypeId)
        assertEquals("GoPay", tuIdSig.claims.paymentRail?.value)

        // Incoming product credit ID from pocket/wallet (observed) -> TRANSFER with destinationPocket
        val incProductId = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-in-1",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Anda telah menerima Tabungan by Jago sebanyak Rp92.000.",
                postedAt = postedAt
            )
        )
        assertTrue(incProductId is HandlerParseResult.Parsed)
        val incProdSig = (incProductId as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, incProdSig.kind)
        assertEquals(TransactionDirection.IN, incProdSig.direction)
        assertEquals(92_000L, incProdSig.amount)
        assertEquals("Tabungan by Jago", incProdSig.merchant)
        assertEquals("Tabungan by Jago", incProdSig.destinationPocket)
        assertEquals("gopay.notif.incoming_id", incProdSig.archetypeId)
        assertEquals("GoPay", incProdSig.claims.paymentRail?.value)
        assertEquals(FieldPriority.RAIL_FALLBACK, incProdSig.claims.what?.priority)

        // Unobserved formats must stay Unparsed (strict no-synthetic-archetype rule)
        val unobservedInputs = listOf(
            RawNotificationInput("gp-un-1", "com.gojek.gopay", "Top up berhasil", "Top up Rp50.000 udah masuk.", postedAt = postedAt),
            RawNotificationInput("gp-un-2", "com.gojek.gopay", "Top up successful", "Top up of Rp92.000 via BNI is successful.", postedAt = postedAt),
            RawNotificationInput("gp-un-3", "com.gojek.gopay", "GoPay", "Kamu menerima Rp50.000 dari Budi.", postedAt = postedAt),
            RawNotificationInput("gp-un-4", "com.gojek.gopay", "GoPay", "You've received Rp50.000 from Alice.", postedAt = postedAt)
        )
        for (input in unobservedInputs) {
            assertTrue("Expected Unparsed for ${input.id}", GoPayHandler.parseNotification(input) is HandlerParseResult.Unparsed)
        }

        // Observed promos & insights route to Unparsed (binary parser, no marketing denylist)
        val unparsedNoiseInputs = listOf(
            RawNotificationInput("gp-fp-3", "com.gojek.gopay", "0% khusus yang terpilih", "Aktifkan GoPay Later sekarang, bunga SELALU 0%!", postedAt = postedAt),
            RawNotificationInput("gp-fp-4", "com.gojek.gopay", "Netflix & Chill, GRATIS 1 Bulan!", "User, ambil voucher Netflix GRATIS 1 bulan! Klaim sekarang!", postedAt = postedAt),
            RawNotificationInput("gp-fp-5", "com.gojek.gopay", "Lanjutin pembelian tiket XXI-mu", "Dapetin GRATIS biaya admin!", postedAt = postedAt),
            RawNotificationInput("gp-fp-6", "com.gojek.gopay", "Ada hadiah kalo kamu transfer", "Tiap kamu transfer ke sesama GoPay, ada kartu gosok berhadiah s.d. 100rb Coins.", postedAt = postedAt),
            RawNotificationInput("gp-fp-7", "com.gojek.gopay", "See what you spent on last month", "You spent on 8 categories in December. Learn more to stay in control of your expenses.", postedAt = postedAt),
            RawNotificationInput("gp-fp-8", "com.gojek.gopay", "See what you spent on last month", "You spent Rp500.000 on 8 categories in December. Learn more to stay in control of your expenses.", postedAt = postedAt)
        )
        for (input in unparsedNoiseInputs) {
            assertTrue("Expected Unparsed for ${input.id}", GoPayHandler.parseNotification(input) is HandlerParseResult.Unparsed)
        }

        // Only observed GoPay archetypes registered
        assertEquals(
            setOf(
                "gopay.notif.paid_at_id",
                "gopay.notif.topup_id",
                "gopay.notif.incoming_id"
            ),
            GoPayHandler.archetypes.map { it.id }.toSet()
        )
    }

    @Test
    fun reparsesFourPreviouslyUnparsedLogPayloads() {
        val logTransfer = HandlerSignalLog(
            id = "rep-1",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Format notifikasi Bank Jago belum cocok dengan arketipe yang dikenali",
            rawSummary = "Jago — You've transferred Rp75.000 to JOHN DOE. Need help? Contact Tanya Jago at 1500 746.",
            rawPayload = """{"packageName":"com.jago.digitalBanking","title":"Jago","text":"You've transferred Rp75.000 to JOHN DOE. Need help? Contact Tanya Jago at 1500 746.","bigText":"You've transferred Rp75.000 to JOHN DOE. Need help? Contact Tanya Jago at 1500 746.","subText":null,"postedAt":"2027-01-01T15:17:47.984Z"}""",
            linkedEntryId = null,
            occurredAt = "2027-01-01T15:17:47.984Z",
            createdAt = "2027-01-01T15:17:48.273Z"
        )
        val res1 = SignalReparser.reparse(logTransfer)
        assertTrue(res1 is SignalReparseOutcome.Parsed)
        val sig1 = (res1 as SignalReparseOutcome.Parsed).signal
        assertEquals(TransactionKind.EXPENSE, sig1.kind)
        assertEquals(75_000L, sig1.amount)
        assertEquals("JOHN DOE", sig1.merchant)

        val logPocketMove = HandlerSignalLog(
            id = "rep-2",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Format notifikasi Bank Jago belum cocok dengan arketipe yang dikenali",
            rawSummary = "Jago — You've moved Rp104.000 out of your GoPay Tabungan Pocket. Need help? Contact Tanya Jago at 1500 746.",
            rawPayload = """{"packageName":"com.jago.digitalBanking","title":"Jago","text":"You've moved Rp104.000 out of your GoPay Tabungan Pocket. Need help? Contact Tanya Jago at 1500 746.","bigText":"You've moved Rp104.000 out of your GoPay Tabungan Pocket. Need help? Contact Tanya Jago at 1500 746.","subText":null,"postedAt":"2027-01-01T15:06:00.490Z"}""",
            linkedEntryId = null,
            occurredAt = "2027-01-01T15:06:00.490Z",
            createdAt = "2027-01-01T15:06:00.740Z"
        )
        val res2 = SignalReparser.reparse(logPocketMove)
        assertTrue(res2 is SignalReparseOutcome.Parsed)
        val sig2 = (res2 as SignalReparseOutcome.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, sig2.kind)
        assertEquals(104_000L, sig2.amount)
        assertEquals("Dari GoPay Tabungan", sig2.merchant)

        val logGopayIncoming = HandlerSignalLog(
            id = "rep-3",
            handlerId = "gopay",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Format notifikasi GoPay belum cocok dengan arketipe yang dikenali",
            rawSummary = "GoPay — Anda telah menerima Tabungan by Jago sebanyak Rp92.000.",
            rawPayload = """{"packageName":"com.gojek.gopay","title":"GoPay","text":"Anda telah menerima Tabungan by Jago sebanyak Rp92.000.","bigText":"Anda telah menerima Tabungan by Jago sebanyak Rp92.000.","subText":null,"postedAt":"2027-01-01T15:01:52.495Z"}""",
            linkedEntryId = null,
            occurredAt = "2027-01-01T15:01:52.495Z",
            createdAt = "2027-01-01T15:01:52.730Z"
        )
        val res3 = SignalReparser.reparse(logGopayIncoming)
        assertTrue(res3 is SignalReparseOutcome.Parsed)
        val sig3 = (res3 as SignalReparseOutcome.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, sig3.kind)
        assertEquals(92_000L, sig3.amount)
        assertEquals("Tabungan by Jago", sig3.merchant)
        assertEquals("Tabungan by Jago", sig3.destinationPocket)

        val logGopayTopup = HandlerSignalLog(
            id = "rep-4",
            handlerId = "gopay",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "Format notifikasi GoPay belum cocok dengan arketipe yang dikenali",
            rawSummary = "Top up berhasil — Top up Rp92.000 via BNI udah masuk.",
            rawPayload = """{"packageName":"com.gojek.gopay","title":"Top up berhasil","text":"Top up Rp92.000 via BNI udah masuk.","bigText":"Top up Rp92.000 via BNI udah masuk.","subText":null,"postedAt":"2027-01-01T15:01:52.340Z"}""",
            linkedEntryId = null,
            occurredAt = "2027-01-01T15:01:52.340Z",
            createdAt = "2027-01-01T15:01:52.629Z"
        )
        val res4 = SignalReparser.reparse(logGopayTopup)
        assertTrue(res4 is SignalReparseOutcome.Parsed)
        val sig4 = (res4 as SignalReparseOutcome.Parsed).signal
        assertEquals(TransactionKind.TRANSFER, sig4.kind)
        assertEquals(92_000L, sig4.amount)
        assertEquals("Top up via BNI", sig4.merchant)
    }

    private fun parseFlatJsonLine(line: String): Map<String, String?> {
        val map = linkedMapOf<String, String?>()
        var pos = 0
        fun skipWs() {
            while (pos < line.length && line[pos].isWhitespace()) pos++
        }
        fun parseString(): String {
            skipWs()
            require(pos < line.length && line[pos] == '"') { "Expected string quote at $pos in $line" }
            pos++
            val sb = StringBuilder()
            while (pos < line.length) {
                val ch = line[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(pos < line.length) { "Truncated escape at $pos" }
                        when (val esc = line[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                val hex = line.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> error("Unsupported escape \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string in $line")
        }

        skipWs()
        require(pos < line.length && line[pos] == '{') { "Expected '{' in $line" }
        pos++
        skipWs()
        if (pos < line.length && line[pos] == '}') return map
        while (pos < line.length) {
            val key = parseString()
            skipWs()
            require(pos < line.length && line[pos] == ':') { "Expected ':' after $key" }
            pos++
            skipWs()
            val value = if (line.startsWith("null", pos)) {
                pos += 4
                null
            } else {
                parseString()
            }
            map[key] = value
            skipWs()
            when (line[pos]) {
                ',' -> pos++
                '}' -> return map
                else -> error("Expected ',' or '}' at $pos in $line")
            }
        }
        error("Unterminated object in $line")
    }

    @Test
    fun validatesAllHandlerArchetypeSampleFixtures() {
        val stream = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("fixtures/archetypes/notification-samples.jsonl")
        ) { "Missing notification-samples.jsonl fixture" }
        val lines = stream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        assertTrue(lines.isNotEmpty())

        val coveredNotifArchetypes = mutableSetOf<String>()
        val seenIds = mutableSetOf<String>()

        for (line in lines) {
            val row = parseFlatJsonLine(line)
            val id = checkNotNull(row["id"]) { "Missing id in $line" }
            assertTrue("Duplicate fixture id: $id", seenIds.add(id))
            assertEquals("Only observed samples are allowed in fixtures ($id)", "observed", row["provenance"])
            val expectedHandlerId = checkNotNull(row["handlerId"]) { "Missing handlerId in $id" }
            val expectedArchetypeId = checkNotNull(row["archetypeId"]) { "Missing archetypeId in $id" }
            val expectedOutcome = checkNotNull(row["expectedOutcome"]) { "Missing expectedOutcome in $id" }
            val expectedAmount = row["expectedAmount"]?.toLong()
            val expectedMerchant = row["expectedMerchant"]
            val expectedSourcePocket = row["expectedSourcePocket"]
            val expectedDestinationPocket = row["expectedDestinationPocket"]

            val notif = RawNotificationInput(
                id = id,
                packageName = checkNotNull(row["packageName"]) { "Missing packageName in $id" },
                title = row["title"].orEmpty(),
                text = row["text"].orEmpty(),
                postedAt = checkNotNull(row["postedAt"]) { "Missing postedAt in $id" }
            )
            val handler = checkNotNull(HandlerRegistry.findForNotification(notif)) {
                "No handler found for fixture $id (${notif.packageName})"
            }
            assertEquals("Handler mismatch for $id", expectedHandlerId, handler.id)

            val result = handler.parseNotification(notif)
            if (expectedOutcome == "unparsed") {
                assertTrue("Expected Unparsed for $id, got $result", result is HandlerParseResult.Unparsed)
                val asLog = HandlerSignalLog(
                    id = id,
                    handlerId = handler.id,
                    channel = EvidenceChannel.ANDROID_NOTIFICATION,
                    outcome = "unparsed",
                    amount = null,
                    merchant = null,
                    reason = (result as HandlerParseResult.Unparsed).reason,
                    rawSummary = "${notif.title} — ${notif.text}".take(140),
                    rawPayload = SignalReparser.encodeNotificationPayload(notif),
                    linkedEntryId = null,
                    occurredAt = notif.postedAt,
                    createdAt = notif.postedAt
                )
                assertFalse(
                    "Observed non-tx unparsed sample $id should not contain an exact Rp amount",
                    SignalReparser.hasExactIdrAmount(asLog)
                )
            } else {
                assertTrue("Expected Parsed for $id, got $result", result is HandlerParseResult.Parsed)
                val sig = (result as HandlerParseResult.Parsed).signal
                assertEquals("Archetype mismatch for $id", expectedArchetypeId, sig.archetypeId)
                assertEquals("Outcome mismatch for $id", expectedOutcome, sig.kind.value)
                assertEquals("Amount mismatch for $id", expectedAmount, sig.amount)
                assertEquals("Merchant mismatch for $id", expectedMerchant, sig.merchant)
                assertEquals("Source pocket mismatch for $id", expectedSourcePocket, sig.sourcePocket)
                assertEquals("Destination pocket mismatch for $id", expectedDestinationPocket, sig.destinationPocket)
                coveredNotifArchetypes.add(sig.archetypeId)
            }
        }

        val registeredNotifArchetypes = HandlerRegistry.handlers
            .flatMap { it.archetypes }
            .filter { it.channel == InputChannel.ANDROID_NOTIFICATION }
            .map { it.id }
            .toSet()
        val missingNotifArchetypes = registeredNotifArchetypes - coveredNotifArchetypes
        assertTrue("Missing notification archetype samples: $missingNotifArchetypes", missingNotifArchetypes.isEmpty())

        // Email fixtures — verify all registered EMAIL archetypes are covered by real observed fixtures
        val emailExpectations = listOf(
            Triple("jago_qris-payment.eml", "bank_jago.email.tx_summary", TransactionKind.EXPENSE),
            Triple("jago_pocket-transfer.eml", "bank_jago.email.pocket_move_en", TransactionKind.TRANSFER),
            Triple("jago_incoming-transfer.eml", "bank_jago.email.incoming_en", TransactionKind.INCOME)
        )
        val coveredEmailArchetypes = mutableSetOf<String>()
        for ((fileName, expectedArch, expectedKind) in emailExpectations) {
            val email = loadEmailFixture(fileName)
            val handler = checkNotNull(HandlerRegistry.findForEmail(email)) {
                "No email handler found for $fileName"
            }
            val result = handler.parseEmail(email)
            assertTrue("Expected Parsed for $fileName, got $result", result is HandlerParseResult.Parsed)
            val sig = (result as HandlerParseResult.Parsed).signal
            assertEquals("Archetype mismatch for $fileName", expectedArch, sig.archetypeId)
            assertEquals("Kind mismatch for $fileName", expectedKind, sig.kind)
            coveredEmailArchetypes.add(sig.archetypeId)
        }

        val registeredEmailArchetypes = HandlerRegistry.handlers
            .flatMap { it.archetypes }
            .filter { it.channel == InputChannel.EMAIL }
            .map { it.id }
            .toSet()
        val missingEmailArchetypes = registeredEmailArchetypes - coveredEmailArchetypes
        assertTrue("Missing email archetype samples: $missingEmailArchetypes", missingEmailArchetypes.isEmpty())
    }

    @Test
    fun detectsExactIdrAmountAndRejectsShorthand() {
        assertEquals(12_000L, IdrAndWib.extractExactIdrAmount("You paid Rp 12.000 to Warung"))
        assertEquals(42_200L, IdrAndWib.extractExactIdrAmount("Top up Rp42.200 via BNI"))
        assertEquals(50_000L, IdrAndWib.extractExactIdrAmount("IDR 50.000"))
        assertEquals(2_500L, IdrAndWib.extractExactIdrAmount("Cuma Rp2.500 bisa dapet voucher"))

        assertNull(IdrAndWib.extractExactIdrAmount("Tap to get up to a Rp500K bonus"))
        assertNull(IdrAndWib.extractExactIdrAmount("Diskon hingga Rp 50rb pakai GoPay"))
        assertNull(IdrAndWib.extractExactIdrAmount("Berhadiah s.d. 100rb Coins"))
        assertNull(IdrAndWib.extractExactIdrAmount("Cashback Rp 1,5jt"))
        assertNull(IdrAndWib.extractExactIdrAmount("Rp 0"))
        assertNull(IdrAndWib.extractExactIdrAmount("42 GoPay Coins"))

        val longTextWithAmount = "A".repeat(160) + " Rp 15.000"
        val longNotif = RawNotificationInput(
            id = "long-1",
            packageName = "com.jago.digitalBanking",
            title = "Jago",
            text = longTextWithAmount,
            bigText = longTextWithAmount,
            postedAt = "2027-01-02T05:00:00.000Z"
        )
        val longLog = HandlerSignalLog(
            id = "log-long",
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = "unparsed",
            amount = null,
            merchant = null,
            reason = "unparsed",
            rawSummary = longTextWithAmount.take(140),
            rawPayload = SignalReparser.encodeNotificationPayload(longNotif),
            linkedEntryId = null,
            occurredAt = longNotif.postedAt,
            createdAt = longNotif.postedAt
        )
        assertTrue(SignalReparser.hasExactIdrAmount(longLog))
    }

    @Test
    fun selectsOnlyOldOrExcessNonNominalUnparsedLogsForPruning() {
        val nowIso = "2027-01-10T00:00:00.000Z"
        val nowMs = IdrAndWib.parseIsoToEpochMs(nowIso)!!

        fun mkLog(id: String, outcome: String, createdAt: String, text: String) = HandlerSignalLog(
            id = id,
            handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION,
            outcome = outcome,
            amount = if (outcome == "expense") 10_000L else null,
            merchant = null,
            reason = null,
            rawSummary = text,
            rawPayload = SignalReparser.encodeNotificationPayload(
                RawNotificationInput(id, "com.jago.digitalBanking", "Jago", text, postedAt = createdAt)
            ),
            linkedEntryId = null,
            occurredAt = createdAt,
            createdAt = createdAt
        )

        val logs = listOf(
            mkLog("keep-parsed", "expense", "2026-12-01T00:00:00.000Z", "Paid Rp 10.000"),
            mkLog("keep-exact-unparsed", "unparsed", "2026-12-01T00:00:00.000Z", "New format Rp 10.000"),
            mkLog("keep-legacy-ignored", "ignored", "2026-12-01T00:00:00.000Z", "Old promo"),
            mkLog("keep-new-1", "unparsed", "2027-01-09T12:00:00.000Z", "Promo A Rp500K"),
            mkLog("keep-new-2", "unparsed", "2027-01-08T12:00:00.000Z", "Promo B"),
            mkLog("prune-cap", "unparsed", "2027-01-07T12:00:00.000Z", "Promo C"),
            mkLog("prune-old", "unparsed", "2027-01-01T12:00:00.000Z", "Promo D")
        )

        val toPrune = SignalReparser.selectNonNominalUnparsedLogIdsToPrune(
            logs = logs,
            nowEpochMs = nowMs,
            maxAgeDays = 7,
            maxCount = 2
        )
        assertEquals(setOf("prune-cap", "prune-old"), toPrune.toSet())
    }

    @Test
    fun compilesAndMatchesDeclarativeSlotTemplates() {
        val help = mapOf("help" to "Need help? Call 1500 746.")

        // 1. Named slots in either order + optional boilerplate fragment
        val paid = SlotTemplateCompiler.compile("You have paid {amount} to {merchant}.{help?}", help)
        val paidWithHelp = paid.match("You have paid Rp 12.000 to RM MITRA QR. Need help? Call 1500 746.")
        assertEquals(mapOf("amount" to "12.000", "merchant" to "RM MITRA QR"), paidWithHelp)
        val paidWithoutHelp = paid.match("You have paid Rp 12.000 to RM MITRA QR.")
        assertEquals(mapOf("amount" to "12.000", "merchant" to "RM MITRA QR"), paidWithoutHelp)

        val reversed = SlotTemplateCompiler.compile("Anda telah menerima {source} sebanyak {amount}.")
        val revHit = reversed.match("Anda telah menerima Tabungan by Jago sebanyak Rp92.000.")
        assertEquals(mapOf("source" to "Tabungan by Jago", "amount" to "92.000"), revHit)

        // 2. Rejects shorthand amounts & non-anchored substrings
        assertNull(paid.match("You have paid Rp500K to Promo Store."))
        assertNull(paid.match("You have paid Rp 50rb to Promo Store."))
        assertNull(paid.match("Extra prefix You have paid Rp 12.000 to RM MITRA QR."))
        assertNull(paid.match("You have paid Rp 12.000 to RM MITRA QR. Extra suffix"))

        // 3. Rejects timestamp as {merchant}
        val atMerchant = SlotTemplateCompiler.compile("Paid {amount} at {merchant}!")
        assertNull(atMerchant.match("Paid Rp 12.000 at 14:30!"))
        assertEquals(mapOf("amount" to "12.000", "merchant" to "Indomaret"), atMerchant.match("Paid Rp 12.000 at Indomaret!"))

        // 4. Fail-fast validation on unknown slot, unknown fragment, and duplicate value slot
        var failed = false
        try {
            SlotTemplateCompiler.compile("Paid {unknown} to {merchant}.")
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Expected IllegalArgumentException for unknown slot", failed)

        failed = false
        try {
            SlotTemplateCompiler.compile("Paid {amount} to {merchant}.{missing?}")
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Expected IllegalArgumentException for unknown fragment", failed)

        failed = false
        try {
            SlotTemplateCompiler.compile("Moved {amount} and {amount}.")
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Expected IllegalArgumentException for duplicate slot", failed)
    }

    @Test
    fun roundTripsKindAndDirectionClaimsAndRespectsPriorityOverride() {
        val original = EvidenceClaims(
            amount = FieldClaim(50_000L, FieldPriority.BANK_RECEIPT_FACT),
            kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.BANK_RECEIPT_FACT),
            direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.BANK_RECEIPT_FACT),
            destinationPocket = FieldClaim("GoPay Tabungan", FieldPriority.BANK_RECEIPT_FACT)
        )
        val decoded = ClaimsCodec.decode(ClaimsCodec.encode(original))
        assertEquals(original, decoded)

        val base = mkEntry("k1", 50_000L, "2027-01-01", kind = TransactionKind.EXPENSE)
        val notifEv = EntryEvidence(
            id = "ev-n", entryId = "k1", handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 50_000L, merchant = "JOHN DOE",
            occurredAt = "2027-01-01T05:00:00.000Z", rawSummary = "n", rawPayload = "{}",
            createdAt = "2027-01-01T05:00:00.000Z", archetypeId = "bank_jago.notif.paid_to_en",
            claims = EvidenceClaims(
                amount = FieldClaim(50_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                kind = FieldClaim(TransactionKind.EXPENSE.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
            )
        )
        val emailEv = EntryEvidence(
            id = "ev-e", entryId = "k1", handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL, externalTxId = "TX-1",
            amount = 50_000L, merchant = "JOHN DOE",
            occurredAt = "2027-01-01T05:00:00.000Z", rawSummary = "e", rawPayload = "{}",
            createdAt = "2027-01-01T06:00:00.000Z", archetypeId = "bank_jago.email.tx_summary",
            claims = EvidenceClaims(
                amount = FieldClaim(50_000L, FieldPriority.BANK_RECEIPT_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.BANK_RECEIPT_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val afterEmail = EntryProjector.project(base, listOf(notifEv, emailEv))
        assertEquals(TransactionKind.TRANSFER, afterEmail.kind)

        val manualEv = EntryEvidence(
            id = "ev-m", entryId = "k1", handlerId = "manual",
            channel = EvidenceChannel.MANUAL, externalTxId = null,
            amount = 50_000L, merchant = "JOHN DOE",
            occurredAt = "2027-01-01T05:00:00.000Z", rawSummary = "m", rawPayload = "{}",
            createdAt = "2027-01-01T05:30:00.000Z", archetypeId = "manual.fortification",
            claims = EvidenceClaims(
                kind = FieldClaim(TransactionKind.EXPENSE.value, FieldPriority.USER_EXPLICIT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.USER_EXPLICIT)
            )
        )
        val afterManual = EntryProjector.project(base, listOf(notifEv, manualEv, emailEv))
        assertEquals(TransactionKind.EXPENSE, afterManual.kind)

        // Legacy claimless evidence preserves base.kind and base.direction
        val legacyEv = EntryEvidence(
            id = "ev-leg", entryId = "k1", handlerId = "bank-jago",
            channel = EvidenceChannel.EMAIL, externalTxId = null,
            amount = 50_000L, merchant = "Old Store",
            occurredAt = "2027-01-01T05:00:00.000Z", rawSummary = "leg", rawPayload = "{}",
            createdAt = "2027-01-01T05:00:00.000Z"
        )
        val legacyBase = base.copy(kind = TransactionKind.INCOME, direction = TransactionDirection.IN)
        val afterLegacy = EntryProjector.project(legacyBase, listOf(legacyEv))
        assertEquals(TransactionKind.INCOME, afterLegacy.kind)
        assertEquals(TransactionDirection.IN, afterLegacy.direction)
    }

    @Test
    fun parsesGoPayNonPocketIncomingAsIncome() {
        val res = GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "gp-in-budi",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Anda telah menerima Budi sebanyak Rp50.000.",
                postedAt = "2027-01-01T15:01:52.495Z"
            )
        )
        assertTrue(res is HandlerParseResult.Parsed)
        val sig = (res as HandlerParseResult.Parsed).signal
        assertEquals(TransactionKind.INCOME, sig.kind)
        assertEquals(TransactionDirection.IN, sig.direction)
        assertEquals(50_000L, sig.amount)
        assertEquals("Budi", sig.merchant)
        assertNull(sig.destinationPocket)
        assertEquals(FieldPriority.NOTIF_FACT, sig.claims.what?.priority)
    }

    @Test
    fun reconcilesComplementaryTransferBurstAndRejectsDuplicateArchetype() {
        val topupSig = (GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "burst-1",
                packageName = "com.gojek.gopay",
                title = "Top up berhasil",
                text = "Top up Rp92.000 via BNI udah masuk.",
                postedAt = "2027-01-01T15:01:52.340Z"
            )
        ) as HandlerParseResult.Parsed).signal

        val incomingSig = (GoPayHandler.parseNotification(
            RawNotificationInput(
                id = "burst-2",
                packageName = "com.gojek.gopay",
                title = "GoPay",
                text = "Anda telah menerima Tabungan by Jago sebanyak Rp92.000.",
                postedAt = "2027-01-01T15:01:52.495Z"
            )
        ) as HandlerParseResult.Parsed).signal

        fun toEv(entryId: String, evId: String, sig: ParsedSignal, createdAt: String) = EntryEvidence(
            id = evId, entryId = entryId, handlerId = sig.handlerId, channel = sig.channel,
            externalTxId = sig.externalTxId, amount = sig.amount, merchant = sig.merchant,
            occurredAt = sig.occurredAt, rawSummary = sig.rawSummary, rawPayload = sig.rawPayload,
            createdAt = createdAt, archetypeId = sig.archetypeId, claims = sig.claims
        )

        // Order 1: topup arrives first, incoming merges into it
        val topupEv1 = toEv("b1", "ev-t1", topupSig, topupSig.occurredAt)
        val entryTopupFirst = EntryProjector.project(
            mkEntry("b1", 92_000L, "2027-01-01", kind = TransactionKind.TRANSFER)
                .copy(handlerId = "gopay", direction = TransactionDirection.IN),
            listOf(topupEv1)
        )
        val match1 = Reconciler.findMatchingEntry(
            incomingSig, listOf(entryTopupFirst),
            incomingRole = GoPayHandler.role, incomingPartnerAliases = GoPayHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("complementary_transfer_pair", match1.reason)
        val projected1 = EntryProjector.project(entryTopupFirst, listOf(topupEv1, toEv("b1", "ev-i1", incomingSig, incomingSig.occurredAt)))
        assertEquals("Top up via BNI", projected1.merchant)
        assertEquals("Tabungan by Jago", projected1.destinationPocket)

        // Order 2: incoming arrives first, topup merges into it
        val incomingEv2 = toEv("b2", "ev-i2", incomingSig, incomingSig.occurredAt)
        val entryIncomingFirst = EntryProjector.project(
            mkEntry("b2", 92_000L, "2027-01-01", kind = TransactionKind.TRANSFER)
                .copy(handlerId = "gopay", direction = TransactionDirection.IN),
            listOf(incomingEv2)
        )
        val match2 = Reconciler.findMatchingEntry(
            topupSig, listOf(entryIncomingFirst),
            incomingRole = GoPayHandler.role, incomingPartnerAliases = GoPayHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("complementary_transfer_pair", match2.reason)
        val projected2 = EntryProjector.project(entryIncomingFirst, listOf(incomingEv2, toEv("b2", "ev-t2", topupSig, topupSig.occurredAt)))
        assertEquals("Top up via BNI", projected2.merchant)
        assertEquals("Tabungan by Jago", projected2.destinationPocket)

        // Same archetypeId duplicate must NOT merge
        val dupTopup = topupSig.copy(occurredAt = "2027-01-01T15:01:55.000Z")
        assertTrue(
            Reconciler.findMatchingEntry(
                dupTopup, listOf(entryTopupFirst),
                incomingRole = GoPayHandler.role, incomingPartnerAliases = GoPayHandler.partnerRailAliases
            ) is ReconcileDecision.NoMatch
        )
    }

    @Test
    fun reconcilesTransferModeAPocketAndModeBLegPairs() {
        val jagoNotifEv = EntryEvidence(
            id = "jn-1", entryId = "t1", handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 104_000L, merchant = "Dari GoPay Tabungan",
            occurredAt = "2027-01-01T15:06:00.490Z", rawSummary = "jago notif", rawPayload = "{}",
            createdAt = "2027-01-01T15:06:00.490Z", archetypeId = "bank_jago.notif.pocket_out_en",
            claims = EvidenceClaims(
                amount = FieldClaim(104_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                occurredAt = FieldClaim("2027-01-01T15:06:00.490Z", FieldPriority.NOTIF_TIMESTAMP),
                what = FieldClaim("Dari GoPay Tabungan", FieldPriority.NOTIF_FACT),
                sourcePocket = FieldClaim("GoPay Tabungan", FieldPriority.NOTIF_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
            )
        )
        val jagoEntry = EntryProjector.project(
            mkEntry("t1", 104_000L, "2027-01-01", kind = TransactionKind.TRANSFER),
            listOf(jagoNotifEv)
        )

        // Mode A: source_pocket match enriches destinationPocket
        val pocketEmailSig = ParsedSignal(
            handlerId = "bank-jago", channel = EvidenceChannel.EMAIL,
            amount = 104_000L, direction = TransactionDirection.OUT, kind = TransactionKind.TRANSFER,
            merchant = "GoPay Tabungan → Main Pocket", occurredAt = "2027-01-01T15:10:00.000Z",
            sourcePocket = "GoPay Tabungan", destinationPocket = "Main Pocket",
            rawSummary = "email", rawPayload = "{}", archetypeId = "bank_jago.email.pocket_move_en",
            claims = EvidenceClaims(
                amount = FieldClaim(104_000L, FieldPriority.BANK_RECEIPT_FACT),
                sourcePocket = FieldClaim("GoPay Tabungan", FieldPriority.BANK_RECEIPT_FACT),
                destinationPocket = FieldClaim("Main Pocket", FieldPriority.BANK_RECEIPT_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.BANK_RECEIPT_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val modeAMatch = Reconciler.findMatchingEntry(pocketEmailSig, listOf(jagoEntry)) as ReconcileDecision.AutoMerge
        assertEquals("source_pocket", modeAMatch.reason)

        // Mode B: cross-account opposite-direction TRANSFER legs pair within 10 min
        val gopayLeg = ParsedSignal(
            handlerId = "gopay", channel = EvidenceChannel.ANDROID_NOTIFICATION,
            amount = 104_000L, direction = TransactionDirection.IN, kind = TransactionKind.TRANSFER,
            merchant = "Top up via Jago", occurredAt = "2027-01-01T15:06:05.000Z",
            rawSummary = "gopay leg", rawPayload = "{}", archetypeId = "gopay.notif.topup_id",
            claims = EvidenceClaims(
                amount = FieldClaim(104_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.IN.value, FieldPriority.NOTIF_FACT)
            )
        )
        val modeBMatch = Reconciler.findMatchingEntry(
            gopayLeg, listOf(jagoEntry),
            incomingRole = GoPayHandler.role, incomingPartnerAliases = GoPayHandler.partnerRailAliases
        ) as ReconcileDecision.AutoMerge
        assertEquals("linked_transfer_pair", modeBMatch.reason)

        // Mode A: EXPENSE notif + self-recipient TRANSFER email merge and upgrade kind
        val selfNotifEv = EntryEvidence(
            id = "sn-1", entryId = "s1", handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 75_000L, merchant = "JOHN DOE",
            occurredAt = "2027-01-01T15:17:47.000Z", rawSummary = "self notif", rawPayload = "{}",
            createdAt = "2027-01-01T15:17:47.000Z", archetypeId = "bank_jago.notif.paid_to_en",
            claims = EvidenceClaims(
                amount = FieldClaim(75_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                what = FieldClaim("JOHN DOE", FieldPriority.NOTIF_FACT),
                kind = FieldClaim(TransactionKind.EXPENSE.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
            )
        )
        val selfEntry = EntryProjector.project(
            mkEntry("s1", 75_000L, "2027-01-01", kind = TransactionKind.EXPENSE),
            listOf(selfNotifEv)
        )
        val selfEmailSig = ParsedSignal(
            handlerId = "bank-jago", channel = EvidenceChannel.EMAIL,
            amount = 75_000L, direction = TransactionDirection.OUT, kind = TransactionKind.TRANSFER,
            merchant = "John Doe", occurredAt = "2027-01-01T15:18:00.000Z",
            rawSummary = "self email", rawPayload = "{}", archetypeId = "bank_jago.email.tx_summary",
            claims = EvidenceClaims(
                amount = FieldClaim(75_000L, FieldPriority.BANK_RECEIPT_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.BANK_RECEIPT_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.BANK_RECEIPT_FACT)
            )
        )
        val selfMatch = Reconciler.findMatchingEntry(selfEmailSig, listOf(selfEntry)) as ReconcileDecision.AutoMerge
        assertEquals("attribute_fingerprint", selfMatch.reason)
    }

    @Test
    fun runwayEngineAppliesOnlyCycleTopUpIncomeAndHealsBuffer() {
        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11"))

        val unassignedInc = mkEntry("u1", 500_000L, "2026-10-01", kind = TransactionKind.INCOME)
            .copy(direction = TransactionDirection.IN, incomeDisposition = IncomeDisposition.UNASSIGNED)
        val repaymentInc = mkEntry("r1", 300_000L, "2026-10-01", kind = TransactionKind.INCOME)
            .copy(direction = TransactionDirection.IN, incomeDisposition = IncomeDisposition.RECEIVABLE_REPAYMENT)
        val transfer = mkEntry("t1", 400_000L, "2026-10-01", kind = TransactionKind.TRANSFER)

        val baselineSnap = RunwayEngine.computeRunwaySnapshot(
            ledger, pace,
            listOf(unassignedInc, repaymentInc, transfer),
            todayDateKey = "2026-10-02"
        )
        assertEquals(1_000_000L, baselineSnap.ownedLiquidFunds)
        assertEquals(0L, baselineSnap.addedIncomeFunds)
        // u1 (500k UNASSIGNED) + r1 (300k unlinked RECEIVABLE_REPAYMENT) = 800k unassigned physical cash
        assertEquals(800_000L, baselineSnap.unassignedIncomeTotal)
        assertEquals(1_800_000L, baselineSnap.expectedPhysicalCash)
        assertEquals(80_000L, baselineSnap.dailySummaries["2026-10-01"]?.startingAllowance)
        assertEquals(80_000L, baselineSnap.todayAllowance)

        // Day 1 overspend eats 100k of buffer -> buffer 100k.
        // Day 2 receives 190k CYCLE_TOPUP -> F_owned = 1,010,000, buffer healed to 290,000 (9 days * 80k = 720k).
        val day1Expense = mkEntry("e1", 180_000L, "2026-10-01")
        val day2TopUp = mkEntry("inc2", 190_000L, "2026-10-02", kind = TransactionKind.INCOME)
            .copy(direction = TransactionDirection.IN, incomeDisposition = IncomeDisposition.CYCLE_TOPUP)
        val healedSnap = RunwayEngine.computeRunwaySnapshot(
            ledger, pace,
            listOf(day1Expense, day2TopUp, unassignedInc, repaymentInc, transfer),
            todayDateKey = "2026-10-02"
        )
        assertEquals(1_010_000L, healedSnap.ownedLiquidFunds)
        assertEquals(190_000L, healedSnap.addedIncomeFunds)
        assertEquals(80_000L, healedSnap.dailySummaries["2026-10-01"]?.startingAllowance)
        assertEquals(290_000L, healedSnap.surplusBuffer)
        assertEquals(80_000L, healedSnap.todayAllowance)
    }

    @Test
    fun runwayEngineTracksDitalanginAndCashLoanWithoutDoubleCounting() {
        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11"))

        val ditalanginActive = PayableRecord(
            id = "p1", entryId = null,
            counterparty = "Budi", origin = PayableOrigin.DITALANGIN,
            amountTotal = 50_000L, amountSettled = 0L, status = PayableStatus.ACTIVE,
            note = "Nasi padang", occurredDateKey = "2026-10-01",
            createdAt = "2026-10-01T05:00:00.000Z", updatedAt = "2026-10-01T05:00:00.000Z"
        )
        val snapBeforeRepay = RunwayEngine.computeRunwaySnapshot(
            ledger, pace, emptyList(), todayDateKey = "2026-10-01", payables = listOf(ditalanginActive)
        )
        assertEquals(80_000L, snapBeforeRepay.safeToSpendToday)
        assertEquals(1_000_000L, snapBeforeRepay.trackedLiquidFunds)
        assertEquals(950_000L, snapBeforeRepay.ownedLiquidFunds)
        assertEquals(0L, snapBeforeRepay.totalSpent)
        assertEquals(50_000L, snapBeforeRepay.activeDebtTotal)
        // Physical cash hasn't left yet -> C_liquid = 1,000k, F_owned = 950k, C_expected = 1,000k
        assertEquals(1_000_000L, snapBeforeRepay.expectedPhysicalCash)
        assertEquals(1_000_000L, snapBeforeRepay.dailySummaries["2026-10-01"]!!.remainingFundsAfter)

        val ditalanginSettled = ditalanginActive.copy(amountSettled = 50_000L, status = PayableStatus.SETTLED)
        val repayExpense = mkEntry("rep1", 50_000L, "2026-10-02").copy(debtRepaidTotal = 50_000L)
        val snapAfterRepay = RunwayEngine.computeRunwaySnapshot(
            ledger, pace, listOf(repayExpense), todayDateKey = "2026-10-02", payables = listOf(ditalanginSettled)
        )
        assertEquals(0L, snapAfterRepay.totalSpent)
        assertEquals(950_000L, snapAfterRepay.trackedLiquidFunds)
        assertEquals(950_000L, snapAfterRepay.ownedLiquidFunds)
        assertEquals(0L, snapAfterRepay.activeDebtTotal)
        assertEquals(950_000L, snapAfterRepay.expectedPhysicalCash)
        assertEquals(80_000L, snapAfterRepay.safeToSpendToday)
        assertEquals(230_000L, snapAfterRepay.surplusBuffer)
        assertEquals(0L, snapAfterRepay.entryImpacts["rep1"]!!.overspendPortion)
        assertEquals(950_000L, snapAfterRepay.dailySummaries["2026-10-02"]!!.remainingFundsAfter)

        val loanIncome = mkEntry("inc-loan", 200_000L, "2026-10-01", kind = TransactionKind.INCOME)
            .copy(direction = TransactionDirection.IN, incomeDisposition = IncomeDisposition.LOAN_BORROWED)
        val cashLoanActive = PayableRecord(
            id = "p2", entryId = "inc-loan",
            counterparty = "Alice", origin = PayableOrigin.CASH_LOAN,
            amountTotal = 200_000L, amountSettled = 0L, status = PayableStatus.ACTIVE,
            note = null, occurredDateKey = "2026-10-01",
            createdAt = "2026-10-01T06:00:00.000Z", updatedAt = "2026-10-01T06:00:00.000Z"
        )
        val snapLoanActive = RunwayEngine.computeRunwaySnapshot(
            ledger, pace, listOf(loanIncome), todayDateKey = "2026-10-01", payables = listOf(cashLoanActive)
        )
        assertEquals(1_200_000L, snapLoanActive.trackedLiquidFunds)
        assertEquals(1_000_000L, snapLoanActive.ownedLiquidFunds)
        assertEquals(80_000L, snapLoanActive.todayAllowance)
        assertEquals(400_000L, snapLoanActive.surplusBuffer)
        assertEquals(0L, snapLoanActive.totalSpent)
        assertEquals(200_000L, snapLoanActive.activeDebtTotal)
        // Physical cash holds the borrowed 200k -> C_liquid = 1,200k, C_expected = 1,200k
        assertEquals(1_200_000L, snapLoanActive.expectedPhysicalCash)
        assertEquals(1_200_000L, snapLoanActive.dailySummaries["2026-10-01"]!!.remainingFundsAfter)

        val cashLoanSettled = cashLoanActive.copy(amountSettled = 200_000L, status = PayableStatus.SETTLED)
        val loanRepayExpense = mkEntry("rep2", 200_000L, "2026-10-02").copy(debtRepaidTotal = 200_000L)
        val snapLoanSettled = RunwayEngine.computeRunwaySnapshot(
            ledger, pace, listOf(loanIncome, loanRepayExpense), todayDateKey = "2026-10-02", payables = listOf(cashLoanSettled)
        )
        assertEquals(0L, snapLoanSettled.totalSpent)
        assertEquals(1_000_000L, snapLoanSettled.trackedLiquidFunds)
        assertEquals(1_000_000L, snapLoanSettled.ownedLiquidFunds)
        assertEquals(0L, snapLoanSettled.activeDebtTotal)
        assertEquals(1_000_000L, snapLoanSettled.expectedPhysicalCash)
        assertEquals(80_000L, snapLoanSettled.safeToSpendToday)
        assertEquals(280_000L, snapLoanSettled.surplusBuffer)
        assertEquals(1_000_000L, snapLoanSettled.dailySummaries["2026-10-02"]!!.remainingFundsAfter)
    }

    @Test
    fun survivalCashOnHandHandlesManualRepaymentsBufferExhaustionAndOpenRunway() {
        // Mode 1 open rolling runway: CASH_LOAN extends runwayDays while ownedLiquidFunds stays unchanged
        val openLedger = mkLedger(500_000L, "2026-10-01")
        val openPace = listOf(mkPace(dailyTarget = 50_000L, targetDateKey = null))
        val loan = PayableRecord(
            id = "p-loan", entryId = null,
            counterparty = "Alice", origin = PayableOrigin.CASH_LOAN,
            amountTotal = 200_000L, amountSettled = 0L, status = PayableStatus.ACTIVE,
            note = null, occurredDateKey = "2026-10-01",
            createdAt = "2026-10-01T06:00:00.000Z", updatedAt = "2026-10-01T06:00:00.000Z"
        )
        val snapWithLoan = RunwayEngine.computeRunwaySnapshot(
            openLedger, openPace, emptyList(), todayDateKey = "2026-10-02", payables = listOf(loan)
        )
        assertEquals(700_000L, snapWithLoan.trackedLiquidFunds)
        assertEquals(500_000L, snapWithLoan.ownedLiquidFunds)
        assertEquals(14, snapWithLoan.runwayDays)
        assertEquals(50_000L, snapWithLoan.safeToSpendToday)
        assertEquals(700_000L, snapWithLoan.dailySummaries["2026-10-02"]!!.remainingFundsAfter)

        // Manual PayableSettlement (expenseEntryId = null) on day 3 reduces trackedLiquidFunds & runwayDays on day 3
        val partiallyPaidLoan = loan.copy(amountSettled = 150_000L, updatedAt = "2026-10-03T04:00:00.000Z")
        val manualSettlement = PayableSettlement(
            id = "ps-1", payableId = "p-loan", amount = 150_000L,
            expenseEntryId = null, note = "Cicil tunai", createdAt = "2026-10-03T04:00:00.000Z"
        )
        val snapAfterManualPay = RunwayEngine.computeRunwaySnapshot(
            openLedger, openPace, emptyList(),
            todayDateKey = "2026-10-03",
            payables = listOf(partiallyPaidLoan),
            payableSettlements = listOf(manualSettlement)
        )
        assertEquals(550_000L, snapAfterManualPay.trackedLiquidFunds)
        assertEquals(500_000L, snapAfterManualPay.ownedLiquidFunds)
        assertEquals(50_000L, snapAfterManualPay.activeDebtTotal)
        assertEquals(11, snapAfterManualPay.runwayDays)
        assertEquals(50_000L, snapAfterManualPay.safeToSpendToday)
        assertEquals(0L, snapAfterManualPay.totalSpent)
        assertEquals(550_000L, snapAfterManualPay.dailySummaries["2026-10-03"]!!.remainingFundsAfter)

        // Mode 2 large Talangan exhausting surplusBuffer tightens todayAllowance smoothly without red daily overspend
        val m2Ledger = mkLedger(1_000_000L, "2026-10-01")
        val m2Pace = listOf(mkPace(dailyTarget = 80_000L, targetDateKey = "2026-10-11")) // 10 days -> needed 800k, buffer 200k
        val bigTalangan = mkEntry("tal1", 400_000L, "2026-10-01").copy(
            lentTotal = 400_000L, lentSettled = 0L, lentActive = 400_000L
        )
        val snapTightened = RunwayEngine.computeRunwaySnapshot(
            m2Ledger, m2Pace, listOf(bigTalangan), todayDateKey = "2026-10-01"
        )
        assertEquals(600_000L, snapTightened.trackedLiquidFunds)
        assertEquals(600_000L, snapTightened.ownedLiquidFunds)
        assertEquals(60_000L, snapTightened.todayAllowance)
        assertEquals(60_000L, snapTightened.safeToSpendToday)
        assertEquals(0L, snapTightened.surplusBuffer)
        assertEquals(0L, snapTightened.totalSpent)
        assertEquals(0L, snapTightened.entryImpacts["tal1"]!!.overspendPortion)
        assertEquals(RunwayHealthState.SMOOTHING, snapTightened.health)
        assertEquals(600_000L, snapTightened.dailySummaries["2026-10-01"]!!.remainingFundsAfter)
    }

    @Test
    fun continuousRunwayMode1PaceHistoryAndProtectedReserveWorkCleanly() {
        val ledger = mkLedger(1_500_000L, "2026-10-01")
        val paceHistory = listOf(
            mkPace(dailyTarget = 50_000L, targetDateKey = null, effectiveDateKey = "2026-10-01", id = "p1"),
            mkPace(dailyTarget = 40_000L, targetDateKey = null, effectiveDateKey = "2026-10-03", id = "p2", protectedReserve = 300_000L)
        )
        val spendDay1 = mkEntry("e1", 20_000L, "2026-10-01")
        val spendDay3 = mkEntry("e3", 60_000L, "2026-10-03")

        val snap = RunwayEngine.computeRunwaySnapshot(
            ledger = ledger,
            paceHistory = paceHistory,
            entries = listOf(spendDay1, spendDay3),
            todayDateKey = "2026-10-03",
            summaryDateKeys = setOf("2026-10-01")
        )
        // Day 1 still uses 50k pace (history untouched)
        assertEquals(50_000L, snap.dailySummaries["2026-10-01"]!!.startingAllowance)
        assertEquals(30_000L, snap.dailySummaries["2026-10-01"]!!.underspendRollover)
        // Day 3 uses 40k pace with 300k reserve; F_owned = 1,500k - 80k = 1,420k; available = 1,120k -> 28 days
        assertTrue(snap.isOpenRunwayMode)
        assertEquals(40_000L, snap.todayAllowance)
        assertEquals(-20_000L, snap.safeToSpendToday)
        assertEquals(1_420_000L, snap.ownedLiquidFunds)
        assertEquals(28, snap.runwayDays)
        assertEquals("2026-10-31", snap.estimatedRunoutDateKey)
        assertEquals(RunwayHealthState.SMOOTHING, snap.health)
    }

    @Test
    fun balanceReconciliationBridgeAdjustmentsCodecsSeedAndLateSignalGuard() {
        val labels = listOf("Bank Jago", "GoPay \"Main\"", "Tunai")
        assertEquals(labels, BalanceReconciliation.decodeWalletLabels(BalanceReconciliation.encodeWalletLabels(labels)))

        val items = listOf(WalletBreakdownItem("Bank Jago", 900_000L), WalletBreakdownItem("Tunai", 120_000L))
        assertEquals(items, BalanceReconciliation.decodeBreakdown(BalanceReconciliation.encodeBreakdown(items)))

        val ledger = mkLedger(1_000_000L, "2026-10-01")
        val driftDownAdj = mkEntry("adj-down", 50_000L, "2026-10-05", "10:00:00.000Z").copy(
            merchant = "Penyesuaian saldo",
            evidences = listOf(
                EntryEvidence(
                    id = "ev-adj", entryId = "adj-down", handlerId = "manual", channel = EvidenceChannel.MANUAL,
                    externalTxId = null, amount = 50_000L, merchant = "Penyesuaian saldo",
                    occurredAt = "2026-10-05T10:00:00.000Z", rawSummary = "adj", rawPayload = "{}",
                    createdAt = "2026-10-05T10:00:00.000Z", archetypeId = RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID
                )
            )
        )
        assertTrue(driftDownAdj.isReconciliationAdjustment)

        val scopeCp = BalanceCheckpoint(
            id = "cp-scope", reconciledAt = "2026-10-04T09:00:00.000Z", reconciledDateKey = "2026-10-04",
            expectedOwnedFunds = 1_000_000L, activeDebtAtTime = 0L, unassignedIncomeAtTime = 0L,
            expectedPhysicalCash = 1_000_000L, actualPhysicalCash = 1_200_000L, delta = 200_000L,
            resolutionKind = BalanceResolutionKind.SCOPE_CORRECTION, adjustmentEntryId = null
        )
        val driftCp = BalanceCheckpoint(
            id = "cp-drift", reconciledAt = "2026-10-05T10:00:00.000Z", reconciledDateKey = "2026-10-05",
            expectedOwnedFunds = 1_200_000L, activeDebtAtTime = 0L, unassignedIncomeAtTime = 0L,
            expectedPhysicalCash = 1_200_000L, actualPhysicalCash = 1_150_000L, delta = -50_000L,
            resolutionKind = BalanceResolutionKind.DRIFT_ADJUSTMENT, adjustmentEntryId = "adj-down"
        )
        val expected = BalanceReconciliation.computeExpectedBalance(
            ledger = ledger,
            entries = listOf(driftDownAdj),
            payables = emptyList(),
            checkpoints = listOf(scopeCp, driftCp)
        )
        assertEquals(1_150_000L, expected.ownedLiquidFunds)
        assertEquals(1_150_000L, expected.trackedLiquidFunds)
        assertEquals(200_000L, expected.scopeCorrections)
        assertEquals(1_150_000L, expected.expectedPhysicalCash)
        assertEquals(expected.trackedLiquidFunds + expected.unassignedIncomeTotal, expected.expectedPhysicalCash)

        // Late-signal guard checks
        val lateExpense = mkEntry("late-1", 25_000L, "2026-10-05", "08:00:00.000Z")
        val afterExpense = mkEntry("after-1", 25_000L, "2026-10-05", "12:00:00.000Z")
        val lateIncome = mkEntry("late-inc", 25_000L, "2026-10-05", "08:00:00.000Z", kind = TransactionKind.INCOME)
            .copy(direction = TransactionDirection.IN, incomeDisposition = IncomeDisposition.CYCLE_TOPUP)
        assertTrue(BalanceReconciliation.isEligibleForLateSignalAdjustmentReduction(lateExpense, driftCp, driftDownAdj))
        assertFalse(BalanceReconciliation.isEligibleForLateSignalAdjustmentReduction(afterExpense, driftCp, driftDownAdj))
        assertFalse(BalanceReconciliation.isEligibleForLateSignalAdjustmentReduction(lateIncome, driftCp, driftDownAdj))
        assertFalse(
            BalanceReconciliation.isEligibleForLateSignalAdjustmentReduction(
                lateExpense, driftCp, driftDownAdj.copy(status = EntryStatus.DISPUTED)
            )
        )

        // v8->v9 migration seed preserves exact active cycle balance across inactive cycles
        val seedSingle = BalanceReconciliation.computeV8ToV9Seed(1_500_000L, "2026-10-01T00:00:00.000Z", "2026-10-01", 0L)
        assertEquals(1_500_000L, seedSingle.initialLiquidFunds)
        assertEquals(0L, seedSingle.scopeCorrectionDelta)

        val seedMulti = BalanceReconciliation.computeV8ToV9Seed(1_500_000L, "2026-10-01T00:00:00.000Z", "2026-10-01", -300_000L)
        assertEquals(1_800_000L, seedMulti.initialLiquidFunds)
        assertEquals(1_500_000L, seedMulti.initialLiquidFunds + (-300_000L))

        val seedOverflow = BalanceReconciliation.computeV8ToV9Seed(100_000L, "2026-10-01T00:00:00.000Z", "2026-10-01", 250_000L)
        assertEquals(100_000L, seedOverflow.initialLiquidFunds)
        assertEquals(-250_000L, seedOverflow.scopeCorrectionDelta)
    }

    @Test
    fun reconcilerHardening_modeARankingWindowDirectionEvidenceAmountAndExclusions() {
        // 1. Mode A closest-in-time ranking (fixes Monday vs Friday oldest-first bug)
        val mondayNotif = EntryEvidence(
            id = "ev-mon", entryId = "mon", handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 25_000L, merchant = "Kopi Kenangan",
            occurredAt = "2026-10-05T05:00:00.000Z", rawSummary = "mon", rawPayload = "{}",
            createdAt = "2026-10-05T05:00:00.000Z"
        )
        val fridayNotif = mondayNotif.copy(
            id = "ev-fri", entryId = "fri",
            occurredAt = "2026-10-09T05:00:00.000Z", createdAt = "2026-10-09T05:00:00.000Z"
        )
        val mondayEntry = mkEntry("mon", 25_000L, "2026-10-05").copy(merchant = "Kopi Kenangan", evidences = listOf(mondayNotif))
        val fridayEntry = mkEntry("fri", 25_000L, "2026-10-09").copy(merchant = "Kopi Kenangan", evidences = listOf(fridayNotif))
        val fridayEmail = ParsedSignal(
            handlerId = "bank-jago", channel = EvidenceChannel.EMAIL,
            amount = 25_000L, direction = TransactionDirection.OUT, kind = TransactionKind.EXPENSE,
            merchant = "KOPI KENANGAN", occurredAt = "2026-10-09T05:02:00.000Z",
            rawSummary = "email", rawPayload = "{}"
        )
        val rankedMatch = Reconciler.findMatchingEntry(fridayEmail, listOf(mondayEntry, fridayEntry)) as ReconcileDecision.AutoMerge
        assertEquals("fri", rankedMatch.entry.id)

        // 2. Continuous ±7d window rejects non-ref match > 7d, allows global externalTxId > 7d
        val farEmailNoRef = fridayEmail.copy(occurredAt = "2026-10-25T05:00:00.000Z")
        assertTrue(Reconciler.findMatchingEntry(farEmailNoRef, listOf(mondayEntry)) is ReconcileDecision.NoMatch)
        val refEv = mondayNotif.copy(externalTxId = "TX-GLOBAL-1")
        val refEntry = mondayEntry.copy(externalTxId = "TX-GLOBAL-1", evidences = listOf(refEv))
        val farEmailWithRef = farEmailNoRef.copy(externalTxId = "TX-GLOBAL-1")
        val refMatch = Reconciler.findMatchingEntry(farEmailWithRef, listOf(refEntry)) as ReconcileDecision.AutoMerge
        assertEquals("external_tx_id", refMatch.reason)

        // 3. linked_transfer_pair direction flip fix + EntryProjector stabilizes composite direction to OUT
        val jagoOutEv = EntryEvidence(
            id = "jt-out", entryId = "tr1", handlerId = "bank-jago",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 104_000L, merchant = "Dari GoPay Tabungan",
            occurredAt = "2027-01-01T15:06:00.000Z", rawSummary = "jago", rawPayload = "{}",
            createdAt = "2027-01-01T15:06:00.000Z",
            claims = EvidenceClaims(
                amount = FieldClaim(104_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                sourcePocket = FieldClaim("GoPay Tabungan", FieldPriority.NOTIF_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
            )
        )
        val gopayInEv = EntryEvidence(
            id = "gp-in", entryId = "tr1", handlerId = "gopay",
            channel = EvidenceChannel.ANDROID_NOTIFICATION, externalTxId = null,
            amount = 104_000L, merchant = "Top up via Jago",
            occurredAt = "2027-01-01T15:06:05.000Z", rawSummary = "gopay", rawPayload = "{}",
            createdAt = "2027-01-01T15:06:05.000Z",
            claims = EvidenceClaims(
                amount = FieldClaim(104_000L, FieldPriority.BANK_NOTIF_AMOUNT),
                paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                direction = FieldClaim(TransactionDirection.IN.value, FieldPriority.NOTIF_FACT)
            )
        )
        val mergedTransfer = EntryProjector.project(
            mkEntry("tr1", 104_000L, "2027-01-01", kind = TransactionKind.TRANSFER),
            listOf(jagoOutEv, gopayInEv)
        )
        assertEquals(TransactionDirection.OUT, mergedTransfer.direction)
        val jagoOutEmail = ParsedSignal(
            handlerId = "bank-jago", channel = EvidenceChannel.EMAIL,
            amount = 104_000L, direction = TransactionDirection.OUT, kind = TransactionKind.TRANSFER,
            merchant = "GoPay Tabungan → Main Pocket", sourcePocket = "GoPay Tabungan",
            occurredAt = "2027-01-01T15:10:00.000Z", rawSummary = "email", rawPayload = "{}"
        )
        val transferEmailMatch = Reconciler.findMatchingEntry(jagoOutEmail, listOf(mergedTransfer)) as ReconcileDecision.AutoMerge
        assertEquals("source_pocket", transferEmailMatch.reason)

        // 4. Evidence-level amount match after manual edit
        val editedFriday = fridayEntry.copy(amount = 27_000L) // user edited total, evidence still 25k
        val editedMatch = Reconciler.findMatchingEntry(fridayEmail, listOf(editedFriday)) as ReconcileDecision.AutoMerge
        assertEquals("fri", editedMatch.entry.id)

        // 5. Exclusion prevents re-merge of unmerged pair + near-duplicate detection respects exclusions
        val sigKey = Reconciler.signalExclusionKey(
            fridayEmail.handlerId, fridayEmail.channel, fridayEmail.amount,
            fridayEmail.occurredAt, fridayEmail.externalTxId, fridayEmail.merchant
        )
        val exclusions = setOf(Reconciler.orderedExclusionPair(sigKey, Reconciler.evidenceExclusionKey(fridayNotif)))
        assertTrue(Reconciler.findMatchingEntry(fridayEmail, listOf(fridayEntry), exclusions = exclusions) is ReconcileDecision.NoMatch)

        val dupA = mkEntry("da", 30_000L, "2026-10-09", "06:00:00.000Z").copy(
            handlerId = "bank-jago",
            evidences = listOf(mondayNotif.copy(id = "ev-da", entryId = "da", amount = 30_000L, occurredAt = "2026-10-09T06:00:00.000Z"))
        )
        val dupB = mkEntry("db", 30_000L, "2026-10-09", "06:15:00.000Z").copy(
            handlerId = "gopay",
            evidences = listOf(mondayNotif.copy(id = "ev-db", entryId = "db", handlerId = "gopay", amount = 30_000L, occurredAt = "2026-10-09T06:15:00.000Z"))
        )
        assertEquals(1, Reconciler.findNearDuplicatePairs(listOf(dupA, dupB)).size)
        assertEquals(1, Reconciler.findManualMergeCandidates(dupA, listOf(dupA, dupB)).size)
        val dupEx = setOf(
            Reconciler.orderedExclusionPair(
                Reconciler.evidenceExclusionKey(dupA.evidences.first()),
                Reconciler.evidenceExclusionKey(dupB.evidences.first())
            )
        )
        assertTrue(Reconciler.findNearDuplicatePairs(listOf(dupA, dupB), exclusions = dupEx).isEmpty())

        // Same-handler duplicates detected within 10 min, ignored beyond 10 min
        val sameClose = dupA.copy(
            id = "sc",
            occurredAt = "2026-10-09T06:05:00.000Z",
            evidences = listOf(mondayNotif.copy(id = "ev-sc", entryId = "sc", amount = 30_000L, occurredAt = "2026-10-09T06:05:00.000Z"))
        )
        val sameFar = dupA.copy(
            id = "sf",
            occurredAt = "2026-10-09T06:20:00.000Z",
            evidences = listOf(mondayNotif.copy(id = "ev-sf", entryId = "sf", amount = 30_000L, occurredAt = "2026-10-09T06:20:00.000Z"))
        )
        assertEquals(1, Reconciler.findNearDuplicatePairs(listOf(dupA, sameClose)).size)
        assertTrue(Reconciler.findNearDuplicatePairs(listOf(dupA, sameFar)).isEmpty())
    }
}
