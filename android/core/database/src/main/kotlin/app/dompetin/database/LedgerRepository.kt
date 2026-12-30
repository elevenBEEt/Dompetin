package app.dompetin.database

import androidx.room3.withWriteTransaction
import app.dompetin.bridge.AccountBalance
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.FlowTotals
import app.dompetin.bridge.LedgerAccount
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.PostPlan
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import app.dompetin.bridge.CategoryRule
import app.dompetin.bridge.Dashboard
import app.dompetin.bridge.Obligation
import app.dompetin.bridge.Period
import app.dompetin.bridge.PeriodKind
import app.dompetin.bridge.PeriodReport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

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

/** What to show in the history (PRD §7.5); null = any. Days are local day numbers, inclusive. */
data class HistoryFilter(
    val kinds: Set<TxKind> = TxKind.entries.toSet(),
    val fromDay: Long? = null,
    val toDay: Long? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val min: Money? = null,
    val max: Money? = null,
    val bookmarkedOnly: Boolean = false,
)

/** Every matching entry, newest first, and the engine's totals over exactly those. */
data class History(val entries: List<TransactionEntity>, val totals: FlowTotals)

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
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    /** Local day number for an instant (the engine works in days; the time zone is resolved here). */
    fun dayOf(epochMillis: Long): Long = Instant.ofEpochMilli(epochMillis).atZone(zone()).toLocalDate().toEpochDay()

    fun today(): Long = dayOf(clock())

    private suspend fun categoryNames(): Map<String, String> = db.categories().all().associate { it.id to it.name }

    private suspend fun postedLedger(): List<LedgerTransaction> {
        val names = categoryNames()
        return db.transactions().posted().map { it.toLedger(names, dayOf(it.transactionDate)) }
    }

    /** The money-relevant view of [input], with date / category / person taken from the stored fields so a
     *  retried post compares equal to the stored row. */
    private suspend fun normalised(input: TransactionInput): LedgerTransaction = input.ledger.copy(
        status = TxStatus.Posted,
        date = dayOf(input.occurredAt),
        category = input.categoryId?.let { categoryNames()[it] },
    )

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
        val existing = db.transactions().byKey(input.ledger.idempotencyKey)?.let { it.toLedger(categoryNames(), dayOf(it.transactionDate)) }
        val posted = normalised(input)
        when (engine.planPost(accounts, existing, posted)) {
            PostPlan.AlreadyPosted -> PostResult.AlreadyPosted
            PostPlan.Insert -> {
                engine.checkRepayment(postedLedger(), posted)
                db.transactions().insert(posted.toEntity(input, clock()))
                verifyLedger() // overflow etc. throws here and rolls the insert back
                PostResult.Posted
            }
        }
    }

    /** Undo of saving: all of them or none. */
    suspend fun voidAll(ids: List<String>): Unit = db.withWriteTransaction<Unit> { ids.forEach { void(it) } }

    /** Undo / delete: soft-deletes. Returns false if it was already voided. */
    suspend fun void(id: String): Boolean = db.withWriteTransaction {
        val row = db.transactions().byId(id) ?: throw NoSuchElementException("unknown transaction")
        keepingLoansWhole(row) { db.transactions().markVoided(id, clock()) > 0 }
    }

    /** Taking away or changing a loan ([old]) may not leave more paid back or forgiven than was lent; if so, all is rolled back. */
    private suspend fun <T> keepingLoansWhole(old: TransactionEntity, change: suspend () -> T): T {
        if (old.type != TxKind.MoneyLent.name && old.type != TxKind.MoneyBorrowed.name) return change()
        val before = postedLedger()
        return change().also { engine.checkLoanChange(before, postedLedger()) }
    }

    /** The account of the last loan of [kind] with [person]: what a forgiven debt refers to. Null = no such loan. */
    suspend fun loanAccount(person: String, kind: TxKind): String? =
        history(HistoryFilter(kinds = setOf(kind))) { it.counterparty == person }.entries.firstOrNull()?.accountId

    /** Undo of [void]. Re-checked by the engine (e.g. a restored repayment may not exceed what is owed now). */
    suspend fun restore(id: String): Boolean = db.withWriteTransaction {
        val row = db.transactions().byId(id) ?: throw NoSuchElementException("unknown transaction")
        if (row.status != TxStatus.Voided.name) return@withWriteTransaction false
        val tx = row.toLedger(categoryNames(), dayOf(row.transactionDate)).copy(status = TxStatus.Posted)
        engine.validate(db.accounts().all().map { it.toLedger() }, tx)
        engine.checkRepayment(postedLedger(), tx)
        db.transactions().restore(id, clock())
        verifyLedger()
        true
    }

    /**
     * Edit = validate the replacement first, then void the old and post the new in one transaction.
     * If the replacement is invalid the original is untouched. A transfer's two sides move together
     * because it is a single row.
     */
    suspend fun replace(oldId: String, input: TransactionInput) {
        db.withWriteTransaction {
            val old = db.transactions().byId(oldId) ?: throw NoSuchElementException("unknown transaction")
            val accounts = db.accounts().all().map { it.toLedger() }
            val new = normalised(input)
            engine.validate(accounts, new)
            check(db.transactions().byKey(new.idempotencyKey) == null) { "idempotency key already used" }
            val row = new.toEntity(input, clock())
            keepingLoansWhole(old) {
                db.transactions().markVoided(oldId, clock())
                engine.checkRepayment(postedLedger(), new)
                db.transactions().insert(row)
            }
            db.receipts().follow(oldId, row.id)
            db.bookmarks().follow(oldId, row.id, EntryTemplate.of(row).toJson())
            verifyLedger()
        }
    }

    /** Balances derived by the engine from posted rows: never stored, never computed in Kotlin. */
    suspend fun balances(): List<AccountBalance> {
        val accounts = db.accounts().all().map { it.toLedger() }
        return engine.balances(accounts, postedLedger())
    }

    suspend fun eligibleTotal(currency: Money): Money {
        val accounts = db.accounts().all().map { it.toLedger() }
        return engine.eligibleTotal(accounts, postedLedger(), currency)
    }

    suspend fun netSpending(currency: Money): Money =
        engine.netSpending(postedLedger(), currency)

    internal suspend fun verifyLedger() {
        val accounts = db.accounts().all().map { it.toLedger() }
        engine.balances(accounts, postedLedger())
    }

    // ---------- M3b: settings, categories, bills, rules, dashboard ----------

    suspend fun accounts(): List<AccountEntity> = db.accounts().all()

    suspend fun updateAccount(id: String, name: String, includeInSafeToSpend: Boolean): Boolean =
        db.accounts().update(id, name, includeInSafeToSpend, clock()) > 0

    suspend fun setting(key: String): String? = db.settings().get(key)

    suspend fun putSetting(key: String, value: String) = db.settings().put(SettingEntity(key, value))

    suspend fun savingsReserve(): Money = Money.idr(setting(KEY_RESERVE)?.toLongOrNull() ?: 0L)

    /** Must be ≥ 0; the engine rejects a negative reserve when computing Safe-to-Spend. */
    suspend fun setSavingsReserve(amount: Money) {
        require(amount.minor >= 0) { "reserve must not be negative" }
        putSetting(KEY_RESERVE, amount.minor.toString())
    }

    suspend fun safePeriod(): PeriodKind =
        setting(KEY_PERIOD)?.let { runCatching { PeriodKind.valueOf(it) }.getOrNull() } ?: PeriodKind.Month

    suspend fun setSafePeriod(kind: PeriodKind) = putSetting(KEY_PERIOD, kind.name)

    /** Inserts the default categories once (ids are stable so re-running is harmless). */
    suspend fun seedCategories() {
        val existing = db.categories().all().map { it.id }.toSet()
        DEFAULT_CATEGORIES.filter { it.id !in existing }.forEach { db.categories().upsert(it) }
    }

    suspend fun categories(): List<CategoryEntity> = db.categories().active()

    suspend fun recent(limit: Int): List<TransactionEntity> = db.transactions().recent(limit)

    /** Matching entries, narrowed by [matches] (text search), with their totals. */
    suspend fun history(f: HistoryFilter, matches: (TransactionEntity) -> Boolean = { true }): History {
        val rows = db.transactions().history(
            f.kinds.map { it.name }, f.fromDay?.let(::startOfDay), f.toDay?.let { startOfDay(it + 1) - 1 },
            f.accountId, f.categoryId, f.min?.minor, f.max?.minor, f.bookmarkedOnly,
        ).filter(matches)
        return History(rows, engine.flowTotals(rows.map { it.toLedger(emptyMap(), 0) }, Money.idr(0)))
    }

    private fun startOfDay(day: Long): Long = LocalDate.ofEpochDay(day).atStartOfDay(zone()).toInstant().toEpochMilli()

    // ---------- bookmarks (PRD §14) ----------

    suspend fun bookmarks(): List<Bookmark> =
        db.bookmarks().all().mapNotNull { b -> EntryTemplate.fromJson(b.templateData)?.let { Bookmark(b.id, b.sourceTransactionId, it) } }

    /** Bookmarks an entry; doing it again changes nothing. The entry itself is never touched. */
    suspend fun bookmark(txId: String): Unit = db.withWriteTransaction<Unit> {
        val t = db.transactions().byId(txId) ?: throw NoSuchElementException("unknown transaction")
        if (db.bookmarks().bySource(txId) == null) {
            db.bookmarks().insert(BookmarkEntity(UUID.randomUUID().toString(), txId, EntryTemplate.of(t).toJson(), clock()))
        }
    }

    /** Removes a bookmark and returns it, so Undo can put exactly that one back with [restoreBookmark]. */
    suspend fun removeBookmark(id: String): BookmarkEntity? = db.withWriteTransaction {
        db.bookmarks().byId(id)?.also { db.bookmarks().delete(id) }
    }

    suspend fun restoreBookmark(b: BookmarkEntity): Unit = db.withWriteTransaction<Unit> {
        if (db.bookmarks().byId(b.id) == null && db.bookmarks().bySource(b.sourceTransactionId) == null) db.bookmarks().insert(b)
    }

    suspend fun transaction(id: String): TransactionEntity? = db.transactions().byId(id)

    /** Names used before, the ones logged most since [since] first. */
    suspend fun labels(since: Long, limit: Int = 300): List<LoggedLabel> = db.transactions().labels(since, limit)

    suspend fun people(): List<String> = db.transactions().counterparties()

    suspend fun bills(): List<ObligationEntity> = db.obligations().active()

    suspend fun addBill(id: String, name: String, amount: Money, dueDay: Long, recurring: Boolean) {
        require(amount.minor > 0) { "bill amount must be positive" }
        require(name.isNotBlank()) { "bill needs a name" }
        val dom = engine.dateFromDay(dueDay).third
        db.obligations().insert(
            ObligationEntity(id, id, name.trim(), amount.minor, amount.currencyCode, amount.scale, dueDay, dom, recurring, null, false, clock()),
        )
    }

    /** Removes a bill series (unpaid instances); paid history stays. */
    suspend fun removeBill(id: String): Unit = db.withWriteTransaction<Unit> {
        val o = db.obligations().byId(id) ?: return@withWriteTransaction
        db.obligations().archiveUnpaidInSeries(o.seriesId)
    }

    /**
     * Pays a bill in one write transaction: posts the expense, marks this instance paid and, for a monthly bill,
     * creates the next instance (deterministic id, so a retry cannot create two). Returns the expense id.
     */
    suspend fun payBill(billId: String, accountId: String, txId: String, categoryId: String?): String = db.withWriteTransaction {
        val o = db.obligations().byId(billId) ?: throw NoSuchElementException("unknown bill")
        if (o.paidTransactionId != null) return@withWriteTransaction o.paidTransactionId
        val now = clock()
        val input = TransactionInput(
            LedgerTransaction(txId, "bill:${o.id}:$txId", TxKind.Expense, Money(o.amountMinor, o.currencyCode, o.currencyScale), accountId, null, TxStatus.Posted),
            occurredAt = now, categoryId = categoryId, merchant = o.name,
        )
        post(input)
        db.obligations().setPaid(o.id, txId)
        if (o.recurring) {
            val next = engine.nextMonthlyDue(o.dueDay, o.dayOfMonth)
            val nextId = "${o.seriesId}@$next"
            if (db.obligations().byId(nextId) == null) {
                db.obligations().insert(o.copy(id = nextId, dueDay = next, paidTransactionId = null, createdAt = now))
            }
        }
        txId
    }

    /** Undo of [payBill]: voids the expense, reopens the instance, removes the not-yet-paid next instance. */
    suspend fun unpayBill(billId: String): Unit = db.withWriteTransaction<Unit> {
        val o = db.obligations().byId(billId) ?: return@withWriteTransaction
        val tx = o.paidTransactionId ?: return@withWriteTransaction
        db.transactions().markVoided(tx, clock())
        db.obligations().setPaid(o.id, null)
        if (o.recurring) {
            val nextId = "${o.seriesId}@${engine.nextMonthlyDue(o.dueDay, o.dayOfMonth)}"
            db.obligations().byId(nextId)?.takeIf { it.paidTransactionId == null }?.let { db.obligations().archive(it.id) }
        }
    }

    suspend fun rules(): List<RuleEntity> = db.rules().all()

    suspend fun saveRule(rule: RuleEntity) = db.rules().upsert(rule)

    suspend fun deleteRule(id: String) = db.rules().delete(id)

    /** Category suggested by the user's rules for [merchant] (decided in Rust), or null. */
    suspend fun suggestCategory(merchant: String): String? {
        val rules = db.rules().all()
        val id = engine.matchRule(rules.map { CategoryRule(it.id, it.merchantContains, it.category, it.enabled) }, merchant)
        return rules.firstOrNull { it.id == id }?.category
    }

    /** One consistent snapshot for the screens. Bills paid or archived never reduce Safe-to-Spend twice. */
    suspend fun dashboard(): Dashboard {
        val accounts = db.accounts().all().map { it.toLedger() }
        val bills = db.obligations().active().map {
            Obligation(it.id, Money(it.amountMinor, it.currencyCode, it.currencyScale), it.dueDay, it.paidTransactionId != null)
        }
        return engine.dashboard(accounts, postedLedger(), bills, savingsReserve(), today(), safePeriod())
    }

    /** Period report for any range (Stats period selector). */
    suspend fun report(period: Period): PeriodReport = engine.periodReport(postedLedger(), Money.idr(0), period)

    /** What was spent on each of the last [days] days, oldest first, today last. */
    suspend fun spentByDay(days: Int): List<Money> {
        val today = today()
        val names = categoryNames()
        // A day more than asked for: the exact day depends on the time zone and is decided below.
        val recent = db.transactions().postedSince(clock() - (days + 1) * 86_400_000L).map { it.toLedger(names, dayOf(it.transactionDate)) }
        return (today - days + 1..today).map { engine.periodReport(recent, Money.idr(0), Period(it, it)).spent }
    }

    companion object {
        const val KEY_RESERVE = "savings_reserve_minor"
        const val KEY_PERIOD = "safe_period"
        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_DEFAULT_ACCOUNT = "default_account_id"

        val DEFAULT_CATEGORIES = listOf(
            "Food", "Groceries", "Transport", "Bills", "Shopping", "Health", "Entertainment", "Education", "Gift", "Other",
        ).map { CategoryEntity("cat-${it.lowercase()}", it, null, null, null, "Expense", false) } +
            listOf("Allowance", "Salary", "Freelance", "Other Income").map {
                CategoryEntity("cat-${it.lowercase().replace(' ', '-')}", it, null, null, null, "Income", false)
            }
    }
}

private fun AccountEntity.toLedger() = LedgerAccount(
    id = id,
    kind = AccountKind.valueOf(type),
    openingBalance = Money(openingBalanceMinor, currencyCode, currencyScale),
    includeInSafeToSpend = includeInSafeToSpend,
    archived = archived,
)

private fun TransactionEntity.toLedger(categoryNames: Map<String, String>, day: Long) = LedgerTransaction(
    id = id,
    idempotencyKey = idempotencyKey,
    kind = TxKind.valueOf(type),
    amount = Money(amountMinor, currencyCode, currencyScale),
    accountId = accountId,
    destinationAccountId = destinationAccountId,
    status = TxStatus.valueOf(status),
    date = day,
    counterparty = counterparty,
    category = categoryId?.let { categoryNames[it] },
)

private fun LedgerTransaction.toEntity(input: TransactionInput, now: Long) = TransactionEntity(
    id = id, idempotencyKey = idempotencyKey, type = kind.name,
    amountMinor = amount.minor, currencyCode = amount.currencyCode, currencyScale = amount.scale,
    accountId = accountId, destinationAccountId = destinationAccountId,
    categoryId = input.categoryId, merchant = input.merchant, description = input.description,
    transactionDate = input.occurredAt, status = status.name,
    createdAt = now, updatedAt = now, deletedAt = null, counterparty = counterparty,
)
