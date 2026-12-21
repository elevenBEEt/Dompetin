# 0007 – M3b engine rules and wiring the real UI (0.2.0)

Status: **engineer's calls under the user's blanket approval** ("develop all of the things in the PRD; if changes
are needed, change it"). Each is reversible; veto any and I will change it.

## IOUs (PRD §7.3, §19.5)
- An IOU is **derived per person** from the ledger (lent/borrowed and repayments), not stored with a "remaining"
  column. *Deviation from the PRD §19.5 table*: there is no IOU row to drift out of sync with the ledger.
- Lending and borrowing with the same person are **never netted**; each direction is shown separately.
- A repayment larger than what is outstanding is rejected (`RepaymentExceedsOutstanding`), including on restore
  (undo of a delete) and edit.
- Money you owe (borrowed, not yet repaid) is **reserved** in Safe to Spend.

## Bills / obligations (PRD §5.2, §19.7)
- A bill is an obligation instance with a due day. A monthly series keeps its day of month (31st → last day of
  shorter months). Unpaid bills due inside the Safe-to-Spend period are reserved.
- Paying posts an Expense (category Bills) with idempotency key `bill:<obligationId>:<txId>`, marks the instance
  paid and creates the next instance `"<seriesId>@<nextDueDay>"`. Undo voids the payment and reopens it.

## Savings reserve (PRD §19.8)
A **single amount setting**, not the per-goal table of §19.8. *Deviation*: goals are out of scope for now.

## Safe to Spend
`eligible balances − unpaid bills due in period − money I owe − savings reserve`, negative shown, itemised on
Home ("How Safe to Spend is worked out"). Period: Today / This week / This month (setting). Daily amount =
Safe to Spend ÷ days left in the period (≥ 1). Weeks start Monday. Days are counted from 1970-01-01 in the
device's time zone, resolved in Kotlin; Rust never reads a clock.

## Quick-add (PRD §9)
Rust parser: "." groups thousands, "," is the decimal mark; units k, rb, ribu, jt, juta; income words gaji,
salary, income, pemasukan, bonus, thr. Kotlin only pre-selects the form type for "lent X / pinjamkan / minjemin"
and "borrowed (from) X / pinjam (dari) / ngutang"; the user confirms in the form, nothing is posted directly.

## Rules, formatting, stats
- Category rules: case-insensitive contains match on the note, **longest pattern wins**; suggestions only.
- Money text: "Rp 1.234.567", compact "Rp 238k" — formatted in Rust.
- Percentages (donut, shares) use largest remainder so they sum to 100. Daily average, signed percent and
  permille are Rust helpers; the UI never computes money.

## App wiring
- `AppController` (app module) owns UI state from `LedgerRepository`; all money values arrive formatted.
- The real `MainActivity` is the only launcher, also in debug; the demo host stays debug-only and is opened
  with `adb shell am start -n io.github.elevenbeet.dompetin.debug/app.dompetin.DemoActivity`.
- **Release has no OCR yet**, so Scan and Upload are hidden (not dead buttons) and Inbox says so.

## Dependencies
No new third-party libraries. `core:database` now depends on `core:bridge`; `app` uses kotlinx-coroutines-core
(already in the catalog); JNA is test-only (Robolectric tests run the real Rust library).
