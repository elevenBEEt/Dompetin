# Money-in and money-out receipts (0.10.0) – approved in chat, 2026-12-31

**Why:** every accepted receipt was saved as spending, so transfer proofs and "money received" proofs made balances
wrong (PRD §11: never interpret transfers as expenses or loans as income).

## Behaviour
- A receipt that reads like a money movement (transfer, money received, cash withdrawal/deposit, top-up, payslip)
  shows **Money out / Money in** on the review screen and one of:
  - out: Spending · To my own account · I lent it · Paying back a debt
  - in: Income · From my own account · Paid back to me · I borrowed it
- The direction is suggested from the wording and can be switched (a friend's screenshot of *their* transfer is money
  in). **No type is preselected**, and there is no one-tap save.
- An ordinary shop receipt is saved as spending as before; a "Not spending?" chip opens the same choices.
- A transfer fee (money out only) is saved as its own expense, in the same database transaction; Undo removes both.
- An account named on the proof is suggested in the account pickers; the user can change it.

## Approaches
1. **Ask on the review screen (chosen):** the receipt can't say whose account received the money.
2. Decide automatically: rejected, a wrong guess silently breaks balances.

## How
- Rust `receipt`: `money_movement(rows)` → direction + fee; phrases are bank-neutral, Indonesian and English. It works
  from the stored text rows, so there is no database migration. `PARSER_VERSION` 8.
- `ReceiptRepository.accept` takes an optional fee entry. Loans and repayments use the same ledger kinds as typing
  them in, so the engine's checks apply.
- Not in this version: remembering the answer per recipient.
