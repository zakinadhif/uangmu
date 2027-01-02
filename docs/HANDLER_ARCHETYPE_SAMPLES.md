# Handler Archetype Samples

## Strict Rules

1. **No Synthetic Archetypes:** Only archetypes backed by real captured notifications or emails may be registered in `HandlerRegistry`. Never guess wording for another language or an unseen flow.
2. **Binary Notification Parsing (`Parsed` | `Unparsed`):** Notification handlers contain zero marketing/promo regex denylists. Anything that does not 100% match an observed archetype is logged as `UNPARSED`. Noise is triaged in `SignalLogsScreen` using one objective fact:
   - **`Utama`** (default list & banner count): all parsed signals + `UNPARSED` notifications that contain an exact Rupiah amount (non-shorthand).
   - **`Lainnya`** (muted secondary filter chip): `UNPARSED` notifications without an exact Rupiah amount (plus any legacy `ignored` rows). Kept for debug exports and auto-pruned after 7 days (max 50).

- Unit tests enforce `"provenance": "observed"` on every row of `notification-samples.jsonl`.
- Unit tests enforce that all 11 observed non-transaction samples parse as `Unparsed` and have no exact Rupiah amount.
- All personal identifiers are replaced with canonical placeholders (`JOHN DOE`, `User`, `user@example.com`).

## Fixture Files

- **Notifications (JSONL):** [notification-samples.jsonl](../apps/android/app/src/test/resources/fixtures/archetypes/notification-samples.jsonl)
- **Emails (EML):**
  - [jago_qris-payment.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_qris-payment.eml)
  - [jago_pocket-transfer.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_pocket-transfer.eml)
  - [jago_incoming-transfer.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_incoming-transfer.eml)

## Coverage Summary

| Handler | Channel | Registered Archetypes | Observed | Synthetic | Non-Tx (`UNPARSED`, no exact Rp) |
| :--- | :--- | ---: | ---: | ---: | ---: |
| `bank-jago` | Android Notification | 3 | 3 | 0 | 4 |
| `bank-jago` | Email | 3 | 3 | 0 | — |
| `gopay` | Android Notification | 3 | 3 | 0 | 7 |
| **Total** | | **9** | **9** | **0** | **11** |

## Bank Jago (`bank-jago`)

### Android Notifications (`com.jago.digitalBanking`, `com.jago.digitalBanking.syariah`)

| Archetype ID | Outcome | Provenance | Sample Text | Expected Fields |
| :--- | :--- | :--- | :--- | :--- |
| `bank_jago.notif.paid_to_en` | `expense` | observed | `You have paid Rp 12.000 to RM MITRA QR. Need help? Contact Tanya Jago at 1500 746.` | `kind=EXPENSE`, `direction=OUT`, `amount=12000`, `merchant="RM MITRA QR"` |
| `bank_jago.notif.paid_to_en` | `expense` | observed | `You've transferred Rp75.000 to JOHN DOE. Need help? Contact Tanya Jago at 1500 746.` | `kind=EXPENSE`, `direction=OUT`, `amount=75000`, `merchant="JOHN DOE"` |
| `bank_jago.notif.via_partner_en` | `expense` | observed | `You've made a transaction of Rp42.200 via GoPay. Need help? Contact Tanya Jago at 1500 746.` | `kind=EXPENSE`, `direction=OUT`, `amount=42200`, `merchant="GoPay"`, `paymentRail="GoPay"` |
| `bank_jago.notif.pocket_out_en` | `transfer` | observed | `You've moved Rp104.000 out of your GoPay Tabungan Pocket. Need help? Contact Tanya Jago at 1500 746.` | `kind=TRANSFER`, `direction=OUT`, `amount=104000`, `merchant="Dari GoPay Tabungan"`, `sourcePocket="GoPay Tabungan"` |

### Email Receipts (`noreply@jago.com`)

| Archetype ID | Outcome | Provenance | Fixture File | Expected Fields |
| :--- | :--- | :--- | :--- | :--- |
| `bank_jago.email.tx_summary` | `expense` | observed | `jago_qris-payment.eml` | `kind=EXPENSE`, `direction=OUT`, `amount=3000`, `merchant="PRATAMA Photocopy & Print"` |
| `bank_jago.email.pocket_move_en` | `transfer` | observed | `jago_pocket-transfer.eml` | `kind=TRANSFER`, `direction=OUT`, `amount=100000`, `merchant="Main Pocket → GoPay Tabungan"`, `sourcePocket="Main Pocket"`, `destinationPocket="GoPay Tabungan"` |
| `bank_jago.email.incoming_en` | `income` | observed | `jago_incoming-transfer.eml` | `kind=INCOME`, `direction=IN`, `amount=250000`, `merchant="GoPay"` |

### Observed Non-Transaction Notifications (`UNPARSED`, routed to `Lainnya`)

| Sample ID | Title | Text |
| :--- | :--- | :--- |
| `jago-unparsed-shorthand-promo` | `Want shopping discounts in the Holy Land? 🛍️` | `Tap to get up to a Rp500K bonus to spend in Saudi Arabia` |
| `jago-unparsed-atm-promo` | `Need cash in the Holy Land? 🏧` | `Enjoy free cash withdrawals with your Jago or Jago Syariah Card. Tap to see how!` |
| `jago-unparsed-greeting` | `Alhamdulillah, Welcome 1 January 2027 🤲` | `May good things always come our way!` |
| `jago-unparsed-qris-promo` | `🍜 Year-end feast, here we come!` | `It's time to gather and enjoy a meal with your loved ones. Pay easily with QRIS Jago!` |

## GoPay (`gopay`)

### Android Notifications (`com.gojek.gopay`)

| Archetype ID | Outcome | Provenance | Title / Text | Expected Fields |
| :--- | :--- | :--- | :--- | :--- |
| `gopay.notif.paid_at_id` | `expense` | observed | `GoPay` / `Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!` | `kind=EXPENSE`, `direction=OUT`, `amount=42200`, `merchant="Indomaret"`, `paymentRail="GoPay"` |
| `gopay.notif.topup_id` | `transfer` | observed | `Top up berhasil` / `Top up Rp92.000 via BNI udah masuk.` | `kind=TRANSFER`, `direction=IN`, `amount=92000`, `merchant="Top up via BNI"`, `paymentRail="GoPay"` |
| `gopay.notif.incoming_id` | `transfer` | observed | `GoPay` / `Anda telah menerima Tabungan by Jago sebanyak Rp92.000.` | `kind=TRANSFER`, `direction=IN`, `amount=92000`, `merchant="Tabungan by Jago"`, `destinationPocket="Tabungan by Jago"`, `paymentRail="GoPay"` |

### Observed Non-Transaction Notifications (`UNPARSED`, routed to `Lainnya`)

| Sample ID | Title | Text |
| :--- | :--- | :--- |
| `gopay-unparsed-coins-earned` | `Criiing! Kamu dapet GoPay Coins 💰` | `Cihuy, kamu dapet 42 GoPay Coins! Klik buat liat detailnya.` |
| `gopay-unparsed-coins-expired` | `GoPay Coins kamu kedaluwarsa` | `3156 GoPay Coins yang kamu dapet di 2025 udah hangus. Klik buat liat detailnya.` |
| `gopay-unparsed-netflix-voucher` | `❤️ Netflix & Chill, GRATIS 1 Bulan!` | `User, ambil voucher Netflix GRATIS 1 bulan buat nemenin movie night-mu. Klaim & mulai nonton sekarang! 👈` |
| `gopay-unparsed-xxi-admin` | `Lanjutin pembelian tiket XXI-mu 🎬` | `Dapetin GRATIS biaya admin!` |
| `gopay-unparsed-later-promo` | `0% khusus yang terpilih ⭐️` | `Aktifkan GoPay Later sekarang, karena bisa nikmati bunga yang SELALU 0%. Lebih tenang pas penuhi semua kebutuhanmu!` |
| `gopay-unparsed-monthly-insight` | `See what you spent on last month 💰` | `You spent on 8 categories in December. Learn more to stay in control of your expenses.` |
| `gopay-unparsed-transfer-reward` | `User, ada hadiah kalo kamu transfer 🎁` | `Tiap kamu transfer ke sesama GoPay, ada kartu gosok berhadiah s.d. 100rb Coins. Transfer sekarang!` |

## Adding New Real Samples

1. Capture a real notification or email from `handler_signal_logs` (flagged `UNPARSED`).
2. Scrub all personal names, emails, tokens, and account numbers (use `JOHN DOE`, `User`, `user@example.com`).
3. Append a flat JSON line with `"provenance": "observed"` to `notification-samples.jsonl` (or add a scrubbed `.eml` file under `fixtures/emails/` and register it in `DomainTests.kt`).
4. Add the 100% anchored archetype matching that exact observed template, then run `.\gradlew.bat testDebugUnitTest` from `apps/android`.
