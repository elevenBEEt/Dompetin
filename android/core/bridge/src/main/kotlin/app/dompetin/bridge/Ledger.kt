package app.dompetin.bridge

/** Domain types for the ledger engine (ADR 0006). Plain Kotlin; mapped 1:1 to the Rust records. */
enum class AccountKind { Cash, Bank, EWallet, Savings, CreditCard, Other }

enum class TxKind {
    Expense, Income, Transfer, MoneyLent, MoneyBorrowed,
    IouRepaymentReceived, IouRepaymentPaid, Refund, BalanceAdjustment,
}

/** Only [Posted] transactions affect balances; [Pending] drafts and [Voided] ones never do. */
enum class TxStatus { Pending, Posted, Voided }

/** The balance is never part of an account: it is derived from the ledger. */
data class LedgerAccount(
    val id: String,
    val kind: AccountKind,
    val openingBalance: Money,
    val includeInSafeToSpend: Boolean,
    val archived: Boolean,
)

/** [amount] is strictly positive, except [TxKind.BalanceAdjustment] (signed, non-zero). */
data class LedgerTransaction(
    val id: String,
    val idempotencyKey: String,
    val kind: TxKind,
    val amount: Money,
    val accountId: String,
    val destinationAccountId: String?,
    val status: TxStatus,
)

data class AccountBalance(val accountId: String, val balance: Money)

/** What storing a new transaction should do (decided by Rust, executed by the caller in one DB transaction). */
enum class PostPlan { Insert, AlreadyPosted }
