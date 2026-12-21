# 0006 – Ledger model and spec-gap decisions (M3a)

Status: **proposed by the engineer, pending approval with the M3a report.** PRD §37.3 requires these
gaps to be defined before implementation. Each is my call; veto any and I will change it.

## Model
- Balances are **derived, never stored as authoritative**: `balance(account) = opening + Σ effects of Posted
  transactions` (PRD §19.12). A cached column may be added later only if the 10k benchmark demands it, and
  must be verifiable against recompute.
- Only `Posted` transactions have effects. `Pending` (drafts) and `Voided` (soft-deleted/undone) have none.
  Receipt drafts live in the receipts table and never enter the ledger until accepted.
- Effects per type (PRD §8.1): Expense/Money lent/IOU repayment paid **decrease** the account;
  Income/Money borrowed/IOU repayment received/Refund **increase** it; Transfer moves source → destination;
  Balance adjustment applies a signed delta.
- Spending = Expense − Refund. Nothing else is spending (transfers, lending, repayments, borrowing, income, adjustments).

## Decisions on the gaps
1. **Amount sign.** Every type except Balance adjustment requires `amount > 0`. A Balance adjustment is a
   signed, non-zero delta.
2. **Rounding (defined once).** `Money::mul_div_round`: round half **away from zero**, exact `i128`
   intermediate, `i64` checked result. No other rounding exists in the engine. Split allocation (M3b) will use
   it with a largest-remainder rule so parts always sum exactly.
3. **Currency.** One currency per transaction. A transfer's two accounts must share the transaction currency;
   cross-currency transfers are rejected (not silently converted). Which currencies the *app* offers is a
   settings concern in Kotlin; the engine is generic.
4. **Transfers across excluded accounts.** A transfer is never income or spending. If it moves money between an
   eligible and an excluded account (e.g. to a Savings account excluded from Safe-to-Spend) the **eligible
   total changes** by that amount, visibly; between two eligible accounts it is exactly net-zero.
5. **Refunds.** A refund is a standalone transaction that increases the account and reduces net spending. Net
   spending may become negative for a period and is shown, never clamped. No hard link to the original purchase in M3a.
6. **Archived accounts.** No *new* posting may touch an archived account; its history still counts in balances.
7. **Edit and delete.** Delete = void (soft-delete). Edit = validate the replacement first, then void the old and
   post the new as one unit; if the replacement is invalid the original is untouched. A transfer is one
   transaction with two effects, so both sides always change together.
8. **Idempotency.** Every transaction carries a client-generated non-empty `idempotency_key` (receipt/draft id or
   a UUID from the form). Re-posting the same key with identical content is a no-op (`AlreadyPosted`); the same
   key with different content is an error (`IdempotencyConflict`). Room enforces it with a unique index.
9. **Credit cards.** In M3a a card is an ordinary account whose balance goes negative as purchases are made
   (negative = owed), excluded from Safe-to-Spend by default. Statement cycles, due dates and reserving
   obligations are M3b (PRD §13).
10. **Overflow / invalid input** is always an error (`FinanceError`), never a panic or wrap.

## Consequences
- Rust stays pure: it validates and computes; Kotlin stores rows and owns the DB transaction.
- IOU rules, splits, Safe-to-Spend, quick-add and rules are deliberately **not** in M3a (M3b).
- `core:database` now depends on `core:bridge` so the repository can call the Rust engine. Test-only additions:
  Robolectric + JNA (JVM) to exercise real SQLite and the real engine; no runtime dependency was added.
