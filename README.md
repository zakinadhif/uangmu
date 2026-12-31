<div align="center">

<br />

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/logo-light.png" />
  <img alt="uangmu" src="docs/assets/logo-light.png" width="240" />
</picture>

<br />
<br />

**Bring back the psychological pain of paying.**

An Android-first behavioral spending instrument for frictionless digital payments — built around **Gauge · Calibrate · Adjust**.

<br />

![Android Kotlin Compose M3](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose%20M3-0A0A0A?style=flat-square&labelColor=262626)
![Backend Cloudflare Workers D1](https://img.shields.io/badge/Backend-Cloudflare%20Workers%20%2B%20D1-0A0A0A?style=flat-square&labelColor=262626)
![Handler Bank Jago EN ID](https://img.shields.io/badge/Handler-Bank%20Jago%20(EN%20%2F%20ID)-0A0A0A?style=flat-square&labelColor=262626)
![Release APK ~1.5 MB](https://img.shields.io/badge/Release%20APK-~1.5%20MB-0A0A0A?style=flat-square&labelColor=262626)

<br />

[Why](#why-uangmu) · [Core Loop](#the-core-loop) · [Runway States](#runway-states) · [Architecture](#architecture) · [Quick Start](#quick-start)

<br />

</div>

---

## Why Uangmu

> Instant standards like QRIS remove checkout friction—making small, impulsive outflows invisible until *tanggal tua*.

Manual expense trackers fail because bookkeeping becomes a chore people abandon. Rigid auto-trackers hide parser errors or scold users into avoidance. Uangmu stays calm, local-first, and evidence-backed: it never blocks transactions, assumes every signal can be imperfect, and turns drift into quiet daily recalibration.

---

## The Core Loop

| Verb | How It Works |
| :--- | :--- |
| **Gauge** | Target-date agnostic (WIB) — users set **Total Dana**, **Target Harian**, and **Tanggal Target**, and any surplus becomes **Tabungan Cadangan** (`max(0, Total Dana − Target Harian × Hari)`). The minimal black-on-white Home screen counts down **Aman dibelanjakan hari ini** toward `Rp 0`, backed by a Home Screen Runway Widget and a manual `+` fallback for cash. |
| **Calibrate** | A modular Bank Jago handler (EN/ID) captures on-device Android notifications offline by default, with an optional Cloudflare Email Worker relay (`receipts+<id>@finci.web.id`) for forwarded email receipts. All parsing (notifications, emails, and Gmail verification) runs on-device. Multi-channel evidences merge 1-to-1 by attribute fingerprint (exact reference ID when present, otherwise handler, direction, amount, and normalized merchant—never same-channel). Pocket-to-pocket and incoming transfers are logged silently behind the scenes without inflating spending. Every entry supports raw proof inspection, dispute, edit, unmerge, or delete. |
| **Adjust** | Budgeted spending within today's allowance stays quiet (no `-Rp/hari` tags on normal items). Unspent allowance rolls forward to lift future days (**Option A**), while overspending is absorbed from **Tabungan Cadangan** first before shrinking future daily allowance (**Option 2**) — protecting tomorrow from one-off emergencies. Only overspending items carry impact tags; clickable date dividers summarize each day's net `+/-` effect and reopen the **Daily Summary** sheet (which also auto-opens on each new day, toggleable in Settings), alongside an optional post-purchase reality-check notification. |

---

## Runway States

Uangmu keeps the interface monochrome and reserves bright color strictly for runway state:

| State | Color | Meaning |
| :--- | :--- | :--- |
| **Sesuai target** | ![#00B86B](https://img.shields.io/badge/%E2%80%8B-00B86B?style=flat-square) | On or ahead of daily spending target; **Tabungan Cadangan** is intact. |
| **Pakai tabungan / Menyesuaikan** | ![#FF7A00](https://img.shields.io/badge/%E2%80%8B-FF7A00?style=flat-square) | Today's overspend is absorbed by **Tabungan Cadangan** (keeping tomorrow's allowance steady) or pace is adjusting. |
| **Dana menipis** | ![#FF2D55](https://img.shields.io/badge/%E2%80%8B-FF2D55?style=flat-square) | Savings buffer exhausted and overspending shrinks future daily allowance (or total funds exceeded). |
| **Periode selesai** | ![#0066FF](https://img.shields.io/badge/%E2%80%8B-0066FF?style=flat-square) | Target date reached; ready to start the next period. |

---

## Architecture

```mermaid
flowchart LR
    N["Bank Jago Notification"] --> NLS["UangmuNotificationListenerService"]
    E["Forwarded Receipt Email"] --> W["Dumb Email Relay (CF Worker + D1)"]
    W -->|"pull & DELETE ack"| ESW["EmailSyncWorker (15m)"]
    NLS --> H["On-Device Handlers (BankJagoHandler)"]
    ESW --> H
    H --> R["Reconciler (1-to-1 fingerprint)"]
    R --> DB["SQLite (uangmu_native.db)"]
    DB --> RE["RunwayEngine"]
    RE --> UI["Compose M3 UI & Runway Widget"]
```

---

## Workspace Layout

| Path | Description |
| :--- | :--- |
| [`apps/android`](apps/android) | Native Kotlin Android app (Compose M3, SQLite, `WorkManager`, `NotificationListenerService`, AppWidget, and all email/notification parsing). |
| [`apps/worker`](apps/worker) | Dumb Cloudflare Email Routing relay + D1 (`postal-mime` MIME unpack, bearer-token pull queue, and purge-on-ack `DELETE`). |
| [`docs/PROJECT_ABSTRACT.md`](docs/PROJECT_ABSTRACT.md) | Problem statement, behavioral grounding, and design rationale. |

---

## Quick Start

**Prerequisites:** Node.js 20+ & `pnpm`, JDK 17 + Android SDK (API 37 & `adb`), and Cloudflare Wrangler (only for worker dev/deploy).

```bash
# Install workspace dependencies
pnpm install

# Run typecheck and tests (worker, Android JVM)
pnpm typecheck
pnpm test

# Build & install the Android release APK via ADB
pnpm android:build:release
pnpm android:push:release

# Inspect Android crash logs (supports --live and --clear)
pnpm android:logs

# Worker local dev & deploy
pnpm worker:dev
pnpm worker:deploy
```

---

## Roadmap

- [x] **Phase 1 — MVP:** Native Kotlin Android app, Bank Jago EN/ID notification & email handler, optional Cloudflare Email Worker, 1-to-1 evidence reconciliation, target-date daily-target runway gauge with derived savings buffer, daily summaries, Home Screen Runway Widget, and inspectable Handler Signal Logs.
- [ ] **Phase 2 — More Handlers:** Installable handlers for BCA, GoPay, OVO, DANA, and ShopeePay, plus richer calibration from stored transfer logs.

For full behavioral grounding and architecture notes, read [`docs/PROJECT_ABSTRACT.md`](docs/PROJECT_ABSTRACT.md).
