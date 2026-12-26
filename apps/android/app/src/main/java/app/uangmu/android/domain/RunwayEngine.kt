package app.uangmu.android.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object RunwayEngine {
    fun computeRunwaySnapshot(
        cycle: CycleConfig,
        entries: List<SpendingEntry>,
        todayDateKey: String = IdrAndWib.getWibDateKey()
    ): RunwaySnapshot {
        val spendablePool = max(0L, cycle.totalFunds - cycle.savingsTarget)
        val totalDays = max(1, IdrAndWib.diffWibDays(cycle.startDateKey, cycle.paydayDateKey))
        val baselineDaily = (spendablePool.toDouble() / totalDays.toDouble()).roundToLong()

        var spentBeforeToday = 0L
        var spentToday = 0L
        var totalSpent = 0L

        for (entry in entries) {
            if (entry.cycleId != cycle.id) continue
            if (entry.kind != TransactionKind.EXPENSE) continue
            if (entry.status != EntryStatus.ACTIVE) continue
            totalSpent += entry.amount
            when {
                entry.occurredDateKey < todayDateKey -> spentBeforeToday += entry.amount
                entry.occurredDateKey == todayDateKey -> spentToday += entry.amount
            }
        }

        val remainingSpendable = spendablePool - totalSpent
        val eatingIntoSavings = if (remainingSpendable < 0L) {
            min(cycle.savingsTarget, abs(remainingSpendable))
        } else 0L
        val remainingSavingsTarget = max(0L, cycle.savingsTarget - eatingIntoSavings)
        val deficitBeyondTotal = max(0L, totalSpent - cycle.totalFunds)
        val actualSaved = max(0L, cycle.totalFunds - totalSpent)
        val savingsShortfall = max(0L, cycle.savingsTarget - actualSaved)
        val isPaydayReached = todayDateKey >= cycle.paydayDateKey

        if (isPaydayReached) {
            return RunwaySnapshot(
                cycleId = cycle.id,
                startDateKey = cycle.startDateKey,
                paydayDateKey = cycle.paydayDateKey,
                todayDateKey = todayDateKey,
                totalFunds = cycle.totalFunds,
                savingsTarget = cycle.savingsTarget,
                spendablePool = spendablePool,
                totalDays = totalDays,
                daysRemainingInclToday = 0,
                daysAfterToday = 0,
                baselineDaily = baselineDaily,
                spentBeforeToday = spentBeforeToday,
                spentToday = spentToday,
                totalSpent = totalSpent,
                todayAllowance = 0L,
                safeToSpendToday = 0L,
                remainingSpendable = remainingSpendable,
                eatingIntoSavings = eatingIntoSavings,
                remainingSavingsTarget = remainingSavingsTarget,
                deficitBeyondTotal = deficitBeyondTotal,
                futureDailyPace = 0L,
                futureDailyDelta = -baselineDaily,
                isPaydayReached = true,
                actualSaved = actualSaved,
                savingsShortfall = savingsShortfall,
                health = RunwayHealthState.PAYDAY
            )
        }

        val daysRemainingInclToday = max(1, IdrAndWib.diffWibDays(todayDateKey, cycle.paydayDateKey))
        val daysAfterToday = max(0, daysRemainingInclToday - 1)
        val todayAllowance = max(
            0L,
            ((spendablePool - spentBeforeToday).toDouble() / daysRemainingInclToday.toDouble()).roundToLong()
        )
        val safeToSpendToday = todayAllowance - spentToday
        val futureDailyPace = if (daysAfterToday > 0) {
            max(0L, (max(0L, remainingSpendable).toDouble() / daysAfterToday.toDouble()).roundToLong())
        } else 0L
        val futureDailyDelta = futureDailyPace - baselineDaily

        val health = when {
            eatingIntoSavings > 0L -> RunwayHealthState.EATING_SAVINGS
            safeToSpendToday < 0L || (daysAfterToday > 0 && futureDailyDelta < -(baselineDaily * 0.05).roundToLong()) ->
                RunwayHealthState.SMOOTHING
            else -> RunwayHealthState.HEALTHY
        }

        return RunwaySnapshot(
            cycleId = cycle.id,
            startDateKey = cycle.startDateKey,
            paydayDateKey = cycle.paydayDateKey,
            todayDateKey = todayDateKey,
            totalFunds = cycle.totalFunds,
            savingsTarget = cycle.savingsTarget,
            spendablePool = spendablePool,
            totalDays = totalDays,
            daysRemainingInclToday = daysRemainingInclToday,
            daysAfterToday = daysAfterToday,
            baselineDaily = baselineDaily,
            spentBeforeToday = spentBeforeToday,
            spentToday = spentToday,
            totalSpent = totalSpent,
            todayAllowance = todayAllowance,
            safeToSpendToday = safeToSpendToday,
            remainingSpendable = remainingSpendable,
            eatingIntoSavings = eatingIntoSavings,
            remainingSavingsTarget = remainingSavingsTarget,
            deficitBeyondTotal = deficitBeyondTotal,
            futureDailyPace = futureDailyPace,
            futureDailyDelta = futureDailyDelta,
            isPaydayReached = false,
            actualSaved = actualSaved,
            savingsShortfall = savingsShortfall,
            health = health
        )
    }

    fun computeEntryDailyImpact(amount: Long, entryDateKey: String, paydayDateKey: String): Long {
        val days = max(1, IdrAndWib.diffWibDays(entryDateKey, paydayDateKey))
        return (amount.toDouble() / days.toDouble()).roundToLong()
    }
}
