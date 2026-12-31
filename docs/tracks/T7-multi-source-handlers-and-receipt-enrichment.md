[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T7 — Multi-Source Handlers & Cross-Source Receipt Enrichment

- **Status:** `Open — Phase 2+`
- **Depends On:** [T2](./T2-evidence-first-data-enrichment.md)
- **Last reviewed:** 2027-01-01

## Problem & Motivation

Today `HandlerRegistry` only ships `BankJagoHandler`. That creates two blind spots:
1. **Channel blind spot:** Outflows on BCA, GoPay, OVO, DANA, and ShopeePay are invisible unless logged manually.
2. **Purpose blind spot:** Even when Bank Jago captures a payment to `GOJEK`, `GRAB`, `TOKOPEDIA`, or `SHOPEE`, the bank signal alone cannot tell a commute ride (`Pokok`) from late-night snacks (`Tambahan`).

## Part 1 — Additional Payment Handlers (Indonesian Banks & E-Wallets)

Add installable `SpendHandler` implementations to `HandlerRegistry` following the same on-device notification + optional email parsing contract as `BankJagoHandler`:
- **Priority candidates:** BCA, GoPay, OVO, DANA, ShopeePay, plus expanded Jago Syariah copy coverage.
- **Deduplication invariant:** Cross-account top-ups (e.g., Bank Jago → GoPay) stay classified as `TransactionKind.TRANSFER`, while the actual GoPay QRIS/merchant payment becomes `TransactionKind.EXPENSE`—preventing double counting across wallets.

## Part 2 — Cross-Source Receipt Enrichment Handlers

**Bank proves *payment*; receipt proves *purpose*.**

Reuse the existing Cloudflare Email Worker relay (`apps/worker/src/ingest.ts` with `PostalMime`) without changing its dumb purge-on-ack privacy model. Add **enrichment-only receipt parsers** for platforms whose emails explain what was bought:
- **Ride-hailing & delivery:** Gojek (GoRide / GoCar vs. GoFood), Grab
- **E-commerce:** Tokopedia, Shopee
- **Utilities & telecom:** PLN, PDAM, Telkomsel, Biznet
- **Charity / giving:** Kitabisa, BAZNAS, LAZ

Enrichment-only signals attach as corroborating `EntryEvidence` to an existing bank `SpendingEntry` via `Reconciler` (matching amount + WIB date + platform token), rather than creating a second spending entry:

- **Bank Jago signal:** `Rp 38.000 → GOJEK` (`merchant_nature = MIXED`, lands as `NEEDS_REVIEW`).
- **Gojek email receipt:** `GoRide · Stasiun → Kampus` → attaches as corroborating evidence, upgrades provenance to `RECEIPT_ITEM`, and classifies cleanly as `ESSENTIAL` (vs. `GoFood · Martabak` → `DISCRETIONARY`).

## Part 3 — Elevating Stored `TRANSFER` & `INCOME` Logs

Leverage signals already stored in `handler_signal_logs` for:
- Pocket-balance sanity checks and pocket-to-lane mapping suggestions ([T2](./T2-evidence-first-data-enrichment.md)).
- Matching incoming repayments against open `Piutang / Talangan` records ([T4](./T4-lent-and-borrowed-money.md)).

## Codebase Grounding

- `SpendHandler` (`apps/android/.../domain/Models.kt`): interface supporting `ANDROID_NOTIFICATION` and `EMAIL` channels.
- `HandlerRegistry` (`apps/android/.../domain/HandlerRegistry.kt`): registry for installed payment handlers (and future enrichment-only receipt handlers).
- `BankJagoHandler` (`apps/android/.../domain/BankJagoHandler.kt`): reference EN/ID notification & email handler.
- `Reconciler.findMatchingEntry` (`apps/android/.../domain/Reconciler.kt`): non-timing 1-to-1 fingerprint reconciler; extend to support cross-handler corroborating attachment (e.g., `bank-jago` entry + `gojek-receipt` evidence).
- `IngestionRepository.syncEmailsFromWorker` (`apps/android/.../data/IngestionRepository.kt`) & `apps/worker/src/ingest.ts`: existing MIME unpacking & purge-on-ack relay.

## Open Questions

1. **Handler priority order:** After Bank Jago, which 1–2 payment sources matter most for real daily outflows (e.g., GoPay + BCA vs. ShopeePay)?
2. **Fee/voucher mismatches:** How wide an amount tolerance should `Reconciler` allow when attaching a merchant receipt whose subtotal differs slightly from the bank charge due to admin fees, tips, or vouchers?
