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
import app.dompetin.ui.AppUi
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

    private fun read(text: String) = runBlocking { withTimeout(20_000) { c.readQuick(text) } }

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
    fun quickAddShowsExactlyWhatItWillSave() {
        account()
        account("GoPay", "0", AccountKindUi.EWallet)
        val gopay = ui.form!!.accounts.first { it.label == "GoPay" }.id
        read("kopi 25k").single().let {
            assertEquals(listOf("Kopi", "Expense, Food, from Cash", "−Rp 25.000", null), listOf(it.title, it.meta, it.amount, it.problem))
            assertEquals(EntryDraft(EntryKind.Expense, "25000", "Kopi", "cat-food", cash(), newId = it.draft.newId), it.draft)
        }
        read("gaji 5jt gopay").single().let { assertEquals(listOf("Income, into GoPay", "+Rp 5.000.000"), listOf(it.meta, it.amount)); assertEquals(gopay, it.draft.accountId) }
        read("transfer cash to gopay 100k").single().let {
            assertEquals(listOf("To GoPay", "Transfer, Cash → GoPay", "Rp 100.000", null), listOf(it.title, it.meta, it.amount, it.problem))
        }
        // Moving money into the default account: where it comes from is asked, not guessed.
        assertEquals("From which account? Write “from” and its name.", read("topup cash 50k").single().problem)
        assertEquals("That's only Rp 25. For thousands, write k or rb after the number.", read("kopi 25").single().problem)
        assertEquals("Who did you lend it to?", read("lent 50k").single().problem)
        assertEquals(listOf("bus 5k", "kopi 25k"), read("kopi 25k, bus 5k").map { it.rest })
        assertTrue(read("  ").isEmpty())
    }

    /** The user's example: sangu was income once, so next time only the amount is missing. */
    @Test
    fun aNameUsedBeforeComesBackAsItWasLastTime() {
        account()
        account("Bank", "0", AccountKindUi.Bank)
        val (cash, bank) = listOf("Cash", "Bank").map { n -> ui.form!!.accounts.first { it.label == n }.id }
        val freelance = ui.form!!.incomeCategories.first { it.label == "Freelance" }.id
        fun read(text: String, vararg a: Pair<String, String>) = runBlocking { withTimeout(20_000) { c.readQuick(text, a.toMap()) } }
        fun log(kind: EntryKind, note: String, category: String?, account: String) = assertNull(act { c.save(EntryDraft(kind, "10000", note, category, account), it) })
        assertEquals("Expense, from Cash", read("sangu").single().meta)

        log(EntryKind.Income, "Sangu", freelance, bank)
        log(EntryKind.Expense, "Toko 88", "cat-food", cash)
        log(EntryKind.Expense, "Budi pinjam", null, cash)
        // Names the box would read as an amount, or question, are not offered.
        assertEquals(listOf(app.dompetin.ui.QuickLabelUi("Sangu", income = true, recent = true)), ui.form!!.labels)
        val e = read("sangu", "0:sangu" to "500000").single()
        assertEquals(listOf("Income, Freelance, into Bank", "+Rp 500.000", null), listOf(e.meta, e.amount, e.problem))
        assertNull(act { c.saveQuick(listOf(e.draft), it) })
        assertEquals("+Rp 500.000", ui.home.activity.first().amount)

        // What this text says wins over last time.
        assertEquals("Income, Freelance, into Cash", read("sangu 5k cash").single().meta)
        // Corrected once: that is what comes back. "+" still means income.
        log(EntryKind.Expense, "sangu", "cat-food", cash)
        assertEquals("Expense, Food, from Cash", read("Sangu 5k").single().meta)
        assertEquals(EntryKind.Income, read("sangu +5k").single().draft.kind)
        assertEquals(1, ui.form!!.labels.count { it.label.equals("sangu", ignoreCase = true) })
        // Deleted entries are forgotten.
        ui.home.activity.filter { it.title.equals("sangu", ignoreCase = true) }.forEach { t -> assertNull(act { c.delete(t.id, it) }) }
        assertTrue(ui.form!!.labels.none { it.label.equals("sangu", ignoreCase = true) })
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
        val l = listOf("Kopi", "Sangu", "Es kopi susu").map { app.dompetin.ui.QuickLabelUi(it, false, true) } + app.dompetin.ui.QuickLabelUi("Sandal", false, recent = false)
        fun names(t: String) = app.dompetin.ui.offersFor(t, l).map { it.label }
        assertEquals(listOf("Kopi", "Sangu", "Es kopi susu"), names("")) // Sandal wasn't used lately …
        assertEquals(listOf("Sangu", "Sandal"), names("sa")) // … but typing finds it
        assertEquals(listOf("Kopi", "Es kopi susu"), names("bus 5k, kop"))
        assertEquals(emptyList<String>(), names("kopi"))
        assertEquals(emptyList<String>(), names("kopi 25k"))
        assertEquals("Sangu", app.dompetin.ui.withOffer("sa", "Sangu"))
        assertEquals("bus 5k, Kopi", app.dompetin.ui.withOffer("bus 5k, kop", "Kopi"))
    }

    /** A hint must never suggest something the box can't save, also with only one account. */
    @Test
    fun everyQuickAddHintCanBeSavedAsItIs() {
        account()
        app.dompetin.ui.HINTS.flatMap { h ->
            val read = runBlocking { withTimeout(20_000) { c.readQuick(h.substringAfter("“").substringBefore("”")) } }
            read.forEach { assertNull(h, it.problem) }
            read.map { it.draft.kind }
        }.let { assertEquals(listOf(EntryKind.Expense, EntryKind.Expense, EntryKind.Expense, EntryKind.Lent, EntryKind.Income), it) }
    }

    @Test
    fun quickAddAsksHowMuchWhenOnlyTheLabelIsTyped() {
        account()
        fun read(text: String, vararg answers: Pair<String, String>) = runBlocking { withTimeout(20_000) { c.readQuick(text, answers.toMap()) } }
        read("kopi").single().let { assertEquals(listOf(true, "How much?", null, "Expense, Food, from Cash"), listOf(it.askAmount, it.problem, it.amount, it.meta)) }
        val e = read("kopi", "0:kopi" to "25000").single()
        assertEquals(listOf("Kopi", "−Rp 25.000", null, true), listOf(e.title, e.amount, e.problem, e.askAmount))
        assertNull(act { c.saveQuick(listOf(e.draft), it) })
        assertEquals("Rp 975.000", ui.home.safeToSpend)

        // An answer belongs to one entry: not to another one, and not to a label that was changed since.
        read("kopi, bus 5k, roti", "2:roti" to "7000").let { l -> assertEquals(listOf(null, "−Rp 5.000", "−Rp 7.000"), l.map { it.amount }) }
        assertNull(read("kopi susu", "0:kopi" to "25000").single().amount)
        // A slip is asked about, not saved, and the other questions still come.
        assertEquals("That's only Rp 25. Type it in full, like 25000.", read("kopi", "0:kopi" to "25").single().problem)
        assertEquals("Type a number, like 25000.", read("kopi", "0:kopi" to ".").single().problem)
        assertEquals("Who did you lend it to?", read("lent", "0:lent" to "50000").single().problem)
        // Opening one entry in the form keeps the other one's answer.
        assertEquals("kopi Rp25000", read("kopi, bus 5k", "0:kopi" to "25000")[1].rest)
    }

    @Test
    fun quickAddSavesAllEntriesOnceOrNoneAndUndoTakesThemBack() {
        account()
        val entries = read("kopi 25k, bus 5k, lent budi 50k").map { it.draft }
        assertNull(act { c.saveQuick(entries, it) })
        assertEquals("Rp 920.000", ui.home.safeToSpend)
        assertEquals("Rp 30.000", ui.home.spent) // the loan isn't spending
        assertEquals("Budi", ui.owed.people.single().name)
        assertNull(act { c.saveQuick(entries, it) }) // a second tap, or a retry after the app was killed
        assertEquals(3, ui.home.activity.size)

        // The same person, however it is typed.
        assertNull(act { c.saveQuick(read("lent BUDI 10k").map { it.draft }, it) })
        assertEquals("Rp 60.000", ui.owed.people.single().amount)

        assertNull(act { done -> c.undoSave(entries.map { it.newId!! }); c.refreshAsync().invokeOnCompletion { done(null) } })
        assertEquals("Rp 990.000", ui.home.safeToSpend)

        // One entry that can't be saved keeps the others out too.
        val bad = read("roti 5k, teh 3k").map { it.draft }.let { listOf(it[0], it[1].copy(accountId = "gone")) }
        assertNotNull(act { c.saveQuick(bad, it) })
        assertEquals("Rp 990.000", ui.home.safeToSpend)
    }

    @Test
    fun nothingLoggedIsNeitherGoodNorBadNews() {
        account()
        assertFalse(ui.home.monthActive)
        assertFalse(ui.home.hasOwed)
        assertTrue(ui.stats.surplusFlat)
        assertEquals(listOf("In your counted accounts", "Safe to Spend"), ui.home.safeBreakdown.map { it.first })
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
        assertEquals("Spending" to app.dompetin.designsystem.Tone.Review, seg.label to seg.tone)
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
        assertEquals("the breakdown card still counts its own period", listOf("1 item", "1 item", "0 items", "0 items"),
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
}
