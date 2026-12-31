[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T4 — Lent (`Piutang / Talangan`) & Borrowed (`Utang`) Money

- **Status:** `Direction Decided`
- **Depends On:** [T1](./T1-excess-and-stewardship-math.md), [T2](./T2-evidence-first-data-enrichment.md)
- **Last reviewed:** 2027-01-01

## Problem & Motivation

Real Indonesian daily cashflow frequently mixes personal consumption with interpersonal cashflows:
- ***Nalangin*** — fronting a group meal, tickets, or a friend's purchase expecting reimbursement.
- **Lending (`Piutang`)** — lending cash to friends or family.
- **Borrowing (`Utang`)** — receiving a cash loan, PayLater, or *ditalangin* by someone else.

Naive expense trackers fail here in two dangerous ways:
1. They **double-count** reimbursements and debt repayments as income/expense.
2. They allow **borrowed cash** to inflate spendable "excess"—violating 2:219 by making money you owe look like surplus you can spend or give.

## Lent Money (`Piutang / Talangan`)

A lent amount is **not consumption** (`Pokok` or `Tambahan`). It lives behind the `Bukan konsumsi` escape hatch (see [T5](./T5-simplicity-guardrails-and-sufficiency-ux.md)) and is tracked in `Piutang Aktif` ($L_{\text{active}}$):

- **When created:** Reduces liquid cash ($F_{\text{rem}}$) and liquid Free Excess ($E_{\text{free}}$) temporarily so you cannot double-spend cash that is currently in someone else's hands.
- **Two clean closure paths:**
  1. **`Lunas` (Repaid):** Linked to an incoming repayment transfer → restores $F_{\text{rem}}$ and Free Excess 1-to-1, and decreases $L_{\text{active}}$. Never inflates cycle income.
  2. **`Ikhlaskan` (Surah Al-Baqarah 2:280):** Forgives an unpaid receivable and converts it directly into **`Berbagi` ($S_{\text{give}}$)**, removing it from $L_{\text{active}}$ with zero double-counting.

## Borrowed Money (`Utang`)

**Core 2:219 invariant:** *Borrowed money provides survival liquidity, never fake Excess.*

Active debt ($U_{\text{active}}$) sits inside remaining obligations ($N_{\text{rem}}$) in [T1](./T1-excess-and-stewardship-math.md):

$$E_{\text{free}} = \max\big(0,\; F_{\text{rem}} - (B_{\text{rem}} + D_{\text{rem}} + R_{\text{min}} + U_{\text{active}})\big)$$

### Two Entry Paths

| Entry path | Effect on $F_{\text{rem}}$ | Effect on $U_{\text{active}}$ | Effect on $E_{\text{free}}$ |
| :--- | :--- | :--- | :--- |
| **Cash loan received** | $+X$ | $+X$ | `0` (liquidity only, no fake excess) |
| ***Ditalangin* / PayLater** | `0` now (purchase classified immediately as `Pokok` or `Tambahan`) | $+X$ | Drops via purchase consumption (no double-count later) |

### Repayment (`Bayar utang`)

- Reduces both liquid cash ($F_{\text{rem}}$) and active debt ($U_{\text{active}}$) 1-to-1.
- **Net effect on Free Excess:** `0`.
- **Never double-counted** as consumption when paying off the loan or PayLater bill.

## Smart Incoming-Transfer Prompt (`TransactionKind.INCOME`)

Today `IngestionRepository.persistParsedSignal` logs all `TransactionKind.INCOME` signals silently into `handler_signal_logs` without surfacing them to the user.

Upgrade incoming transfers into a lightweight, calm prompt—especially when $L_{\text{active}} > 0$ or the incoming amount matches an open receivable:

- **`Pelunasan talangan?`** — links to the matching `Piutang` and closes it as `Lunas`.
- **`Tambah dana`** — records a genuine inflow ($I_{\text{extra}}$) into the active cycle.
- **`Utang`** — records cash received as a loan ($+F_{\text{rem}}$ and $+U_{\text{active}}$).
- **`Abaikan`** — keeps it logged quietly in `handler_signal_logs` (e.g., internal transfer from another bank).

## Codebase Grounding

- `TransactionKind` (`apps/android/.../domain/Models.kt`): `INCOME` is already parsed by `BankJagoHandler`.
- `IngestionRepository.persistParsedSignal` (`apps/android/.../data/IngestionRepository.kt`): currently drops `INCOME` into `handler_signal_logs`; upgrade to emit an optional pending-inflow review state when matching an open `Piutang` or user-enabled prompt.
- `UangmuDatabase` (`apps/android/.../data/UangmuDatabase.kt`): planned lightweight `obligations` / `receivables` table storing `type` (`LENT` / `BORROWED` / `BUSINESS_PASSTHROUGH`), `counterparty`, `amount_total`, `amount_settled`, `status` (`ACTIVE` / `SETTLED` / `FORGIVEN`), and linked `entry_id`.
- `EntryDetailSheet` (`apps/android/.../ui/components/EntryDetailSheet.kt`): exposes `Dipinjamkan / Talangan`, `Bayar utang`, and `Talangan usaha` behind `Bukan konsumsi`, plus the reusable 2-way split for *nalangin* group bills.
- `HomeScreen` (`apps/android/.../ui/screens/HomeScreen.kt`): quiet `Piutang / Utang` pill appears **only** when non-zero (per [T5](./T5-simplicity-guardrails-and-sufficiency-ux.md)).

## Open Questions

1. **Partial repayments:** Support 1-to-many partial settlements against an open `Piutang` / `Utang` record in v1, or keep v1 strictly full-settlement with edits?
2. **`Ikhlaskan` nudge timing:** After how many days unpaid should Uangmu gently mention an open `Piutang` inside `DailySummarySheet` (e.g., never nag, or optional 30-day review)?
3. **Pass-through reuse:** Confirm `Talangan Usaha` ([T6](./T6-human-vs-productive-machine-boundary.md)) reuses the exact same receivable table with a `BUSINESS_PASSTHROUGH` tag.
