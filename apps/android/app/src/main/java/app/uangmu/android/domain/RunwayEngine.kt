package app.uangmu.android.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object RunwayEngine {
    fun computeDerivedSavingsTarget(totalFunds: Long, dailyTarget: Long, totalDays: Int): Long {
        val safeDays = max(1, totalDays)
        val safeTotal = max(0L, totalFunds)
        val safeDaily = max(0L, dailyTarget)
        return max(0L, safeTotal - safeDaily * safeDays)
    }

    fun computeRunwaySnapshot(
        cycle: CycleConfig,
        entries: List<UangmuEntry>,
        todayDateKey: String = IdrAndWib.getWibDateKey(),
        payables: List<PayableRecord> = emptyList()
    ): RunwaySnapshot {
        val totalDays = max(1, IdrAndWib.diffWibDays(cycle.startDateKey, cycle.targetDateKey))
        val effectiveDailyTarget = if (cycle.dailyTarget > 0L) {
            cycle.dailyTarget
        } else {
            (max(0L, cycle.totalFunds - cycle.savingsTarget).toDouble() / totalDays.toDouble()).roundToLong()
        }
        val plannedSavings = computeDerivedSavingsTarget(cycle.totalFunds, effectiveDailyTarget, totalDays)
        val plannedSpendable = max(0L, cycle.totalFunds - plannedSavings)

        val activeExpenses = entries.filter {
            it.cycleId == cycle.id &&
                it.kind == TransactionKind.EXPENSE &&
                it.status == EntryStatus.ACTIVE
        }
        val activeTopUps = entries.filter {
            it.cycleId == cycle.id &&
                it.kind == TransactionKind.INCOME &&
                it.status == EntryStatus.ACTIVE &&
                it.incomeDisposition == IncomeDisposition.CYCLE_TOPUP
        }
        val ditalanginPayables = payables.filter {
            it.cycleId == cycle.id && it.origin == PayableOrigin.DITALANGIN
        }
        val activeDebtTotal = payables
            .filter { it.cycleId == cycle.id && it.status == PayableStatus.ACTIVE }
            .sumOf { it.remainingAmount }

        val addedIncomeFunds = activeTopUps.sumOf { it.amount }
        val effectiveTotalFunds = cycle.totalFunds + addedIncomeFunds
        val preStartTopUps = activeTopUps
            .filter { it.occurredDateKey < cycle.startDateKey }
            .sumOf { it.amount }

        var preStartSpent = 0L
        var spentBeforeToday = 0L
        var spentToday = 0L
        var totalSpent = 0L

        for (entry in activeExpenses) {
            val effectiveAmount = max(0L, entry.amount - entry.lentSettled - entry.debtRepaidTotal)
            totalSpent += effectiveAmount
            if (entry.occurredDateKey < cycle.startDateKey) {
                preStartSpent += effectiveAmount
            }
            when {
                entry.occurredDateKey < todayDateKey -> spentBeforeToday += effectiveAmount
                entry.occurredDateKey == todayDateKey -> spentToday += effectiveAmount
            }
        }

        for (p in ditalanginPayables) {
            val amt = max(0L, p.amountTotal)
            totalSpent += amt
            if (p.occurredDateKey < cycle.startDateKey) {
                preStartSpent += amt
            }
            when {
                p.occurredDateKey < todayDateKey -> spentBeforeToday += amt
                p.occurredDateKey == todayDateKey -> spentToday += amt
            }
        }

        var remainingFunds = cycle.totalFunds + preStartTopUps - preStartSpent
        var savingsBuffer = if (remainingFunds <= 0L) {
            0L
        } else {
            min(remainingFunds, min(plannedSavings, max(0L, plannedSavings - preStartSpent + preStartTopUps)))
        }

        val isTargetDateReached = todayDateKey >= cycle.targetDateKey
        val lastSimDate = if (isTargetDateReached) {
            val dayBeforeTarget = IdrAndWib.addWibDays(cycle.targetDateKey, -1)
            if (dayBeforeTarget < cycle.startDateKey) cycle.startDateKey else dayBeforeTarget
        } else {
            if (todayDateKey < cycle.startDateKey) cycle.startDateKey else todayDateKey
        }

        val expensesByDate = activeExpenses
            .filter { it.occurredDateKey >= cycle.startDateKey && it.occurredDateKey <= lastSimDate }
            .groupBy { it.occurredDateKey }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<UangmuEntry>({ it.occurredAt }, { it.createdAt }, { it.id }))
            }
        val ditalanginByDate = ditalanginPayables
            .filter { it.occurredDateKey >= cycle.startDateKey && it.occurredDateKey <= lastSimDate }
            .groupBy { it.occurredDateKey }
        val topUpsByDate = activeTopUps
            .filter { it.occurredDateKey >= cycle.startDateKey && it.occurredDateKey <= lastSimDate }
            .groupBy { it.occurredDateKey }

        val daySummaries = linkedMapOf<String, DayRunwaySummary>()
        val entryImpacts = linkedMapOf<String, EntryOverspendImpact>()

        var dayKey = cycle.startDateKey
        while (dayKey <= lastSimDate) {
            val dayTopUp = topUpsByDate[dayKey]?.sumOf { it.amount } ?: 0L
            if (dayTopUp > 0L) {
                remainingFunds += dayTopUp
                savingsBuffer = if (remainingFunds <= 0L) {
                    0L
                } else {
                    min(remainingFunds, min(plannedSavings, savingsBuffer + dayTopUp))
                }
            }
            val daysRemainingInclDay = max(1, IdrAndWib.diffWibDays(dayKey, cycle.targetDateKey))
            val daysAfterDay = max(0, daysRemainingInclDay - 1)
            val spendableAtStartOfDay = max(0L, remainingFunds - savingsBuffer)
            val startingAllowance = (spendableAtStartOfDay.toDouble() / daysRemainingInclDay.toDouble()).roundToLong()
            val savingsBufferBefore = savingsBuffer

            val dayEntries = expensesByDate[dayKey].orEmpty()
            var cumulativeSpent = 0L
            var runningSavings = savingsBuffer

            for (entry in dayEntries) {
                val effectiveAmount = max(0L, entry.amount - entry.lentSettled - entry.debtRepaidTotal)
                val prev = cumulativeSpent
                cumulativeSpent += effectiveAmount
                val overspendPortion = max(0L, cumulativeSpent - max(startingAllowance, prev))
                if (overspendPortion > 0L) {
                    val absorbed = min(runningSavings, overspendPortion)
                    runningSavings -= absorbed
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

            val dayDitalangin = ditalanginByDate[dayKey]?.sumOf { max(0L, it.amountTotal) } ?: 0L
            if (dayDitalangin > 0L) {
                val prev = cumulativeSpent
                cumulativeSpent += dayDitalangin
                val overspendPortion = max(0L, cumulativeSpent - max(startingAllowance, prev))
                if (overspendPortion > 0L) {
                    runningSavings -= min(runningSavings, overspendPortion)
                }
            }

            val spent = cumulativeSpent
            val underspendRollover = max(0L, startingAllowance - spent)
            val overspendTotal = max(0L, spent - startingAllowance)
            val absorbedBySavings = savingsBufferBefore - runningSavings
            val futureAllowanceHit = overspendTotal - absorbedBySavings

            savingsBuffer = runningSavings
            remainingFunds -= spent

            val nextDayAllowance = if (daysAfterDay > 0) {
                (max(0L, remainingFunds - savingsBuffer).toDouble() / daysAfterDay.toDouble()).roundToLong()
            } else 0L

            val dailyPaceDelta = when {
                daysAfterDay <= 0 -> 0L
                underspendRollover > 0L -> (underspendRollover.toDouble() / daysAfterDay.toDouble()).roundToLong()
                futureAllowanceHit > 0L -> -(futureAllowanceHit.toDouble() / daysAfterDay.toDouble()).roundToLong()
                else -> 0L
            }

            daySummaries[dayKey] = DayRunwaySummary(
                dateKey = dayKey,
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
                savingsBufferBefore = savingsBufferBefore,
                savingsBufferAfter = savingsBuffer,
                remainingFundsAfter = remainingFunds,
                nextDayAllowance = nextDayAllowance
            )

            dayKey = IdrAndWib.addWibDays(dayKey, 1)
        }

        val actualSaved = max(0L, effectiveTotalFunds - totalSpent)
        val savingsShortfall = max(0L, plannedSavings - actualSaved)
        val deficitBeyondTotal = max(0L, totalSpent - effectiveTotalFunds)

        if (isTargetDateReached) {
            return RunwaySnapshot(
                cycleId = cycle.id,
                startDateKey = cycle.startDateKey,
                targetDateKey = cycle.targetDateKey,
                todayDateKey = todayDateKey,
                totalFunds = effectiveTotalFunds,
                dailyTarget = effectiveDailyTarget,
                savingsTarget = plannedSavings,
                spendablePool = plannedSpendable,
                totalDays = totalDays,
                daysRemainingInclToday = 0,
                daysAfterToday = 0,
                spentBeforeToday = spentBeforeToday,
                spentToday = spentToday,
                totalSpent = totalSpent,
                todayAllowance = 0L,
                safeToSpendToday = 0L,
                remainingFunds = effectiveTotalFunds - totalSpent,
                remainingSpendable = max(0L, (effectiveTotalFunds - totalSpent) - savingsBuffer),
                eatingIntoSavings = plannedSavings - savingsBuffer,
                remainingSavingsTarget = savingsBuffer,
                deficitBeyondTotal = deficitBeyondTotal,
                todayAbsorbedBySavings = 0L,
                todayFutureAllowanceHit = 0L,
                futureDailyPace = 0L,
                futureDailyDelta = -effectiveDailyTarget,
                isTargetDateReached = true,
                actualSaved = actualSaved,
                savingsShortfall = savingsShortfall,
                health = RunwayHealthState.TARGET_REACHED,
                dailySummaries = daySummaries,
                entryImpacts = entryImpacts,
                addedIncomeFunds = addedIncomeFunds,
                activeDebtTotal = activeDebtTotal
            )
        }

        val todaySummary = daySummaries[todayDateKey] ?: daySummaries[lastSimDate]!!
        val daysRemainingInclToday = todaySummary.daysRemainingInclDay
        val daysAfterToday = todaySummary.daysAfterDay
        val todayAllowance = todaySummary.startingAllowance
        val safeToSpendToday = todayAllowance - todaySummary.spent
        val futureDailyPace = todaySummary.nextDayAllowance
        val futureDailyDelta = futureDailyPace - effectiveDailyTarget
        val finalRemainingFunds = todaySummary.remainingFundsAfter
        val finalRemainingSavings = todaySummary.savingsBufferAfter
        val eatingIntoSavings = plannedSavings - finalRemainingSavings
        val remainingSpendable = max(0L, finalRemainingFunds - finalRemainingSavings)
        val todayAbsorbedBySavings = todaySummary.absorbedBySavings
        val todayFutureAllowanceHit = todaySummary.futureAllowanceHit

        val health = when {
            deficitBeyondTotal > 0L || todayFutureAllowanceHit > 0L || finalRemainingFunds <= 0L ->
                RunwayHealthState.EATING_SAVINGS
            todayAbsorbedBySavings > 0L || safeToSpendToday < 0L || (daysAfterToday > 0 && futureDailyPace < effectiveDailyTarget) ->
                RunwayHealthState.SMOOTHING
            else -> RunwayHealthState.HEALTHY
        }

        return RunwaySnapshot(
            cycleId = cycle.id,
            startDateKey = cycle.startDateKey,
            targetDateKey = cycle.targetDateKey,
            todayDateKey = todayDateKey,
            totalFunds = effectiveTotalFunds,
            dailyTarget = effectiveDailyTarget,
            savingsTarget = plannedSavings,
            spendablePool = plannedSpendable,
            totalDays = totalDays,
            daysRemainingInclToday = daysRemainingInclToday,
            daysAfterToday = daysAfterToday,
            spentBeforeToday = spentBeforeToday,
            spentToday = spentToday,
            totalSpent = totalSpent,
            todayAllowance = todayAllowance,
            safeToSpendToday = safeToSpendToday,
            remainingFunds = finalRemainingFunds,
            remainingSpendable = remainingSpendable,
            eatingIntoSavings = eatingIntoSavings,
            remainingSavingsTarget = finalRemainingSavings,
            deficitBeyondTotal = deficitBeyondTotal,
            todayAbsorbedBySavings = todayAbsorbedBySavings,
            todayFutureAllowanceHit = todayFutureAllowanceHit,
            futureDailyPace = futureDailyPace,
            futureDailyDelta = futureDailyDelta,
            isTargetDateReached = false,
            actualSaved = actualSaved,
            savingsShortfall = savingsShortfall,
            health = health,
            dailySummaries = daySummaries,
            entryImpacts = entryImpacts,
            addedIncomeFunds = addedIncomeFunds,
            activeDebtTotal = activeDebtTotal
        )
    }
}
