package app.uangmu.android

import app.uangmu.android.domain.BankJagoHandler
import app.uangmu.android.domain.CycleConfig
import app.uangmu.android.domain.EntryEvidence
import app.uangmu.android.domain.EntryStatus
import app.uangmu.android.domain.EvidenceChannel
import app.uangmu.android.domain.HandlerParseResult
import app.uangmu.android.domain.HandlerRegistry
import app.uangmu.android.domain.IdrAndWib
import app.uangmu.android.domain.ParsedSignal
import app.uangmu.android.domain.RawNotificationInput
import app.uangmu.android.domain.Reconciler
import app.uangmu.android.domain.RunwayEngine
import app.uangmu.android.domain.RunwayHealthState
import app.uangmu.android.domain.SpendingEntry
import app.uangmu.android.domain.TransactionDirection
import app.uangmu.android.domain.TransactionKind
import org.junit.Assert.assertEquals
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
}
