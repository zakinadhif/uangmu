[← Back to Design Tracks Index](../DESIGN_TRACKS.md)

# T5 — Simplicity Guardrails & Sufficiency Status UX

- **Status:** `Direction Decided`
- **Depends On:** [T1](./T1-excess-and-stewardship-math.md), [T2](./T2-evidence-first-data-enrichment.md), [T4](./T4-lent-and-borrowed-money.md)
- **Last reviewed:** 2027-01-01

## Problem & Motivation

Adding 2:219 Excess, Stewardship Saving, evidence-first enrichment, and `Piutang` / `Utang` risks turning Uangmu's calm, monochrome ~1.5 MB survival gauge into a cluttered accounting app. The UX must protect Uangmu's zero-chore-fatigue DNA.

## The 5 Simplicity Guardrails

1. **Only 3 everyday choices:**
   `Pokok` · `Tambahan` · `Berbagi`.
   All non-consumption flows (`Aset / Modal`, `Dipinjamkan / Talangan`, `Bayar utang`, `Talangan usaha`, `Abaikan`) live behind one quiet **`Bukan konsumsi`** escape hatch inside `EntryDetailSheet`.
2. **Same 3 Home gauge numbers:**
   `Kebutuhan hari ini` · `Kelebihan` · `Tabungan cadangan`.
   A quiet `Piutang / Utang` pill appears **only** when non-zero. Detailed 4-way breakdowns stay inside `DailySummarySheet` and the Cycle-End sheet—never crowding `HomeScreen`.
3. **One reusable 2-way split primitive:**
   Inside `EntryDetailSheet`, one simple split control handles:
   - Mixed supermarket baskets (*Alfamart / Indomaret*: groceries `Pokok` + snacks `Tambahan`),
   - Split bills (*nalangin* a friend's share as `Talangan`),
   - Upgraded meals (baseline `Pokok` + upgrade `Tambahan`),
   - Freelance personal/work splits (`Talangan usaha` per [T6](./T6-human-vs-productive-machine-boundary.md)).
4. **Automate 80% via structure:**
   Bank Jago pocket auto-routing + learned merchant rules ([T2](./T2-evidence-first-data-enrichment.md)) classify routine items silently. Only `MIXED` or unrecognized items surface for 1-tap triage.
5. **Hard scope wall:**
   Uangmu remains strictly the Human Machine cashflow instrument ([T6](./T6-human-vs-productive-machine-boundary.md)).

## Micro-Triage Touchpoints (Zero Extra Chore Screens)

- **Lock-screen notification quick-actions:** Add `Pokok` · `Tambahan` · `Berbagi` buttons directly to the post-purchase notification in `IngestionRepository.maybePostRealityCheck`—one tap while memory of the purchase is fresh.
- **Morning `DailySummarySheet` triage:** `DailySummarySheet` already auto-opens each new day. Surface only yesterday's `NEEDS_REVIEW` entries in a calm 10-second triage block above the daily `Pokok` / `Tambahan` / `Berbagi` / `Kelebihan` summary.
- **Quick chips in `ManualSpendSheet` & `EntryDetailSheet`:** Pre-select the 3 everyday choices with 1-tap `"Selalu tandai merchant ini sebagai …?"` rule memory when reclassifying.

## Visible Sufficiency Status (Cross-Cycle *Qana'ah* Flywheel)

Alongside Uangmu's per-cycle gauge, surface a quiet macro progression across cycles anchored in [T1](./T1-excess-and-stewardship-math.md) ($\sigma = \min(1, W / G)$):

$$\text{Rentan (Fragile)} \;\longrightarrow\; \text{Membangun (Building)} \;\longrightarrow\; \text{Cukup (Sufficient / `‘an zahr ghina`)}$$

- **Expressed in months of essentials:** e.g., `"Membangun · 2,3 / 6 bln"`.
- **The *Qana'ah* (contentment) flywheel:** Refining genuine essential spending lowers $M_{\text{needs}}$, moving **`Cukup`** closer even before income increases.
- **Minimal local-first footprint:** Store `stewardship_reserve` ($W$) and `target_months` ($k$) in `UangmuDatabase`, update once per cycle end (`"Periode selesai"`), and render a quiet monochrome status pill/strip on `HomeScreen` that opens a Stewardship & Excess breakdown sheet.

## Codebase Grounding

- `HomeScreen` (`apps/android/.../ui/screens/HomeScreen.kt`): keep the monochrome card hierarchy (`UangmuTheme` / `UangmuColors`), reserving color strictly for runway/reserve health states.
- `DailySummarySheet` (`apps/android/.../ui/components/DailySummarySheet.kt`): host the morning `NEEDS_REVIEW` triage list and daily `Pokok` / `Tambahan` / `Berbagi` / `Kelebihan` summary.
- `EntryDetailSheet` (`apps/android/.../ui/components/EntryDetailSheet.kt`): host the 3 everyday choices, `Bukan konsumsi` escape hatch, provenance explanation, and reusable 2-way split control.
- `ManualSpendSheet` (`apps/android/.../ui/components/ManualSpendSheet.kt`): add optional 3-choice class chip defaulting cleanly.
- `UangmuRunwayWidget` (`apps/android/.../widget/UangmuRunwayWidget.kt`): keep compact—`Kebutuhan hari ini` + quiet `Kelebihan` line.
- `IngestionRepository.maybePostRealityCheck` (`apps/android/.../data/IngestionRepository.kt`): attach inline `Pokok` / `Tambahan` / `Berbagi` `PendingIntent` actions.

## Open Questions

1. **Copy framing:** Keep universal Bahasa Indonesia labels (*Kebutuhan · Tambahan · Kelebihan · Berbagi*) everywhere, or include an optional *Al-‘Afw / Infaq* framing toggle in `SettingsScreen`?
2. **Sufficiency strip placement:** Place `"Membangun · 2,3 / 6 bln"` as a compact monochrome pill above the Home gauge card or as a slim footer row inside it?
3. **Frequent `Talangan` users:** Keep `Dipinjamkan / Talangan` strictly inside `Bukan konsumsi`, or allow pinning one shortcut chip if the user uses it often?
