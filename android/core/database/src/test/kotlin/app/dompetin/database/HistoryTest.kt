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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** History filters and bookmarks on real SQLite and the real engine. Zone is UTC+7 so day edges are not UTC's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Asia/Jakarta")
    private lateinit var db: DompetinDatabase
    private lateinit var repo: LedgerRepository
    private var now = 1_000L

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private suspend fun post(id: String, kind: TxKind, amount: Long, at: String, account: String = "cash", to: String? = null, category: String? = null, person: String? = null, merchant: String? = null) =
        repo.post(TransactionInput(LedgerTransaction(id, "k-$id", kind, Money.idr(amount), account, to, TxStatus.Posted, counterparty = person), at(at), category, merchant))

    @Before
    fun setUp() {
        context.deleteDatabase("history.db")
        db = Room.databaseBuilder<DompetinDatabase>(context, "history.db").setDriver(AndroidSQLiteDriver()).build()
        repo = LedgerRepository(db, NativeDompetinEngine(), clock = { now++ }, zone = { zone })
        runBlocking {
            repo.seedCategories()
            repo.createAccount(NewAccount("cash", "Cash", AccountKind.Cash, Money.idr(1_000_000)))
            repo.createAccount(NewAccount("bank", "Bank", AccountKind.Bank, Money.idr(1_000_000)))
            post("salary", TxKind.Income, 900, "2024-01-09T23:59:59", "bank", category = "cat-salary")
            post("lunch", TxKind.Expense, 100, "2024-01-10T00:00:00", category = "cat-food", merchant = "Warung")
            post("move", TxKind.Transfer, 500, "2024-01-10T12:00:00", "bank", to = "cash")
            post("lent", TxKind.MoneyLent, 200, "2024-01-10T23:59:59", person = "Budi")
            post("late", TxKind.Expense, 50, "2024-01-11T00:00:00", "bank", category = "cat-food")
            post("gone", TxKind.Expense, 70, "2024-01-10T10:00:00")
            repo.void("gone")
        }
    }

    @After fun tearDown() { db.close(); context.deleteDatabase("history.db") }

    private fun ids(f: HistoryFilter) = runBlocking { repo.history(f).entries.map { it.id } }

    @Test
    fun newestFirstWithoutDeletedEntriesAndTotalsFromTheEngine() = runBlocking {
        val h = repo.history(HistoryFilter())
        assertEquals(listOf("late", "lent", "move", "lunch", "salary"), h.entries.map { it.id })
        assertEquals(listOf(900L, 350L, 550L), listOf(h.totals.moneyIn, h.totals.moneyOut, h.totals.net).map { it.minor })
        val food = repo.history(HistoryFilter(categoryId = "cat-food")) { it.merchant == "Warung" }
        assertEquals(listOf("lunch"), food.entries.map { it.id })
        assertEquals(100L, food.totals.moneyOut.minor) // the text search narrows the totals too
    }

    @Test
    fun everyFilterNarrowsAndTheyCombine() {
        assertEquals("whole local days, both ends included", listOf("lent", "move", "lunch"), ids(HistoryFilter(fromDay = day("2024-01-10"), toDay = day("2024-01-10"))))
        assertEquals(listOf("late"), ids(HistoryFilter(fromDay = day("2024-01-11"))))
        assertEquals(listOf("salary"), ids(HistoryFilter(toDay = day("2024-01-09"))))
        assertEquals("a transfer shows under both accounts", listOf("lent", "move", "lunch"), ids(HistoryFilter(accountId = "cash")))
        assertEquals(listOf("late", "move", "salary"), ids(HistoryFilter(accountId = "bank")))
        assertEquals(listOf("late", "lunch"), ids(HistoryFilter(categoryId = "cat-food")))
        assertEquals(listOf("late", "lunch"), ids(HistoryFilter(kinds = setOf(TxKind.Expense))))
        assertEquals(listOf("lent", "lunch"), ids(HistoryFilter(min = Money.idr(100), max = Money.idr(200))))
        assertEquals(listOf("late"), ids(HistoryFilter(accountId = "bank", categoryId = "cat-food", max = Money.idr(50))))
        assertTrue(ids(HistoryFilter(kinds = setOf(TxKind.Refund))).isEmpty())
    }

    @Test
    fun aBookmarkIsMadeOnceFollowsEditsAndOutlivesDeletion() = runBlocking {
        val before = db.transactions().byId("lunch")
        repo.bookmark("lunch"); repo.bookmark("lunch")
        assertEquals(1, repo.bookmarks().size)
        assertEquals("the entry is untouched", before, db.transactions().byId("lunch"))
        assertEquals(listOf("lunch"), ids(HistoryFilter(bookmarkedOnly = true)))

        db.receipts().insert(ReceiptEntity("r", "r.jpg", "fp", null, null, null, "IDR", 0, null, null, null, null, null, "Accepted", null, "lunch", 1, 1))
        repo.replace("lunch", TransactionInput(LedgerTransaction("lunch2", "k-lunch2", TxKind.Expense, Money.idr(120), "bank", null, TxStatus.Posted), at("2024-01-10T00:00:00"), "cat-food", "Warung"))
        assertEquals(listOf("lunch2"), ids(HistoryFilter(bookmarkedOnly = true)))
        val b = repo.bookmarks().single()
        assertEquals(120L, b.template.amountMinor); assertEquals("bank", b.template.accountId)
        assertEquals("the receipt goes with the edited entry", "lunch2", db.receipts().byId("r")?.linkedTransactionId)

        repo.void("lunch2")
        assertEquals("still there to use", 1, repo.bookmarks().size)
        assertTrue(ids(HistoryFilter(bookmarkedOnly = true)).isEmpty())

        val removed = repo.removeBookmark(b.id)!!
        assertTrue(repo.bookmarks().isEmpty())
        assertNull(repo.removeBookmark(b.id))
        repo.restoreBookmark(removed); repo.restoreBookmark(removed)
        assertEquals(listOf(b), repo.bookmarks())
    }
}
