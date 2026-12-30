package app.dompetin.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import app.dompetin.bridge.nativeengine.EngineException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Real SQLite (Robolectric native mode) + real Rust engine (host build via JNA). No mocks.
 * Synthetic data only; amounts are arbitrary test numbers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LedgerRepositoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "ledger-test.db"
    private lateinit var db: DompetinDatabase
    private lateinit var repo: LedgerRepository
    private var now = 1_000L

    private fun open() = Room.databaseBuilder<DompetinDatabase>(context, name)
        .setDriver(AndroidSQLiteDriver())
        .build()

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = open()
        repo = LedgerRepository(db, NativeDompetinEngine(), clock = { now++ }, zone = { java.time.ZoneOffset.UTC })
        runBlocking {
            repo.createAccount(NewAccount("cash", "Cash", AccountKind.Cash, Money.idr(1_000_000)))
            repo.createAccount(NewAccount("wallet", "E-wallet", AccountKind.EWallet, Money.idr(0)))
            repo.createAccount(NewAccount("savings", "Savings", AccountKind.Savings, Money.idr(500_000), includeInSafeToSpend = false))
        }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun input(id: String, kind: TxKind, amount: Long, from: String, to: String? = null, key: String = "key-$id") =
        TransactionInput(
            LedgerTransaction(id, key, kind, Money.idr(amount), from, to, TxStatus.Posted),
            occurredAt = 5_000L,
        )

    private fun balance(id: String) = runBlocking { repo.balances().first { it.accountId == id }.balance.minor }
    private fun rows() = runBlocking { db.transactions().count() }

    @Test
    fun postingChangesBalancesThroughTheEngine() = runBlocking {
        assertEquals(PostResult.Posted, repo.post(input("1", TxKind.Expense, 100_000, "cash")))
        assertEquals(PostResult.Posted, repo.post(input("2", TxKind.Transfer, 300_000, "cash", "wallet")))
        assertEquals(600_000L, balance("cash"))
        assertEquals(300_000L, balance("wallet"))
        assertEquals(Money.idr(900_000), repo.eligibleTotal(Money.idr(0))) // cash + wallet; savings excluded
        assertEquals(Money.idr(100_000), repo.netSpending(Money.idr(0)))
    }

    @Test
    fun retryWithSameKeyAndContentIsANoOp() = runBlocking {
        val tx = input("1", TxKind.Expense, 100_000, "cash")
        assertEquals(PostResult.Posted, repo.post(tx))
        assertEquals(PostResult.AlreadyPosted, repo.post(tx))
        assertEquals(PostResult.AlreadyPosted, repo.post(tx))
        assertEquals(1, rows())
        assertEquals(900_000L, balance("cash"))
    }

    @Test
    fun sameKeyWithDifferentContentIsRefusedAndChangesNothing() = runBlocking {
        repo.post(input("1", TxKind.Expense, 100_000, "cash"))
        try {
            repo.post(input("1", TxKind.Expense, 999, "cash"))
            fail("expected IdempotencyConflict")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.IdempotencyConflict)
        }
        assertEquals(1, rows())
        assertEquals(900_000L, balance("cash"))
    }

    @Test
    fun invalidPostingsLeaveNoPartialRows() = runBlocking {
        suspend fun rejected(i: TransactionInput): EngineException? =
            try { repo.post(i); null } catch (e: EngineException) { e }
        assertTrue(rejected(input("a", TxKind.Expense, 0, "cash")) is EngineException.InvalidAmount)
        assertTrue(rejected(input("b", TxKind.Transfer, 5, "cash", "cash")) is EngineException.TransferSameAccount)
        assertTrue(rejected(input("c", TxKind.Transfer, 5, "cash", "ghost")) is EngineException.UnknownAccount)
        assertTrue(rejected(input("d", TxKind.Expense, 5, "ghost")) is EngineException.UnknownAccount)
        assertEquals(0, rows())
    }

    @Test
    fun aFailureAfterTheInsertRollsTheInsertBack() = runBlocking {
        repo.createAccount(NewAccount("big", "Big", AccountKind.Bank, Money.idr(Long.MAX_VALUE - 5)))
        try {
            repo.post(input("1", TxKind.Income, 10, "big")) // engine accepts the row; recompute overflows
            fail("expected Overflow")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.Overflow)
        }
        assertEquals("the insert must be rolled back", 0, rows())
        assertNull(db.transactions().byKey("key-1"))
    }

    @Test
    fun voidRestoresTheBalanceAndIsIdempotent() = runBlocking {
        repo.post(input("1", TxKind.Expense, 100_000, "cash"))
        assertTrue(repo.void("1"))
        assertFalse(repo.void("1"))
        assertEquals(1_000_000L, balance("cash"))
        val row = db.transactions().byId("1")
        assertEquals("Voided", row?.status)
        assertTrue(row?.deletedAt != null)
        // A voided key cannot be replayed to bring it back.
        try {
            repo.post(input("1", TxKind.Expense, 100_000, "cash"))
            fail("expected IdempotencyConflict")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.IdempotencyConflict)
        }
    }

    @Test
    fun editingATransferMovesBothSidesAndAnInvalidEditChangesNothing() = runBlocking {
        repo.post(input("1", TxKind.Transfer, 100_000, "cash", "wallet"))
        repo.replace("1", input("2", TxKind.Transfer, 40_000, "cash", "wallet"))
        assertEquals(960_000L, balance("cash"))
        assertEquals(40_000L, balance("wallet"))
        try {
            repo.replace("2", input("3", TxKind.Transfer, 1, "cash", "ghost"))
            fail("expected UnknownAccount")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.UnknownAccount)
        }
        assertEquals("Posted", db.transactions().byId("2")?.status)
        assertNull(db.transactions().byId("3"))
        assertEquals(960_000L, balance("cash"))
    }

    @Test
    fun pendingDraftRowsNeverAffectBalances() = runBlocking {
        db.transactions().insert(
            TransactionEntity(
                "draft", "key-draft", "Expense", 777_000, "IDR", 0, "cash", null, null, null, null,
                9_000L, "Pending", 1L, 1L, null,
            ),
        )
        assertEquals(1_000_000L, balance("cash"))
        assertEquals(Money.idr(0), repo.netSpending(Money.idr(0)))
    }

    @Test
    fun archivedAccountsRejectNewPostingsButKeepHistory() = runBlocking {
        repo.post(input("1", TxKind.Expense, 100_000, "cash"))
        assertTrue(repo.archiveAccount("cash"))
        try {
            repo.post(input("2", TxKind.Expense, 1, "cash"))
            fail("expected ArchivedAccount")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.ArchivedAccount)
        }
        assertEquals(900_000L, balance("cash")) // history still counted
    }

    @Test
    fun theDatabaseRefusesATransactionForAnUnknownAccount() = runBlocking {
        try {
            db.transactions().insert(
                TransactionEntity(
                    "x", "key-x", "Expense", 5, "IDR", 0, "ghost", null, null, null, null,
                    1L, "Posted", 1L, 1L, null,
                ),
            )
            fail("foreign key must block a row for an unknown account")
        } catch (e: Exception) {
            assertTrue(e.message?.contains("FOREIGN KEY", ignoreCase = true) == true)
        }
        assertEquals(0, rows())
    }

    @Test
    fun theLedgerSurvivesCloseAndReopen() = runBlocking {
        repo.post(input("1", TxKind.Transfer, 250_000, "cash", "wallet"))
        db.close()
        db = open()
        repo = LedgerRepository(db, NativeDompetinEngine(), clock = { now++ }, zone = { java.time.ZoneOffset.UTC })
        assertEquals(750_000L, balance("cash"))
        assertEquals(250_000L, balance("wallet"))
        assertEquals(PostResult.AlreadyPosted, repo.post(input("1", TxKind.Transfer, 250_000, "cash", "wallet")))
    }

    // ---------- M3b ----------

    private fun iou(id: String, kind: TxKind, amount: Long, person: String = "Budi") = TransactionInput(
        LedgerTransaction(id, "key-$id", kind, Money.idr(amount), "cash", null, TxStatus.Posted, counterparty = person),
        occurredAt = 5_000L,
    )

    @Test
    fun repaymentBeyondWhatIsOwedIsRejectedAndNothingIsWritten() = runBlocking {
        repo.post(iou("l1", TxKind.MoneyLent, 100_000))
        repo.post(iou("r1", TxKind.IouRepaymentReceived, 40_000))
        val before = rows()
        try {
            repo.post(iou("r2", TxKind.IouRepaymentReceived, 60_001))
            fail("over-repayment must be rejected")
        } catch (e: EngineException.RepaymentExceedsOutstanding) {
        }
        assertEquals(before, rows())
        repo.post(iou("r3", TxKind.IouRepaymentReceived, 60_000))
        val d = repo.dashboard()
        assertEquals(0L, d.owedToMe.minor)
        assertEquals(app.dompetin.bridge.IouStatus.Settled, d.iou.single().lentStatus)
    }

    @Test
    fun aLoanThatWasPaidBackCannotBeTakenAway() = runBlocking {
        repo.post(iou("b1", TxKind.MoneyBorrowed, 100_000))
        repo.post(iou("p1", TxKind.IouRepaymentPaid, 60_000))
        repo.post(iou("f1", TxKind.DebtForgiven, 40_000))
        suspend fun refused(what: String, block: suspend () -> Unit) {
            val before = db.transactions().posted()
            try { block(); fail(what) } catch (_: EngineException.LoanAlreadySettled) { }
            assertEquals("$what: rolled back", before, db.transactions().posted())
            repo.dashboard()
        }
        refused("delete") { repo.void("b1") }
        refused("undo of saving") { repo.voidAll(listOf("b1")) }
        refused("smaller") { repo.replace("b1", iou("b2", TxKind.MoneyBorrowed, 99_999)) }
        refused("someone else") { repo.replace("b1", iou("b3", TxKind.MoneyBorrowed, 100_000, "Sari")) }
        repo.replace("b1", iou("b4", TxKind.MoneyBorrowed, 150_000))
        assertEquals(50_000L, repo.dashboard().iOwe.minor)
        // From the last to the first everything can go.
        assertTrue(repo.void("f1") && repo.void("p1") && repo.void("b4"))
    }

    @Test
    fun aForgivenDebtRefersToTheAccountOfTheLastLoan() = runBlocking {
        repo.post(iou("l1", TxKind.MoneyLent, 100_000))
        assertEquals("cash", repo.loanAccount("Budi", TxKind.MoneyLent))
        repo.post(TransactionInput(LedgerTransaction("l2", "key-l2", TxKind.MoneyLent, Money.idr(5_000), "wallet", null, TxStatus.Posted, counterparty = "Budi"), 9_000L))
        assertEquals("wallet", repo.loanAccount("Budi", TxKind.MoneyLent))
        assertEquals(null, repo.loanAccount("Budi", TxKind.MoneyBorrowed))
        assertEquals(null, repo.loanAccount("Sari", TxKind.MoneyLent))
        repo.archiveAccount("wallet")
        val before = balance("wallet")
        repo.post(TransactionInput(LedgerTransaction("f1", "key-f1", TxKind.LoanForgiven, Money.idr(105_000), "wallet", null, TxStatus.Posted, counterparty = "Budi"), 9_500L))
        assertEquals(before, balance("wallet"))
        assertEquals(0L, repo.dashboard().owedToMe.minor)
    }

    @Test
    fun payingABillPostsOnceAndCreatesTheNextMonth() = runBlocking {
        val jan20 = 19_742L // 2024-01-20
        repo.addBill("rent", "Rent", Money.idr(200_000), jan20, recurring = true)
        val tx = repo.payBill("rent", "cash", "pay-1", null)
        assertEquals("pay-1", repo.payBill("rent", "cash", "pay-2", null)) // already paid: same expense, no second post
        assertEquals(800_000L, balance("cash"))
        val bills = repo.bills()
        assertEquals(2, bills.size)
        val next = bills.single { it.paidTransactionId == null }
        assertEquals(jan20 + 31, next.dueDay) // 2024-02-20, same day of month
        assertEquals(tx, bills.single { it.id == "rent" }.paidTransactionId)

        repo.unpayBill("rent")
        assertEquals(1_000_000L, balance("cash"))
        assertEquals(listOf("rent"), repo.bills().map { it.id })
        // paying again after undo works with a fresh expense id
        repo.payBill("rent", "cash", "pay-3", null)
        assertEquals(800_000L, balance("cash"))
    }

    @Test
    fun dashboardReservesBillsDebtsAndTheSavingsReserve() = runBlocking {
        now = 19_742L * 86_400_000L // 2024-01-20 UTC
        repo.setSavingsReserve(Money.idr(100_000))
        repo.addBill("net", "Internet", Money.idr(50_000), 19_750L, recurring = false)
        repo.post(iou("b1", TxKind.MoneyBorrowed, 30_000))
        val d = repo.dashboard()
        // available = cash 1,030,000 + wallet 0 (savings excluded)
        assertEquals(1_030_000L, d.safe.available.minor)
        assertEquals(50_000L, d.safe.reservedBills.minor)
        assertEquals(30_000L, d.safe.reservedDebts.minor)
        assertEquals(1_030_000L - 50_000 - 30_000 - 100_000, d.safe.safe.minor)
        assertEquals(12L, d.safe.remainingDays) // Jan 20..31
    }

    @Test
    fun categoriesSeedOnceAndRulesSuggest() = runBlocking {
        repo.seedCategories()
        repo.seedCategories()
        assertEquals(LedgerRepository.DEFAULT_CATEGORIES.size, repo.categories().size)
        repo.saveRule(RuleEntity("r1", "indomaret", "Groceries", true, 0))
        repo.saveRule(RuleEntity("r2", "indomaret point", "Food", true, 0))
        assertEquals("Food", repo.suggestCategory("Indomaret Point Sudirman"))
        assertEquals("Groceries", repo.suggestCategory("INDOMARET 123"))
        assertNull(repo.suggestCategory("Alfamart"))
    }

    @Test
    fun reportForAPeriodUsesCategoryNames() = runBlocking {
        repo.seedCategories()
        repo.post(input("e1", TxKind.Expense, 25_000, "cash").copy(categoryId = "cat-food"))
        repo.post(input("i1", TxKind.Income, 500_000, "cash").copy(categoryId = "cat-salary"))
        val r = repo.report(app.dompetin.bridge.Period(0, 0))
        assertEquals(25_000L, r.spent.minor)
        assertEquals(500_000L, r.income.minor)
        assertEquals("Food", r.spendingByCategory.single().label)
    }

    @Test
    fun spendingOfTheLastDaysCountsWholeLocalDays() = runBlocking {
        val day = 86_400_000L
        now = 20 * day + 60_000 // one minute into day 20
        suspend fun at(id: String, kind: TxKind, amount: Long, time: Long, to: String? = null) = repo.post(input(id, kind, amount, "cash", to).copy(occurredAt = time))
        at("old", TxKind.Expense, 1_000, 18 * day - 1) // the last moment of day 17
        at("a", TxKind.Expense, 20_000, 18 * day) // the first moment of day 18
        at("b", TxKind.Expense, 5_000, 19 * day - 1)
        at("refund", TxKind.Refund, 2_000, 18 * day + 5)
        at("today", TxKind.Expense, 7_000, 20 * day)
        at("income", TxKind.Income, 90_000, 20 * day)
        at("move", TxKind.Transfer, 30_000, 20 * day, "wallet")
        assertEquals(listOf(23_000L, 0L, 7_000L), repo.spentByDay(3).map { it.minor })
        repo.void("today")
        assertEquals(listOf(23_000L, 0L, 0L), repo.spentByDay(3).map { it.minor })
    }
}
