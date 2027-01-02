package app.uangmu.android.domain

enum class InputChannel(val labelId: String) {
    ANDROID_NOTIFICATION("Notifikasi"),
    EMAIL("Email")
}

enum class HandlerRole {
    PRIMARY_ACCOUNT,
    ENRICHMENT_ONLY
}

object FieldPriority {
    const val RAIL_FALLBACK = 10
    const val PLATFORM_GENERIC = 30
    const val RECEIPT_ESTIMATE = 50
    const val NOTIF_TIMESTAMP = 60
    const val NOTIF_FACT = 70
    const val BANK_NOTIF_AMOUNT = 80
    const val RECEIPT_CONTEXT = 85
    const val BANK_RECEIPT_FACT = 90
    const val USER_EXPLICIT = 100
}

data class FieldClaim<T>(
    val value: T,
    val priority: Int
)

data class EvidenceClaims(
    val amount: FieldClaim<Long>? = null,
    val occurredAt: FieldClaim<String>? = null,
    val what: FieldClaim<String>? = null,
    val paymentRail: FieldClaim<String>? = null,
    val sourcePocket: FieldClaim<String>? = null,
    val destinationPocket: FieldClaim<String>? = null,
    val externalTxId: FieldClaim<String>? = null,
    val merchantPan: FieldClaim<String>? = null,
    val terminalId: FieldClaim<String>? = null,
    val acquirer: FieldClaim<String>? = null,
    val merchantLocation: FieldClaim<String>? = null,
    val tipAmount: FieldClaim<Long>? = null,
    val note: FieldClaim<String>? = null,
    val kind: FieldClaim<String>? = null,
    val direction: FieldClaim<String>? = null
) {
    fun isEmpty(): Boolean =
        amount == null &&
            occurredAt == null &&
            what == null &&
            paymentRail == null &&
            sourcePocket == null &&
            destinationPocket == null &&
            externalTxId == null &&
            merchantPan == null &&
            terminalId == null &&
            acquirer == null &&
            merchantLocation == null &&
            tipAmount == null &&
            note == null &&
            kind == null &&
            direction == null
}

enum class EvidenceChannel(val value: String) {
    ANDROID_NOTIFICATION("android_notification"),
    EMAIL("email"),
    MANUAL("manual");

    companion object {
        fun fromValue(raw: String): EvidenceChannel =
            entries.firstOrNull { it.value == raw } ?: MANUAL
    }
}

enum class TransactionDirection(val value: String) {
    OUT("out"),
    IN("in");

    companion object {
        fun fromValue(raw: String): TransactionDirection =
            if (raw == "in") IN else OUT
    }
}

enum class TransactionKind(val value: String) {
    EXPENSE("expense"),
    TRANSFER("transfer"),
    INCOME("income");

    companion object {
        fun fromValue(raw: String): TransactionKind =
            entries.firstOrNull { it.value == raw } ?: EXPENSE
    }
}

enum class IncomeDisposition(val value: String) {
    UNASSIGNED("unassigned"),
    CYCLE_TOPUP("cycle_topup"),
    RECEIVABLE_REPAYMENT("receivable_repayment"),
    LOAN_BORROWED("loan_borrowed");

    companion object {
        fun fromValue(raw: String?): IncomeDisposition =
            entries.firstOrNull { it.value == raw } ?: UNASSIGNED
    }
}

enum class EntryStatus(val value: String) {
    ACTIVE("active"),
    DISPUTED("disputed");

    companion object {
        fun fromValue(raw: String): EntryStatus =
            if (raw == "disputed") DISPUTED else ACTIVE
    }
}

const val RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID = "manual.reconciliation_adjustment"

enum class ReceivableStatus(val value: String) {
    ACTIVE("active"),
    SETTLED("settled"),
    FORGIVEN("forgiven");

    companion object {
        fun fromValue(raw: String): ReceivableStatus =
            entries.firstOrNull { it.value == raw } ?: ACTIVE
    }
}

data class ReceivableRecord(
    val id: String,
    val entryId: String,
    val counterparty: String,
    val amountTotal: Long,
    val amountSettled: Long,
    val status: ReceivableStatus,
    val createdAt: String,
    val updatedAt: String
) {
    val remainingAmount: Long
        get() = if (status == ReceivableStatus.ACTIVE) maxOf(0L, amountTotal - amountSettled) else 0L
}

data class ReceivableSettlement(
    val id: String,
    val receivableId: String,
    val amount: Long,
    val signalLogId: String?,
    val incomeEntryId: String? = null,
    val note: String?,
    val createdAt: String
)

enum class PayableOrigin(val value: String) {
    DITALANGIN("ditalangin"),
    CASH_LOAN("cash_loan");

    companion object {
        fun fromValue(raw: String?): PayableOrigin =
            entries.firstOrNull { it.value == raw } ?: DITALANGIN
    }
}

enum class PayableStatus(val value: String) {
    ACTIVE("active"),
    SETTLED("settled");

    companion object {
        fun fromValue(raw: String?): PayableStatus =
            entries.firstOrNull { it.value == raw } ?: ACTIVE
    }
}

data class PayableRecord(
    val id: String,
    val entryId: String?,
    val counterparty: String,
    val origin: PayableOrigin,
    val amountTotal: Long,
    val amountSettled: Long,
    val status: PayableStatus,
    val note: String?,
    val occurredDateKey: String,
    val createdAt: String,
    val updatedAt: String
) {
    val remainingAmount: Long
        get() = if (status == PayableStatus.ACTIVE) maxOf(0L, amountTotal - amountSettled) else 0L
}

data class PayableSettlement(
    val id: String,
    val payableId: String,
    val amount: Long,
    val expenseEntryId: String?,
    val note: String?,
    val createdAt: String
)

enum class RunwayHealthState {
    HEALTHY,
    SMOOTHING,
    EATING_SAVINGS,
    TARGET_REACHED
}

data class RawNotificationInput(
    val id: String,
    val packageName: String,
    val title: String,
    val text: String,
    val bigText: String? = null,
    val subText: String? = null,
    val postedAt: String
)

data class RawEmailInput(
    val id: String,
    val messageId: String,
    val fromAddress: String,
    val fromName: String? = null,
    val toAddress: String,
    val subject: String? = null,
    val emailDate: String? = null,
    val textBody: String? = null,
    val htmlBody: String? = null,
    val receivedAt: String
)

data class ParsedSignal(
    val handlerId: String,
    val channel: EvidenceChannel,
    val amount: Long,
    val direction: TransactionDirection,
    val kind: TransactionKind,
    val merchant: String,
    val occurredAt: String,
    val externalTxId: String? = null,
    val sourcePocket: String? = null,
    val destinationPocket: String? = null,
    val rawSummary: String,
    val rawPayload: String,
    val archetypeId: String = "",
    val claims: EvidenceClaims = EvidenceClaims()
)

sealed interface HandlerParseResult {
    data class Parsed(val signal: ParsedSignal) : HandlerParseResult
    data class Ignored(val reason: String) : HandlerParseResult
    data class Unparsed(val reason: String) : HandlerParseResult
}

data class HandlerArchetypeSpec(
    val id: String,
    val channel: InputChannel,
    val outcome: String,
    val title: String,
    val description: String,
    val templateExample: String,
    val fieldPriorities: List<Pair<String, Int>> = emptyList()
)

interface SpendHandler {
    val id: String
    val name: String
    val description: String
    val supportedChannels: Set<InputChannel>
    val role: HandlerRole get() = HandlerRole.PRIMARY_ACCOUNT
    val partnerRailAliases: Set<String> get() = emptySet()
    val emailSenderAddresses: List<String> get() = emptyList()
    val androidPackageNames: List<String> get() = emptyList()
    val archetypes: List<HandlerArchetypeSpec> get() = emptyList()
    fun matchesEmail(email: RawEmailInput): Boolean = false
    fun parseEmail(email: RawEmailInput): HandlerParseResult =
        HandlerParseResult.Ignored("Handler tidak mendukung email")
    fun matchesNotification(notif: RawNotificationInput): Boolean = false
    fun parseNotification(notif: RawNotificationInput): HandlerParseResult =
        HandlerParseResult.Ignored("Handler tidak mendukung notifikasi")
}

data class LedgerConfig(
    val initialLiquidFunds: Long,
    val initializedAt: String,
    val initializedDateKey: String,
    val walletLabels: List<String> = emptyList()
)

data class PaceSetting(
    val id: String,
    val effectiveDateKey: String,
    val dailyTarget: Long,
    val targetDateKey: String? = null,
    val protectedReserve: Long = 0L,
    val createdAt: String
)

enum class BalanceResolutionKind(val value: String) {
    ZERO_DRIFT("zero_drift"),
    DRIFT_ADJUSTMENT("drift_adjustment"),
    SCOPE_CORRECTION("scope_correction");

    companion object {
        fun fromValue(raw: String?): BalanceResolutionKind =
            entries.firstOrNull { it.value == raw } ?: DRIFT_ADJUSTMENT
    }
}

data class WalletBreakdownItem(
    val label: String,
    val amount: Long
)

data class BalanceCheckpoint(
    val id: String,
    val reconciledAt: String,
    val reconciledDateKey: String,
    val expectedOwnedFunds: Long,
    val activeDebtAtTime: Long,
    val unassignedIncomeAtTime: Long,
    val expectedPhysicalCash: Long,
    val actualPhysicalCash: Long,
    val delta: Long,
    val resolutionKind: BalanceResolutionKind,
    val adjustmentEntryId: String?,
    val breakdown: List<WalletBreakdownItem> = emptyList(),
    val note: String? = null
)

data class EntryEvidence(
    val id: String,
    val entryId: String,
    val handlerId: String,
    val channel: EvidenceChannel,
    val externalTxId: String?,
    val amount: Long,
    val merchant: String,
    val occurredAt: String,
    val rawSummary: String,
    val rawPayload: String,
    val createdAt: String,
    val archetypeId: String? = null,
    val claims: EvidenceClaims = EvidenceClaims()
)

data class UangmuEntry(
    val id: String,
    val handlerId: String,
    val direction: TransactionDirection,
    val kind: TransactionKind,
    val status: EntryStatus,
    val amount: Long,
    val merchant: String,
    val occurredAt: String,
    val occurredDateKey: String,
    val externalTxId: String?,
    val userEdited: Boolean,
    val note: String?,
    val createdAt: String,
    val updatedAt: String,
    val evidences: List<EntryEvidence> = emptyList(),
    val paymentRail: String? = null,
    val sourcePocket: String? = null,
    val destinationPocket: String? = null,
    val whatPriority: Int = FieldPriority.NOTIF_FACT,
    val incomeDisposition: IncomeDisposition = IncomeDisposition.UNASSIGNED,
    val lentTotal: Long = 0L,
    val lentSettled: Long = 0L,
    val lentActive: Long = 0L,
    val settledOutTotal: Long = 0L,
    val debtRepaidTotal: Long = 0L
) {
    val needsContext: Boolean
        get() = whatPriority <= FieldPriority.RAIL_FALLBACK

    val isReconciliationAdjustment: Boolean
        get() = evidences.any { it.archetypeId == RECONCILIATION_ADJUSTMENT_ARCHETYPE_ID }

    val isPendingIncome: Boolean
        get() = kind == TransactionKind.INCOME &&
            status == EntryStatus.ACTIVE &&
            incomeDisposition == IncomeDisposition.UNASSIGNED

    val remainingUnlinkedIncome: Long
        get() = if (kind == TransactionKind.INCOME) maxOf(0L, amount - settledOutTotal) else 0L

    val remainingUnlinkedDebtPayment: Long
        get() = if (kind == TransactionKind.EXPENSE) maxOf(0L, amount - lentTotal - debtRepaidTotal) else 0L
}

data class HandlerSignalLog(
    val id: String,
    val handlerId: String,
    val channel: EvidenceChannel,
    val outcome: String,
    val amount: Long?,
    val merchant: String?,
    val reason: String?,
    val rawSummary: String,
    val rawPayload: String,
    val linkedEntryId: String?,
    val occurredAt: String,
    val createdAt: String
)

data class DiagnosticLogEntry(
    val id: String,
    val eventType: String,
    val level: String,
    val message: String,
    val details: String?,
    val createdAt: String
)

data class EntryOverspendImpact(
    val entryId: String,
    val overspendPortion: Long,
    val absorbedBySavings: Long,
    val futureAllowanceHit: Long,
    val dailyAllowanceHit: Long
)

data class DayRunwaySummary(
    val dateKey: String,
    val daysRemainingInclDay: Int,
    val daysAfterDay: Int,
    val startingAllowance: Long,
    val spent: Long,
    val transactionCount: Int,
    val underspendRollover: Long,
    val overspendTotal: Long,
    val absorbedBySavings: Long,
    val futureAllowanceHit: Long,
    val dailyPaceDelta: Long,
    val savingsBufferBefore: Long,
    val savingsBufferAfter: Long,
    val remainingFundsAfter: Long,
    val nextDayAllowance: Long,
    val dailyTarget: Long = 0L,
    val targetDateKey: String? = null,
    val isOpenRunwayMode: Boolean = true,
    val runwayDaysAfter: Int = 0
)

data class RunwaySnapshot(
    val initializedDateKey: String,
    val targetDateKey: String?,
    val todayDateKey: String,
    val initialLiquidFunds: Long,
    val ownedLiquidFunds: Long,
    val trackedLiquidFunds: Long,
    val expectedPhysicalCash: Long,
    val activeDebtTotal: Long,
    val unassignedIncomeTotal: Long,
    val dailyTarget: Long,
    val protectedReserve: Long,
    val surplusBuffer: Long,
    val eatingIntoReserve: Long,
    val isOpenRunwayMode: Boolean,
    val isTargetDateReached: Boolean,
    val runwayDays: Int,
    val estimatedRunoutDateKey: String,
    val daysRemainingInclToday: Int,
    val daysAfterToday: Int,
    val spentBeforeToday: Long,
    val spentToday: Long,
    val totalSpent: Long,
    val todayAllowance: Long,
    val safeToSpendToday: Long,
    val deficitBeyondTotal: Long,
    val todayAbsorbedBySavings: Long,
    val todayFutureAllowanceHit: Long,
    val futureDailyPace: Long,
    val futureDailyDelta: Long,
    val health: RunwayHealthState,
    val dailySummaries: Map<String, DayRunwaySummary> = emptyMap(),
    val entryImpacts: Map<String, EntryOverspendImpact> = emptyMap(),
    val addedIncomeFunds: Long = 0L,
    val scopeCorrectionTotal: Long = 0L
)
