[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T3 — Horizon-Agnostic Cycles & Long-Runway Mechanics

- **Status:** `Direction Decided`
- **Depends On:** [T1](./T1-excess-and-stewardship-math.md)
- **Last reviewed:** 2027-01-01

## Problem & Motivation

Uangmu's `startDateKey → targetDateKey` cycle in `CycleConfig` already models any **Income Horizon ($H$)**—turning Uangmu into an income-smoothing reservoir for:
- **7-day** students / allowance cycles
- **30-day** salaried workers
- **90-day** freelancers between projects
- **180-day** seasonal farmers / harvest cycles (e.g., Rp 60.000.000 harvest)

However, the current `RunwayEngine.computeRunwaySnapshot` math breaks down on long horizons:
1. **Diluted feedback noise:** Dividing a Rp 15.000 underspend or overrun over 180 days yields `+Rp 83/hari` or `-Rp 83/hari`, destroying the behavioral signal.
2. **Rollover lifestyle creep:** Option A rollover quietly raises tomorrow's daily target after a frugal day instead of crystallizing surplus into Excess.

## Horizon-Agnostic Cycles (`H`)

- Support arbitrary cycle lengths (`7d`, `30d`, `90d`, `180d+`) with the same `startDateKey → targetDateKey` model.
- Support **mid-cycle `targetDateKey` edits** (e.g., delayed harvest extending a 180-day cycle to 200 days) and **mid-cycle top-ups** ($I_{\text{extra}}$) without resetting transaction history.

## Fixed Essentials (`B_fixed`) as One Logical Pool

Model **Fixed Essentials** ($B_{\text{fixed}}$) as **one logical cycle pool (`Kebutuhan Tetap`)** per cycle:
- Explicitly **NOT** YNAB-style multi-envelope budget categories.
- Explicitly **NOT** coupled to physical bank pockets—Bank Jago pockets stay purely optional auto-routers (per [T2](./T2-evidence-first-data-enrichment.md)).

### Optional Lightweight Commitment Checklist

Inside `B_fixed`, users can optionally list expected commitments (e.g., `Listrik × 6`, `Kos × 6`, `Internet × 6`):
- Keeps unpaid bill allocations safely ring-fenced inside $B_{\text{rem}}$ mid-cycle.
- When a bill comes in **lower than budgeted** and is marked settled, the unspent difference releases cleanly into **Free Excess ($E_{\text{free}}$)** instead of sitting trapped or leaking into daily spending.

## Sharp Feedback Mechanics on Long Cycles

| Event | Mechanism | Why it works on both 7d and 180d cycles |
| :--- | :--- | :--- |
| **Daily essential underspend** | **1-to-1 sweep to `Kelebihan` (Free Excess)** at midnight; tomorrow's daily essential baseline $d_{\text{ess}}$ stays calmly anchored | Eliminates `+Rp 83/hari` dilution noise and stops Option A lifestyle creep (legacy rollover remains optional for ultra-tight survival cycles) |
| **Discretionary spend & buffered overruns** | **1-to-1 impact** on `Kelebihan`, then `Tabungan Cadangan` ($V$) | Every Rp 25.000 want visibly lowers `Kelebihan` by Rp 25.000—never hidden by a 180-day denominator |
| **Unbuffered deficits (`Excess = 0` & `Reserve = 0`)** | **7-Day Local Recovery Window** (with floor guard) | Keeps recovery concrete and immediate without destroying the rest of a 6-month cycle |

### 7-Day Local Recovery Window

When an unbuffered deficit $\delta > 0$ occurs (both Free Excess and Reserve are exhausted):

$$W = \min(\text{daysAfterToday},\; 7)$$

$$\Delta_{\text{daily}} = -\frac{\delta}{W}$$

- **Seamless fallback:** When $\text{daysAfterToday} \le 7$, this reduces identically to current Option 2 in `RunwayEngine`.
- **Floor guard:** If $\lvert \Delta_{\text{daily}} \rvert$ exceeds ~40–50% of the daily essential baseline $d_{\text{ess}}$, automatically widen $W$ so the daily target never collapses to an impossible starvation number.

## Daily Reset vs. Cumulative Essential Envelope for Bulk Groceries

Remaining daily essentials $D_{\text{rem}}$ in [T1](./T1-excess-and-stewardship-math.md) has two valid options for handling bulk purchases (e.g., buying Rp 160.000 of rice/groceries on Day 3 for 4 days when $d_{\text{ess}} = \text{Rp } 40.000$):

1. **Option 1 — Daily Reset (Strict Per-Day Frugality Lock-In):**
   $$D_{\text{rem}} = \max(0,\; d_{\text{ess}} - s_{\text{ess}, t}) + d_{\text{ess}} \cdot r_{\text{after}}$$
   - Every midnight, unspent essential budget immediately crystallizes into Excess.
   - Trade-off: Bulk grocery runs cause a temporary dip in $E_{\text{free}}$ on purchase day, replenished automatically over subsequent Rp 0 days.
2. **Option 2 — Cumulative Essential Envelope (Jitter-Free for Bulk Groceries):**
   $$D_{\text{rem}} = \max\big(0,\; d_{\text{ess}} \cdot T - S_{\text{ess}}\big)$$
   - Bulk groceries cause zero artificial dip in $E_{\text{free}}$.
   - Trade-off: Consistent daily frugality stays reserved inside the Essential Envelope until cycle end (unless explicitly released).

Both options **converge mathematically at cycle end** ($r_{\text{after}} = 0$). Routing predictable bulk groceries into `B_fixed` while keeping Daily Reset for daily meals gives the best of both worlds.

## Codebase Grounding

- `RunwayEngine.computeRunwaySnapshot` (`apps/android/.../domain/RunwayEngine.kt`): replace unconditional Option A rollover with the midnight 1-to-1 Excess sweep and add the 7-day local recovery window with floor guard.
- `DayRunwaySummary` (`apps/android/.../domain/Models.kt`): track daily `underspendSweptToExcess` alongside `absorbedBySavings` and `recoveryWindowDays`.
- `CycleConfig`, `OnboardingScreen`, `SettingsScreen`: expose `fixedEssentials` pool, optional checklist, and mid-cycle `targetDateKey` / top-up edits.

## Open Questions

1. **Default $D_{\text{rem}}$ mode:** Ship Option 1 (Daily Reset) as default with groceries optionally inside `B_fixed`, or expose a cycle-level toggle between Daily Reset and Cumulative Envelope?
2. **Floor guard threshold:** Lock the automatic widening threshold for the 7-day local recovery window at `40%` or `50%` of daily essential baseline?
3. **Checklist UX:** Keep `B_fixed` checklist settlement strictly optional so users who only enter one total `Kebutuhan Tetap` number never see extra clutter?
