# Dompetin 1.2: your own categories and budgets

**Status:** outline, waiting for the user's review. Its step-by-step plan is written after 1.1, against the code as it is then.

## Your own categories
- Settings gets "Categories": add, rename, delete, for expenses and income separately. At most 24 characters; the same name twice
  (ignoring capitals) is refused.
- Deleting one that is in use asks where its entries go: another category, or "No category". Nothing is lost, no balance changes.
- The built-in ones can be renamed or deleted too. A renamed one is your own word and is no longer translated.
- Correcting an entry's category offers "Also change 6 older entries called Kopi Kenangan?" Only when you say yes.

## Budgets
PRD §5.1 says Dompetin must not force anyone into a strict budget. So these are optional and off until you set one, and Home stays
about what you can spend. Custom categories are in the PRD's feature list (§4.2).

- A monthly limit for each expense category, optional. While you set it you see what you spent on it last month.
- Stats shows, for the current month, spent and left for each budget with a bar. From 80% it says "almost used up", above 100% how
  much over. Always words, never only a colour.
- Entries without a category get their own line, so the list adds up.
- "You can spend" stays the main number and budgets never change it. No notifications.
- Transfers, loans and repayments don't count. Refunds are counted as in Stats.

## What it touches
- Database version 6: a `budgets` table (category, amount, currency). Migration test from 5. No released schema file is edited.
- Backups carry budgets; older backups still open. Tested both ways.
- Rust `finance`: a budget report (spent, left, over, 80% mark) in whole rupiah; Kotlin only shows it.
- **Found while reading:** the learned rules store a category by its *name*, not its id. Renaming or deleting has to update them in the
  same database step, or suggestions quietly stop.

## After 1.2: repeating income
Pocket money or salary with an amount and a day. On the day Home asks "Has your pocket money arrived?" with Yes, Not yet, and
Different amount. It counts only after Yes.
