# Uangmu — Strategy & Open Design Tracks

> **Repository boundary:** `apps/android` and `apps/worker` hold **what is true in code today** (Phase 1 MVP). `docs/DESIGN_TRACKS.md` and `docs/tracks/` hold **open architecture choices, ground-zero designs, and next-phase specifications** for evolving Uangmu into a 2:219 Needs-vs-Excess instrument—keep speculative designs clearly distinguished from shipped code.
>
> **Maintenance rule:** Reference files and symbol names rather than line numbers. When a track is implemented in `apps/android` or `apps/worker`, update its status to `Shipped` (or move it to `docs/tracks/archive/`) and prune resolved open questions.
>
> **Strategic focus (2027-01-01):** Evolve Uangmu from a single-bucket daily survival runway (`RunwayEngine`) into a calm, zero-friction **2:219 (*Al-‘Afw*) + 3:134 + Stewardship Saving** instrument that cleanly separates Essential vs. Discretionary vs. Giving without chore fatigue—while keeping a hard scope wall between **Uangmu (Human Machine)** and future **Productive Machine(s)**.

## Documents

- [VISION_AND_BOUNDARIES.md](./VISION_AND_BOUNDARIES.md) — Product constitution: 2:219 / 3:134 / Stewardship framing, Human vs. Productive Machine scope wall, and the 5 simplicity guardrails.
- [ROADMAP.md](./ROADMAP.md) — Sequenced execution milestones from Shipped MVP through Phase 4 and deferred companion scope.
- [PROJECT_ABSTRACT.md](./PROJECT_ABSTRACT.md) — Problem statement, behavioral grounding, and Phase 1 MVP summary.

## Open Design Tracks

| ID | Track | Status | Depends On | Next Step |
| :--- | :--- | :--- | :--- | :--- |
| T1 | [Excess & Stewardship Math (2:219 + 3:134 + Heirs’ Security)](./tracks/T1-excess-and-stewardship-math.md) | `Direction Decided — Ready for Engine Spec` | — | Lock defaults for Scarcity Seed (`ε`, `g_cap`), Stewardship target months (`k`), and strict Reserve Gap cap vs. `ρ_min` before updating `RunwayEngine` |
| T2 | [Evidence-First Data Enrichment](./tracks/T2-evidence-first-data-enrichment.md) | `Open — Phase 1 Foundation` | [T1](./tracks/T1-excess-and-stewardship-math.md) | Persist discarded Bank Jago metadata (`From`, MPAN, terminal, acquirer, location, tip) in `entry_evidences` and design SQLite v5 3-layer schema |
| T3 | [Horizon-Agnostic Cycles & Long-Runway Mechanics](./tracks/T3-horizon-cycles-and-long-runway-mechanics.md) | `Direction Decided` | [T1](./tracks/T1-excess-and-stewardship-math.md) | Replace naive rollover with 1-to-1 midnight Excess sweep, single logical `B_fixed` pool, and 7-day local recovery window with floor guard |
| T4 | [Lent (`Piutang / Talangan`) & Borrowed (`Utang`) Money](./tracks/T4-lent-and-borrowed-money.md) | `Direction Decided` | [T1](./tracks/T1-excess-and-stewardship-math.md), [T2](./tracks/T2-evidence-first-data-enrichment.md) | Define local receivable/obligation records, *Ikhlaskan* (2:280) conversion to `Berbagi`, and smart incoming-transfer prompts |
| T5 | [Simplicity Guardrails & Sufficiency Status UX](./tracks/T5-simplicity-guardrails-and-sufficiency-ux.md) | `Direction Decided` | [T1](./tracks/T1-excess-and-stewardship-math.md), [T2](./tracks/T2-evidence-first-data-enrichment.md), [T4](./tracks/T4-lent-and-borrowed-money.md) | Finalize 3-choice everyday classification (`Pokok` · `Tambahan` · `Berbagi`), `Bukan konsumsi` escape hatch, notification actions, and cross-cycle Sufficiency Status strip |
| T6 | [Human Machine vs. Productive Machine Boundary](./tracks/T6-human-vs-productive-machine-boundary.md) | `Boundary Locked — Productive Machine Deferred (Post-v1)` | [T1](./tracks/T1-excess-and-stewardship-math.md), [T2](./tracks/T2-evidence-first-data-enrichment.md) | Enforce the 3-flow boundary contract (`Owner's Draw`, `Aset / Modal`, `Talangan Usaha`) and keep business accounting out of Uangmu v1 |
| T7 | [Multi-Source Handlers & Cross-Source Receipt Enrichment](./tracks/T7-multi-source-handlers-and-receipt-enrichment.md) | `Open — Phase 2+` | [T2](./tracks/T2-evidence-first-data-enrichment.md) | Prioritize Indonesian bank/e-wallet handlers (BCA, GoPay, OVO, DANA, ShopeePay) and enrichment-only receipt parsers over the existing email relay |

> **Execution order:** See [ROADMAP.md](./ROADMAP.md) for the sequenced milestone plan (Phase 0 MVP → Phase 4 ecosystem coverage → deferred Productive Machine companion). **[T6](./tracks/T6-human-vs-productive-machine-boundary.md)** applies across every phase.
