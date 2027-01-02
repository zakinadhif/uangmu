package app.uangmu.android.domain

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin balance conservation math, reconciliation bridge, late-signal guard,
 * v8->v9 migration seed helper, and JSON codecs (zero Android/org.json dependencies).
 */
object BalanceReconciliation {
    data class ExpectedBalanceBreakdown(
        val initialLiquidFunds: Long,
        val confirmedInflows: Long,
        val effectiveOutflows: Long,
        val scopeCorrections: Long,
        val ownedLiquidFunds: Long,
        val activeDebtTotal: Long,
        val trackedLiquidFunds: Long,
        val unassignedIncomeTotal: Long,
        val expectedPhysicalCash: Long
    )

    data class V8MigrationSeed(
        val initialLiquidFunds: Long,
        val initializedAt: String,
        val initializedDateKey: String,
        val scopeCorrectionDelta: Long
    )

    fun effectiveExpenseOutflow(entry: UangmuEntry): Long =
        max(0L, entry.amount - entry.lentSettled - entry.debtRepaidTotal)

    fun activeLentOutflow(entry: UangmuEntry): Long {
        val eff = effectiveExpenseOutflow(entry)
        return min(eff, max(0L, entry.lentActive))
    }

    fun personalConsumptionOutflow(entry: UangmuEntry): Long {
        val eff = effectiveExpenseOutflow(entry)
        return max(0L, eff - min(eff, max(0L, entry.lentActive)))
    }

    /**
     * Cash conservation & physical cash reconciliation bridge:
     *   F_owned    = F_init + confirmedInflows - effectiveOutflows + scopeCorrections
     *   C_liquid   = F_owned + U_active  (survival cash on hand, displayed as "Uang tercatat")
     *   C_expected = C_liquid + I_unassigned = F_owned + U_active + I_unassigned
     *
     * Note:
     * - U_active (active debt from CASH_LOAN & DITALANGIN) is EXCLUDED from F_owned (never fake excess)
     *   and INCLUDED in C_liquid ("Uang tercatat") so survival runway matches real wallet cash.
     * - L_active (Piutang) is ALREADY deducted from both C_liquid and F_owned (only lentSettled is restored),
     *   so it is NOT subtracted again.
     */
    fun computeExpectedBalance(
        ledger: LedgerConfig,
        entries: List<UangmuEntry>,
        payables: List<PayableRecord>,
        checkpoints: List<BalanceCheckpoint>
    ): ExpectedBalanceBreakdown {
        var confirmedInflows = 0L
        var effectiveOutflows = 0L
        var unassignedIncomeTotal = 0L

        for (entry in entries) {
            if (entry.status != EntryStatus.ACTIVE) continue
            when (entry.kind) {
                TransactionKind.INCOME -> {
                    when (entry.incomeDisposition) {
                        IncomeDisposition.CYCLE_TOPUP -> confirmedInflows += entry.amount
                        IncomeDisposition.UNASSIGNED -> unassignedIncomeTotal += entry.amount
                        IncomeDisposition.RECEIVABLE_REPAYMENT -> unassignedIncomeTotal += entry.remainingUnlinkedIncome
                        IncomeDisposition.LOAN_BORROWED -> Unit // Tracked in activeDebtTotal while unpaid
                    }
                }
                TransactionKind.EXPENSE -> {
                    effectiveOutflows += effectiveExpenseOutflow(entry)
                }
                TransactionKind.TRANSFER -> Unit
            }
        }

        var activeDebtTotal = 0L
        for (p in payables) {
            if (p.origin == PayableOrigin.DITALANGIN) {
                effectiveOutflows += max(0L, p.amountTotal)
            }
            if (p.status == PayableStatus.ACTIVE) {
                activeDebtTotal += p.remainingAmount
            }
        }

        val scopeCorrections = checkpoints
            .filter { it.resolutionKind == BalanceResolutionKind.SCOPE_CORRECTION }
            .sumOf { it.delta }

        val ownedLiquidFunds = ledger.initialLiquidFunds + confirmedInflows - effectiveOutflows + scopeCorrections
        val trackedLiquidFunds = ownedLiquidFunds + activeDebtTotal
        val expectedPhysicalCash = trackedLiquidFunds + unassignedIncomeTotal

        return ExpectedBalanceBreakdown(
            initialLiquidFunds = ledger.initialLiquidFunds,
            confirmedInflows = confirmedInflows,
            effectiveOutflows = effectiveOutflows,
            scopeCorrections = scopeCorrections,
            ownedLiquidFunds = ownedLiquidFunds,
            activeDebtTotal = activeDebtTotal,
            trackedLiquidFunds = trackedLiquidFunds,
            unassignedIncomeTotal = unassignedIncomeTotal,
            expectedPhysicalCash = expectedPhysicalCash
        )
    }

    /**
     * Late-signal anti-double-count guard:
     * True when [entry] arrived/occurred strictly before [latestCheckpoint.reconciledAt]
     * while the checkpoint's adjustment entry is still ACTIVE and in the same direction.
     */
    fun isEligibleForLateSignalAdjustmentReduction(
        entry: UangmuEntry,
        latestCheckpoint: BalanceCheckpoint?,
        adjustmentEntry: UangmuEntry?
    ): Boolean {
        if (latestCheckpoint == null || adjustmentEntry == null) return false
        if (latestCheckpoint.adjustmentEntryId != adjustmentEntry.id) return false
        if (adjustmentEntry.id == entry.id) return false
        if (adjustmentEntry.status != EntryStatus.ACTIVE || entry.status != EntryStatus.ACTIVE) return false
        if (entry.isReconciliationAdjustment) return false
        if (adjustmentEntry.amount <= 0L || entry.amount <= 0L) return false

        val sameDirection = (entry.kind == TransactionKind.EXPENSE && adjustmentEntry.kind == TransactionKind.EXPENSE) ||
            (entry.kind == TransactionKind.INCOME &&
                entry.incomeDisposition == IncomeDisposition.CYCLE_TOPUP &&
                adjustmentEntry.kind == TransactionKind.INCOME)
        if (!sameDirection) return false

        val entryMs = IdrAndWib.parseIsoToEpochMs(entry.occurredAt) ?: return false
        val checkpointMs = IdrAndWib.parseIsoToEpochMs(latestCheckpoint.reconciledAt) ?: return false
        return entryMs < checkpointMs
    }

    /**
     * Computes immutable origin seed values when upgrading from DB v8 (cycles) to DB v9 (continuous ledger)
     * so that the active cycle's live balance is preserved to the exact Rupiah.
     */
    fun computeV8ToV9Seed(
        activeCycleTotalFunds: Long,
        activeCycleCreatedAt: String,
        activeCycleStartDateKey: String,
        inactiveCyclesNetImpact: Long
    ): V8MigrationSeed {
        return when {
            inactiveCyclesNetImpact == 0L -> V8MigrationSeed(
                initialLiquidFunds = activeCycleTotalFunds,
                initializedAt = activeCycleCreatedAt,
                initializedDateKey = activeCycleStartDateKey,
                scopeCorrectionDelta = 0L
            )
            activeCycleTotalFunds - inactiveCyclesNetImpact >= 0L -> V8MigrationSeed(
                initialLiquidFunds = activeCycleTotalFunds - inactiveCyclesNetImpact,
                initializedAt = activeCycleCreatedAt,
                initializedDateKey = activeCycleStartDateKey,
                scopeCorrectionDelta = 0L
            )
            else -> V8MigrationSeed(
                initialLiquidFunds = activeCycleTotalFunds,
                initializedAt = activeCycleCreatedAt,
                initializedDateKey = activeCycleStartDateKey,
                scopeCorrectionDelta = -inactiveCyclesNetImpact
            )
        }
    }

    private fun escapeJson(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
    }

    fun encodeWalletLabels(labels: List<String>): String {
        val cleaned = labels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return "[${cleaned.joinToString(",") { "\"${escapeJson(it)}\"" }}]"
    }

    fun decodeWalletLabels(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val parser = SimpleJsonParser(json)
            val arr = parser.parseArray() ?: return emptyList()
            arr.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeBreakdown(items: List<WalletBreakdownItem>): String {
        val valid = items.filter { it.label.isNotBlank() || it.amount != 0L }
        return "[${valid.joinToString(",") { "{\"label\":\"${escapeJson(it.label.trim())}\",\"amount\":${it.amount}}" }}]"
    }

    fun decodeBreakdown(json: String?): List<WalletBreakdownItem> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val parser = SimpleJsonParser(json)
            val arr = parser.parseArray() ?: return emptyList()
            arr.mapNotNull { raw ->
                val obj = raw as? Map<*, *> ?: return@mapNotNull null
                val label = (obj["label"] as? String).orEmpty()
                val amount = (obj["amount"] as? Number)?.toLong() ?: return@mapNotNull null
                WalletBreakdownItem(label = label, amount = amount)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private class SimpleJsonParser(private val input: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseArray(): List<Any?>? {
            skipWs()
            if (pos >= input.length || input[pos] != '[') return null
            pos++
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < input.length && input[pos] == ']') {
                pos++
                return list
            }
            while (pos < input.length) {
                skipWs()
                list.add(parseValue())
                skipWs()
                if (pos >= input.length) return null
                when (input[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseObject(): Map<String, Any?>? {
            skipWs()
            if (pos >= input.length || input[pos] != '{') return null
            pos++
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (pos < input.length) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                if (pos >= input.length || input[pos] != ':') return null
                pos++
                skipWs()
                map[key] = parseValue()
                skipWs()
                if (pos >= input.length) return null
                when (input[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= input.length) return null
            return when (input[pos]) {
                '"' -> parseString()
                '{' -> parseObject()
                '[' -> parseArray()
                'n' -> {
                    if (input.startsWith("null", pos)) {
                        pos += 4
                        null
                    } else null
                }
                '-', in '0'..'9' -> parseLong()
                else -> null
            }
        }

        private fun parseString(): String? {
            skipWs()
            if (pos >= input.length || input[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) return null
                        when (val esc = input[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (pos + 4 > input.length) return null
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseLong(): Long? {
            val start = pos
            if (pos < input.length && input[pos] == '-') pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
            return if (pos > start) input.substring(start, pos).toLongOrNull() else null
        }
    }
}
