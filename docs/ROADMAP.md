# Uangmu — Roadmap

> **Last updated:** 2027-01-01
> **Evolution objective:** Evolve the shipped Phase 0 MVP (single-bucket daily survival runway) into a calm, zero-friction **2:219 Needs-vs-Excess + Stewardship Saving** instrument without breaking local-first privacy or simplicity.
> **Related docs:** [VISION_AND_BOUNDARIES.md](./VISION_AND_BOUNDARIES.md) · [DESIGN_TRACKS.md](./DESIGN_TRACKS.md)

## Priority Overview

| Phase | Order | Milestone | Status | Key Code / Track Anchors |
| :--- | :--- | :--- | :--- | :--- |
| Phase 0 | 0 | Android MVP, Bank Jago EN/ID, Email Relay, Survival Runway & Widget | `Shipped` | `BankJagoHandler`, `Reconciler`, `RunwayEngine`, `HomeScreen`, `UangmuRunwayWidget`, `apps/worker` |
| Phase 1 | 1 | Preserve Bank Jago structured metadata in `entry_evidences` | `Queued Next` | `BankJagoHandler`, `IngestionRepository`, [T2](./tracks/T2-evidence-first-data-enrichment.md) |
| Phase 1 | 2 | Ship 3-layer SQLite v5 enrichment schema (`pockets`, `merchants`, provenance) | `Queued Next` | `UangmuDatabase`, `Reconciler`, [T2](./tracks/T2-evidence-first-data-enrichment.md) |
| Phase 1 | 3 | Wire 3-choice tagging, `Bukan konsumsi` escape hatch & notification quick-actions | `Queued Next` | `EntryDetailSheet`, `ManualSpendSheet`, `IngestionRepository.maybePostRealityCheck`, [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) |
| Phase 2 | 4 | Upgrade `RunwayEngine` to 4-bucket conservation model & 3-tier shock cascade | `Planned` | `RunwayEngine`, `CycleConfig`, `RunwaySnapshot`, [T1](./tracks/T1-excess-and-stewardship-math.md) |
| Phase 2 | 5 | Add `B_fixed` pool, 1-to-1 midnight Excess sweep & 7-day local recovery window | `Planned` | `RunwayEngine`, `OnboardingScreen`, `SettingsScreen`, [T3](./tracks/T3-horizon-cycles-and-long-runway-mechanics.md) |
| Phase 2 | 6 | Surface 3-number Home gauge, compact Widget & morning `NEEDS_REVIEW` triage | `Planned` | `HomeScreen`, `DailySummarySheet`, `UangmuRunwayWidget`, [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) |
| Phase 3 | 7 | Add `Piutang / Talangan` (`Lunas` & `Ikhlaskan`), `Utang` constraint & `INCOME` prompt | `Planned` | `UangmuDatabase`, `IngestionRepository.persistParsedSignal`, [T4](./tracks/T4-lent-and-borrowed-money.md) |
| Phase 3 | 8 | Ship reusable 2-way split & boundary tags (`Aset / Modal`, `Talangan Usaha`) | `Planned` | `EntryDetailSheet`, [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md), [T6](./tracks/T6-human-vs-productive-machine-boundary.md) |
| Phase 3 | 9 | Ship cross-cycle Sufficiency Status, observed `M_needs` & graduate `FINANCIAL_MODEL.md` | `Planned` | `HomeScreen`, `UangmuDatabase`, [T1](./tracks/T1-excess-and-stewardship-math.md), [T2](./tracks/T2-evidence-first-data-enrichment.md), [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) |
| Phase 4 | 10 | Add Indonesian bank & e-wallet handlers (BCA, GoPay, OVO, DANA, ShopeePay) | `Planned` | `HandlerRegistry`, `SpendHandler`, [T7](./tracks/T7-multi-source-handlers-and-receipt-enrichment.md) |
| Phase 4 | 11 | Add enrichment-only receipt handlers over the existing Cloudflare email relay | `Planned` | `apps/worker/src/ingest.ts`, `Reconciler`, [T7](./tracks/T7-multi-source-handlers-and-receipt-enrichment.md) |
| Deferred | 12 | Separate Productive Machine companion ("Perusahaanmu" — stock + flow) | `Deferred (Post-v1)` | [T6](./tracks/T6-human-vs-productive-machine-boundary.md) |

---

## Phase 0 — Shipped MVP Baseline (`Shipped`)

- Native Kotlin Android app (`apps/android`) with Compose M3, SQLite (`uangmu_native.db`), `WorkManager`, `NotificationListenerService`, and `UangmuRunwayWidget`.
- Modular `BankJagoHandler` (EN/ID notification & email parsing), optional purge-on-ack Cloudflare Email Worker relay (`apps/worker`), and non-timing 1-to-1 `Reconciler`.
- Single-bucket daily survival `RunwayEngine`, `DailySummarySheet`, `EntryDetailSheet`, `ManualSpendSheet`, and inspectable `SignalLogsScreen`.

---

## Phase 1 — Data & Classification Foundation (`Queued Next`)

1. **Preserve Bank Jago structured metadata** *(see [T2](./tracks/T2-evidence-first-data-enrichment.md))*
   - Extract and store already-received email fields (`From` pocket ID, QRIS MPAN, terminal ID, acquirer, merchant location, tip amount) into `attributes_json` on `entry_evidences`, keeping `raw_payload` immutable.
2. **Ship 3-layer SQLite v5 enrichment schema** *(see [T2](./tracks/T2-evidence-first-data-enrichment.md))*
   - Separate immutable `entry_evidences` (Facts) → `pockets` & `merchants` with explicit `MIXED` nature (Entities) → provenance-tracked `SpendClass` & `review_state` on `spending_entries` (Interpretations).
   - Enforce the invariant that `USER_EXPLICIT` overrides are never overwritten.
3. **Wire low-friction classification touchpoints** *(see [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md))*
   - Add `Pokok` · `Tambahan` · `Berbagi` chips plus the `Bukan konsumsi` escape hatch in `EntryDetailSheet` and optional chips in `ManualSpendSheet`.
   - Attach inline `PendingIntent` actions to post-purchase reality-check notifications (`IngestionRepository.maybePostRealityCheck`).

---

## Phase 2 — 2:219 Excess, Stewardship & Long-Runway Engine (`Planned`)

4. **Upgrade `RunwayEngine` to the 4-bucket conservation model** *(see [T1](./tracks/T1-excess-and-stewardship-math.md))*
   - Split funds across Present Needs, Scarcity Seed (`g_seed`), Stewardship Saving (`V` via damped `ρ(σ)`), and Gross / Free Excess (`E_gross` / `E_free`).
   - Implement the 3-tier shock-absorption cascade (`Free Excess → Stewardship Saving → Future daily pace`) with conservative handling of `UNCLASSIFIED` spend.
5. **Horizon-agnostic `B_fixed` pool & sharp long-cycle feedback** *(see [T3](./tracks/T3-horizon-cycles-and-long-runway-mechanics.md))*
   - Add a single logical `Kebutuhan Tetap` (`B_fixed`) pool with an optional commitment checklist.
   - Replace unconditional Option A rollover with the 1-to-1 midnight Excess sweep and add the 7-day local recovery window with automatic floor guard.
6. **3-number Home gauge, Widget & morning triage** *(see [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md))*
   - Keep `HomeScreen` calm with `Kebutuhan hari ini` · `Kelebihan` · `Tabungan cadangan` and a compact `UangmuRunwayWidget`.
   - Surface yesterday's `NEEDS_REVIEW` entries inside `DailySummarySheet` above the daily 4-way breakdown.

---

## Phase 3 — Interpersonal Cashflows, Splits & Sufficiency Progression (`Planned`)

7. **`Piutang / Talangan`, `Utang` honesty & smart `INCOME` prompts** *(see [T4](./tracks/T4-lent-and-borrowed-money.md))*
   - Add local receivable/obligation tracking (`Lunas` and 2:280 `Ikhlaskan` → `Berbagi`).
   - Keep active debt (`U_active`) inside `N_rem` so borrowed cash never fabricates Excess, and prompt calmly on incoming `INCOME` transfers.
8. **Reusable 2-way split & boundary tags** *(see [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md), [T6](./tracks/T6-human-vs-productive-machine-boundary.md))*
   - Add a single 2-way split control in `EntryDetailSheet` for mixed baskets, *nalangin*, upgraded meals, and personal/work splits.
   - Wire `Aset / Modal` and `Talangan Usaha` behind `Bukan konsumsi`.
9. **Cross-cycle Sufficiency Status, observed `M_needs` & doc graduation** *(see [T1](./tracks/T1-excess-and-stewardship-math.md), [T2](./tracks/T2-evidence-first-data-enrichment.md), [T5](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md))*
   - Persist `stewardship_reserve` (`W`) and `target_months` (`k`), update at cycle end, and render `Rentan → Membangun → Cukup` on `HomeScreen`.
   - Add local recurrence detection and observed `M_needs` baseline suggestions in `OnboardingScreen` / `SettingsScreen`.
   - Once `T1` + `T3` + `T4` ship, graduate the final shipped equations into `docs/FINANCIAL_MODEL.md` and mark those tracks `Shipped`.

---

## Phase 4 — Multi-Source Ecosystem Coverage (`Planned`)

10. **Additional Indonesian bank & e-wallet handlers** *(see [T7](./tracks/T7-multi-source-handlers-and-receipt-enrichment.md))*
    - Installable `SpendHandler` implementations for BCA, GoPay, OVO, DANA, and ShopeePay while preserving cross-wallet `TRANSFER` deduplication.
11. **Enrichment-only receipt handlers** *(see [T7](./tracks/T7-multi-source-handlers-and-receipt-enrichment.md))*
    - Add email receipt parsers (Gojek, Grab, Tokopedia, Shopee, utilities, charity platforms) attaching as corroborating `EntryEvidence` via `Reconciler` without changing `apps/worker`'s dumb purge-on-ack model.

---

## Deferred — Post-v1 Companion Scope

12. **Productive Machine companion ("Perusahaanmu")** *(see [T6](./tracks/T6-human-vs-productive-machine-boundary.md))*
    - Separate system for stock + flow balance sheet, capital stock `K`, harvest yield, trading cash-cycle, and freelance smoothing—connected to Uangmu strictly via the 3-flow boundary contract.
