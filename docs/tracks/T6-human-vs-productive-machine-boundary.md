[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T6 — Human Machine vs. Productive Machine Boundary

- **Status:** `Boundary Locked — Productive Machine Deferred (Post-v1)`
- **Depends On:** [T1](./T1-excess-and-stewardship-math.md), [T2](./T2-evidence-first-data-enrichment.md)
- **Last reviewed:** 2027-01-01

## Core Architectural Decision: Separate Financial Machines

Do **not** turn Uangmu into a combined personal + business super-app. **Human Machine** and **Productive Wealth / Business Machine(s)** have fundamentally different physics and belong in separate systems:

| Dimension | Human Machine (**Uangmu**) | Productive Machine(s) *(Future Companion / "Perusahaanmu")* |
| :--- | :--- | :--- |
| **Core objective** | Calm restraint, daily sufficiency (*kifayah*), 2:219 Needs vs. Excess | Sustainability, yield, capital preservation, and asset health |
| **Accounting model** | Cashflow-only | **Stock + flow** (balance sheet + capital stock $K$) |
| **Rhythm** | Daily (midnight reset / WIB) | Weekly / monthly / seasonal harvest |
| **UI character** | Monochrome minimal, zero chore fatigue | Archetype-specific per business physics (Freelance Smoother vs. Trading/Cash-Cycle vs. Seasonal/Biological Asset e.g., pasture/farm) |

```mermaid
flowchart LR
    subgraph PM["Productive Machine(s) — Post-v1 Scope"]
        CAP["Capital Stock (K) & Operating Flows"]
    end
    subgraph HM["Human Machine — Uangmu (v1)"]
        CYC["Cycle Funds (F) · Needs · Reserve · Excess"]
    end
    CAP -->|"1. Owner's Draw / Harvest"| CYC
    CYC -->|"2. Aset / Modal (non-consumption)"| CAP
    CYC <-->|"3. Talangan Usaha (pass-through)"| CAP
```

## Wealth vs. Cash Distinction

Cash is only the most liquid layer of wealth alongside **Productive Assets**, **Use Assets**, and **Liabilities**. Buying capital or a productive asset (`Kas → Aset`) is a **conversion of wealth**, not consumption—it must never inflate personal `Pokok` or `Tambahan` spending totals or trigger red budget alerts.

## Minimal 3-Flow Boundary Contract on Uangmu (v1 Scope)

Uangmu only needs to recognize **three cross-machine flows**:

1. **`Owner's Draw / Harvest` (Machine → Human):**
   Enters Uangmu cleanly as `Total Dana` / cycle inflow ($F_0$ or $I_{\text{extra}}$).
2. **`Aset / Modal` (Human → Machine / Asset):**
   Capital injection or productive asset purchase. Selected behind `Bukan konsumsi` (future non-consumption `CAPITAL` lane); excluded from Needs/Wants consumption.
3. **`Talangan Usaha` (Pass-Through / Reimbursable):**
   Personal bank account paid a business operating expense. Tracked as a reimbursable pass-through (reuses [T4](./T4-lent-and-borrowed-money.md) `Piutang` machinery with a `BUSINESS_PASSTHROUGH` tag), remaining neutral to personal Needs & Excess.

## Explicit Non-Goals (Deferred to Future Productive Machine Companion)

- No business P&L, balance sheet, inventory, depreciation, or harvest-yield tracking inside `apps/android` or `apps/worker`.
- Conceptual notes preserved for future companion scope:
  - Separate capital stock $K$; business operating costs stay strictly outside personal Essential/Discretionary.
  - Personal Draw transfers profit into Uangmu's cycle funds $F$.
  - Harvest giving floor + 2.5% *zakah* calculated on the productive side, with idle cash above working-capital needs spilling into personal Excess.

## Open Questions

1. **Optional wealth memo:** Should `Aset / Modal` outflows optionally increment a simple read-only memo total on `SettingsScreen` / Cycle-End sheet, or stay purely excluded from consumption?
2. **Companion bridge format:** When a separate Productive Machine companion is eventually built, define a minimal local export/intent contract for the 3 boundary flows without coupling databases.
