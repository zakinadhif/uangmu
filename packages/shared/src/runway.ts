import { diffWibDays, getWibDateKey } from "./idr";
import type { CycleConfig, RunwayHealthState, RunwaySnapshot, SpendingEntry } from "./types";

/**
 * Computes the real-time payday-to-payday runway snapshot, today's jar,
 * tomorrow-onwards automatic smoothing, and Target Tabungan impact.
 * Only `kind === "expense"` and `status === "active"` entries count toward spending.
 */
export function computeRunwaySnapshot(
  cycle: CycleConfig,
  entries: readonly SpendingEntry[],
  todayDateKey: string = getWibDateKey()
): RunwaySnapshot {
  const spendablePool = Math.max(0, cycle.totalFunds - cycle.savingsTarget);
  const totalDays = Math.max(1, diffWibDays(cycle.startDateKey, cycle.paydayDateKey));
  const baselineDaily = Math.round(spendablePool / totalDays);

  let spentBeforeToday = 0;
  let spentToday = 0;
  let totalSpent = 0;

  for (const entry of entries) {
    if (entry.cycleId !== cycle.id) continue;
    if (entry.kind !== "expense") continue;
    if (entry.status !== "active") continue;

    totalSpent += entry.amount;
    if (entry.occurredDateKey < todayDateKey) {
      spentBeforeToday += entry.amount;
    } else if (entry.occurredDateKey === todayDateKey) {
      spentToday += entry.amount;
    }
  }

  const remainingSpendable = spendablePool - totalSpent;
  const eatingIntoSavings =
    remainingSpendable < 0
      ? Math.min(cycle.savingsTarget, Math.abs(remainingSpendable))
      : 0;
  const remainingSavingsTarget = Math.max(0, cycle.savingsTarget - eatingIntoSavings);
  const deficitBeyondTotal = Math.max(0, totalSpent - cycle.totalFunds);
  const actualSaved = Math.max(0, cycle.totalFunds - totalSpent);
  const savingsShortfall = Math.max(0, cycle.savingsTarget - actualSaved);

  const isPaydayReached = todayDateKey >= cycle.paydayDateKey;

  if (isPaydayReached) {
    return {
      cycleId: cycle.id,
      startDateKey: cycle.startDateKey,
      paydayDateKey: cycle.paydayDateKey,
      todayDateKey,
      totalFunds: cycle.totalFunds,
      savingsTarget: cycle.savingsTarget,
      spendablePool,
      totalDays,
      daysRemainingInclToday: 0,
      daysAfterToday: 0,
      baselineDaily,
      spentBeforeToday,
      spentToday,
      totalSpent,
      todayAllowance: 0,
      safeToSpendToday: 0,
      remainingSpendable,
      eatingIntoSavings,
      remainingSavingsTarget,
      deficitBeyondTotal,
      futureDailyPace: 0,
      futureDailyDelta: -baselineDaily,
      isPaydayReached: true,
      actualSaved,
      savingsShortfall,
      health: "payday",
    };
  }

  const daysRemainingInclToday = Math.max(
    1,
    diffWibDays(todayDateKey, cycle.paydayDateKey)
  );
  const daysAfterToday = Math.max(0, daysRemainingInclToday - 1);

  const todayAllowance = Math.max(
    0,
    Math.round((spendablePool - spentBeforeToday) / daysRemainingInclToday)
  );
  const safeToSpendToday = todayAllowance - spentToday;

  const futureDailyPace =
    daysAfterToday > 0
      ? Math.max(0, Math.round(Math.max(0, remainingSpendable) / daysAfterToday))
      : 0;
  const futureDailyDelta = futureDailyPace - baselineDaily;

  let health: RunwayHealthState = "healthy";
  if (eatingIntoSavings > 0) {
    health = "eating_savings";
  } else if (
    safeToSpendToday < 0 ||
    (daysAfterToday > 0 && futureDailyDelta < -Math.round(baselineDaily * 0.05))
  ) {
    health = "smoothing";
  }

  return {
    cycleId: cycle.id,
    startDateKey: cycle.startDateKey,
    paydayDateKey: cycle.paydayDateKey,
    todayDateKey,
    totalFunds: cycle.totalFunds,
    savingsTarget: cycle.savingsTarget,
    spendablePool,
    totalDays,
    daysRemainingInclToday,
    daysAfterToday,
    baselineDaily,
    spentBeforeToday,
    spentToday,
    totalSpent,
    todayAllowance,
    safeToSpendToday,
    remainingSpendable,
    eatingIntoSavings,
    remainingSavingsTarget,
    deficitBeyondTotal,
    futureDailyPace,
    futureDailyDelta,
    isPaydayReached: false,
    actualSaved,
    savingsShortfall,
    health,
  };
}

/**
 * Computes the per-day runway impact of a single spending entry spread across
 * the remaining days from `entryDateKey` until `paydayDateKey`.
 */
export function computeEntryDailyImpact(
  amount: number,
  entryDateKey: string,
  paydayDateKey: string
): number {
  const days = Math.max(1, diffWibDays(entryDateKey, paydayDateKey));
  return Math.round(amount / days);
}
