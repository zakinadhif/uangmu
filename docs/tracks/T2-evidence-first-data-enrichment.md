[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T2 — Evidence-First Data Enrichment

- **Status:** `Open — Phase 1 Foundation`
- **Depends On:** [T1](./T1-excess-and-stewardship-math.md)
- **Last reviewed:** 2027-01-01

## Problem & Motivation

For a 2:219 Needs-vs-Excess tool, **silent misclassification is worse than no classification**: a false `Essential` hides lifestyle creep, while a false `Discretionary` creates unfair guilt. At the same time, manual 25-category bookkeeping causes logging fatigue and abandonment.

Data enrichment in Uangmu must behave like an **auditable evidence pipeline**, not a guessing game—separating observed facts from canonical entities and user-overridable interpretations.

## Preserving Already-Received Bank Jago Metadata

Bank Jago emails (see fixture `apps/android/app/src/test/resources/fixtures/emails/jago_qris-payment.eml` and `BankJagoHandler.parseEmail`) already contain high-signal structured metadata that is currently discarded before writing to SQLite:

| Field already in Bank Jago email | Synthetic example | Why it matters for enrichment |
| :--- | :--- | :--- |
| **`From` (Pocket / Account ID)** | `500000000001` | Identifies *which* Jago Pocket paid—enabling zero-tap auto-routing when users dedicate pockets to Needs, Wants, or Giving. |
| **`To` line 2 (QRIS Merchant PAN)** | `9360000000000000088` | Stable machine ID for a merchant, far cleaner than noisy display strings across notifications and emails. |
| **`Terminal ID` & `Acquirer Name`** | `339907724` / `DANA` | Identifies the exact payment rail (`QRIS`, bank transfer, VA bill, pocket move). |
| **`Merchant Location`** | `Kab. Bandung` | Distinguishes routine home-area spending from travel / out-of-town outlays. |
| **`Tip Amount`** | `Rp 0` | Directly separable discretionary component whenever non-zero. |
| **WIB Timestamp** | `08:16 WIB` (weekday) | Temporal context (`weekday morning` vs. `late weekend night`) helps flag candidate leisure patterns. |

**First rule:** Extract and store these inside structured `attributes_json` on `entry_evidences` (keeping `raw_payload` immutable) before building any classifier on top.

## 3-Layer SQLite Enrichment Architecture (`UangmuDatabase`)

Avoid dumping enrichment fields into flat columns on `spending_entries`. Separate **Facts**, **Entities**, and **Interpretations**:

```mermaid
flowchart LR
    RAW["Bank Signals & Receipts"] --> L1["Layer 1: entry_evidences (Immutable Facts + attributes_json)"]
    L1 --> L2["Layer 2: pockets & merchants (Canonical Entities + merchant_nature)"]
    L2 --> L3["Layer 3: spending_entries & entry_allocations (Class, Splits, Provenance)"]
    USER["User Explicit Override"] --> L3
```

### Layer 1 — Immutable Evidence (`entry_evidences`)
Stores what each source actually reported:
- Immutable `raw_payload` (untouched).
- Extracted structured `attributes_json`: `source_pocket_id`, `merchant_pan`, `terminal_id`, `acquirer`, `merchant_location`, `payment_rail`, `tip_amount`, and (later, via [T7](./T7-multi-source-handlers-and-receipt-enrichment.md)) receipt line-item context.
- Enables deterministic historical re-enrichment whenever parsing or entity rules improve.

### Layer 2 — Canonical Entities (`pockets`, `merchants`)
- **`pockets`:** Maps observed pocket IDs/names (e.g., `500000000001` or `"Kantong Harian"`) to a user label and an optional default lane (`FIXED_ESSENTIAL`, `ESSENTIAL`, `DISCRETIONARY`, `GIVING`, `NON_CONSUMPTION`, or `MIXED`). Bank pockets are strictly optional auto-routers—never coupled to logical budget envelopes (see [T3](./T3-horizon-cycles-and-long-runway-mechanics.md)).
- **`merchants`:** Unifies display aliases and QRIS `merchant_pan` values into one canonical record with an explicit **`merchant_nature`**:
  - `PURE_ESSENTIAL` (e.g., PLN, BPJS, water, commuter rail, landlord)
  - `PURE_DISCRETIONARY` (e.g., coffee chain like `KOPI KENANGAN`, streaming, games)
  - `GIVING` (e.g., Masjid QRIS, BAZNAS, LAZ, Kitabisa)
  - **`MIXED`** (e.g., Indomaret, Alfamart, GoFood, Shopee, personal transfers) — explicitly instructs the engine **not** to auto-assume.

### Layer 3 — Classification & Provenance (`spending_entries` + `entry_allocations`)
Every classification records **three facts**, not just a label:
1. **Class / Optional 2-Way Split:** `FIXED_ESSENTIAL`, `ESSENTIAL`, `DISCRETIONARY`, `GIVING`, `NON_CONSUMPTION`, or `UNCLASSIFIED` (plus optional split rows in `entry_allocations` for mixed baskets or *nalangin*).
2. **Provenance (`classification_source`) priority chain:**
   `USER_EXPLICIT` > `RECEIPT_ITEM` > `POCKET_RULE` > `MERCHANT_RULE` > `RECURRENCE_RULE` > `HEURISTIC`.
3. **Review State (`review_state`):** `LOCKED` (user confirmed or high-trust rule) vs. `NEEDS_REVIEW` (surfaces calmly in notification actions or morning `DailySummarySheet`).

**Core Invariant:** `USER_EXPLICIT` is **never overwritten** when a corroborating email arrives or a rule changes. Every auto-classification exposes its exact reason inside `EntryDetailSheet` (e.g., *"Ditandai Pokok karena: Kantong Harian"*).

## Honest Uncertainty Over Fake Precision

When a transaction comes from a `MIXED` merchant or an unknown recipient with no pocket rule, Uangmu leaves it `UNCLASSIFIED` (`NEEDS_REVIEW`) instead of guessing. Per [T1](./T1-excess-and-stewardship-math.md), `UNCLASSIFIED` amounts are held conservatively against Free Excess until resolved with 1 tap (see [T5](./T5-simplicity-guardrails-and-sufficiency-ux.md)).

## Local Recurrence & Observed Essential Baseline ($M_{\text{needs}}$)

Once 2+ cycles of clean classification exist locally:
- **Recurrence detection:** Identical or near-identical outflows to the same recipient/`merchant_pan` on a ~monthly cadence (kos, internet, tuition, family *nafkah*) are surfaced as candidate `FIXED_ESSENTIAL` commitments for 1-tap confirmation.
- **Observed Essential Baseline ($M_{\text{needs}}$):** Computed locally from recurring fixed essentials + median daily essential spend, feeding back into `OnboardingScreen` / `SettingsScreen` and the [T1](./T1-excess-and-stewardship-math.md) Stewardship Reserve target $G = k \cdot M_{\text{needs}}$.

## Privacy Guardrails

- **100% local-first by default:** All entity tables, rules, recurrence detection, and provenance live in SQLite (`uangmu_native.db`) on-device.
- **`apps/worker` stays a dumb relay:** Purge-on-ack MIME unpacking (`PostalMime`) only; zero classification state or financial history stored on Cloudflare D1.
- **No silent cloud enrichment:** If any LLM/cloud classifier is ever explored later, it must be strictly opt-in, PII-scrubbed, and restricted to emitting `NEEDS_REVIEW` suggestions.

## Codebase Grounding

- `BankJagoHandler` (`apps/android/.../domain/BankJagoHandler.kt`): `parseEmail` and `parseNotification` already parse `sourcePocket` and `externalTxId`; extend `ParsedSignal` to carry structured attributes (`merchantPan`, `terminalId`, `acquirer`, `merchantLocation`, `tipAmount`, `paymentRail`).
- `IngestionRepository` (`apps/android/.../data/IngestionRepository.kt`): currently drops `sourcePocket` inside `persistParsedSignal`; update to persist Layer 1 attributes and run the Layer 2 → Layer 3 classifier on insert and merge.
- `Reconciler` (`apps/android/.../domain/Reconciler.kt`): reuse `normalizeMerchantForMatch` for merchant-rule keys and extend matching to leverage `merchant_pan` when present.
- `UangmuDatabase` (`apps/android/.../data/UangmuDatabase.kt`): currently at `DB_VERSION = 4`; additive migration to add `attributes_json`, `pockets`, `merchants`, classification columns, and `entry_allocations`.
- `EntryDetailSheet` (`apps/android/.../ui/components/EntryDetailSheet.kt`): surfaces classification provenance and 1-tap `"Selalu tandai merchant ini sebagai …?"` rule creation.

## Open Questions

1. **Migration scope (`DB_VERSION` 4 → 5):** Ship `attributes_json` + `pockets` + `merchants` + `spending_entries` classification columns in one migration, keeping `entry_allocations` for Phase 3?
2. **Enum shape:** Model `FIXED_ESSENTIAL` vs. `ESSENTIAL` as distinct `SpendClass` enum values, or keep `SpendClass` strictly 4 values (`ESSENTIAL`, `DISCRETIONARY`, `GIVING`, `NON_CONSUMPTION`, `UNCLASSIFIED`) plus an `is_fixed` boolean?
3. **Unknown new merchants:** Confirm `UNCLASSIFIED` (`NEEDS_REVIEW`) as the default over silently assuming `DISCRETIONARY`.
