package app.dompetin.bridge

/** Domain types for the ledger engine (ADR 0006). Plain Kotlin; mapped 1:1 to the Rust records. */
enum class AccountKind { Cash, Bank, EWallet, Savings, CreditCard, Other }

enum class TxKind {
    Expense, Income, Transfer, MoneyLent, MoneyBorrowed,
    IouRepaymentReceived, IouRepaymentPaid, Refund, BalanceAdjustment,
    /** Lower a debt; no money moves. The first is what the user lets go of, the second what someone lets the user off. */
    LoanForgiven, DebtForgiven,
}

/** A forgiven debt: its account is only a reference to the loan's. */
val TxKind.isForgiven get() = this == TxKind.LoanForgiven || this == TxKind.DebtForgiven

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
    /** Local calendar day (days since 1970-01-01, resolved in the user's time zone by the caller). */
    val date: Long = 0,
    /** Required for IOU kinds, forbidden otherwise (validated in Rust). */
    val counterparty: String? = null,
    /** Category label for reports (display only). */
    val category: String? = null,
)

data class AccountBalance(val accountId: String, val balance: Money)

/** What storing a new transaction should do (decided by Rust, executed by the caller in one DB transaction). */
enum class PostPlan { Insert, AlreadyPosted }

// ---------- M3b ----------

enum class PeriodKind { Today, Week, Month }

/** Inclusive range of day numbers. */
data class Period(val startDay: Long, val endDay: Long)

/** An unpaid/paid bill instance for Safe-to-Spend (PRD §5.2). */
data class Obligation(val id: String, val amount: Money, val dueDay: Long, val paid: Boolean)

data class SafeToSpend(
    val available: Money,
    /** [reservedBills] + [reservedDebts]. */
    val reservedObligations: Money,
    val reservedBills: Money,
    val reservedDebts: Money,
    val savingsReserve: Money,
    val safe: Money,
    val remainingDays: Long,
    val daily: Money,
)

data class LabelledAmount(val label: String, val amount: Money)

data class PeriodReport(
    val income: Money,
    val spent: Money,
    val net: Money,
    val lent: Money,
    val transferred: Money,
    val spendingByCategory: List<LabelledAmount>,
    val incomeByCategory: List<LabelledAmount>,
    val entries: Int,
)

/** Money in, out and net over a list of entries (history summary). Transfers and corrections are neither. */
data class FlowTotals(val moneyIn: Money, val moneyOut: Money, val net: Money)

enum class IouStatus { Outstanding, PartiallyRepaid, Settled }

/** Lending and borrowing with one person are separate IOUs, never netted (ADR 0007). */
data class IouBalance(
    val counterparty: String,
    val lent: Money,
    val repaidToMe: Money,
    val borrowed: Money,
    val repaidByMe: Money,
    val forgivenByMe: Money,
    val forgivenToMe: Money,
    val owedToMe: Money,
    val iOwe: Money,
    val lentStatus: IouStatus,
    val borrowedStatus: IouStatus,
    val lastDay: Long,
)

data class CategoryRule(val id: String, val merchantContains: String, val category: String, val enabled: Boolean)

data class Dashboard(
    val balances: List<AccountBalance>,
    val totalBalance: Money,
    val safe: SafeToSpend,
    val safePeriod: Period,
    val month: Period,
    val monthReport: PeriodReport,
    val iou: List<IouBalance>,
    val owedToMe: Money,
    val iOwe: Money,
    val inclOwed: Money,
    /** 0..1000, for the progress bar only. */
    val safeSharePermille: Long,
)

data class QuickAdd(val amount: Money, val note: String, val isIncome: Boolean)

/** What keeps a quick-add entry from being saved as typed (PRD §9: ask, never guess). */
enum class QuickProblem { NoAmount, SmallAmount, TwoAmounts, NoPerson, UnclearLoan, NoAccount, SameAccount, Repayment }

/** One entry read from the quick-add box. [account] and [toAccount] index into the account names it was read with. */
data class QuickEntry(
    /** The part of the text it came from, as typed. */
    val text: String,
    val amount: Money?,
    val note: String,
    val kind: TxKind,
    val person: String?,
    val account: Int?,
    val toAccount: Int?,
    /** Name of the default category this usually is. */
    val categoryHint: String?,
    val problem: QuickProblem?,
)

/** [percent] of the whole (all sum to 100); [barPermille] relative to the largest (0..1000). */
data class Share(val percent: Long, val barPermille: Long)
