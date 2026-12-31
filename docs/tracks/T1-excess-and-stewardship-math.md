[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T1 — Excess & Stewardship Math (2:219 + 3:134 + Heirs’ Security)

- **Status:** `Direction Decided — Ready for Engine Spec`
- **Depends On:** —
- **Last reviewed:** 2027-01-01

## Problem & Motivation

Today `RunwayEngine.computeRunwaySnapshot` treats every `TransactionKind.EXPENSE` identically inside a single flat spending bucket (`safeToSpendToday`):

1. **No separation of purpose:** Staple food, impulsive coffee, and *sadaqah* all drain the same daily allowance. Giving charity currently looks like overspending and can trigger a red `Lewat batas` warning.
2. **Lifestyle inflation hides surplus:** If excess is naively defined as *"whatever cash is left at month-end"*, someone with Rp 5.000.000 in funds and Rp 3.000.000 in needs who spends Rp 2.000.000 on wants sees `Rp 0` excess.
3. **Unchecked rollover invites lifestyle creep:** Rolling unspent daily budget forward into tomorrow's spending limit (current Option A in `RunwayEngine`) encourages higher spending instead of crystallizing surplus into measurable excess.
4. **False asceticism vs. hoarding loophole:** Without modeling purposeful saving (*"leaving your heirs wealthy is better than leaving them poor and begging from others"* — Sa‘d ibn Abi Waqqas, Bukhari & Muslim), a 2:219 engine either pressures users to give away their safety cushion or lets users label unlimited hoarding as "savings" so excess stays `Rp 0`.

## The 4-Bucket Conservation Model & Gross vs. Free Excess

Every rupiah of cycle funds $F$ lands in a mutually exclusive layer:

- **Present Needs ($N_{\text{now}}$):** Fixed essentials ($B_{\text{fixed}}$: kos/rent, utilities, tuition, *nafkah*) plus daily essential baseline ($d_{\text{ess}} \cdot T$).
- **Scarcity Seed ($g_{\text{seed}}$):** A tiny, non-harming giving commitment reserved before surplus so giving in scarcity (3:134) never collapses to zero.
- **Stewardship Saving ($V$):** Intertemporal needs—emergency cushion, foreseeable obligations, and dependents'/heirs' security.
- **Gross Excess ($E_{\text{gross}}$):** Everything genuinely beyond present needs, scarcity seed, and stewardship saving—allocated explicitly across **Discretionary Wants** ($S_{\text{disc}}$), **Abundance Giving** ($g_{\text{excess}}$), and **Free / Unallocated Excess** ($E_{\text{free}}$).

Separating **Gross Excess** from **Free Excess** prevents lifestyle inflation from erasing true surplus:

$$E_{\text{gross}} = \max\big(0,\; F - N_{\text{now}} - g_{\text{seed}} - V\big)$$

$$E_{\text{free}} = \max\big(0,\; E_{\text{gross}} - S_{\text{disc}} - g_{\text{excess}} - S_{\text{uncl}}\big)$$

Every rupiah of Discretionary spending and Abundance Giving draws from the same Gross Excess pool, making the trade-off visible without scolding.

## Unifying 3:134 + 2:219 + Heirs’ Security (Stewardship vs. Hoarding)

### 1. Progressive Two-Part Giving Capacity (3:134 + 2:219)

$$G_{\text{give}}(F) = g_{\text{seed}}(F) + g_{\text{excess}}(F)$$

- **Scarcity Seed:**
  $$g_{\text{seed}} = \min(\epsilon \cdot F,\; g_{\text{cap}}) > 0$$
  Committed before surplus so giving remains strictly positive even in tight cycles, without triggering red budget guilt.
- **Surplus Beyond Needs & Seed:**
  $$Y = \max\big(0,\; F - N_{\text{now}} - g_{\text{seed}}\big)$$

### 2. Bounded Stewardship Reserve & Damped Saving Rate

Purposeful **Stewardship Saving** is distinguished from aimless hoarding by anchoring it to a **finite reserve target** expressed in months of essential needs:

$$G = k \cdot M_{\text{needs}} + \sum \text{Sinking Funds}$$

where $k$ is a target horizon (e.g., $k = 6\text{–}12$ months of observed monthly essentials $M_{\text{needs}}$).

Given current reserve $W$:

$$\sigma = \min\left(1,\; \frac{W}{G}\right), \qquad \text{Reserve Gap} = \max(0,\; G - W)$$

The **damped saving rate** $\rho(\sigma)$ tapers smoothly as sufficiency grows:

$$\rho(\sigma) = \rho_{\min} + (\rho_{\max} - \rho_{\min})(1 - \sigma)$$

- When fragile ($\sigma \to 0$): $\rho(\sigma) \to \rho_{\max}$ (prioritizes resilience and heirs' security).
- As sufficient ($\sigma \to 1$): $\rho(\sigma) \to \rho_{\min}$ (shifts surplus cleanly into Abundance Excess / *al-‘afw*).
- Optional strict cap once $W \ge G$: set $\rho_{\min} = 0$ or cap $V$ at `Reserve Gap`.

### 3. Full Conservation Identity

$$F = N_{\text{now}} + g_{\text{seed}} + V(\sigma, Y) + S_{\text{disc}} + g_{\text{excess}} + E_{\text{free}}$$

with total giving $S_{\text{give}} = g_{\text{seed}} + g_{\text{excess}}$.

### 4. Preventing Both Failure Modes

- **No false asceticism:** $V(\sigma, Y)$ is protected before $E_{\text{free}}$, so Uangmu never pressures a fragile household to give away its emergency buffer.
- **No hoarding loophole:** If a user sets $V$ artificially high so $E_{\text{gross}} = 0$, every rupiah of **Discretionary** spending immediately spills into $V$ (amber: *Pakai tabungan*). Furthermore, cycle-end summaries show the full 4-way split of surplus beyond present needs:
  $$Y = V_{\text{saved}} + S_{\text{give}} + S_{\text{disc}} + E_{\text{free}}$$
- **Optional anti-*israf* guardrail:** Inside Excess, users can optionally enable a giving-to-wants ratio floor:
  $$S_{\text{give}} \ge \lambda \cdot S_{\text{disc}}$$

## Live Mid-Cycle State & 3-Tier Shock-Absorption Cascade

On day $t$ of a $T$-day cycle (with $r_{\text{after}} = T - t$ days remaining after today):

- **Remaining cash:**
  $$F_{\text{rem}} = F_0 + I_{\text{extra}} - (S_{\text{fixed}} + S_{\text{ess}} + S_{\text{disc}} + S_{\text{give}} + S_{\text{uncl}})$$
- **Remaining needs commitment** (incorporating [T3](./T3-horizon-cycles-and-long-runway-mechanics.md) for $D_{\text{rem}}$ and [T4](./T4-lent-and-borrowed-money.md) for $U_{\text{active}}$):
  $$N_{\text{rem}} = \underbrace{\max(0,\; B_{\text{fixed}} - S_{\text{fixed}})}_{B_{\text{rem}}} + D_{\text{rem}} + R_{\text{min}} + U_{\text{active}}$$
- **Live Free Excess:**
  $$E_{\text{free}} = \max\big(0,\; F_{\text{rem}} - N_{\text{rem}}\big)$$
- **Unclassified spend ($S_{\text{uncl}}$):** Conservatively does **not** reduce $N_{\text{rem}}$ until classified, so Uangmu never overstates Free Excess on unreviewed items.

### 3-Tier Cascade (Generalizing `RunwayEngine`)

| Event | Hits 1st | Hits 2nd (Amber) | Hits 3rd (Red) |
| :--- | :--- | :--- | :--- |
| **Budgeted Essential** | Daily Needs Allowance ($d_{\text{ess}}$) | — | — |
| **Essential Overrun** (e.g., medical bill) | Free Excess ($E_{\text{free}}$) | Stewardship Saving ($V$ / $R_{\text{min}}$) | Future daily pace ([T3](./T3-horizon-cycles-and-long-runway-mechanics.md)) |
| **Discretionary Want** | Free Excess ($E_{\text{free}}$) | Stewardship Saving ($V$ / $R_{\text{min}}$) | Future daily pace |
| **Giving (*Sedekah / Infaq*)** | Free Excess ($E_{\text{free}}$) *(calmly logged as deployed)* | Stewardship Saving *(soft note: touching reserve)* | Future daily pace |
| **Unclassified (Pending)** | Held conservatively against $E_{\text{free}}$ | Released immediately if marked Essential | — |

### Cycle-End Convergence

On the target date ($r_{\text{after}} = 0$), forecasted future needs drop to `0` and both Daily Reset and Cumulative Envelope formulations (see [T3](./T3-horizon-cycles-and-long-runway-mechanics.md)) converge to the exact same ground truth:

$$E_{\text{gross, final}} = \max\big(0,\; F_0 + I_{\text{extra}} - R_{\text{min}} - S_{\text{fixed}} - S_{\text{ess}}\big)$$

$$E_{\text{free, final}} = \max\big(0,\; E_{\text{gross, final}} - S_{\text{disc}} - S_{\text{give}}\big)$$

## Worked Numerical Walkthrough (10-Day Cycle)

Assume $F_0 = \text{Rp } 1.000.000$, $B_{\text{fixed}} = \text{Rp } 200.000$, $d_{\text{ess}} = \text{Rp } 50.000/\text{day}$ (Rp 500.000 total), $R_{\text{min}} = \text{Rp } 100.000$, and $g_{\text{seed}} = 0$ for simplicity:

- **Start (Day 1):** $N_0 = \text{Rp } 800.000 \implies E_0 = \text{Rp } 200.000$ (Gross = Rp 200.000, Free = Rp 200.000).
- **Day 1:** Spend Rp 30.000 essential meal + Rp 40.000 coffee (Discretionary).
  - Remaining cash $F_{\text{rem}} = \text{Rp } 930.000$.
  - Under Daily Reset, $N_{\text{rem}} = 200\text{k} + (20\text{k} + 450\text{k}) + 100\text{k} = \text{Rp } 770.000$.
  - **Free Excess = Rp 160.000** (Gross Rp 200.000 − Rp 40.000 Discretionary; Day 1’s unspent Rp 20.000 stays reserved until midnight in case dinner is still ahead).
- **Day 2 morning:** Midnight passes; Day 1’s unspent Rp 20.000 essential crystallizes into Excess.
  - $N_{\text{rem}}$ drops to Rp 750.000 → **Gross Excess = Rp 220.000**, **Free Excess = Rp 180.000**.
- **Day 2 afternoon:** Pay Rp 220.000 bill (Rp 20.000 over fixed budget), Rp 65.000 daily essentials (Rp 15.000 over daily baseline), give Rp 50.000 *sadaqah*.
  - $F_{\text{rem}} = \text{Rp } 595.000$, $N_{\text{rem}} = 0 + 400\text{k} + 100\text{k} = \text{Rp } 500.000$.
  - **Free Excess = Rp 95.000** (`200k` initial + `20k` frugality − `35k` essential overruns − `40k` wants − `50k` given).
  - **Gross Excess = Rp 185.000** (`40k` wants + `50k` given + `95k` free).

## Codebase Grounding

- `CycleConfig` (`apps/android/.../domain/Models.kt`): currently stores `totalFunds`, `dailyTarget`, and derived `savingsTarget`. Will extend with `fixedEssentials`, `stewardshipReserveTarget` (or `safetyReserve`), and `scarcitySeedAmount`.
- `RunwaySnapshot` (`apps/android/.../domain/Models.kt`): will carry `grossExcess`, `freeExcess`, `needsRemaining`, `stewardshipSaving`, `totalGiven`, `totalDiscretionary`, `totalUnclassified`.
- `RunwayEngine.computeDerivedSavingsTarget` & `RunwayEngine.computeRunwaySnapshot` (`apps/android/.../domain/RunwayEngine.kt`): core pure-Kotlin calculation engine to upgrade with the 3-tier cascade while preserving backward compatibility for tight cycles.
- `UangmuDatabase` (`cycles` table): persists per-cycle configuration.

## Open Questions

1. **Scarcity Seed defaults:** What default $\epsilon$ (e.g., 1% or 2.5%) and cap $g_{\text{cap}}$ feel natural without distorting micro-budgets (e.g., student allowances)?
2. **Reserve cap mode:** Default to strict cap (`V` capped at `Reserve Gap` once $W \ge G$) or a small perpetual $\rho_{\min} > 0$?
3. **Anti-*israf* guardrail ($\lambda$):** Ship disabled by default (purely informational 4-way split) or offer an opt-in ratio nudge?
4. **Default reserve horizon ($k$):** Start at $k = 6$ months (typical emergency cushion) or let onboarding pick between 3 / 6 / 12 months?
