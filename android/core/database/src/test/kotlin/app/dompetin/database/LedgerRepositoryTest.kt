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
        repo = LedgerRepository(db, NativeDompetinEngine()) { now++ }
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
        repo = LedgerRepository(db, NativeDompetinEngine()) { now++ }
        assertEquals(750_000L, balance("cash"))
        assertEquals(250_000L, balance("wallet"))
        assertEquals(PostResult.AlreadyPosted, repo.post(input("1", TxKind.Transfer, 250_000, "cash", "wallet")))
    }
}
