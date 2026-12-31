package app.dompetin.bridge

import app.dompetin.bridge.nativeengine.AccountKindRecord
import app.dompetin.bridge.nativeengine.AccountRecord
import app.dompetin.bridge.nativeengine.EngineException
import app.dompetin.bridge.nativeengine.MoneyRecord
import app.dompetin.bridge.nativeengine.PostPlanRecord
import app.dompetin.bridge.nativeengine.TransactionRecord
import app.dompetin.bridge.nativeengine.TxKindRecord
import app.dompetin.bridge.nativeengine.TxStatusRecord
import app.dompetin.bridge.nativeengine.addMoney
import app.dompetin.bridge.nativeengine.computeBalances
import app.dompetin.bridge.nativeengine.computeEligibleTotal
import app.dompetin.bridge.nativeengine.computeNetSpending
import app.dompetin.bridge.nativeengine.engineVersion
import app.dompetin.bridge.nativeengine.planPost
import app.dompetin.bridge.nativeengine.subtractMoney
import app.dompetin.bridge.nativeengine.validateTransaction
import app.dompetin.bridge.nativeengine.ObligationRecord
import app.dompetin.bridge.nativeengine.PeriodKindRecord
import app.dompetin.bridge.nativeengine.PeriodRecord
import app.dompetin.bridge.nativeengine.computeDashboard
import app.dompetin.bridge.nativeengine.computeFlowTotals
import app.dompetin.bridge.nativeengine.computePeriodReport
import app.dompetin.bridge.nativeengine.dailyAverage as nativeDailyAverage
import app.dompetin.bridge.nativeengine.signedPercent as nativeSignedPercent
import app.dompetin.bridge.nativeengine.ratioPermille as nativeRatioPermille
import app.dompetin.bridge.nativeengine.PeriodReportRecord
import app.dompetin.bridge.nativeengine.computeShares
import app.dompetin.bridge.nativeengine.dateFromDay as nativeDateFromDay
import app.dompetin.bridge.nativeengine.dayFromDate as nativeDayFromDate
import app.dompetin.bridge.nativeengine.formatCompact as nativeFormatCompact
import app.dompetin.bridge.nativeengine.formatMoney
import app.dompetin.bridge.nativeengine.nextMonthlyDue as nativeNextMonthlyDue
import app.dompetin.bridge.nativeengine.QuickProblemRecord
import app.dompetin.bridge.nativeengine.parseQuickAdd as nativeParseQuickAdd
import app.dompetin.bridge.nativeengine.parseQuickEntries as nativeParseQuickEntries
import app.dompetin.bridge.nativeengine.periodFor
import app.dompetin.bridge.nativeengine.IouStatusRecord
import app.dompetin.bridge.nativeengine.RuleRecord
import app.dompetin.bridge.nativeengine.checkLoanChange as nativeCheckLoanChange
import app.dompetin.bridge.nativeengine.checkRepayment as nativeCheckRepayment
import app.dompetin.bridge.nativeengine.matchRule as nativeMatchRule
import app.dompetin.bridge.nativeengine.OcrLineRecord
import app.dompetin.bridge.nativeengine.ReceiptWarningRecord
import app.dompetin.bridge.nativeengine.TierRecord
import app.dompetin.bridge.nativeengine.parseReceipt as nativeParseReceipt
import app.dompetin.bridge.nativeengine.moneyMovement as nativeMoneyMovement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Amount in minor units with explicit currency. IDR has scale 0. Never a floating-point value. */
data class Money(val minor: Long, val currencyCode: String, val scale: Int) {
    init {
        // The native record carries scale as an unsigned byte; reject values that would silently truncate.
        require(scale in 0..MAX_SCALE) { "scale must be in 0..$MAX_SCALE" }
    }

    companion object {
        const val MAX_SCALE = 9
        fun idr(minor: Long) = Money(minor, "IDR", 0)
    }
}

/**
 * The only entry point from Kotlin into the Rust engine. All calls are suspend functions that
 * hop off the main thread; callers never touch generated native bindings directly.
 *
 * Failures surface as [EngineException], one typed subclass per `FinanceError` (InvalidAmount, UnknownAccount, IdempotencyConflict, …).
 */
interface DompetinEngine {
    suspend fun version(): String

    @Throws(EngineException::class)
    suspend fun add(a: Money, b: Money): Money

    @Throws(EngineException::class)
    suspend fun subtract(a: Money, b: Money): Money

    /** Validates a transaction for posting (PRD §8.3). Throws [EngineException] with the exact reason. */
    @Throws(EngineException::class)
    suspend fun validate(accounts: List<LedgerAccount>, tx: LedgerTransaction)

    /** Decides Insert vs AlreadyPosted given the stored row with the same idempotency key, if any. */
    @Throws(EngineException::class)
    suspend fun planPost(accounts: List<LedgerAccount>, existingWithSameKey: LedgerTransaction?, new: LedgerTransaction): PostPlan

    /** Balance of every account derived from the ledger (opening + posted effects). */
    @Throws(EngineException::class)
    suspend fun balances(accounts: List<LedgerAccount>, transactions: List<LedgerTransaction>): List<AccountBalance>

    /** Sum of balances of accounts counted toward Safe-to-Spend, in [currency]. */
    @Throws(EngineException::class)
    suspend fun eligibleTotal(accounts: List<LedgerAccount>, transactions: List<LedgerTransaction>, currency: Money): Money

    /** Net spending (expenses minus refunds) in the currency of [currency]; may be negative. */
    @Throws(EngineException::class)
    suspend fun netSpending(transactions: List<LedgerTransaction>, currency: Money): Money

    /** One consistent snapshot for Home / Owed / Stats (Safe-to-Spend with breakdown, month report, IOUs). */
    @Throws(EngineException::class)
    suspend fun dashboard(
        accounts: List<LedgerAccount>,
        transactions: List<LedgerTransaction>,
        obligations: List<Obligation>,
        savingsReserve: Money,
        todayDay: Long,
        safePeriod: PeriodKind,
    ): Dashboard

    /** Income / spending / transfers / categories for an inclusive day range. */
    @Throws(EngineException::class)
    suspend fun periodReport(transactions: List<LedgerTransaction>, currency: Money, period: Period): PeriodReport

    /** Cash in, out and net over exactly these entries (posted ones only). */
    @Throws(EngineException::class)
    suspend fun flowTotals(transactions: List<LedgerTransaction>, currency: Money): FlowTotals

    /** "kopi 25k" → 25.000 + "kopi". Throws `InvalidAmountText` when no amount is found. */
    @Throws(EngineException::class)
    suspend fun parseQuickAdd(text: String, currency: Money): QuickAdd

    /** Everything typed in the quick-add box: one or several entries, with type, person and accounts (PRD §9). */
    @Throws(EngineException::class)
    suspend fun parseQuickEntries(text: String, accountNames: List<String>, currency: Money): List<QuickEntry>

    /** "Rp 1.234.567" (the only money formatter; Kotlin never formats amounts itself). */
    fun format(amount: Money): String

    /** "Rp 238k" / "Rp 2.1m", or "Rp 238 rb" / "Rp 2,1 jt". */
    fun formatCompact(amount: Money, indonesian: Boolean = false): String

    @Throws(EngineException::class)
    suspend fun shares(amounts: List<Money>): List<Share>

    fun dayFromDate(year: Int, month: Int, day: Int): Long
    fun dateFromDay(day: Long): Triple<Int, Int, Int>
    fun period(kind: PeriodKind, todayDay: Long): Period
    fun nextMonthlyDue(prevDueDay: Long, dayOfMonth: Int): Long

    /** Average per day of [total] over [days] (≥ 1), engine rounding. */
    fun dailyAverage(total: Money, days: Long): Money

    /** Signed whole percent of [part] in [whole]; null when [whole] ≤ 0. */
    fun signedPercent(part: Money, whole: Money): Long?

    /** [part] / [whole] in permille, clamped 0..1000 (progress bars). */
    fun ratioPermille(part: Money, whole: Money): Long

    /** Throws `RepaymentExceedsOutstanding` if [new] repays or forgives more than is owed (PRD §7.3). */
    @Throws(EngineException::class)
    suspend fun checkRepayment(history: List<LedgerTransaction>, new: LedgerTransaction)

    /** Throws `LoanAlreadySettled` if going from [before] to [after] leaves a loan smaller than what was paid back or forgiven. */
    @Throws(EngineException::class)
    suspend fun checkLoanChange(before: List<LedgerTransaction>, after: List<LedgerTransaction>)

    /** Id of the rule that applies to [merchant], or null. */
    fun matchRule(rules: List<CategoryRule>, merchant: String): String?

    /** Reads merchant, total and date from OCR lines. Never throws for odd input; gaps come back as warnings. */
    suspend fun parseReceipt(readings: OcrReadings): ReceiptExtraction

    /** Whether a receipt's stored text rows show money moving (a transfer, income…). Null = a purchase. */
    suspend fun moneyMovement(rows: List<String>): MoneyMovement?
}

class NativeDompetinEngine(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : DompetinEngine {
    override suspend fun version(): String = withContext(dispatcher) { engineVersion() }

    override suspend fun add(a: Money, b: Money): Money =
        withContext(dispatcher) { addMoney(a.toRecord(), b.toRecord()).toMoney() }

    override suspend fun subtract(a: Money, b: Money): Money =
        withContext(dispatcher) { subtractMoney(a.toRecord(), b.toRecord()).toMoney() }

    override suspend fun validate(accounts: List<LedgerAccount>, tx: LedgerTransaction) =
        withContext(dispatcher) { validateTransaction(accounts.map { it.toRecord() }, tx.toRecord()) }

    override suspend fun planPost(
        accounts: List<LedgerAccount>,
        existingWithSameKey: LedgerTransaction?,
        new: LedgerTransaction,
    ): PostPlan = withContext(dispatcher) {
        when (planPost(accounts.map { it.toRecord() }, existingWithSameKey?.toRecord(), new.toRecord())) {
            PostPlanRecord.INSERT -> PostPlan.Insert
            PostPlanRecord.ALREADY_POSTED -> PostPlan.AlreadyPosted
        }
    }

    override suspend fun balances(accounts: List<LedgerAccount>, transactions: List<LedgerTransaction>) =
        withContext(dispatcher) {
            computeBalances(accounts.map { it.toRecord() }, transactions.map { it.toRecord() })
                .map { AccountBalance(it.accountId, it.balance.toMoney()) }
        }

    override suspend fun eligibleTotal(
        accounts: List<LedgerAccount>,
        transactions: List<LedgerTransaction>,
        currency: Money,
    ): Money = withContext(dispatcher) {
        computeEligibleTotal(
            accounts.map { it.toRecord() }, transactions.map { it.toRecord() },
            currency.currencyCode, currency.scale.toUByte(),
        ).toMoney()
    }

    override suspend fun netSpending(transactions: List<LedgerTransaction>, currency: Money): Money =
        withContext(dispatcher) {
            computeNetSpending(transactions.map { it.toRecord() }, currency.currencyCode, currency.scale.toUByte()).toMoney()
        }

    override suspend fun dashboard(
        accounts: List<LedgerAccount>,
        transactions: List<LedgerTransaction>,
        obligations: List<Obligation>,
        savingsReserve: Money,
        todayDay: Long,
        safePeriod: PeriodKind,
    ): Dashboard = withContext(dispatcher) {
        val d = computeDashboard(
            accounts.map { it.toRecord() },
            transactions.map { it.toRecord() },
            obligations.map { ObligationRecord(it.id, it.amount.toRecord(), it.dueDay, it.paid) },
            savingsReserve.toRecord(), savingsReserve.currencyCode, savingsReserve.scale.toUByte(),
            todayDay, safePeriod.toRecord(),
        )
        val r = d.monthReport
        Dashboard(
            balances = d.balances.map { AccountBalance(it.accountId, it.balance.toMoney()) },
            totalBalance = d.totalBalance.toMoney(),
            safe = SafeToSpend(
                d.safe.available.toMoney(), d.safe.reservedObligations.toMoney(),
                d.safe.reservedBills.toMoney(), d.safe.reservedDebts.toMoney(), d.safe.savingsReserve.toMoney(),
                d.safe.safe.toMoney(), d.safe.remainingDays, d.safe.daily.toMoney(),
            ),
            safePeriod = d.safePeriod.toPeriod(),
            month = d.month.toPeriod(),
            monthReport = r.toReport(),
            iou = d.iou.map {
                IouBalance(
                    it.counterparty, it.lent.toMoney(), it.repaidToMe.toMoney(), it.borrowed.toMoney(),
                    it.repaidByMe.toMoney(), it.forgivenByMe.toMoney(), it.forgivenToMe.toMoney(), it.owedToMe.toMoney(), it.iOwe.toMoney(),
                    it.lentStatus.toStatus(), it.borrowedStatus.toStatus(), it.lastDay,
                )
            },
            owedToMe = d.owedToMe.toMoney(),
            iOwe = d.iOwe.toMoney(),
            inclOwed = d.inclOwed.toMoney(),
            safeSharePermille = d.safeSharePermille,
        )
    }

    override suspend fun periodReport(transactions: List<LedgerTransaction>, currency: Money, period: Period): PeriodReport =
        withContext(dispatcher) {
            computePeriodReport(
                transactions.map { it.toRecord() }, currency.currencyCode, currency.scale.toUByte(),
                PeriodRecord(period.startDay, period.endDay),
            ).toReport()
        }

    override suspend fun flowTotals(transactions: List<LedgerTransaction>, currency: Money): FlowTotals = withContext(dispatcher) {
        computeFlowTotals(transactions.map { it.toRecord() }, currency.currencyCode, currency.scale.toUByte())
            .let { FlowTotals(it.moneyIn.toMoney(), it.moneyOut.toMoney(), it.net.toMoney()) }
    }

    override suspend fun parseQuickAdd(text: String, currency: Money): QuickAdd = withContext(dispatcher) {
        val q = nativeParseQuickAdd(text, currency.currencyCode, currency.scale.toUByte())
        QuickAdd(q.amount.toMoney(), q.note, q.isIncome)
    }

    override suspend fun parseQuickEntries(text: String, accountNames: List<String>, currency: Money): List<QuickEntry> = withContext(dispatcher) {
        nativeParseQuickEntries(text, accountNames, currency.currencyCode, currency.scale.toUByte()).map { e ->
            QuickEntry(
                e.text, e.amount?.toMoney(), e.note, TxKind.entries.first { it.toRecord() == e.kind }, e.person,
                e.account?.toInt(), e.toAccount?.toInt(), e.categoryHint, e.problem?.toQuickProblem(),
            )
        }
    }

    override fun format(amount: Money): String = formatMoney(amount.toRecord())

    override fun formatCompact(amount: Money, indonesian: Boolean): String = nativeFormatCompact(amount.toRecord(), indonesian)

    override suspend fun shares(amounts: List<Money>): List<Share> = withContext(dispatcher) {
        computeShares(amounts.map { it.toRecord() }).map { Share(it.percent, it.barPermille) }
    }

    override fun dayFromDate(year: Int, month: Int, day: Int): Long = nativeDayFromDate(year.toLong(), month.toUInt(), day.toUInt())

    override fun dateFromDay(day: Long): Triple<Int, Int, Int> =
        nativeDateFromDay(day).let { Triple(it[0].toInt(), it[1].toInt(), it[2].toInt()) }

    override fun period(kind: PeriodKind, todayDay: Long): Period = periodFor(kind.toRecord(), todayDay).toPeriod()

    override fun nextMonthlyDue(prevDueDay: Long, dayOfMonth: Int): Long = nativeNextMonthlyDue(prevDueDay, dayOfMonth.toUInt())

    override fun dailyAverage(total: Money, days: Long): Money = nativeDailyAverage(total.toRecord(), days).toMoney()

    override fun signedPercent(part: Money, whole: Money): Long? = nativeSignedPercent(part.toRecord(), whole.toRecord())

    override fun ratioPermille(part: Money, whole: Money): Long = nativeRatioPermille(part.toRecord(), whole.toRecord())

    override suspend fun checkRepayment(history: List<LedgerTransaction>, new: LedgerTransaction) =
        withContext(dispatcher) { nativeCheckRepayment(history.map { it.toRecord() }, new.toRecord()) }

    override suspend fun checkLoanChange(before: List<LedgerTransaction>, after: List<LedgerTransaction>) =
        withContext(dispatcher) { nativeCheckLoanChange(before.map { it.toRecord() }, after.map { it.toRecord() }) }

    override fun matchRule(rules: List<CategoryRule>, merchant: String): String? =
        nativeMatchRule(rules.map { RuleRecord(it.id, it.merchantContains, it.category, it.enabled) }, merchant)

    override suspend fun moneyMovement(rows: List<String>): MoneyMovement? = withContext(dispatcher) {
        nativeMoneyMovement(rows)?.let { m -> MoneyMovement(m.moneyIn, m.fee?.toMoney(), m.withdrawal, m.deposit) }
    }

    override suspend fun parseReceipt(readings: OcrReadings): ReceiptExtraction = withContext(dispatcher) {
        fun records(lines: List<OcrLine>) = lines.map { OcrLineRecord(it.text, it.left, it.top, it.right, it.bottom) }
        val r = nativeParseReceipt(records(readings.original), records(readings.cleaned))
        ReceiptExtraction(
            parserVersion = r.parserVersion.toInt(),
            rows = r.rows.map { it.text },
            merchant = r.merchant?.let { Extracted(it.value, it.row.toInt(), it.tier.toConfidence()) },
            total = r.total?.let { Extracted(it.value.toMoney(), it.row.toInt(), it.tier.toConfidence()) },
            date = r.date?.let { Extracted(it.value, it.row.toInt(), it.tier.toConfidence()) },
            subtotal = r.subtotal?.toMoney(),
            tax = r.tax?.toMoney(),
            cash = r.cash?.toMoney(),
            change = r.change?.toMoney(),
            categoryHint = r.categoryHint,
            warnings = r.warnings.map { it.toWarning() },
        )
    }
}

private fun TierRecord.toConfidence() = when (this) {
    TierRecord.LOW -> Confidence.Low
    TierRecord.MEDIUM -> Confidence.Medium
    TierRecord.HIGH -> Confidence.High
}

private fun ReceiptWarningRecord.toWarning(): ReceiptWarning = when (this) {
    ReceiptWarningRecord.NoTotal -> ReceiptWarning.NoTotal
    ReceiptWarningRecord.NoTotalLabel -> ReceiptWarning.NoTotalLabel
    ReceiptWarningRecord.TotalsDisagree -> ReceiptWarning.TotalsDisagree
    ReceiptWarningRecord.CashChangeMismatch -> ReceiptWarning.CashChangeMismatch
    is ReceiptWarningRecord.AmbiguousDate -> ReceiptWarning.AmbiguousDate(text)
    ReceiptWarningRecord.NoDate -> ReceiptWarning.NoDate
    ReceiptWarningRecord.NoMerchant -> ReceiptWarning.NoMerchant
}

private fun IouStatusRecord.toStatus() = when (this) {
    IouStatusRecord.OUTSTANDING -> IouStatus.Outstanding
    IouStatusRecord.PARTIALLY_REPAID -> IouStatus.PartiallyRepaid
    IouStatusRecord.SETTLED -> IouStatus.Settled
}

// The calls below are tiny and synchronous; the heavy ones above hop to [dispatcher].
private fun PeriodKind.toRecord() = when (this) {
    PeriodKind.Today -> PeriodKindRecord.TODAY
    PeriodKind.Week -> PeriodKindRecord.WEEK
    PeriodKind.Month -> PeriodKindRecord.MONTH
}

private fun PeriodReportRecord.toReport() = PeriodReport(
    income.toMoney(), spent.toMoney(), net.toMoney(), lent.toMoney(), transferred.toMoney(),
    spendingByCategory.map { LabelledAmount(it.label, it.amount.toMoney()) },
    incomeByCategory.map { LabelledAmount(it.label, it.amount.toMoney()) },
    entries.toInt(),
)

private fun PeriodRecord.toPeriod() = Period(startDay, endDay)

private fun LedgerAccount.toRecord() = AccountRecord(
    id, kind.toRecord(), openingBalance.toRecord(), includeInSafeToSpend, archived,
)

private fun LedgerTransaction.toRecord() = TransactionRecord(
    id, idempotencyKey, kind.toRecord(), amount.toRecord(), accountId, destinationAccountId, status.toRecord(),
    date, counterparty, category,
)

// Explicit mappings: the compiler enforces exhaustiveness if either side gains a case.
private fun AccountKind.toRecord() = when (this) {
    AccountKind.Cash -> AccountKindRecord.CASH
    AccountKind.Bank -> AccountKindRecord.BANK
    AccountKind.EWallet -> AccountKindRecord.E_WALLET
    AccountKind.Savings -> AccountKindRecord.SAVINGS
    AccountKind.CreditCard -> AccountKindRecord.CREDIT_CARD
    AccountKind.Other -> AccountKindRecord.OTHER
}

private fun QuickProblemRecord.toQuickProblem() = when (this) {
    QuickProblemRecord.NO_AMOUNT -> QuickProblem.NoAmount
    QuickProblemRecord.SMALL_AMOUNT -> QuickProblem.SmallAmount
    QuickProblemRecord.TWO_AMOUNTS -> QuickProblem.TwoAmounts
    QuickProblemRecord.NO_PERSON -> QuickProblem.NoPerson
    QuickProblemRecord.UNCLEAR_LOAN -> QuickProblem.UnclearLoan
    QuickProblemRecord.NO_ACCOUNT -> QuickProblem.NoAccount
    QuickProblemRecord.SAME_ACCOUNT -> QuickProblem.SameAccount
    QuickProblemRecord.REPAYMENT -> QuickProblem.Repayment
}

private fun TxKind.toRecord() = when (this) {
    TxKind.Expense -> TxKindRecord.EXPENSE
    TxKind.Income -> TxKindRecord.INCOME
    TxKind.Transfer -> TxKindRecord.TRANSFER
    TxKind.MoneyLent -> TxKindRecord.MONEY_LENT
    TxKind.MoneyBorrowed -> TxKindRecord.MONEY_BORROWED
    TxKind.IouRepaymentReceived -> TxKindRecord.IOU_REPAYMENT_RECEIVED
    TxKind.IouRepaymentPaid -> TxKindRecord.IOU_REPAYMENT_PAID
    TxKind.Refund -> TxKindRecord.REFUND
    TxKind.BalanceAdjustment -> TxKindRecord.BALANCE_ADJUSTMENT
    TxKind.LoanForgiven -> TxKindRecord.LOAN_FORGIVEN
    TxKind.DebtForgiven -> TxKindRecord.DEBT_FORGIVEN
}

private fun TxStatus.toRecord() = when (this) {
    TxStatus.Pending -> TxStatusRecord.PENDING
    TxStatus.Posted -> TxStatusRecord.POSTED
    TxStatus.Voided -> TxStatusRecord.VOIDED
}

private fun Money.toRecord() = MoneyRecord(minor, currencyCode, scale.toUByte())
private fun MoneyRecord.toMoney() = Money(minor, currencyCode, scale.toInt())
