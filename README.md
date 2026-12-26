# Uangmu

An Android-first behavioral spending instrument built around **Gauge, Calibrate, and Adjust**. Uangmu brings back the psychological "pain of paying" for frictionless digital payments (QRIS and digital banks) without nagging or blocking transactions.

## Core Mechanics

- **Modular Bank Jago Handler (EN/ID):** Captures Android notifications on-device via `NotificationListenerService` and forwarded email receipts via a slim Cloudflare Email Worker (`receipts+<id>@finci.web.id`). Pocket-to-pocket and incoming transfers are classified behind the scenes without inflating spending.
- **Evidence-First Reconciliation:** Raw multi-channel evidences attach to each entry and merge 1-to-1 by attribute fingerprint (exact reference ID when present, otherwise handler, direction, amount, and normalized merchant match—never merging same-channel evidences). Any entry can be inspected, disputed, edited, or deleted.
- **Payday Runway & Protected Target Tabungan:** Tracks **Safe to Spend Today** (`Dana Belanja = Total Dana Siklus − Target Tabungan`) in WIB and automatically smooths the **Tomorrow → Payday** daily pace after each spend.
- **Local-First, No Login Required:** Stores data in on-device SQLite, includes a Home Screen Runway Widget, manual `+` cash fallback, and inspectable Handler Signal Logs.

## Workspace Layout

- `apps/android` — Native Kotlin Android app (Jetpack Compose Material 3, SQLite, `WorkManager`, `NotificationListenerService`, AppWidget).
- `apps/worker` — Slim Cloudflare Email Routing Worker + D1 (`postal-mime` parsing and bearer-token inbox sync).
- `packages/shared` — Shared TypeScript domain logic, Bank Jago parser, and tests.
- `docs/PROJECT_ABSTRACT.md` — Problem statement, behavioral grounding, and roadmap.

## Prerequisites

- **Node.js 20+** and **pnpm**
- **JDK 17** and **Android SDK** (`adb` + API level 37)
- **Cloudflare Wrangler** (only needed for worker development/deployment)

## Common Commands

```bash
# Install workspace dependencies
pnpm install

# Run checks and tests (shared, worker, Android JVM)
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

For full design context and roadmap, see [docs/PROJECT_ABSTRACT.md](docs/PROJECT_ABSTRACT.md).
