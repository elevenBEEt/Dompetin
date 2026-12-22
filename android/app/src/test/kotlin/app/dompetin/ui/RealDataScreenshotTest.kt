package app.dompetin.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.data.AppController
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.designsystem.DompetinTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset

/** Screens rendered from a real (synthetic) ledger: Room + Rust, no fixtures. For visual review, not baselines. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RealDataScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "shots.db"
    private lateinit var db: DompetinDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var c: AppController
    private val now = 19_742L * 86_400_000L + 10 * 3_600_000L
    private var tick = now

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        val engine = NativeDompetinEngine()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        c = AppController(LedgerRepository(db, engine, clock = { tick++ }, zone = { ZoneOffset.UTC }), engine, scope, clock = { now }, zone = { ZoneOffset.UTC })
        runBlocking { c.start().join() }
    }

    @After
    fun tearDown() { scope.cancel(); db.close(); context.deleteDatabase(name) }

    private fun act(block: ((String?) -> Unit) -> Unit) = runBlocking {
        val d = CompletableDeferred<String?>(); block { d.complete(it) }; check(d.await() == null)
    }

    private fun seed() {
        act { c.addAccount("Cash", AccountKindUi.Cash, "850000", true, it) }
        act { c.addAccount("GoPay", AccountKindUi.EWallet, "250000", true, it) }
        act { c.addAccount("Savings", AccountKindUi.Savings, "4000000", false, it) }
        val ui = c.state.value!!
        val cash = ui.form!!.accounts.first { it.label == "Cash" }.id
        val gopay = ui.form.accounts.first { it.label == "GoPay" }.id
        act { c.save(EntryDraft(EntryKind.Income, "1500000", "Freelance Client", "cat-freelance", cash), it) }
        act { c.save(EntryDraft(EntryKind.Expense, "28000", "Kopi Kenangan", "cat-food", gopay), it) }
        act { c.save(EntryDraft(EntryKind.Transfer, "100000", "", null, cash, gopay), it) }
        act { c.save(EntryDraft(EntryKind.Lent, "150000", "", null, cash, person = "Father"), it) }
        act { c.save(EntryDraft(EntryKind.Lent, "85000", "", null, cash, person = "Budi"), it) }
        act { c.repay("Budi", OwedDirection.OwedToMe, "35000", cash, it) }
        act { c.save(EntryDraft(EntryKind.Borrowed, "50000", "", null, cash, person = "Sari"), it) }
        act { c.addBill("PLN Electricity", "210000", "28", true, it) }
        act { c.setReserve("200000", it) }
    }

    private fun shot(file: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            DompetinTheme(dark) {
                Box(Modifier.fillMaxSize().background(DompetinTheme.colors.canvas)) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { content() }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-$file-${if (dark) "dark" else "light"}.png")
    }

    private fun shell(file: String, tab: Int) {
        val ui = c.state.value!!
        val actions = AppActions({}, {}, {}, null, null, {}, {}, ledger = c)
        compose.setContent { DompetinShell(ui, actions, versionName = "test", initialTab = tab, initialTheme = ThemeChoice.Light) }
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-$file-light.png")
    }

    @Test fun firstRun() = shell("first-run", 0)
    @Test fun home() { seed(); shell("home", 0) }
    @Test fun inboxWithoutScanner() { seed(); shell("inbox", 1) }
    @Test fun owed() { seed(); shell("owed", 2) }
    @Test fun stats() { seed(); shell("stats", 3) }
    @Test fun homeBreakdownDark() {
        seed()
        val ui = c.state.value!!
        shot("home-breakdown", dark = true) { HomeScreen(ui.home, ActivityFilter.All, {}, "", {}, {}, {}, null, initialShowHow = true) }
    }
    @Test fun settings() { seed(); val ui = c.state.value!!; shot("settings") { SettingsScreen(ThemeChoice.System, {}, "0.2.0", {}, ui.settings, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) } }
    @Test @Config(qualifiers = "w411dp-h2400dp") fun settingsFull() { seed(); val ui = c.state.value!!; shot("settings-full") { SettingsScreen(ThemeChoice.System, {}, "0.3.0", {}, ui.settings, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) } }
    @Test @Config(qualifiers = "w411dp-h2400dp") fun settingsBackupSet() {
        seed(); val s = c.state.value!!.settings!!.copy(lastBackup = "Last backup: 21 Dec 2026, 20:09", backupFolder = "Dompetin backups", autoBackup = true, backupPassword = true)
        shot("settings-backup-on") { SettingsScreen(ThemeChoice.System, {}, "0.3.1", {}, s, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) }
    }
    @Test fun entrySheet() {
        seed()
        val ui = c.state.value!!
        shot("entry") { EntrySheet(ui.form!!, EntryDraft(EntryKind.Expense, "35000", "Lunch", "cat-food"), {}, { _, _ -> }) }
    }
    @Test fun lentSheet() {
        seed()
        val ui = c.state.value!!
        shot("entry-lent", dark = true) { EntrySheet(ui.form!!, EntryDraft(EntryKind.Lent, "100000", person = "Father"), {}, { _, _ -> }) }
    }
    @Test fun passwordSheet() = shot("backup-password") { BackupPasswordSheet(true, {}, { _, _ -> }) }
    @Test fun restoreListSheet() = shot("restore-list") {
        RestoreListSheet(listOf(BackupFileUi("a", "21 Dec 2026, 20:09", "14 KB"), BackupFileUi("b", "20 Dec 2026, 18:42", "13 KB")), {}, {}, {})
    }
    @Test fun restorePasswordSheet() = shot("restore-password") { RestorePasswordSheet(true, {}, {}) }
    @Test fun restoreConfirmSheet() = shot("restore-confirm") { RestoreConfirmSheet("Backup from 20 Jan 2024, 10:00 · 2 accounts · 14 entries", {}, {}) }
    @Test fun accountSheet() = shot("account") { AccountSheet(true, {}, { _, _, _, _, _ -> }) }
    @Test fun repaySheet() {
        seed()
        val ui = c.state.value!!
        shot("repay") { RepaySheet(ui.owed.people.first(), false, ui.form!!.accounts, ui.form.defaultAccountId, {}, { _, _, _ -> }) }
    }
    @Test fun detailSheet() {
        seed()
        val ui = c.state.value!!
        shot("detail") { DetailSheet(ui.details.values.first { it.title == "Kopi Kenangan" }, {}, {}, {}) }
    }

    private val cards = listOf(
        ReceiptCardUi("r1", "Toko Maju Jaya", "Rp 25.000", "20/01/2024 · Groceries", ReceiptState.Review, BadgeUi("Ready", app.dompetin.designsystem.Tone.Safe), null, quickAccept = true),
        ReceiptCardUi("r2", "Warung Bu Sri", "Rp 20.000", "No date · Food", ReceiptState.Review, BadgeUi("Check", app.dompetin.designsystem.Tone.Review), null, quickAccept = false),
        ReceiptCardUi("r3", "New receipt", null, "Reading the text on this phone…", ReceiptState.Reading, BadgeUi("Reading", app.dompetin.designsystem.Tone.Neutral), null, quickAccept = false),
        ReceiptCardUi("r4", "Receipt", null, "Couldn't read it. Retry or type it in.", ReceiptState.Failed, BadgeUi("Failed", app.dompetin.designsystem.Tone.Error), null, quickAccept = false),
    )
    @Test fun receiptInbox() = shot("receipt-inbox") { ReceiptInboxScreen(cards, {}, {}, {}, {}) }
    @Test fun receiptInboxEmptyDark() = shot("receipt-inbox-empty", dark = true) { ReceiptInboxScreen(emptyList(), {}, {}, {}, {}) }
    @Test @Config(qualifiers = "w390dp-h1400dp-xxhdpi") fun receiptReview() = shot("receipt-review") {
        ReceiptReviewSheet(
            ReceiptReviewUi(
                id = "r2", imagePath = null, state = ReceiptState.Review,
                merchant = ReceiptFieldUi("Warung Bu Sri", false), amount = ReceiptFieldUi("20000", true), date = ReceiptFieldUi("", true),
                categoryId = "cat-food", categories = listOf(ChoiceUi("cat-food", "Food"), ChoiceUi("cat-groceries", "Groceries"), ChoiceUi("cat-other", "Other")),
                accounts = listOf(ChoiceUi("a", "Cash"), ChoiceUi("b", "GoPay")), accountId = "a",
                warnings = listOf("The date “12/08/2023” can be read two ways. Enter the right one.", "There's no “Total” line, so the amount is a best guess. Check it."),
                duplicate = "There's already an entry for Rp 20.000 on 19 Jan. Check it isn't the same purchase.",
                ocrRows = listOf("WARUNG BU SRI", "12/08/2023", "Nasi 20.000", "20.000"), failure = null,
            ),
            {}, { _, _ -> }, {}, {},
        )
    }
    @Test fun addReceiptSheet() = shot("add-receipt") { AddReceiptSheet({}, {}) }

    /** The whole shell with history open: type, filter, open an entry, duplicate, bookmark and undo, all on the real ledger. */
    private fun live(tab: Int = 3, theme: ThemeChoice = ThemeChoice.Light) {
        val actions = AppActions({}, {}, {}, null, null, {}, {}, ledger = c)
        compose.setContent { val ui by c.state.collectAsState(); DompetinShell(ui!!, actions, versionName = "test", initialTab = tab, initialTheme = theme) }
    }
    private fun waitText(text: String, n: Int = 1) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().size >= n }
    private fun waitGone(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    private fun save(file: String) { compose.mainClock.advanceTimeBy(1000); compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-$file.png") }

    private fun historyShot(file: String, theme: ThemeChoice, filters: Boolean) {
        seed(); live(theme = theme)
        waitText("Tap to expand history (7)")
        compose.onNodeWithText("Tap to expand history (7)").performClick()
        waitText("Hide history (7)")
        if (filters) compose.onNodeWithText("Filters").performClick()
        compose.waitForIdle()
        save(file)
    }
    @Test @Config(qualifiers = "w390dp-h1700dp-xhdpi") fun historyLight() = historyShot("history-light", ThemeChoice.Light, false)
    @Test @Config(qualifiers = "w390dp-h1900dp-xhdpi") fun historyFiltersDark() = historyShot("history-filters-dark", ThemeChoice.Dark, true)

    @Test @Config(qualifiers = "w390dp-h1900dp-xhdpi") fun historySearchDuplicateAndBookmark() {
        seed(); live()
        waitText("Tap to expand history (7)")
        compose.onNodeWithText("Tap to expand history (7)").performClick()
        waitText("Show more (2 left)")
        compose.onNodeWithText("Show more (2 left)").performClick()
        waitGone("Show more (2 left)")
        compose.onNodeWithContentDescription("Search activity history").performTextInput("kenangan")
        waitText("Hide history (1)")
        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Duplicate")
        save("history-detail-light")
        compose.onNodeWithText("Duplicate").performClick()
        waitText("Duplicate entry")
        save("duplicate-light")
        compose.onNodeWithText("Save").performClick()
        waitText("Duplicated"); waitText("Hide history (2)")
        compose.onNodeWithText("Undo").performClick()
        waitText("Hide history (1)")

        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Bookmark")
        compose.onNodeWithText("Bookmark").performClick()
        compose.waitUntil(15_000) { c.state.value!!.form!!.bookmarks.size == 1 }
        compose.onNodeWithText("Bookmarked").performClick()
        waitText("Hide history (1)")
        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Unbookmark")
        compose.onNodeWithText("Unbookmark").performClick()
        waitText("No matching activities.")
        compose.onNodeWithText("Undo").performClick()
        waitText("Hide history (1)")
    }

    @Test fun bookmarkFillsANewEntry() {
        seed()
        act { c.bookmark(c.state.value!!.home.activity.first { r -> r.title == "Kopi Kenangan" }.id, it) }
        live(tab = 0)
        compose.onNodeWithContentDescription("Add entry").performClick()
        waitText("Bookmarks")
        compose.onNodeWithText("Kopi Kenangan · Rp 28.000").performClick()
        waitText("28000")
        save("entry-bookmarks-light")
    }

    @Test @Config(qualifiers = "w411dp-h2800dp") fun settingsBookmarks() {
        seed()
        act { c.bookmark(c.state.value!!.home.activity.first { r -> r.title == "Kopi Kenangan" }.id, it) }
        val s = c.state.value!!.settings!!.copy(photosMissing = "12 receipt photos aren't on this phone. Choose the backup folder to bring them back.")
        shot("settings-bookmarks") { SettingsScreen(ThemeChoice.System, {}, "0.5.0", {}, s, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) }
    }
}
