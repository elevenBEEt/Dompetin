package app.dompetin.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.database.BackupStore
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.database.TransactionEntity
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.AmountUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.NameDefaults
import app.dompetin.ui.QuickLabelUi
import app.dompetin.ui.offersFor
import app.dompetin.ui.BackupCheck
import app.dompetin.ui.BackupSource
import app.dompetin.ui.EntryDraft
import app.dompetin.ui.EntryKind
import app.dompetin.ui.HistoryQuery
import app.dompetin.ui.HistoryRange
import app.dompetin.ui.HistoryType
import app.dompetin.ui.HistoryUi
import app.dompetin.ui.StatsMode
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
import java.io.File
import java.io.IOException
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
    private lateinit var safety: File
    private val place = FakePlace()

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        val engine = NativeDompetinEngine()
        val repo = LedgerRepository(db, engine, clock = { tick++ }, zone = { ZoneOffset.UTC })
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        safety = File(context.filesDir, "controller-backups").also { it.deleteRecursively() }
        c = AppController(repo, engine, scope, clock = { now }, zone = { ZoneOffset.UTC }, backups = BackupStore(db, repo, safety, clock = { now }), place = place)
        runBlocking { c.start().join() }
    }

    @After
    fun tearDown() {
        app.dompetin.designsystem.AppLanguage.current = app.dompetin.designsystem.Language.English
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

    /** The user's example: sangu was income once, so next time only the amount is missing. */
    @Test
    fun aNameUsedBeforeComesBackAsItWasLastTime() {
        account()
        account("Bank", "0", AccountKindUi.Bank)
        val (cash, bank) = listOf("Cash", "Bank").map { n -> ui.form!!.accounts.first { it.label == n }.id }
        val freelance = ui.form!!.incomeCategories.first { it.label == "Freelance" }.id
        fun defaults(kind: EntryKind, name: String) = runBlocking { withTimeout(20_000) { c.defaultsFor(kind, name) } }
        fun log(kind: EntryKind, note: String, category: String?, account: String) = assertNull(act { c.save(EntryDraft(kind, "10000", note, category, account), it) })
        assertEquals("a guess from the word", NameDefaults("cat-allowance"), defaults(EntryKind.Income, "sangu"))
        assertEquals(NameDefaults(), defaults(EntryKind.Income, "mama"))
        assertEquals("a guess from the word", NameDefaults("cat-food"), defaults(EntryKind.Expense, "kopi"))

        log(EntryKind.Income, "Sangu", freelance, bank)
        log(EntryKind.Expense, "Toko 88", "cat-bills", cash)
        assertEquals(listOf(QuickLabelUi("Toko 88", income = false, recent = true), QuickLabelUi("Sangu", income = true, recent = true)), ui.form!!.labels)
        assertEquals(NameDefaults(freelance, bank), defaults(EntryKind.Income, " sangu "))
        assertEquals("last time was income, so it says nothing about spending", NameDefaults(), defaults(EntryKind.Expense, "sangu"))
        assertEquals(NameDefaults("cat-bills", cash), defaults(EntryKind.Expense, "toko 88"))
        // Corrected once: that is what comes back.
        log(EntryKind.Expense, "kopi", "cat-bills", bank)
        assertEquals(NameDefaults("cat-bills", bank), defaults(EntryKind.Expense, "Kopi"))
        // An account that is gone is not brought back.
        assertNull(act { c.archiveAccount(bank, it) })
        assertEquals(NameDefaults("cat-bills", null), defaults(EntryKind.Expense, "Kopi"))
        // Deleted entries are forgotten.
        ui.home.activity.filter { it.title == "kopi" }.forEach { t -> assertNull(act { c.delete(t.id, it) }) }
        assertTrue(ui.form!!.labels.none { it.label == "kopi" })
    }

    @Test
    fun addingPostsOnceKnowsThePersonAndCanBeUndone() {
        account()
        account("Bank", "0", AccountKindUi.Bank)
        val (cash, bank) = listOf("Cash", "Bank").map { n -> ui.form!!.accounts.first { it.label == n }.id }
        val kopi = EntryDraft(EntryKind.Expense, "25000", "kopi susu", "cat-food", cash, newId = "k1")
        assertNull(act { c.add(kopi, false, it) })
        assertNull(act { c.add(kopi, false, it) }) // a second tap, or a retry after the app was killed
        assertEquals("Kopi susu", ui.home.activity.single().title)
        assertEquals("Rp 975.000", ui.home.safeToSpend)

        assertNull(act { c.add(EntryDraft(EntryKind.Lent, "50000", person = "budi", accountId = cash, newId = "l1"), false, it) })
        assertNull(act { c.add(EntryDraft(EntryKind.Lent, "10000", person = "BUDI ", accountId = cash, newId = "l2"), false, it) })
        assertEquals("Budi" to "Rp 60.000", ui.owed.people.single().let { it.name to it.amount })
        assertEquals("Rp 25.000", ui.home.spent) // the loan isn't spending

        assertNull(act { done -> c.undoSave(listOf("k1")); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("Rp 0", ui.home.spent)
        assertEquals("Enter the person's name.", act { c.add(EntryDraft(EntryKind.Lent, "5000", accountId = cash, newId = "l3"), false, it) })

        // Only an account chosen by hand becomes the usual one; one that came back with a name doesn't.
        assertNull(act { c.add(EntryDraft(EntryKind.Income, "5000", "sangu", null, bank, newId = "s1"), false, it) })
        assertEquals(cash, ui.form!!.defaultAccountId)
        assertNull(act { c.add(EntryDraft(EntryKind.Income, "5000", "sangu", null, bank, newId = "s2"), true, it) })
        assertEquals(bank, ui.form!!.defaultAccountId)
    }

    @Test
    fun amountsWithoutTheirZerosAreQuestioned() {
        account()
        fun read(t: String) = runBlocking { withTimeout(20_000) { c.readAmount(t) } }
        assertEquals(AmountUi("Rp 25.000"), read("25000"))
        assertEquals(AmountUi("Rp 25.000"), read("25k"))
        assertEquals(AmountUi("Rp 25", "That's only Rp 25. Type the zeros too, like 25.000."), read("25"))
        assertNull(read("."))
    }

    /** Most used first; what wasn't logged for 90 days is no longer offered, only found by typing. */
    @Test
    fun namesNotUsedForAWhileDropOff() {
        account()
        val cash = ui.form!!.accounts.single().id
        fun log(note: String) = assertNull(act { c.save(EntryDraft(EntryKind.Expense, "10000", note, null, cash), it) })
        val start = now
        log("Kos")
        now = start + 60 * 86_400_000L; tick = now
        log("Kopi"); log("kopi"); log("Bus")
        assertEquals(listOf("kopi", "Bus", "Kos"), ui.form!!.labels.map { it.label })
        now = start + 91 * 86_400_000L; tick = now
        log("Bus")
        assertEquals(mapOf("Bus" to true, "kopi" to true, "Kos" to false), ui.form!!.labels.associate { it.label to it.recent })
    }

    @Test
    fun offersFollowWhatIsBeingTyped() {
        val l = listOf("Kopi", "Sangu", "Es kopi susu").map { QuickLabelUi(it, false, true) } + QuickLabelUi("Sandal", false, recent = false)
        assertEquals(listOf("Kopi", "Sangu", "Es kopi susu"), offersFor("", l)) // Sandal wasn't used lately …
        assertEquals(listOf("Sangu", "Sandal"), offersFor("sa", l)) // … but typing finds it
        assertEquals(listOf("Kopi", "Es kopi susu"), offersFor("kop", l))
        assertEquals("chosen: it stays in the row", listOf("Kopi", "Sangu", "Es kopi susu"), offersFor("kopi ", l))
        assertEquals(listOf("Kopi", "Sangu", "Es kopi susu", "Sandal"), offersFor("sandal", l))
        assertEquals(emptyList<String>(), offersFor("bakso", l))
    }

    @Test
    fun nothingLoggedIsNeitherGoodNorBadNews() {
        account()
        assertFalse(ui.home.monthActive)
        assertFalse(ui.home.hasOwed)
        assertTrue(ui.stats.surplusFlat)
        assertEquals(listOf("Money in counted accounts", "You can spend"), ui.home.safeBreakdown.map { it.first })
        spend()
        assertTrue(ui.home.monthActive)
        assertFalse(ui.stats.surplusFlat)
        assertEquals("Overspent this month", ui.stats.surplusTitle)
    }

    /** Colours in the breakdown go by what a row is: spending is never shown in the colour of income. */
    @Test
    fun breakdownColoursDoNotShiftWhenSomethingIsMissing() {
        account()
        spend()
        val seg = ui.stats.breakdowns.getValue(app.dompetin.ui.StatsMode.All).segments.single()
        assertEquals("Expenses" to app.dompetin.designsystem.Tone.Review, seg.label to seg.tone)
    }

    @Test
    fun savingDeletingAndUndoMoveTheNumbersThroughTheEngine() {
        account()
        assertEquals("Enter an amount, like 25.000.", act { c.save(EntryDraft(accountId = cash()), it) })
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

    private fun forgive(person: String, dir: OwedDirection, amount: String?, id: String = java.util.UUID.randomUUID().toString()) = act { c.forgive(person, dir, amount, id, it) }

    @Test
    fun forgivingALoanLowersItAndLeavesTheMoneyAlone() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Lent, "100000", accountId = cash(), person = "Budi"), it) })
        val before = ui
        assertNull(forgive("Budi", OwedDirection.OwedToMe, "40000", "f1"))
        assertNull("a second tap saves nothing more", forgive("Budi", OwedDirection.OwedToMe, "40000", "f1"))
        val p = ui.owed.people.single()
        assertEquals("Forgiven Rp 40.000 of Rp 100.000", p.progressLabel)
        assertEquals("Rp 60.000", p.amount)
        assertEquals(0.4f, p.paidFraction)
        assertEquals(before.settings!!.accounts.map { it.balance }, ui.settings!!.accounts.map { it.balance })
        assertEquals(listOf(before.home.safeToSpend, before.home.spent, before.home.income), listOf(ui.home.safeToSpend, ui.home.spent, ui.home.income))

        assertEquals("That's more than what's outstanding.", forgive("Budi", OwedDirection.OwedToMe, "60001"))
        assertEquals("Enter an amount, like 25.000.", forgive("Budi", OwedDirection.OwedToMe, ""))
        assertNull(act { c.repay("Budi", OwedDirection.OwedToMe, "25000", cash(), it) })
        assertEquals("Paid Rp 25.000 of Rp 100.000, Rp 40.000 forgiven", ui.owed.people.single().progressLabel)
        assertNull(forgive("Budi", OwedDirection.OwedToMe, null, "f2"))
        assertTrue(ui.owed.people.isEmpty())
        assertEquals("Paid back, Rp 75.000 forgiven", ui.owed.settled.single().progressLabel)
        assertEquals("Nothing is outstanding with Budi.", forgive("Budi", OwedDirection.OwedToMe, null))
        assertEquals("Nothing is outstanding with Rina.", forgive("Rina", OwedDirection.OwedToMe, null))

        // What Undo in the message does.
        act { done -> c.undoSave(listOf("f2")); c.refreshAsync().invokeOnCompletion { done(null) } }
        assertEquals("Rp 35.000", ui.owed.people.single().amount)
    }

    @Test
    fun aForgivenDebtNoLongerHasToBeSetAside() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Borrowed, "30000", accountId = cash(), person = "Sari"), it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertNull(forgive("Sari", OwedDirection.IOwe, null))
        assertEquals("Rp 1.030.000", ui.home.safeToSpend)
        assertEquals("Rp 0", ui.home.income)
        assertTrue(ui.owed.iOwe.isEmpty())
        assertEquals("Forgiven Rp 30.000", ui.owed.settled.single().progressLabel)
    }

    @Test
    fun aForgivenLoanIsInTheHistoryAndCountsAsNoCash() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Lent, "100000", accountId = cash(), person = "Budi"), it) })
        assertNull(forgive("Budi", OwedDirection.OwedToMe, "40000", "f1"))
        val h = runBlocking { c.history(HistoryQuery(range = HistoryRange.AllTime, type = HistoryType.Forgiven)) }
        val row = h.days.single().rows.single()
        assertEquals(listOf("Budi", "I forgave", "", "Rp 40.000"), listOf(row.title, row.badge.label, row.meta, row.amount))
        assertEquals(listOf("Rp 0", "Rp 0"), listOf(h.moneyIn, h.moneyOut))
        assertEquals(2, runBlocking { c.history(HistoryQuery(mode = StatsMode.Owed, range = HistoryRange.AllTime)) }.total)
        val d = ui.details["f1"]!!
        assertEquals(listOf("Type", "Date", "Person"), d.lines.map { it.first })
        assertEquals(listOf(false, false), listOf(d.editable, d.repeatable))
        assertNull(act { c.delete("f1", it) })
        assertEquals("Rp 100.000", ui.owed.people.single().amount)
    }

    /** Before 0.9.4 this left Home without numbers: a debt below zero is refused by the engine. */
    @Test
    fun aLoanThatWasPaidBackOrForgivenCannotVanishFromUnderIt() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Borrowed, "30000", accountId = cash(), person = "Sari"), it) })
        val loan = ui.home.activity.single().id
        assertNull(act { c.repay("Sari", OwedDirection.IOwe, "10000", cash(), it) })
        val paid = ui.home.activity.first { it.id != loan }.id
        assertNull(forgive("Sari", OwedDirection.IOwe, null, "f1"))
        val refused = "Some of this loan was already paid back or forgiven. Delete those entries first."
        val before = ui
        assertEquals(refused, act { c.delete(loan, it) })
        assertEquals(refused, act { c.save(ui.details[loan]!!.draft.copy(amountText = "29999"), it) })
        assertEquals(refused, act { c.save(ui.details[loan]!!.draft.copy(person = "Rina"), it) })
        assertEquals("nothing was changed", before, ui)
        assertNull(act { c.save(ui.details[loan]!!.draft.copy(amountText = "50000"), it) })
        assertEquals("Rp 20.000", ui.owed.iOweTotal)
        assertNull(act { c.delete("f1", it) })
        assertNull(act { c.delete(paid, it) })
        assertNull(act { c.delete(ui.home.activity.single().id, it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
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
        assertEquals("75% left", s.keptPct)
        assertEquals("2", s.entries)
        assertEquals("12", s.remainingPct)
        assertEquals(listOf("Groceries"), s.breakdowns.getValue(app.dompetin.ui.StatsMode.Spending).segments.map { it.label })
        assertNull(act { done -> c.setStatsPeriod(2); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("0", ui.stats.entries)
        assertEquals("No income", ui.stats.keptPct)
        assertNull(act { done -> c.setSafePeriod(0); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals(0, ui.settings!!.safePeriodIndex)
        assertTrue(ui.home.dailyLine!!.endsWith("for today"))
    }

    private fun check(source: BackupSource, password: String?): BackupCheck = runBlocking {
        val d = CompletableDeferred<BackupCheck>()
        c.checkBackup(source, password) { d.complete(it) }
        withTimeout(20_000) { d.await() }
    }

    private fun check(bytes: ByteArray, password: String?) = check(BackupSource.Picked { bytes }, password)

    private fun autoBackup() = runBlocking { c.autoBackupIfDue().join() }

    private fun spend(amount: String = "25000") = assertNull(act { c.save(EntryDraft(amountText = amount, categoryId = "cat-food", accountId = cash()), it) })

    @Test
    fun backupGoesToTheChosenFolderWithTheSavedPassword() {
        account()
        assertEquals("Choose a backup folder first.", act { c.backupNow(it) })
        assertNull(act { c.chooseBackupFolder("content://tree/backups", it) })
        assertEquals("Backups", ui.settings!!.backupFolder)
        assertTrue("choosing a folder turns daily backup on", ui.settings!!.autoBackup)
        assertNull(act { c.setBackupPassword("pin 1234", it) })
        assertTrue(ui.settings!!.backupPassword)

        assertNull(act { c.backupNow(it) })
        val name = place.files.keys.single()
        assertEquals("dompetin-backup-2024-01-20-100000.dompetin", name)
        assertTrue(ui.settings!!.lastBackup.startsWith("Last backup:"))

        // Encrypted with the saved password: opening it by hand needs the password, here it doesn't.
        assertEquals(BackupCheck.NeedsPassword(wrongPassword = false), runBlocking {
            place.setPassword(null); check(place.files[name]!!, null)
        })
        place.setPassword("pin 1234")
        assertTrue(check(BackupSource.InFolder(name), null) is BackupCheck.Ready)

        // Spend, then restore from the folder: the spend is gone.
        spend()
        assertEquals("Rp 975.000", ui.home.safeToSpend)
        assertNull(act { c.restoreBackup(BackupSource.InFolder(name), null, it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertEquals(1, safety.listFiles()!!.count { it.name.endsWith(".dompetin") })
    }

    @Test
    fun aSavedPasswordThatDoesNotFitAsksInsteadOfFailing() {
        account()
        assertNull(act { c.chooseBackupFolder("content://tree/backups", it) })
        assertNull(act { c.setBackupPassword("old", it) })
        assertNull(act { c.backupNow(it) })
        val name = place.files.keys.single()
        assertNull(act { c.setBackupPassword("new", it) })
        assertEquals(BackupCheck.NeedsPassword(wrongPassword = false), check(BackupSource.InFolder(name), null))
        assertEquals(BackupCheck.NeedsPassword(wrongPassword = true), check(BackupSource.InFolder(name), "nope"))
        assertTrue(check(BackupSource.InFolder(name), "old") is BackupCheck.Ready)
        assertEquals("Wrong password.", act { c.restoreBackup(BackupSource.InFolder(name), "nope", it) })
    }

    @Test
    fun dailyBackupRunsOncePerDayAndOnlyWhenSomethingChanged() {
        account()
        autoBackup()
        assertTrue("no folder, nothing happens", place.files.isEmpty())
        assertNull(act { c.chooseBackupFolder("content://tree/backups", it) })
        autoBackup()
        assertEquals(1, place.files.size)
        spend()
        autoBackup()
        assertEquals("same day: no second backup", 1, place.files.size)

        now += 86_400_000L // next day, nothing changed since the backup? It did: the spend.
        autoBackup()
        assertEquals(2, place.files.size)
        now += 86_400_000L // next day, nothing changed
        autoBackup()
        assertEquals(2, place.files.size)

        // Keeps the last 7 of its own files and never touches anything else.
        place.files["holiday.jpg"] = ByteArray(1)
        repeat(8) { spend("1000"); now += 86_400_000L; autoBackup() }
        assertEquals(BackupPlace.KEEP, place.list().size)
        assertTrue(place.files.containsKey("holiday.jpg"))

        c.setAutoBackup(false); runBlocking { c.refreshAsync().join() }
        spend("1000"); now += 86_400_000L; autoBackup()
        assertEquals(BackupPlace.KEEP, place.list().size)
        assertFalse(ui.settings!!.autoBackup)
    }

    @Test
    fun aFailedDailyBackupIsShownAndManualFailuresSayWhatToDo() {
        account()
        assertNull(act { c.chooseBackupFolder("content://tree/backups", it) })
        place.failWrites = true
        autoBackup()
        assertTrue(ui.settings!!.backupFailed)
        assertEquals("Couldn't save to the backup folder. Choose the folder again.", act { c.backupNow(it) })
        assertEquals("Not backed up yet", runBlocking { place.autoFailed = false; c.refreshAsync().join(); ui.settings!!.lastBackup })
        place.failWrites = false
        assertNull(act { c.backupNow(it) })
        assertFalse(ui.settings!!.backupFailed)
    }

    @Test
    fun badFilesChangeNothing() {
        account()
        val before = ui.home.safeToSpend
        assertEquals(BackupCheck.Failed("That file isn't a Dompetin backup."), check("date,amount\n".toByteArray(), null))
        assertEquals("That file isn't a Dompetin backup.", act { c.restoreBackup(BackupSource.Picked { ByteArray(10) }, null, it) })
        assertEquals("Couldn't read or write that file. Nothing was changed.", act { c.restoreBackup(BackupSource.Picked { throw IOException("gone") }, null, it) })
        assertEquals(before, ui.home.safeToSpend)
    }

    @Test
    fun csvExportHasPostedEntries() {
        account()
        assertNull(act { c.save(EntryDraft(amountText = "25000", note = "=lunch", categoryId = "cat-food", accountId = cash()), it) })
        var csv = ""
        assertNull(act { c.exportCsv({ csv = String(it, Charsets.UTF_8) }, it) })
        val lines = csv.removePrefix("\uFEFF").trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[1].startsWith("2024-01-20,"))
        assertTrue(lines[1].contains("'=lunch"))
    }

    private fun history(q: HistoryQuery = HistoryQuery()) = runBlocking { withTimeout(20_000) { c.history(q) } }
    private fun HistoryUi.titles() = days.flatMap { d -> d.rows.map { it.title } }

    private fun seedHistory() {
        account(); account("GoPay", "500000", AccountKindUi.EWallet)
        val gopay = ui.form!!.accounts.first { it.label == "GoPay" }.id
        fun save(kind: EntryKind, amount: String, note: String, cat: String? = null, date: String = "", account: String = cash(), to: String? = null, person: String = "") =
            assertNull(act { c.save(EntryDraft(kind, amount, note, cat, account, to, person, dateText = date), it) })
        save(EntryKind.Expense, "25000", "Kopi Tuku", "cat-food")
        save(EntryKind.Expense, "350000", "IndiHome", "cat-bills", "19/01/2024", gopay)
        save(EntryKind.Income, "2000000", "Gaji", "cat-salary", "15/01/2024")
        save(EntryKind.Transfer, "100000", "", null, "15/01/2024", cash(), gopay)
        save(EntryKind.Lent, "50000", "", null, "02/01/2024", person = "Budi")
        save(EntryKind.Expense, "40000", "Kopi lama", "cat-food", "20/12/2023")
    }

    @Test
    fun historyGroupsByDaySearchesAndFilters() {
        seedHistory()
        val month = history(HistoryQuery(range = HistoryRange.Period))
        assertEquals(listOf("Today", "Yesterday", "Mon 15 Jan", "Tue 2 Jan"), month.days.map { it.label })
        assertEquals(5, month.total); assertEquals(0, month.left)
        assertEquals(listOf("Rp 2.000.000", "Rp 425.000", "Rp 1.575.000"), listOf(month.moneyIn, month.moneyOut, month.net))
        assertEquals("GoPay", month.days[1].rows.single().meta)

        val everything = HistoryQuery(range = HistoryRange.AllTime)
        assertEquals("Wed 20 Dec 2023", history(everything.copy(limit = 25)).days.last().label)
        assertEquals("first page", 5, history(everything).titles().size)
        assertEquals("counts beyond the page", 6 to 1, history(everything).let { it.total to it.left })

        fun find(q: HistoryQuery) = history(q.copy(limit = 25)).titles()
        assertEquals(listOf("Kopi Tuku", "Kopi lama"), find(everything.copy(text = "KOPI")))
        assertEquals("words in any order", listOf("Kopi lama"), find(everything.copy(text = " lama  kopi ")))
        assertEquals("category", listOf("Kopi Tuku", "Kopi lama"), find(everything.copy(text = "food")))
        assertEquals("person", listOf("Budi"), find(everything.copy(text = "budi")))
        assertEquals(listOf("To GoPay"), find(everything.copy(type = HistoryType.Transfer)))
        assertEquals(listOf("IndiHome"), find(everything.copy(mode = StatsMode.Spending, categoryId = "cat-bills")))
        assertEquals(listOf("Gaji"), find(everything.copy(mode = StatsMode.Income)))
        assertEquals(listOf("Budi"), find(everything.copy(mode = StatsMode.Owed)))
        assertEquals(listOf("IndiHome", "To GoPay"), find(everything.copy(accountId = ui.form!!.accounts.first { it.label == "GoPay" }.id)))
        assertEquals(listOf("Kopi Tuku", "Kopi lama", "Budi").toSet(), find(everything.copy(minText = "25k", maxText = "50000")).toSet())
        assertEquals(listOf("IndiHome", "Gaji", "To GoPay").toSet(), find(everything.copy(range = HistoryRange.Custom, fromText = "15/01/2024", toText = "19-1-2024")).toSet())
        assertTrue(find(everything.copy(text = "nothing like this")).isEmpty())
    }

    @Test
    fun historyFollowsTheStatsPeriodAndExplainsBadFilters() {
        seedHistory()
        assertNull(act { done -> c.setStatsPeriod(2); c.refreshAsync().invokeOnCompletion { done(null) } })
        val period = HistoryQuery(range = HistoryRange.Period)
        assertEquals(listOf("Kopi lama"), history(period).titles())
        assertEquals("Last month", history(period).periodLabel)
        val custom = HistoryQuery(range = HistoryRange.Custom)
        assertEquals("Enter the date as day/month/year, like 21/12/2026.", history(custom.copy(fromText = "31/02/2024")).problem)
        assertEquals("The first date is after the last one.", history(custom.copy(fromText = "02/01/2024", toText = "01/01/2024")).problem)
        assertEquals("The lowest amount is above the highest.", history(HistoryQuery(minText = "2", maxText = "1")).problem)
        assertNull(history(custom).problem)
    }

    /** The user's case: a receipt from an earlier month took money off the balance, but history said 0 entries. */
    @Test
    fun anOldEntryIsInHistoryAndShowsItsYear() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "25000", "Walmart", "cat-food", cash(), dateText = "28/07/2023"), it) })
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "1000", "Kopi", "cat-food", cash(), dateText = "05/01/2024"), it) })
        assertEquals(listOf("Jan 5", "Jul 28, 2023"), ui.home.activity.map { it.whenText })
        val h = history()
        assertEquals(listOf("Kopi", "Walmart"), h.titles())
        assertEquals(2, h.total)
        assertEquals("history isn't a filter by default", 0, HistoryQuery().filterCount)
        assertEquals("1", ui.stats.entries)
        assertEquals("the breakdown card still counts its own period", listOf("1 entry", "1 entry", "0 entries", "0 entries"),
            StatsMode.entries.map { ui.stats.breakdowns.getValue(it).itemCount })
    }

    @Test
    fun entriesCanBeDatedAndEditingKeepsTheTime() {
        account()
        assertEquals("That date is in the future.", act { c.save(EntryDraft(amountText = "1000", accountId = cash(), dateText = "21/01/2024"), it) })
        assertNull(act { c.save(EntryDraft(amountText = "1000", note = "A", accountId = cash()), it) })
        val d = ui.details.values.single().draft
        assertEquals("20/01/2024", d.dateText)
        now += 3_600_000L
        assertNull(act { c.save(d.copy(note = "B"), it) })
        assertEquals("Today, 10:00", ui.home.activity.single().whenText)
        assertNull(act { c.save(ui.details.values.single().draft.copy(dateText = "05/01/2024"), it) })
        assertEquals("Jan 5", ui.home.activity.single().whenText)
    }

    @Test
    fun aDuplicateIsNewPostsOnceAndCanBeUndone() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "25000", "Kopi", "cat-food", cash(), dateText = "05/01/2024"), it) })
        val original = ui.details.values.single()
        assertTrue(original.repeatable)
        val copy = original.draft.copy(editingId = null, dateText = "", newId = "copy-1", amountText = "30000")
        assertNull(act { c.save(copy, it) })
        assertNull("a second tap changes nothing", act { c.save(copy, it) })
        assertEquals(2, ui.home.activity.size)
        assertEquals("Rp 945.000", ui.home.safeToSpend)
        assertEquals("the original is untouched", original, ui.details[original.id])
        assertNull(act { c.delete("copy-1", it) })
        assertEquals("Rp 975.000", ui.home.safeToSpend)
        assertEquals(listOf(original.id), ui.home.activity.map { it.id })
    }

    @Test
    fun bookmarksPrefillNewEntriesAndRemovalCanBeUndone() {
        account(); account("GoPay", "0", AccountKindUi.EWallet)
        val gopay = ui.form!!.accounts.first { it.label == "GoPay" }.id
        assertNull(act { c.save(EntryDraft(EntryKind.Expense, "350000", "IndiHome", "cat-bills", gopay), it) })
        val id = ui.home.activity.single().id
        assertNull(act { c.bookmark(id, it) })
        val b = ui.form!!.bookmarks.single()
        assertEquals("IndiHome · Rp 350.000", b.label)
        assertEquals(EntryDraft(EntryKind.Expense, "350000", "IndiHome", "cat-bills", gopay), b.draft)
        assertEquals(b.id, ui.details[id]!!.bookmarkId)
        assertEquals(b.id, runBlocking { c.entry(id) }!!.bookmarkId)
        assertEquals(1, history(HistoryQuery(bookmarked = true)).total)

        assertNull(act { c.removeBookmark(b.id, it) })
        assertTrue(ui.settings!!.bookmarks.isEmpty())
        assertNull(act { done -> c.undoRemoveBookmark(b.id); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals(listOf(b), ui.settings!!.bookmarks)

        assertNull(act { c.archiveAccount(gopay, it) })
        assertNull("an archived account must be chosen again", ui.form!!.bookmarks.single().draft.accountId)
    }

    @Test
    fun repaymentsCannotBeDuplicated() {
        account()
        assertNull(act { c.save(EntryDraft(EntryKind.Lent, "100000", accountId = cash(), person = "Budi"), it) })
        assertNull(act { c.repay("Budi", OwedDirection.OwedToMe, "40000", cash(), it) })
        assertEquals(listOf(false, true), ui.home.activity.map { ui.details[it.id]!!.repeatable })
    }

    /** PRD §37.5: search under 300 ms. Host timing only (not a phone); prints the numbers, fails only if far off. */
    @Test
    fun searchingTenThousandEntriesIsFast() {
        account()
        val names = listOf("Kopi Tuku", "Indomaret", "Gojek", "Warung Bu Sri", "PLN")
        runBlocking {
            val rows = List(10_000) { i ->
                TransactionEntity("p$i", "pk$i", "Expense", 1_000L + i, "IDR", 0, cash(), null, "cat-food", names[i % 5], null, now - i * 3_600_000L, "Posted", i.toLong(), i.toLong(), null)
            }
            db.backup().insertTransactions(rows)
        }
        val q = HistoryQuery(range = HistoryRange.AllTime, text = "tuku")
        history(q)
        val ms = List(15) { kotlin.system.measureNanoTime { assertEquals(2_000, history(q).total) } / 1_000_000 }.sorted()
        println("history search, 10,000 entries, host JVM: p50 ${ms[7]} ms, max ${ms.last()} ms")
        assertTrue("p50 ${ms[7]} ms", ms[7] < 1_000)
    }

    /** The language is only how things are shown: the ledger, its categories and what a name brings back stay the same. */
    @Test
    fun changingTheLanguageChangesNoData() = runBlocking {
        account()
        assertEquals("cat-allowance", c.defaultsFor(EntryKind.Income, "Sangu").categoryId)
        assertNull(act { c.save(EntryDraft(EntryKind.Income, "2150000", "Sangu", "cat-allowance", cash()), it) })
        val stored = db.categories().all() to db.transactions().recent(10)
        assertEquals("Allowance", ui.home.activity.first().badge.label)
        assertEquals("Rp 2.2m", ui.stats.breakdowns.getValue(StatsMode.Income).volume)

        app.dompetin.designsystem.AppLanguage.current = app.dompetin.designsystem.Language.Indonesian
        c.refreshAsync().join()
        assertEquals("Uang saku", ui.home.activity.first().badge.label)
        val income = ui.stats.breakdowns.getValue(StatsMode.Income)
        assertEquals("Rp 2,2 jt" to listOf("Uang saku"), income.volume to income.segments.map { it.label }) // "2.2m" would read as miliar
        assertEquals("20 Jan 2024, 10:00", ui.details.values.first().lines[1].second)
        assertEquals("cat-allowance", c.defaultsFor(EntryKind.Income, "sangu").categoryId)
        assertEquals("Isi jumlahnya, misalnya 25.000.", act { c.save(EntryDraft(accountId = cash()), it) })
        assertEquals(1, c.history(HistoryQuery(text = "uang saku")).total)
        assertEquals(stored, db.categories().all() to db.transactions().recent(10))
    }

    /** A backup made before Allowance existed must not take the category away. */
    @Test
    fun anOlderBackupStillGetsTheNewCategory() {
        account()
        assertNull(act { c.chooseBackupFolder("content://t", it) })
        android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE)
            .use { it.execSQL("DELETE FROM categories WHERE id = 'cat-allowance'") }
        assertTrue(runBlocking { db.categories().all() }.none { it.id == "cat-allowance" })
        assertNull(act { c.backupNow(it) })
        assertNull(act { c.restoreBackup(BackupSource.InFolder(place.list().first().id), null, it) })
        assertTrue(ui.form!!.incomeCategories.any { it.id == "cat-allowance" })
    }

    /** Under the big number: exactly what was taken off, and why. */
    @Test
    fun theBigNumberSaysWhatWasSetAside() {
        account() // Rp 1.000.000
        assertNull(ui.home.setAside)
        assertTrue(ui.home.noBills)
        assertNull(act { c.addBill("Phone", "50000", "25", true, it) })
        assertEquals("Rp 50.000 set aside for bills", ui.home.setAside)
        assertFalse(ui.home.noBills)
        assertNull(act { c.setReserve("100000", it) })
        assertEquals("Rp 150.000 set aside for bills and savings", ui.home.setAside)
        assertNull(act { c.save(EntryDraft(EntryKind.Borrowed, "30000", "", null, cash(), person = "Sari"), it) })
        assertEquals("Rp 180.000 set aside for bills, debts and savings", ui.home.setAside)
        assertEquals("Rp 850.000", ui.home.safeToSpend) // 1.030.000 - 180.000
        // Paid: no longer set aside, and still no hint to add bills.
        assertNull(act { c.payBill(ui.settings!!.bills.single().id, cash(), it) })
        assertEquals("Rp 130.000 set aside for debts and savings", ui.home.setAside)
        assertFalse(ui.home.noBills)
    }

    /** "You can spend -Rp 200.000" makes no sense. */
    @Test
    fun moreBillsThanMoneyIsShownAsShort() {
        account()
        assertNull(act { c.addBill("Rent", "1000000", "25", true, it) })
        assertFalse(ui.home.short)
        assertEquals("Rp 0", ui.home.safeToSpend)
        assertNull(act { c.addBill("Phone", "200000", "26", true, it) })
        assertTrue(ui.home.short)
        assertEquals("Rp 200.000", ui.home.safeToSpend)
        assertNull(ui.home.dailyLine)
        assertEquals("Short by" to "Rp 200.000", ui.home.safeBreakdown.last())
    }
}
