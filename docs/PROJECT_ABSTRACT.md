Abstract (300 to 500 words)

1. **Problem.** Instant payment standards like QRIS have removed everyday transaction friction across Indonesia, weakening the psychological "pain of paying" [1] and nudging small, impulsive outflows [2]. Because digital balances sit scattered across bank pockets and e-wallets, budget drift goes unnoticed until late in the pay cycle (*tanggal tua*). Traditional expense trackers fail because manual bookkeeping adds tedious chore friction users abandon, while naive auto-trackers ignore that bank notifications and email receipts are unreliable and frequently misclassify internal pocket-to-pocket transfers as spending.

2. **Intended Users.** Middle-class and financially stretched Indonesians living paycheck-to-paycheck who want a calm behavioral tool to regain awareness of digital spending and reach payday without falling into PayLater or debt traps.

3. **Supporting Observations or Evidence.** Behavioral economics shows non-cash payments decouple payment from consumption, lowering the pain of paying [1]; a 2024 meta-analysis of 71 studies confirms a statistically significant cashless overspending effect [2]. Indonesian QRIS studies similarly link frictionless ease of use and promos to impulse buying, buffered by awareness and self-control [3]. Scarcity research also shows guilt-heavy alerts trigger avoidance ("ostrich effect"), favoring calm recalibration over scolding.

4. **Proposed Solution and Core User Flow.** Uangmu is an Android-first behavioral spending instrument built around three verbs—**Gauge, Calibrate, and Adjust**—on an evidence-first, modular handler architecture:

   1. **Modular Evidence-Backed Capture:** Installable source handlers (starting with Bank Jago, supporting both English and Bahasa Indonesia copy) capture Android notifications on-device and forwarded email receipts via a slim Cloudflare Email Worker. Every spending entry assumes imperfect data: raw multi-channel evidences attach to each entry and merge via a non-timing-based 1-to-1 attribute fingerprint (exact external reference ID when present, otherwise handler, direction, amount, and normalized merchant match within the same cycle—never merging same-channel evidences). Entries count by default, with one-tap dispute/override in the detail sheet. Pocket-to-pocket and incoming transfers are classified and stored behind the scenes by handlers without affecting spending totals.
   2. **Real-Time Runway Gauge & Target Tabungan:** Anchored to a payday-to-payday cycle (WIB), users set **Total Dana Siklus**, **Target Tabungan**, and **Tanggal Gajian** (`Dana Belanja = Total Dana Siklus − Target Tabungan`). The single minimal black-on-white Home screen shows **Safe to Spend Today** (draining toward Rp 0), remaining pool, days to payday, a minimalist feed, and a manual `+` fallback for cash. If spendable funds run out, every extra rupiah visibly eats into **Target Tabungan**.
   3. **Automatic Smoothing:** Every spend recalculates the **Tomorrow → Payday** daily pace relative to baseline—acting like calm GPS rerouting—with an optional post-purchase reality-check notification.
   4. **Core Flow:** With no login required, a user sets their cycle funds, savings target, and payday, pairs a unique email forwarding alias, enables Bank Jago notification access, and opens the Bahasa Indonesia UI to gauge today's jar, inspect or dispute entries, and adjust their daily pace.

5. **How It Differs from Existing Alternatives.** Unlike manual ledgers that create logging fatigue, Uangmu captures outflows passively while focusing strictly on daily runway awareness. Unlike rigid auto-trackers that hide parser errors or shame users for overspending, Uangmu exposes raw multi-channel evidence per entry and reframes drift as calm daily recalibration.

6. **Planned Technologies.** Native Android app in Kotlin (Jetpack Compose Material 3, SQLite, `WorkManager`, in-process `NotificationListenerService`, all email/notification handlers, and a Glance-style Home Screen Runway Widget), paired with a dumb Cloudflare Email Routing relay Worker (D1 + `postal-mime`, purge-on-ack) on `finci.web.id`.

7. **Expected Benefit and Development Plan.** Users restore tangible awareness of digital spending, catch budget drift early, and make small daily pace corrections before end-of-month shortfalls hit.

   **Development Plan:**

   1. **Phase 1 (MVP):** Build the native Kotlin Android app (`apps/android`) with in-process Bank Jago notification parsing, background email sync from the slim Cloudflare Email Worker (`apps/worker`), non-timing 1-to-1 evidence reconciliation, payday runway gauge with protected Target Tabungan and automatic smoothing, Home Screen Runway Widget, minimalist feed with evidence/dispute/delete sheet, handler signal logs with delete/confirmation, and manual `+` fallback.
   2. **Phase 2:** Add installable handlers for more Indonesian banks and e-wallets (BCA, GoPay, OVO, DANA, ShopeePay) and leverage stored transfer logs for richer calibration.

   **Main Risk & Mitigation:**

   Notification copy changes, missed pings, and ambiguous receipts can distort totals. Mitigated by multi-channel evidence attachment, hidden raw/ignored handler logs for auditing, a standalone spendable pool decoupled from bank balances, and effortless one-tap dispute/override.
