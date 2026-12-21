package app.dompetin.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.EntryDraft
import app.dompetin.ui.EntryKind
import app.dompetin.ui.OwedDirection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneOffset

/**
 * The screens' data path end to end: controller → repository → Room (real SQLite) → Rust engine (host build).
 * Synthetic amounts only. Fixed clock: 2024-01-20 10:00 UTC.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppControllerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "controller-test.db"
    private lateinit var db: DompetinDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var c: AppController
    private var now = 19_742L * 86_400_000L + 10 * 3_600_000L
    private var tick = now

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        val engine = NativeDompetinEngine()
        val repo = LedgerRepository(db, engine, clock = { tick++ }, zone = { ZoneOffset.UTC })
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        c = AppController(repo, engine, scope, clock = { now }, zone = { ZoneOffset.UTC })
        runBlocking { c.start().join() }
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        context.deleteDatabase(name)
    }

    private val ui: AppUi get() = c.state.value!!

    /** Runs an action and returns its error (null = saved). */
    private fun act(block: ((String?) -> Unit) -> Unit): String? = runBlocking {
        val d = CompletableDeferred<String?>()
        block { d.complete(it) }
        withTimeout(20_000) { d.await() }
    }

    private fun prefill(text: String): EntryDraft = runBlocking {
        val d = CompletableDeferred<EntryDraft>()
        c.prefill(text) { d.complete(it) }
        withTimeout(20_000) { d.await() }
    }

    private fun account(name: String = "Cash", balance: String = "1000000", kind: AccountKindUi = AccountKindUi.Cash, include: Boolean = true) =
        assertNull(act { c.addAccount(name, kind, balance, include, it) })

    private fun cash() = ui.form!!.accounts.first { it.label == "Cash" }.id

    @Test
    fun firstRunAsksForAnAccountThenShowsRealNumbers() {
        assertTrue(ui.home.needsSetup)
        assertEquals("Give the account a name.", act { c.addAccount(" ", AccountKindUi.Cash, "100", true, it) })
        account()
        account("Savings", "500000", AccountKindUi.Savings, include = false)
        assertFalse(ui.home.needsSetup)
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertEquals("Rp 1.500.000", ui.home.totalBalance)
        assertEquals(cash(), ui.form!!.defaultAccountId)
        assertEquals(2, ui.settings!!.accounts.size)
        assertTrue(ui.home.dailyLine!!.contains("12 days")) // Jan 20..31
    }

    @Test
    fun quickAddPrefillsKindAmountAndPerson() {
        prefill("kopi 25k").let { assertEquals(EntryKind.Expense, it.kind); assertEquals("25000", it.amountText); assertEquals("kopi", it.note) }
        prefill("lent Budi 50k").let { assertEquals(EntryKind.Lent, it.kind); assertEquals("Budi", it.person); assertEquals("50000", it.amountText) }
        prefill("borrowed from Sari 20rb").let { assertEquals(EntryKind.Borrowed, it.kind); assertEquals("Sari", it.person) }
        prefill("gaji 5jt").let { assertEquals(EntryKind.Income, it.kind); assertEquals("5000000", it.amountText) }
        prefill("hello").let { assertEquals("hello", it.note); assertEquals("", it.amountText) }
    }

    @Test
    fun savingDeletingAndUndoMoveTheNumbersThroughTheEngine() {
        account()
        assertEquals("Enter an amount, like 25000 or 25k.", act { c.save(EntryDraft(accountId = cash()), it) })
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "25k", "Kopi", "cat-food", cash()), it) })
        assertEquals("Rp 975.000", ui.home.safeToSpend)
        assertEquals("Rp 25.000", ui.home.spent)
        val row = ui.home.activity.single()
        assertEquals("Kopi", row.title)
        assertEquals("Food", row.badge.label)
        assertEquals("Today, 10:00", row.whenText)
        assertNotNull(ui.details[row.id])

        assertNull(act { c.delete(row.id, it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertTrue(ui.home.activity.isEmpty())
        assertNull(act { done -> c.undoDelete(row.id); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("Rp 975.000", ui.home.safeToSpend)

        // edit = void + new post: still one row, new amount
        val draft = ui.details.getValue(row.id).draft.copy(amountText = "30000")
        assertNull(act { c.save(draft, it) })
        assertEquals(1, ui.home.activity.size)
        assertEquals("Rp 970.000", ui.home.safeToSpend)
    }

    @Test
    fun transferNeedsADestinationAndMovesMoneyBetweenAccounts() {
        account()
        account("GoPay", "0", AccountKindUi.EWallet)
        assertEquals("Choose the account to move money to.", act { c.save(EntryDraft(EntryKind.Transfer, "100000", accountId = cash()), it) })
        val gopay = ui.form!!.accounts.first { it.label == "GoPay" }.id
        assertNull(act { c.save(EntryDraft(EntryKind.Transfer, "100000", accountId = cash(), toAccountId = gopay), it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend) // both counted: net zero
        assertEquals(listOf("Rp 900.000", "Rp 100.000"), ui.settings!!.accounts.map { it.balance })
    }

    @Test
    fun owedTracksPartialFullAndRejectsOverpayment() {
        account()
        assertEquals("Enter the person's name.", act { c.save(EntryDraft(EntryKind.Lent, "100000", accountId = cash()), it) })
        assertNull(act { c.save(EntryDraft(EntryKind.Lent, "100000", accountId = cash(), person = "Budi"), it) })
        assertEquals("Rp 100.000", ui.owed.total)
        assertNull(act { c.repay("Budi", OwedDirection.OwedToMe, "40000", cash(), it) })
        val p = ui.owed.people.single()
        assertEquals("Paid Rp 40.000 of Rp 100.000", p.progressLabel)
        assertEquals(0.4f, p.paidFraction)
        assertEquals("That's more than what's outstanding.", act { c.repay("Budi", OwedDirection.OwedToMe, "70000", cash(), it) })
        assertNull(act { c.repay("Budi", OwedDirection.OwedToMe, null, cash(), it) })
        assertTrue(ui.owed.people.isEmpty())
        assertEquals("Budi", ui.owed.settled.single().name)
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)

        assertNull(act { c.save(EntryDraft(EntryKind.Borrowed, "30000", accountId = cash(), person = "Sari"), it) })
        assertEquals("Rp 30.000", ui.owed.iOweTotal)
        assertEquals("Rp 1.000.000", ui.home.safeToSpend) // +30k cash, −30k reserved debt
    }

    @Test
    fun billsAreReservedPaidOnceAndUndoable() {
        account()
        assertEquals("Enter a day of the month from 1 to 31.", act { c.addBill("Rent", "200000", "40", true, it) })
        assertNull(act { c.addBill("Rent", "200000", "25", true, it) })
        assertEquals("Rp 800.000", ui.home.safeToSpend)
        val bill = ui.settings!!.bills.single()
        assertEquals("Due Jan 25, monthly", bill.due)
        assertNull(act { c.payBill(bill.id, cash(), it) })
        assertEquals("Due Feb 25, monthly", ui.settings!!.bills.single().due)
        assertEquals("Rp 800.000", ui.home.safeToSpend) // paid from the balance, no longer reserved
        assertEquals("Bills", ui.home.activity.single().badge.label)
        assertNull(act { done -> c.undoPayBill(bill.id); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("Due Jan 25, monthly", ui.settings!!.bills.single().due)
        assertTrue(ui.home.activity.isEmpty())
    }

    @Test
    fun reservePeriodAndStatsPeriodComeFromTheEngine() {
        account()
        assertNull(act { c.setReserve("100k", it) })
        assertEquals("Rp 900.000", ui.home.safeToSpend)
        assertNull(act { c.save(EntryDraft(EntryKind.Income, "500000", "Salary", "cat-salary", cash()), it) })
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "125000", "Groceries", "cat-groceries", cash()), it) })
        val s = ui.stats
        assertEquals("This month", s.periodLabels[s.periodIndex])
        assertEquals("Rp 375.000", s.surplus)
        assertEquals("75% kept", s.keptPct)
        assertEquals("2", s.entries)
        assertEquals("12 days", s.remainingPct)
        assertEquals(listOf("Groceries"), s.breakdowns.getValue(app.dompetin.ui.StatsMode.Spending).segments.map { it.label })
        assertNull(act { done -> c.setStatsPeriod(2); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("0", ui.stats.entries)
        assertEquals("No income", ui.stats.keptPct)
        assertNull(act { done -> c.setSafePeriod(0); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals(0, ui.settings!!.safePeriodIndex)
        assertTrue(ui.home.dailyLine!!.endsWith("for today"))
    }
}
