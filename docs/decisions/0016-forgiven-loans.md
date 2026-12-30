# ADR 0016 – Forgiven loans (0.9.4)

**Status:** accepted. The user asked for "a feature where I can forgive a lend or a loan". Not in the PRD or mockup. The defaults below
are ours and were told to the user.

## Decision
- Two new entry kinds in Rust `finance`: `LoanForgiven` (I let go of what someone owes me) and `DebtForgiven` (someone lets me off).
  They lower the debt and have **no effect on any account**. Not income, not spending, not cash in or out.
- So forgiving a loan leaves "You can spend" as it is (money others owe was never in it), and being forgiven raises it (less to set aside).
- All of it or a part, never more than is still owed (`check_repayment`). Posted once, Undo, deletable, not editable (like repayments).
- The entry keeps the account of the last loan with that person, because every entry needs one. It is only a reference: screens and
  the spreadsheet don't show it, and an archived account is fine. No database change (kinds are stored as text).
- Deleting or changing a loan may not leave more paid back or forgiven than was lent (`check_loan_change`, `LoanAlreadySettled`).
  Before, that left a debt below zero, which Safe-to-Spend refuses, so the screens stopped updating. Debts already below zero in
  someone's data now count as nothing owed.

## Alternatives
- *Record it as an expense (a gift).* The money left when it was lent; counting it now would show spending on a day nothing was spent.
- *A fake repayment.* Would add money to an account that never came in.
- *Delete the loan.* Would put the lent money back in the account.

## Limits
- Older versions refuse a backup that has such an entry ("damaged"), because they don't know the kind.
- Forgiving can't be dated back; it is recorded today.
