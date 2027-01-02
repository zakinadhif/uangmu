package app.uangmu.android.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object RunwayEngine {
    fun computeDerivedSavingsTarget(
        totalFunds: Long,
        dailyTarget: Long,
        totalDays: Int
    ): Long = computeHorizonBuffer(totalFunds, dailyTarget, totalDays, protectedReserve = 0L)

    fun computeHorizonBuffer(
        totalFunds: Long,
        dailyTarget: Long,
        totalDays: Int,
        protectedReserve: Long = 0L
    ): Long {
        val safeDays = max(1, totalDays)
        val safeAvailable = max(0L, totalFunds - max(0L, protectedReserve))
        val safeDaily = max(0L, dailyTarget)
        return max(0L, safeAvailable - safeDaily * safeDays)
    }

    fun resolvePaceForDate(paceHistory: List<PaceSetting>, dateKey: String): PaceSetting {
        require(paceHistory.isNotEmpty()) { "paceHistory must not be empty" }
        val active = paceHistory
            .filter { it.effectiveDateKey <= dateKey }
            .maxWithOrNull(compareBy<PaceSetting>({ it.effectiveDateKey }, { it.createdAt }))
        return active ?: paceHistory.minWith(compareBy<PaceSetting>({ it.effectiveDateKey }, { it.createdAt }))
    }

    fun computeRunwaySnapshot(
        ledger: LedgerConfig,
        paceHistory: List<PaceSetting>,
        entries: List<UangmuEntry>,
        todayDateKey: String = IdrAndWib.getWibDateKey(),
        payables: List<PayableRecord> = emptyList(),
        checkpoints: List<BalanceCheckpoint> = emptyList(),
        summaryDateKeys: Set<String> = emptySet()
    ): RunwaySnapshot {
        val expected = BalanceReconciliation.computeExpectedBalance(
            ledger = ledger,
            entries = entries,
            payables = payables,
            checkpoints = checkpoints
        )

        val activeExpenses = entries.filter {
            it.kind == TransactionKind.EXPENSE && it.status == EntryStatus.ACTIVE
        }
        val activeTopUps = entries.filter {
            it.kind == TransactionKind.INCOME &&
                it.status == EntryStatus.ACTIVE &&
                it.incomeDisposition == IncomeDisposition.CYCLE_TOPUP
        }
        val ditalanginPayables = payables.filter { it.origin == PayableOrigin.DITALANGIN }
        val scopeCorrectionCheckpoints = checkpoints.filter {
            it.resolutionKind == BalanceResolutionKind.SCOPE_CORRECTION
        }

        val expensesByDate = activeExpenses
            .groupBy { it.occurredDateKey }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<UangmuEntry>({ it.occurredAt }, { it.createdAt }, { it.id }))
            }
        val ditalanginByDate = ditalanginPayables.groupBy { it.occurredDateKey }
        val topUpsByDate = activeTopUps.groupBy { it.occurredDateKey }
        val scopeCorrectionsByDate = scopeCorrectionCheckpoints.groupBy { it.reconciledDateKey }

        var spentBeforeToday = 0L
        var spentToday = 0L
        for (entry in activeExpenses) {
            val eff = BalanceReconciliation.effectiveExpenseOutflow(entry)
            when {
                entry.occurredDateKey < todayDateKey -> spentBeforeToday += eff
                entry.occurredDateKey == todayDateKey -> spentToday += eff
            }
        }
        for (p in ditalanginPayables) {
            val amt = max(0L, p.amountTotal)
            when {
                p.occurredDateKey < todayDateKey -> spentBeforeToday += amt
                p.occurredDateKey == todayDateKey -> spentToday += amt
            }
        }

        val datesToSummarize = buildSet {
            add(todayDateKey)
            val yesterday = IdrAndWib.addWibDays(todayDateKey, -1)
            if (yesterday >= ledger.initializedDateKey) add(yesterday)
            addAll(summaryDateKeys)
        }

        val daySummaries = linkedMapOf<String, DayRunwaySummary>()
        val entryImpacts = linkedMapOf<String, EntryOverspendImpact>()

        // Precompute daily totals once for fast O(dates * uniqueDays) lookup without replaying empty calendar days
        val inflowTotalsByDate = topUpsByDate.mapValues { (_, list) -> list.sumOf { it.amount } }
        val scopeTotalsByDate = scopeCorrectionsByDate.mapValues { (_, list) -> list.sumOf { it.delta } }
        val outflowTotalsByDate = mutableMapOf<String, Long>()
        for ((d, list) in expensesByDate) {
            outflowTotalsByDate[d] = (outflowTotalsByDate[d] ?: 0L) +
                list.sumOf { BalanceReconciliation.effectiveExpenseOutflow(it) }
        }
        for ((d, list) in ditalanginByDate) {
            outflowTotalsByDate[d] = (outflowTotalsByDate[d] ?: 0L) +
                list.sumOf { max(0L, it.amountTotal) }
        }

        for (dateKey in datesToSummarize.sorted()) {
            var inflowsUpTo = 0L
            for ((d, amt) in inflowTotalsByDate) {
                if (d <= dateKey) inflowsUpTo += amt
            }
            var scopeUpTo = 0L
            for ((d, amt) in scopeTotalsByDate) {
                if (d <= dateKey) scopeUpTo += amt
            }
            var outflowsBefore = 0L
            for ((d, amt) in outflowTotalsByDate) {
                if (d < dateKey) outflowsBefore += amt
            }
            val fStart = ledger.initialLiquidFunds + inflowsUpTo + scopeUpTo - outflowsBefore

            val pace = resolvePaceForDate(paceHistory, dateKey)
            val safeDailyTarget = max(0L, pace.dailyTarget)
            val safeReserve = max(0L, pace.protectedReserve)
            val isMode2 = pace.targetDateKey != null && dateKey < pace.targetDateKey
            val dayEntries = expensesByDate[dateKey].orEmpty()
            val dayDitalangin = ditalanginByDate[dateKey]?.sumOf { max(0L, it.amountTotal) } ?: 0L

            if (isMode2) {
                val targetDate = pace.targetDateKey!!
                val daysRemainingInclDay = max(1, IdrAndWib.diffWibDays(dateKey, targetDate))
                val daysAfterDay = max(0, daysRemainingInclDay - 1)
                val horizonNeeded = safeDailyTarget * daysRemainingInclDay
                val horizonPoolStart = max(0L, fStart - safeReserve)
                val isOnTrack = horizonPoolStart >= horizonNeeded
                val startingAllowance = if (isOnTrack) {
                    safeDailyTarget
                } else {
                    (horizonPoolStart.toDouble() / daysRemainingInclDay.toDouble()).roundToLong()
                }
                val surplusBufferBefore = max(0L, horizonPoolStart - horizonNeeded)

                var cumulativeSpent = 0L
                var runningBuffer = surplusBufferBefore
                for (entry in dayEntries) {
                    val eff = BalanceReconciliation.effectiveExpenseOutflow(entry)
                    val prev = cumulativeSpent
                    cumulativeSpent += eff
                    val overspendPortion = max(0L, cumulativeSpent - max(startingAllowance, prev))
                    if (overspendPortion > 0L) {
                        val absorbed = min(runningBuffer, overspendPortion)
                        runningBuffer -= absorbed
                        val hit = overspendPortion - absorbed
                        val dailyHit = if (hit > 0L && daysAfterDay > 0) {
                            (hit.toDouble() / daysAfterDay.toDouble()).roundToLong()
                        } else 0L
                        entryImpacts[entry.id] = EntryOverspendImpact(
                            entryId = entry.id,
                            overspendPortion = overspendPortion,
                            absorbedBySavings = absorbed,
                            futureAllowanceHit = hit,
                            dailyAllowanceHit = dailyHit
                        )
                    } else {
                        entryImpacts[entry.id] = EntryOverspendImpact(
                            entryId = entry.id,
                            overspendPortion = 0L,
                            absorbedBySavings = 0L,
                            futureAllowanceHit = 0L,
                            dailyAllowanceHit = 0L
                        )
                    }
                }
                if (dayDitalangin > 0L) {
                    val prev = cumulativeSpent
                    cumulativeSpent += dayDitalangin
                    val overspendPortion = max(0L, cumulativeSpent - max(startingAllowance, prev))
                    if (overspendPortion > 0L) {
                        runningBuffer -= min(runningBuffer, overspendPortion)
                    }
                }

                val spent = cumulativeSpent
                val underspendRollover = max(0L, startingAllowance - spent)
                val overspendTotal = max(0L, spent - startingAllowance)
                val absorbedBySavings = surplusBufferBefore - runningBuffer
                val futureAllowanceHit = overspendTotal - absorbedBySavings
                val fAfter = fStart - spent
                val horizonPoolAfter = max(0L, fAfter - safeReserve)
                val horizonNeededAfter = safeDailyTarget * daysAfterDay
                val surplusBufferAfter = max(0L, horizonPoolAfter - horizonNeededAfter)

                val nextDayAllowance = when {
                    daysAfterDay <= 0 -> safeDailyTarget
                    horizonPoolAfter >= horizonNeededAfter -> safeDailyTarget
                    else -> (horizonPoolAfter.toDouble() / daysAfterDay.toDouble()).roundToLong()
                }
                val dailyPaceDelta = when {
                    daysAfterDay <= 0 -> 0L
                    futureAllowanceHit > 0L -> -(futureAllowanceHit.toDouble() / daysAfterDay.toDouble()).roundToLong()
                    !isOnTrack && nextDayAllowance > startingAllowance -> nextDayAllowance - startingAllowance
                    else -> 0L
                }
                val runwayDaysAfter = if (safeDailyTarget > 0L) {
                    (horizonPoolAfter / safeDailyTarget).toInt()
                } else 0

                daySummaries[dateKey] = DayRunwaySummary(
                    dateKey = dateKey,
                    daysRemainingInclDay = daysRemainingInclDay,
                    daysAfterDay = daysAfterDay,
                    startingAllowance = startingAllowance,
                    spent = spent,
                    transactionCount = dayEntries.size,
                    underspendRollover = underspendRollover,
                    overspendTotal = overspendTotal,
                    absorbedBySavings = absorbedBySavings,
                    futureAllowanceHit = futureAllowanceHit,
                    dailyPaceDelta = dailyPaceDelta,
                    savingsBufferBefore = surplusBufferBefore,
                    savingsBufferAfter = surplusBufferAfter,
                    remainingFundsAfter = fAfter,
                    nextDayAllowance = nextDayAllowance,
                    dailyTarget = safeDailyTarget,
                    targetDateKey = targetDate,
                    isOpenRunwayMode = false,
                    runwayDaysAfter = runwayDaysAfter
                )
            } else {
                // Mode 1: Open rolling runway (also used seamlessly when targetDateKey is reached)
                val availableStart = max(0L, fStart - safeReserve)
                val startingAllowance = min(safeDailyTarget, availableStart)

                var cumulativeSpent = 0L
                for (entry in dayEntries) {
                    val eff = BalanceReconciliation.effectiveExpenseOutflow(entry)
                    val prev = cumulativeSpent
                    cumulativeSpent += eff
                    val overspendPortion = max(0L, cumulativeSpent - max(startingAllowance, prev))
                    entryImpacts[entry.id] = EntryOverspendImpact(
                        entryId = entry.id,
                        overspendPortion = overspendPortion,
                        absorbedBySavings = 0L,
                        futureAllowanceHit = overspendPortion,
                        dailyAllowanceHit = 0L
                    )
                }
                if (dayDitalangin > 0L) {
                    cumulativeSpent += dayDitalangin
                }

                val spent = cumulativeSpent
                val underspendRollover = max(0L, startingAllowance - spent)
                val overspendTotal = max(0L, spent - startingAllowance)
                val fAfter = fStart - spent
                val availableAfter = max(0L, fAfter - safeReserve)
                val nextDayAllowance = min(safeDailyTarget, availableAfter)
                val runwayDaysAfter = if (safeDailyTarget > 0L) {
                    (availableAfter / safeDailyTarget).toInt()
                } else 0

                daySummaries[dateKey] = DayRunwaySummary(
                    dateKey = dateKey,
                    daysRemainingInclDay = 0,
                    daysAfterDay = 0,
                    startingAllowance = startingAllowance,
                    spent = spent,
                    transactionCount = dayEntries.size,
                    underspendRollover = underspendRollover,
                    overspendTotal = overspendTotal,
                    absorbedBySavings = 0L,
                    futureAllowanceHit = overspendTotal,
                    dailyPaceDelta = 0L,
                    savingsBufferBefore = 0L,
                    savingsBufferAfter = 0L,
                    remainingFundsAfter = fAfter,
                    nextDayAllowance = nextDayAllowance,
                    dailyTarget = safeDailyTarget,
                    targetDateKey = pace.targetDateKey,
                    isOpenRunwayMode = true,
                    runwayDaysAfter = runwayDaysAfter
                )
            }
        }

        val todayPace = resolvePaceForDate(paceHistory, todayDateKey)
        val safeDailyTarget = max(0L, todayPace.dailyTarget)
        val safeReserve = max(0L, todayPace.protectedReserve)
        val todaySummary = daySummaries[todayDateKey]!!
        val isTargetDateReached = todayPace.targetDateKey != null && todayDateKey >= todayPace.targetDateKey
        val isOpenRunwayMode = todayPace.targetDateKey == null || isTargetDateReached

        val availableAboveReserve = max(0L, expected.ownedLiquidFunds - safeReserve)
        val runwayDays = if (safeDailyTarget > 0L) (availableAboveReserve / safeDailyTarget).toInt() else 0
        val estimatedRunoutDateKey = if (runwayDays > 0) IdrAndWib.addWibDays(todayDateKey, runwayDays) else todayDateKey
        val eatingIntoReserve = if (safeReserve > 0L) max(0L, safeReserve - max(0L, expected.ownedLiquidFunds)) else 0L
        val deficitBeyondTotal = max(0L, -expected.ownedLiquidFunds)
        val safeToSpendToday = todaySummary.startingAllowance - todaySummary.spent
        val futureDailyPace = todaySummary.nextDayAllowance
        val futureDailyDelta = if (isOpenRunwayMode) 0L else futureDailyPace - safeDailyTarget

        val health = when {
            deficitBeyondTotal > 0L ||
                expected.ownedLiquidFunds <= 0L ||
                eatingIntoReserve > 0L ||
                (!isOpenRunwayMode && todaySummary.futureAllowanceHit > 0L) ->
                RunwayHealthState.EATING_SAVINGS
            todaySummary.absorbedBySavings > 0L ||
                safeToSpendToday < 0L ||
                (!isOpenRunwayMode && todaySummary.daysAfterDay > 0 && futureDailyPace < safeDailyTarget) ||
                (!isOpenRunwayMode && todaySummary.startingAllowance < safeDailyTarget) ->
                RunwayHealthState.SMOOTHING
            else -> RunwayHealthState.HEALTHY
        }

        return RunwaySnapshot(
            initializedDateKey = ledger.initializedDateKey,
            targetDateKey = todayPace.targetDateKey,
            todayDateKey = todayDateKey,
            initialLiquidFunds = ledger.initialLiquidFunds,
            ownedLiquidFunds = expected.ownedLiquidFunds,
            expectedPhysicalCash = expected.expectedPhysicalCash,
            activeDebtTotal = expected.activeDebtTotal,
            unassignedIncomeTotal = expected.unassignedIncomeTotal,
            dailyTarget = safeDailyTarget,
            protectedReserve = safeReserve,
            surplusBuffer = if (isOpenRunwayMode) 0L else max(0L, todaySummary.savingsBufferBefore - todaySummary.absorbedBySavings),
            eatingIntoReserve = eatingIntoReserve,
            isOpenRunwayMode = isOpenRunwayMode,
            isTargetDateReached = isTargetDateReached,
            runwayDays = runwayDays,
            estimatedRunoutDateKey = estimatedRunoutDateKey,
            daysRemainingInclToday = todaySummary.daysRemainingInclDay,
            daysAfterToday = todaySummary.daysAfterDay,
            spentBeforeToday = spentBeforeToday,
            spentToday = spentToday,
            totalSpent = expected.effectiveOutflows,
            todayAllowance = todaySummary.startingAllowance,
            safeToSpendToday = safeToSpendToday,
            deficitBeyondTotal = deficitBeyondTotal,
            todayAbsorbedBySavings = todaySummary.absorbedBySavings,
            todayFutureAllowanceHit = todaySummary.futureAllowanceHit,
            futureDailyPace = futureDailyPace,
            futureDailyDelta = futureDailyDelta,
            health = health,
            dailySummaries = daySummaries,
            entryImpacts = entryImpacts,
            addedIncomeFunds = expected.confirmedInflows,
            scopeCorrectionTotal = expected.scopeCorrections
        )
    }
}
