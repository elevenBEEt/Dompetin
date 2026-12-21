package app.dompetin.database

import androidx.room3.withWriteTransaction
import app.dompetin.bridge.AccountBalance
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.LedgerAccount
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.PostPlan
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus

data class NewAccount(
    val id: String,
    val name: String,
    val kind: AccountKind,
    val openingBalance: Money,
    val includeInSafeToSpend: Boolean = true,
)

/** What the user entered. [ledger] carries the money rules; the rest is descriptive. */
data class TransactionInput(
    val ledger: LedgerTransaction,
    val occurredAt: Long,
    val categoryId: String? = null,
    val merchant: String? = null,
    val description: String? = null,
)

enum class PostResult { Posted, AlreadyPosted }

/**
 * Persists the ledger. Rust (the engine) decides validity, idempotency and every balance; this class only
 * stores rows and owns the database transaction. Each mutating call is **one** write transaction: if the
 * engine rejects anything, or a later step throws, nothing is left behind (PRD §12.4, §19.12).
 *
 * Never log amounts, merchants or descriptions (CLAUDE.md privacy rule).
 */
class LedgerRepository(
    private val db: DompetinDatabase,
    private val engine: DompetinEngine,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun createAccount(account: NewAccount) {
        val now = clock()
        db.accounts().insert(
            AccountEntity(
                id = account.id, name = account.name, type = account.kind.name,
                currencyCode = account.openingBalance.currencyCode, currencyScale = account.openingBalance.scale,
                openingBalanceMinor = account.openingBalance.minor,
                includeInSafeToSpend = account.includeInSafeToSpend, archived = false,
                createdAt = now, updatedAt = now,
            ),
        )
    }

    suspend fun archiveAccount(id: String): Boolean = db.accounts().setArchived(id, true, clock()) > 0

    /**
     * Posts a transaction atomically and idempotently: a retry with the same key and content returns
     * [PostResult.AlreadyPosted] and changes nothing; the same key with different content throws
     * `EngineException.IdempotencyConflict`.
     */
    suspend fun post(input: TransactionInput): PostResult = db.withWriteTransaction {
        val accounts = db.accounts().all().map { it.toLedger() }
        val existing = db.transactions().byKey(input.ledger.idempotencyKey)?.toLedger()
        val posted = input.ledger.copy(status = TxStatus.Posted)
        when (engine.planPost(accounts, existing, posted)) {
            PostPlan.AlreadyPosted -> PostResult.AlreadyPosted
            PostPlan.Insert -> {
                db.transactions().insert(posted.toEntity(input, clock()))
                verifyLedger() // overflow etc. throws here and rolls the insert back
                PostResult.Posted
            }
        }
    }

    /** Undo / delete: soft-deletes. Returns false if it was already voided. */
    suspend fun void(id: String): Boolean = db.withWriteTransaction {
        db.transactions().byId(id) ?: throw NoSuchElementException("unknown transaction")
        db.transactions().markVoided(id, clock()) > 0
    }

    /**
     * Edit = validate the replacement first, then void the old and post the new in one transaction.
     * If the replacement is invalid the original is untouched. A transfer's two sides move together
     * because it is a single row.
     */
    suspend fun replace(oldId: String, input: TransactionInput) {
        db.withWriteTransaction {
            db.transactions().byId(oldId) ?: throw NoSuchElementException("unknown transaction")
            val accounts = db.accounts().all().map { it.toLedger() }
            val new = input.ledger.copy(status = TxStatus.Posted)
            engine.validate(accounts, new)
            check(db.transactions().byKey(new.idempotencyKey) == null) { "idempotency key already used" }
            db.transactions().markVoided(oldId, clock())
            db.transactions().insert(new.toEntity(input, clock()))
            verifyLedger()
        }
    }

    /** Balances derived by the engine from posted rows: never stored, never computed in Kotlin. */
    suspend fun balances(): List<AccountBalance> {
        val accounts = db.accounts().all().map { it.toLedger() }
        return engine.balances(accounts, db.transactions().posted().map { it.toLedger() })
    }

    suspend fun eligibleTotal(currency: Money): Money {
        val accounts = db.accounts().all().map { it.toLedger() }
        return engine.eligibleTotal(accounts, db.transactions().posted().map { it.toLedger() }, currency)
    }

    suspend fun netSpending(currency: Money): Money =
        engine.netSpending(db.transactions().posted().map { it.toLedger() }, currency)

    private suspend fun verifyLedger() {
        val accounts = db.accounts().all().map { it.toLedger() }
        engine.balances(accounts, db.transactions().posted().map { it.toLedger() })
    }
}

private fun AccountEntity.toLedger() = LedgerAccount(
    id = id,
    kind = AccountKind.valueOf(type),
    openingBalance = Money(openingBalanceMinor, currencyCode, currencyScale),
    includeInSafeToSpend = includeInSafeToSpend,
    archived = archived,
)

private fun TransactionEntity.toLedger() = LedgerTransaction(
    id = id,
    idempotencyKey = idempotencyKey,
    kind = TxKind.valueOf(type),
    amount = Money(amountMinor, currencyCode, currencyScale),
    accountId = accountId,
    destinationAccountId = destinationAccountId,
    status = TxStatus.valueOf(status),
)

private fun LedgerTransaction.toEntity(input: TransactionInput, now: Long) = TransactionEntity(
    id = id, idempotencyKey = idempotencyKey, type = kind.name,
    amountMinor = amount.minor, currencyCode = amount.currencyCode, currencyScale = amount.scale,
    accountId = accountId, destinationAccountId = destinationAccountId,
    categoryId = input.categoryId, merchant = input.merchant, description = input.description,
    transactionDate = input.occurredAt, status = status.name,
    createdAt = now, updatedAt = now, deletedAt = null,
)
