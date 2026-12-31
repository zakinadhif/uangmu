# Uangmu — Vision & Boundaries

> **Last updated:** 2027-01-01
> **Related docs:** [DESIGN_TRACKS.md](./DESIGN_TRACKS.md) · [ROADMAP.md](./ROADMAP.md) · [PROJECT_ABSTRACT.md](./PROJECT_ABSTRACT.md)
> **Role:** Stable product constitution. Technical schemas, equations, and open questions live in [DESIGN_TRACKS.md](./DESIGN_TRACKS.md) and `docs/tracks/`.

---

## 1. Why Uangmu Exists (Behavioral & Ethical Grounding)

Instant cashless payments remove the physical friction of spending, weakening the psychological "pain of paying" and letting small impulsive outflows accumulate silently. Traditional trackers fail by imposing manual bookkeeping chores people abandon; rigid auto-trackers fail by hiding parser errors or scolding users into avoidance.

Uangmu stays **calm, monochrome, local-first, and evidence-backed** around **Gauge · Calibrate · Adjust**. As it evolves beyond a simple survival runway, four ethical principles anchor every decision:

1. **Surah Al-Baqarah 2:219 (*Al-‘Afw* — Spending the Excess):**
   Cleanly separate genuine needs (*kifayah*) from discretionary wants so lifestyle inflation can never silently erase true surplus.
2. **Surah Ali ‘Imran 3:134 (Giving in Scarcity & Abundance):**
   Commit a tiny, non-harming giving baseline even in tight cycles (*Scarcity Seed*) so giving never collapses to zero or triggers red budget guilt—then scale smoothly in abundance.
3. **Heirs’ Security & Stewardship Saving (*Amanah / Khilafah*):**
   *"Leaving your heirs wealthy is better than leaving them poor and begging from others"* (Sa‘d ibn Abi Waqqas, Bukhari & Muslim), paired with giving out of sufficiency (*‘an zahr ghina*). Purposeful saving anchored to finite months of essential needs is protected before excess—distinct from unbounded hoarding.
4. **Surah Al-Baqarah 2:280 (*Ikhlaskan*) & Debt Honesty:**
   Forgiving an unpaid receivable converts directly into charity (`Berbagi`). Borrowed money provides temporary survival liquidity but can **never** manufacture fake excess.

---

## 2. The 4-Lane Mental Model & *Qana'ah* Flywheel

Manual 25-category budgets collapse under logging fatigue. Uangmu only ever needs **four mutually exclusive lanes**:

- **Present Needs** (`Pokok`): fixed obligations and daily essential baseline.
- **Stewardship Saving** (`Tabungan Cadangan`): emergency cushion, sinking funds, and dependents’ security.
- **Discretionary Wants** (`Tambahan`): lawful comforts drawn visibly from Gross Excess.
- **Giving** (`Berbagi`): charity / *infaq* / *sadaqah* drawn from Gross Excess (plus the non-harming Scarcity Seed), never flagged red unless it cuts into essential survival.

Across cycles, those lanes power a quiet macro progression—the ***Qana'ah* (contentment) flywheel**:

`Rentan (Fragile) → Membangun (Building) → Cukup (Sufficient / ‘an zahr ghina)`

Refining genuine essentials lowers observed monthly needs (`M_needs`), bringing `Cukup` closer even before income increases. See [T1](./tracks/T1-excess-and-stewardship-math.md) for the mathematical specification and [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) for the UX progression.

---

## 3. Hard Architectural Boundary: Human Machine vs. Productive Machine(s)

Uangmu is intentionally **not** a combined personal + business super-app:

| Dimension | Human Machine (**Uangmu**) | Productive Machine(s) *(Post-v1 Companion)* |
| :--- | :--- | :--- |
| **Objective** | Calm restraint, daily sufficiency (*kifayah*), 2:219 Needs vs. Excess | Sustainability, yield, capital preservation, asset health |
| **Accounting** | Cashflow-only | Stock + flow (balance sheet + capital stock) |
| **Rhythm** | Daily (midnight reset / WIB) | Weekly / monthly / seasonal harvest |
| **Character** | Monochrome minimal, zero chore fatigue | Archetype-specific (freelance, trading, seasonal/biological asset) |

- **Wealth vs. Cash:** Cash is only the most liquid layer of wealth. Buying capital or a productive asset (`Kas → Aset`) is a **conversion of wealth**, never personal consumption.
- **Minimal 3-Flow Boundary Contract (v1 Scope):**
  1. `Owner's Draw / Harvest` (Machine → Human): enters Uangmu as cycle inflow (`Total Dana`).
  2. `Aset / Modal` (Human → Machine / Asset): excluded from Needs/Wants consumption.
  3. `Talangan Usaha` (Pass-Through / Reimbursable): personal payment for a business expense, neutral to personal Needs & Excess.

Full boundary details live in [T6](./tracks/T6-human-vs-productive-machine-boundary.md).

---

## 4. The 5 Simplicity Guardrails (Binding Product Rules)

Every future track and UI change must preserve Uangmu's minimal, low-friction DNA:

1. **Only 3 everyday choices:** `Pokok` · `Tambahan` · `Berbagi`. All non-consumption flows (`Aset / Modal`, `Dipinjamkan / Talangan`, `Bayar utang`, `Talangan usaha`, `Abaikan`) live behind one quiet `Bukan konsumsi` escape hatch in `EntryDetailSheet`.
2. **Same 3 Home gauge numbers:** `Kebutuhan hari ini` · `Kelebihan` · `Tabungan cadangan`. A quiet `Piutang / Utang` pill appears **only** when non-zero; detailed breakdowns stay inside `DailySummarySheet` and the Cycle-End sheet.
3. **One reusable 2-way split primitive:** A single split control in `EntryDetailSheet` handles mixed supermarket baskets, split bills (*nalangin*), upgraded meals, and personal/work splits.
4. **Automate 80% via structure:** Pocket auto-routing and learned merchant rules handle routine items silently; only genuinely mixed or unrecognized transactions surface for 1-tap triage.
5. **Hard scope wall:** Uangmu stays strictly the Human Machine cashflow instrument.

See [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) for touchpoint and widget design.

---

## 5. Privacy & Evidence Honesty Principles

- **100% local-first by default:** All transactions, rules, classifications, and history live in SQLite (`uangmu_native.db`) on-device.
- **Dumb relay only:** `apps/worker` acts strictly as an optional purge-on-ack MIME relay on Cloudflare D1—zero financial history or classification state stored remotely.
- **Facts before interpretations:** Raw multi-channel evidence stays immutable; every auto-classification records its provenance and stays inspectable inside `EntryDetailSheet`.
- **Honest uncertainty over silent guessing:** Mixed or unknown merchants stay explicitly `NEEDS_REVIEW` rather than misclassified silently.
- **User overrides are sacred:** An explicit user classification (`USER_EXPLICIT`) is never overwritten by subsequent emails or rule updates.

See [T2](./tracks/T2-evidence-first-data-enrichment.md) for the 3-layer SQLite enrichment model.
