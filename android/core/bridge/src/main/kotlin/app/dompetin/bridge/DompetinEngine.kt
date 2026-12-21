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
}

private fun LedgerAccount.toRecord() = AccountRecord(
    id, kind.toRecord(), openingBalance.toRecord(), includeInSafeToSpend, archived,
)

private fun LedgerTransaction.toRecord() = TransactionRecord(
    id, idempotencyKey, kind.toRecord(), amount.toRecord(), accountId, destinationAccountId, status.toRecord(),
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
}

private fun TxStatus.toRecord() = when (this) {
    TxStatus.Pending -> TxStatusRecord.PENDING
    TxStatus.Posted -> TxStatusRecord.POSTED
    TxStatus.Voided -> TxStatusRecord.VOIDED
}

private fun Money.toRecord() = MoneyRecord(minor, currencyCode, scale.toUByte())
private fun MoneyRecord.toMoney() = Money(minor, currencyCode, scale.toInt())
