# Handler Archetype Samples

## Strict Rule: No Synthetic Archetypes

**Only archetypes backed by real captured notifications or emails may be registered in `HandlerRegistry`.** Never guess wording for another language or an unseen flow. Any unobserved message format must land cleanly in `handler_signal_logs` as `UNPARSED` until a real sample is captured, scrubbed, and added here.

- Unit tests enforce `"provenance": "observed"` on every row of `notification-samples.jsonl`.
- All personal identifiers are replaced with canonical placeholders (`JOHN DOE`, `User`, `user@example.com`).

## Fixture Files

- **Notifications (JSONL):** [notification-samples.jsonl](../apps/android/app/src/test/resources/fixtures/archetypes/notification-samples.jsonl)
- **Emails (EML):**
  - [jago_qris-payment.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_qris-payment.eml)
  - [jago_pocket-transfer.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_pocket-transfer.eml)
  - [jago_incoming-transfer.eml](../apps/android/app/src/test/resources/fixtures/emails/jago_incoming-transfer.eml)

## Coverage Summary

| Handler | Channel | Registered Archetypes | Observed | Synthetic | Ignored Samples |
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

### Observed `ignored` Notifications

| Sample ID | Title | Text |
| :--- | :--- | :--- |
| `jago-ignored-shorthand-promo` | `Want shopping discounts in the Holy Land? 🛍️` | `Tap to get up to a Rp500K bonus to spend in Saudi Arabia` |
| `jago-ignored-atm-promo` | `Need cash in the Holy Land? 🏧` | `Enjoy free cash withdrawals with your Jago or Jago Syariah Card. Tap to see how!` |
| `jago-ignored-greeting` | `Alhamdulillah, Welcome 1 January 2027 🤲` | `May good things always come our way!` |
| `jago-ignored-qris-promo` | `🍜 Year-end feast, here we come!` | `It's time to gather and enjoy a meal with your loved ones. Pay easily with QRIS Jago!` |

## GoPay (`gopay`)

### Android Notifications (`com.gojek.gopay`)

| Archetype ID | Outcome | Provenance | Title / Text | Expected Fields |
| :--- | :--- | :--- | :--- | :--- |
| `gopay.notif.paid_at_id` | `expense` | observed | `GoPay` / `Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!` | `kind=EXPENSE`, `direction=OUT`, `amount=42200`, `merchant="Indomaret"`, `paymentRail="GoPay"` |
| `gopay.notif.topup_id` | `transfer` | observed | `Top up berhasil` / `Top up Rp92.000 via BNI udah masuk.` | `kind=TRANSFER`, `direction=IN`, `amount=92000`, `merchant="Top up via BNI"`, `paymentRail="GoPay"` |
| `gopay.notif.incoming_id` | `income` | observed | `GoPay` / `Anda telah menerima Tabungan by Jago sebanyak Rp92.000.` | `kind=INCOME`, `direction=IN`, `amount=92000`, `merchant="Tabungan by Jago"`, `paymentRail="GoPay"` |

### Observed `ignored` Notifications

| Sample ID | Title | Text |
| :--- | :--- | :--- |
| `gopay-ignored-coins-earned` | `Criiing! Kamu dapet GoPay Coins 💰` | `Cihuy, kamu dapet 42 GoPay Coins! Klik buat liat detailnya.` |
| `gopay-ignored-coins-expired` | `GoPay Coins kamu kedaluwarsa` | `3156 GoPay Coins yang kamu dapet di 2025 udah hangus. Klik buat detailnya.` |
| `gopay-ignored-netflix-voucher` | `❤️ Netflix & Chill, GRATIS 1 Bulan!` | `User, ambil voucher Netflix GRATIS 1 bulan buat nemenin movie night-mu. Klaim & mulai nonton sekarang! 👈` |
| `gopay-ignored-xxi-admin` | `Lanjutin pembelian tiket XXI-mu 🎬` | `Dapetin GRATIS biaya admin!` |
| `gopay-ignored-later-promo` | `0% khusus yang terpilih ⭐️` | `Aktifkan GoPay Later sekarang, karena bisa nikmati bunga yang SELALU 0%. Lebih tenang pas penuhi semua kebutuhanmu!` |
| `gopay-ignored-monthly-insight` | `See what you spent on last month 💰` | `You spent on 8 categories in December. Learn more to stay in control of your expenses.` |
| `gopay-ignored-transfer-reward` | `User, ada hadiah kalo kamu transfer 🎁` | `Tiap kamu transfer ke sesama GoPay, ada kartu gosok berhadiah s.d. 100rb Coins. Transfer sekarang!` |

## Adding New Real Samples

1. Capture a real notification or email from `handler_signal_logs` (typically flagged `UNPARSED`).
2. Scrub all personal names, emails, tokens, and account numbers (use `JOHN DOE`, `User`, `user@example.com`).
3. Append a flat JSON line with `"provenance": "observed"` to `notification-samples.jsonl` (or add a scrubbed `.eml` file under `fixtures/emails/` and register it in `DomainTests.kt`).
4. Add the 100% anchored archetype matching that exact observed template, then run `.\gradlew.bat testDebugUnitTest` from `apps/android`.
