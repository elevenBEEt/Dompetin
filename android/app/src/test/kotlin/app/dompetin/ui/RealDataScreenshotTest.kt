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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.data.AppController
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.designsystem.AppLanguage
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.Language
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun tearDown() {
        AppLanguage.current = Language.English
        // Wait for background work to stop before closing: a read still running would fail, and be blamed on the next test.
        runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
        db.close()
        context.deleteDatabase(name)
    }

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
        val actions = AppActions({}, {}, null, null, {}, {}, ledger = c)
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
        shot("home-breakdown", dark = true) { HomeScreen(ui.home, ActivityFilter.All, {}, null, initialShowHow = true) }
    }
    @Test fun settings() { seed(); val ui = c.state.value!!; shot("settings") { SettingsScreen(ThemeChoice.System, {}, "0.2.0", {}, ui.settings, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) } }
    private fun widgetSettings(look: WidgetLook, money: Boolean = true) = WidgetSettings(money, {}, look, {}) { app.dompetin.widget.WidgetPreview(c.state.value!!, money, it) }
    private fun widgetShot(name: String, look: WidgetLook, dark: Boolean = false, money: Boolean = true) {
        seed()
        shot(name, dark) { SettingsScreen(if (dark) ThemeChoice.Dark else ThemeChoice.Light, {}, "0.9.3", {}, null, null, LanguageChoice.Phone, null, widgetSettings(look, money)) }
    }
    @Test @Config(qualifiers = "w390dp-h1100dp-xxhdpi") fun settingsWidget() = widgetShot("widget-settings", WidgetLook(55, WidgetText.Light))
    @Test @Config(qualifiers = "w390dp-h1100dp-xxhdpi") fun settingsWidgetSolid() = widgetShot("widget-settings-solid", WidgetLook())
    @Test @Config(qualifiers = "in-w360dp-h1100dp-night-xxhdpi") fun settingsWidgetDark() { AppLanguage.current = Language.Indonesian; widgetShot("widget-settings-id", WidgetLook(0), dark = true, money = false) }

    @Test @Config(qualifiers = "w411dp-h2400dp") fun settingsFull() { seed(); val ui = c.state.value!!; shot("settings-full") { SettingsScreen(ThemeChoice.System, {}, "0.3.0", {}, ui.settings, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) } }
    @Test @Config(qualifiers = "w411dp-h2400dp") fun settingsBackupSet() {
        seed(); val s = c.state.value!!.settings!!.copy(lastBackup = "Last backup: 21 Dec 2026, 20:09", backupFolder = "Dompetin backups", autoBackup = true, backupPassword = true)
        shot("settings-backup-on") { SettingsScreen(ThemeChoice.System, {}, "0.3.1", {}, s, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) }
    }
    @Test fun entrySheet() {
        seed()
        val ui = c.state.value!!
        shot("entry") { EntrySheet(ui.form!!, EntryDraft(EntryKind.Expense, "35000", "Lunch", "cat-food", editingId = "x"), {}) { _, _ -> } }
    }
    @Test fun lentSheet() {
        seed()
        val ui = c.state.value!!
        shot("entry-lent", dark = true) { EntrySheet(ui.form!!, EntryDraft(EntryKind.Lent, "100000", person = "Father", editingId = "x"), {}) { _, _ -> } }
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
    private fun forgiveSome() {
        seed()
        act { c.forgive("Father", OwedDirection.OwedToMe, "50000", "f1", it) }
        act { c.forgive("Budi", OwedDirection.OwedToMe, "20000", "f2", it) }
        act { c.save(EntryDraft(EntryKind.Lent, "40000", "", null, c.state.value!!.form!!.defaultAccountId, person = "Rina"), it) }
        act { c.forgive("Rina", OwedDirection.OwedToMe, null, "f3", it) }
    }
    @Test @Config(qualifiers = "w390dp-h1300dp-xxhdpi") fun loansForgiven() { forgiveSome(); shell("forgiven", 2) }
    @Test @Config(qualifiers = "w390dp-h1300dp-night-xxhdpi") fun loansForgivenDark() {
        forgiveSome(); val ui = c.state.value!!; shot("forgiven", dark = true) { OwedScreen(ui.owed, {}, {}, {}, {}) }
    }
    @Test @Config(qualifiers = "w360dp-h1700dp-xhdpi", fontScale = 1.3f) fun loansForgivenIndonesianLarge() {
        forgiveSome(); setLanguage(Language.Indonesian); val ui = c.state.value!!; shot("id-forgiven-large") { OwedScreen(ui.owed, {}, {}, {}, {}) }
    }

    /** The user wants forgiving apart from the payments: a button of its own under them, as wide as both, never loose text. */
    private fun forgivingHasItsOwnWideRow(partly: String, forgive: String, full: String, file: String) {
        live(tab = 2, theme = ThemeChoice.Dark)
        waitText(forgive)
        fun bounds(text: String) = compose.onAllNodesWithText(text)[0].fetchSemanticsNode().boundsInRoot
        assertEquals(bounds(partly).top, bounds(full).top, 1f)
        assertTrue(bounds(forgive).top >= bounds(partly).bottom)
        assertEquals(bounds(partly).left, bounds(forgive).left, 1f)
        assertEquals(bounds(full).right, bounds(forgive).right, 1f)
        save(file)
    }
    @Test @Config(qualifiers = "w393dp-h1300dp-night-xxhdpi") fun forgivingIsSeparate() { seed(); forgivingHasItsOwnWideRow("Paid part", "Forgive", "Paid in full", "loans-own-row-dark") }
    @Test @Config(qualifiers = "w360dp-h1900dp-night-xxhdpi", fontScale = 1.3f) fun forgivingIsSeparateWithLargeText() {
        seed(); setLanguage(Language.Indonesian); forgivingHasItsOwnWideRow("Sebagian", "Ikhlaskan", "Sudah lunas", "loans-own-row-id-large")
    }

    /** The whole way: button, sheet, part of it, a wrong amount, saving, Undo. */
    @Test fun forgivingFromTheLoansScreen() {
        seed(); live(tab = 2)
        waitText("Forgive")
        compose.onAllNodesWithText("Forgive")[0].performClick()
        waitText("Forgive Budi")
        save("forgive-light")
        compose.onNodeWithText("Part of it").performClick()
        compose.waitForIdle()
        field("Amount").performTextInput("60000")
        save("forgive-part-light")
        confirm("Forgive")
        waitText("That's more than what's outstanding.")
        assertEquals("Rp 50.000", c.state.value!!.owed.people.first { it.name == "Budi" }.amount)
        compose.onNodeWithText("All of it").performClick()
        confirm("Forgive")
        waitText("Forgave Budi")
        assertTrue(c.state.value!!.owed.people.none { it.name == "Budi" })
        save("forgive-done-light")
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(10_000) { c.state.value!!.owed.people.any { it.name == "Budi" && it.amount == "Rp 50.000" } }
    }
    /** The button in the sheet: the last with this text, the cards behind it come first. */
    private fun confirm(text: String) = compose.onAllNodesWithText(text).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()

    @Test fun theyForgaveMeSheetInIndonesian() {
        seed(); setLanguage(Language.Indonesian); val ui = c.state.value!!
        shot("id-forgiven-me", dark = true) { ForgiveSheet(ui.owed.iOwe.first(), {}, { _, _ -> }) }
    }

    @Test fun detailSheet() {
        seed()
        val ui = c.state.value!!
        shot("detail") { DetailSheet(ui.details.values.first { it.title == "Kopi Kenangan" }, {}, {}, {}) }
    }

    private val cards = listOf(
        ReceiptCardUi("r1", "Toko Maju Jaya", "Rp 25.000", "Today · Groceries", ReceiptState.Review, BadgeUi("Ready", app.dompetin.designsystem.Tone.Safe), null, quickAccept = true),
        ReceiptCardUi("r2", "Warung Bu Sri", "Rp 20.000", "Yesterday · Food", ReceiptState.Review, BadgeUi("Check", app.dompetin.designsystem.Tone.Review), null, quickAccept = false),
        ReceiptCardUi("r3", "New receipt", null, "Reading the text on this phone…", ReceiptState.Reading, BadgeUi("Reading", app.dompetin.designsystem.Tone.Neutral), null, quickAccept = false),
        ReceiptCardUi("r4", "Receipt", null, "Couldn't read it. Retry or type it in.", ReceiptState.Failed, BadgeUi("Failed", app.dompetin.designsystem.Tone.Error), null, quickAccept = false),
    )
    @Test fun receiptInbox() = shot("receipt-inbox") { ReceiptInboxScreen(cards, {}, {}, {}, {}) }
    @Test fun receiptInboxEmptyDark() = shot("receipt-inbox-empty", dark = true) { ReceiptInboxScreen(emptyList(), {}, {}, {}, {}) }
    @Test @Config(qualifiers = "w390dp-h1400dp-xxhdpi") fun receiptReview() = shot("receipt-review") {
        ReceiptReviewSheet(
            ReceiptReviewUi(
                id = "r2", imagePath = null, state = ReceiptState.Review,
                merchant = ReceiptFieldUi("Warung Bu Sri", false), amount = ReceiptFieldUi("20000", true), date = "20/01/2024", printedDate = "12/08/2023",
                categoryId = "cat-food", categories = listOf(ChoiceUi("cat-food", "Food"), ChoiceUi("cat-groceries", "Groceries"), ChoiceUi("cat-other", "Other")),
                accounts = listOf(ChoiceUi("a", "Cash"), ChoiceUi("b", "GoPay")), accountId = "a",
                warnings = listOf("There's no “Total” line, so the amount is a best guess. Check it."),
                duplicate = "There's already an entry for Rp 20.000 on 19 Jan. Check it isn't the same purchase.",
                ocrRows = listOf("WARUNG BU SRI", "12/08/2023", "Nasi 20.000", "20.000"), failure = null,
            ),
            {}, { _, _ -> }, {}, {},
        )
    }
    private fun movementReview(movement: MovementUi, merchant: String) = ReceiptReviewUi(
        id = "r5", imagePath = null, state = ReceiptState.Review, merchant = ReceiptFieldUi(merchant, false), amount = ReceiptFieldUi("150000", false), date = "20/01/2024",
        categoryId = null, categories = emptyList(), accounts = listOf(ChoiceUi("a", "Cash"), ChoiceUi("b", "BCA"), ChoiceUi("g", "GoPay")), accountId = "a",
        warnings = emptyList(), duplicate = null, ocrRows = listOf("Transfer Berhasil", "Rp 150.000"), failure = null, movement = movement, owedToMe = listOf("Andi", "Budi"),
    )
    @Test @Config(qualifiers = "w390dp-h1100dp-xhdpi") fun receiptMoneyOut() = shot("receipt-money-out") {
        ReceiptReviewSheet(movementReview(MovementUi(false, "2500", "b", "g"), "Budi Santoso"), {}, { _, _ -> }, {}, {})
    }
    @Test @Config(qualifiers = "w390dp-h1100dp-xhdpi") fun receiptOwnTransferDark() {
        shot("receipt-own-transfer", dark = true) { ReceiptReviewSheet(movementReview(MovementUi(false, "2500", "b", "g"), ""), {}, { _, _ -> }, {}, {}) }
        compose.onNodeWithText("To my own account").performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-receipt-own-transfer-picked-dark.png")
    }
    @Test @Config(qualifiers = "w320dp-h1100dp-xhdpi", fontScale = 1.5f) fun receiptMoneyInLargeText() {
        shot("receipt-money-in-large") { ReceiptReviewSheet(movementReview(MovementUi(true, "", "g", null), "Andi"), {}, { _, _ -> }, {}, {}) }
        compose.onNodeWithText("Paid back to me").performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-receipt-money-in-large-picked.png")
    }
    @Test fun addReceiptSheet() = shot("add-receipt") { AddReceiptSheet({}, {}) }

    /** The whole shell with history open: type, filter, open an entry, duplicate, bookmark and undo, all on the real ledger. */
    private fun live(tab: Int = 3, theme: ThemeChoice = ThemeChoice.Light) {
        val actions = AppActions({}, {}, null, null, {}, {}, ledger = c)
        compose.setContent { val ui by c.state.collectAsState(); DompetinShell(ui!!, actions, versionName = "test", initialTab = tab, initialTheme = theme) }
    }
    private fun waitText(text: String, n: Int = 1) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().size >= n }
    private fun waitGone(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    private fun save(file: String) { compose.mainClock.advanceTimeBy(1000); compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-$file.png") }

    private fun historyShot(file: String, theme: ThemeChoice, filters: Boolean) {
        seed(); live(theme = theme)
        waitText("Show entries (7)")
        compose.onNodeWithText("Show entries (7)").performClick()
        waitText("Hide entries (7)")
        if (filters) compose.onNodeWithText("Filters").performClick()
        compose.waitForIdle()
        save(file)
    }
    @Test @Config(qualifiers = "w390dp-h1700dp-xhdpi") fun historyLight() = historyShot("history-light", ThemeChoice.Light, false)
    @Test @Config(qualifiers = "w390dp-h1900dp-xhdpi") fun historyFiltersDark() = historyShot("history-filters-dark", ThemeChoice.Dark, true)

    @Test @Config(qualifiers = "w390dp-h1900dp-xhdpi") fun historySearchDuplicateAndBookmark() {
        seed(); live()
        waitText("Show entries (7)")
        compose.onNodeWithText("Show entries (7)").performClick()
        waitText("Show more (2 left)")
        compose.onNodeWithText("Show more (2 left)").performClick()
        waitGone("Show more (2 left)")
        compose.onNodeWithContentDescription("Search activity history").performTextInput("kenangan")
        waitText("Hide entries (1)")
        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Duplicate")
        save("history-detail-light")
        compose.onNodeWithText("Duplicate").performClick()
        waitText("Duplicate entry")
        save("duplicate-light")
        compose.onNodeWithText("Save").performClick()
        waitText("Duplicated"); waitText("Hide entries (2)")
        compose.onNodeWithText("Undo").performClick()
        waitText("Hide entries (1)")

        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Bookmark")
        compose.onNodeWithText("Bookmark").performClick()
        compose.waitUntil(15_000) { c.state.value!!.form!!.bookmarks.size == 1 }
        compose.onNodeWithText("Bookmarked").performClick()
        waitText("Hide entries (1)")
        compose.onNodeWithText("Kopi Kenangan").performClick()
        waitText("Unbookmark")
        compose.onNodeWithText("Unbookmark").performClick()
        waitText("No entries match.")
        compose.onNodeWithText("Undo").performClick()
        waitText("Hide entries (1)")
    }

    private fun field(label: String) = compose.onNodeWithContentDescription(label)
    private fun waitFocus(label: String) = compose.waitUntil(10_000) { runCatching { field(label).assertIsFocused() }.isSuccess }

    /** The user's example: tap Got, type the amount, tap Sangu, Save. Everything else comes back from last time. */
    @Test fun gotSanguInFourSteps() {
        seed()
        act { c.save(EntryDraft(EntryKind.Income, "500000", "Sangu", "cat-freelance", c.state.value!!.form!!.accounts.first { it.label == "GoPay" }.id), it) }
        act { c.save(EntryDraft(EntryKind.Expense, "5000", "Bus", "cat-transport", c.state.value!!.form!!.accounts.first { it.label == "Cash" }.id), it) }
        val before = c.state.value!!.home.activity.size
        live(tab = 0)
        compose.onAllNodesWithText("Income")[0].performClick()
        waitFocus("How much")
        waitText("No category, into Cash, today")
        compose.onAllNodesWithText("Bus").assertCountEquals(1) // only in the list behind: spending isn't offered here
        save("add-got-light")
        field("How much").performTextInput("300000")
        waitText("300.000") // the dots come while typing, in the field itself
        compose.onAllNodesWithText("Sangu").onLast().performClick()
        waitText("Freelance, into GoPay, today")
        save("add-got-filled-light")
        compose.onNodeWithText("Save").performClick()
        waitText("Saved Sangu")
        val a = c.state.value!!.home.activity
        assertEquals(listOf(before + 1, "Sangu", "+Rp 300.000", "Freelance"), listOf(a.size, a.first().title, a.first().amount, a.first().badge.label))
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(15_000) { c.state.value!!.home.activity.size == before }
    }

    /** Keyboard only: amount, Next, name, Done. A missing zero is pointed out on the way. */
    @Test fun spentWithTheKeyboardAlone() {
        seed(); live(tab = 0, theme = ThemeChoice.Dark)
        compose.onNodeWithText("Expense").performClick()
        waitFocus("How much")
        field("How much").performTextInput("25")
        waitText("That's only Rp 25. Type the zeros too, like 25.000.")
        save("add-spent-dark")
        field("How much").performTextInput("000")
        waitText("25.000")
        waitGone("That's only Rp 25. Type the zeros too, like 25.000.")
        field("How much").performImeAction()
        waitFocus("What for")
        field("What for").performTextInput("bakso")
        waitText("Food, from Cash, today")
        field("What for").performImeAction()
        waitText("Saved Bakso")
        assertEquals("Bakso" to "−Rp 25.000", c.state.value!!.home.activity.first().let { it.title to it.amount })
    }

    /** What is changed by hand stays, whatever name comes after it. */
    @Test fun aCategoryChosenByHandIsKept() {
        seed(); live(tab = 0)
        compose.onNodeWithText("Expense").performClick()
        waitText("No category, from Cash, today")
        compose.onNodeWithText("Change").performClick()
        waitText("Transport")
        compose.onNodeWithText("Transport").performScrollTo().performClick()
        waitText("Transport, from Cash, today")
        save("add-change-light")
        field("What for").performTextInput("kopi")
        compose.waitForIdle()
        waitText("Transport, from Cash, today")
    }

    @Test fun lendAndTransfer() {
        seed(); live(tab = 0)
        compose.onNodeWithText("Loan").performClick()
        waitText("I borrowed")
        field("How much").performTextInput("20000")
        compose.onAllNodesWithText("Budi").onLast().performClick()
        compose.onNodeWithText("I borrowed").performClick()
        waitText("Into Cash, today")
        save("add-lend-light")
        compose.onNodeWithText("Save").performClick()
        waitText("Saved Budi")
        assertEquals("+Rp 20.000", c.state.value!!.home.activity.first().amount)
        waitGone("I borrowed")

        compose.onAllNodesWithText("Transfer")[0].performClick()
        waitText("To")
        field("How much").performTextInput("100000")
        compose.onNodeWithText("Save").performClick()
        waitText("Choose the account to move money to.") // three accounts: not guessed
        save("add-transfer-light")
        compose.onAllNodesWithText("Savings").onLast().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(15_000) { c.state.value!!.home.activity.first().title == "To Savings" }
    }

    /** The sheet slides away with its contents, and the toast doesn't blink out: checked mid-animation. */
    @Test fun sheetKeepsItsContentsWhileItCloses() {
        seed(); live(tab = 2)
        compose.onAllNodesWithText("Paid in full")[0].performClick()
        waitText("Budi paid you back")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Budi paid you back").assertExists()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Budi paid you back").assertDoesNotExist()
    }

    @Test fun homeDark() { seed(); live(tab = 0, theme = ThemeChoice.Dark); save("home-dark") }
    @Test fun owedDark() { seed(); live(tab = 2, theme = ThemeChoice.Dark); save("owed-dark") }
    @Test fun statsDark() { seed(); live(tab = 3, theme = ThemeChoice.Dark); save("stats-dark") }
    @Test @Config(qualifiers = "w390dp-h1700dp-xhdpi") fun homeFull() { seed(); live(tab = 0); save("home-full-light") }
    @Test @Config(qualifiers = "w360dp-h1700dp-xhdpi", fontScale = 1.3f) fun homeLargeText() { seed(); live(tab = 0); save("home-large-text-light") }
    @Test fun statsNothingLogged() { act { c.addAccount("Cash", AccountKindUi.Cash, "850000", true, it) }; live(tab = 3); save("stats-empty-light") }
    @Test fun homeNothingLogged() { act { c.addAccount("Cash", AccountKindUi.Cash, "850000", true, it) }; live(tab = 0); save("home-empty-light") }

    @Test fun bookmarkFillsANewEntry() {
        seed()
        act { c.bookmark(c.state.value!!.home.activity.first { r -> r.title == "Kopi Kenangan" }.id, it) }
        live(tab = 0)
        compose.onNodeWithText("Expense").performClick()
        waitText("Bookmarks")
        compose.onNodeWithText("Kopi Kenangan · Rp 28.000").performClick()
        waitText("28.000")
        save("entry-bookmarks-light")
    }

    @Test @Config(qualifiers = "w411dp-h2800dp") fun settingsBookmarks() {
        seed()
        act { c.bookmark(c.state.value!!.home.activity.first { r -> r.title == "Kopi Kenangan" }.id, it) }
        val s = c.state.value!!.settings!!.copy(photosMissing = "12 receipt photos aren't on this phone. Choose the backup folder to bring them back.")
        shot("settings-bookmarks") { SettingsScreen(ThemeChoice.System, {}, "0.5.0", {}, s, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})) }
    }

    /** The hint on Home opens the bill form, and once a bill is there the reason takes its place. */
    @Test fun homeAsksForBillsUntilThereIsOne() {
        act { c.addAccount("Cash", AccountKindUi.Cash, "2000000", true, it) }
        live(tab = 0)
        waitText("You can spend")
        save("home-no-bills-light")
        compose.onNodeWithText("Add your bills to see what's really left").performClick()
        waitText("Due on day of month")
        field("Name").performTextInput("Kos")
        field("Amount").performTextInput("800000")
        field("Due on day of month").performTextInput("28")
        compose.onAllNodesWithText("Add bill").onLast().performClick()
        waitText("Rp 800.000 set aside for bills")
        waitText("Rp 1.200.000")
        waitGone("Add your bills to see what's really left")
        compose.waitForIdle()
        save("home-bill-light")
    }

    @Test fun homeWhenShort() {
        act { c.addAccount("Cash", AccountKindUi.Cash, "500000", true, it) }
        act { c.addBill("Kos", "800000", "28", true, it) }
        live(tab = 0); waitText("Short by"); waitText("Rp 300.000"); save("home-short-light")
    }

    // ---------- languages ----------

    private fun setLanguage(l: Language) { AppLanguage.current = l; runBlocking { c.refreshAsync().join() } }

    /** Everything a person can read or have read out on the screen now. */
    private fun texts(): Set<String> {
        val out = mutableSetOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.config.getOrNull(SemanticsProperties.StateDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        walk(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        return out
    }

    /** Every screen and sheet of the real app, each in the states that bring up different words. */
    private fun everyScreen(): List<@Composable (AppUi) -> Unit> {
        val none: (Any?) -> Unit = {}
        val all = SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {})
        val receipt = ReceiptReviewUi(
            "r", null, ReceiptState.Review, ReceiptFieldUi("", true), ReceiptFieldUi("", true), "", "12/08/2023", null, emptyList(),
            emptyList(), null, emptyList(), null, listOf("NASI"), null,
        )
        return buildList {
            StatsMode.entries.forEach { m -> add { StatsScreen(it.stats, m, {}) } }
            add { HomeScreen(it.home, ActivityFilter.All, {}, {}, {}, {}, {}, receipts = 2, initialShowHow = true) }
            add { HomeScreen(it.home.copy(setAside = null, noBills = true, short = true), ActivityFilter.All, {}, {}, {}, {}, {}, onAddBill = {}) }
            add { HomeScreen(it.home.copy(needsSetup = true), ActivityFilter.All, {}, {}, {}, {}) }
            add { HomeScreen(it.home.copy(activity = emptyList(), monthUp = false), ActivityFilter.All, {}, {}, {}, {}, {}, receipts = 1) }
            listOf(ActivityFilter.Spending, ActivityFilter.Income, ActivityFilter.Owed).forEach { f -> add { HomeScreen(it.home.copy(activity = it.home.activity.filter { r -> r.filter == ActivityFilter.Transfer }), f, {}, {}) } }
            add { OwedScreen(it.owed, {}, {}, {}, {}) }
            add { ForgiveSheet(it.owed.people.first(), {}, { _, _ -> }) }
            add { ForgiveSheet(it.owed.iOwe.first(), {}, { _, _ -> }) }
            add { OwedScreen(it.owed.copy(people = emptyList(), iOweTotal = null, settled = it.owed.people), {}, {}, {}) }
            add { SettingsScreen(ThemeChoice.System, {}, "", {}, it.settings, all, LanguageChoice.Phone, {}, widgetSettings(WidgetLook(40))) }
            add { SettingsScreen(ThemeChoice.System, {}, "", {}, it.settings!!.copy(accounts = emptyList(), bills = emptyList(), backupPassword = true, backupFolder = "x"), all) }
            EntryKind.entries.forEach { k ->
                add { AddSheet(it.form!!, EntryDraft(k), {}, c) { _, _, _ -> } }
                add { EntrySheet(it.form!!, EntryDraft(k, "1", editingId = "x", dateText = "01/01/2024"), {}) { _, _ -> } }
            }
            add { EntrySheet(it.form!!, EntryDraft(duplicate = true), {}) { _, _ -> } }
            add { it.details.values.forEach { d -> DetailSheet(d, {}, {}, {}) } }
            add { DetailSheet(it.details.values.first().copy(bookmarkId = "b", editable = false, repeatable = true), {}, {}, {}) }
            listOf(true, false).forEach { yes ->
                add { RepaySheet(it.owed.people.first(), yes, it.form!!.accounts, null, {}, { _, _, _ -> }) }
                add { RepaySheet(it.owed.iOwe.first(), yes, it.form!!.accounts, null, {}, { _, _, _ -> }) }
                add { AccountSheet(yes, {}, { _, _, _, _, _ -> }) }
                add { BackupPasswordSheet(yes, {}, { _, _ -> }) }
                add { RestorePasswordSheet(yes, {}, {}) }
            }
            add { BillSheet({}, { _, _, _, _, _ -> }) }
            add { PayBillSheet(it.settings!!.bills.first(), it.form!!.accounts, null, {}, { _, _ -> }) }
            add { ReserveSheet("", {}, { _, _ -> }) }
            add { RestoreListSheet(null, {}, {}, {}) }
            add { RestoreListSheet(emptyList(), {}, {}, {}) }
            add { RestoreConfirmSheet("", {}, {}) }
            add { AddReceiptSheet({}, {}) }
            add { ReceiptInboxScreen(emptyList(), {}, {}, {}, {}) }
            add { ReceiptInboxScreen(cards.map { r -> r.copy(title = "", meta = "", badge = BadgeUi("", app.dompetin.designsystem.Tone.Safe)) }, {}, {}, {}, {}) }
            ReceiptState.entries.forEach { st -> add { ReceiptReviewSheet(receipt.copy(state = st, imagePath = if (st == ReceiptState.Review) "/none" else null), {}, { _, _ -> }, {}, {}) } }
            add { DompetinShell(it, AppActions({}, {}, null, null, {}, {}, ledger = c), "", initialTab = 3) }
        }
    }

    /**
     * Every screen and sheet in both languages. A text that reads the same in both was never translated, unless it is a name
     * someone typed or one of the few words both languages share.
     */
    @Test fun nothingStaysEnglishInIndonesian() {
        seed()
        act { c.bookmark(c.state.value!!.home.activity.first { r -> r.title == "Kopi Kenangan" }.id, it) }
        val screens = everyScreen()
        var i by mutableIntStateOf(0)
        compose.setContent {
            val ui by c.state.collectAsState()
            DompetinTheme(false) { Column(if (i == screens.lastIndex) Modifier else Modifier.verticalScroll(rememberScrollState())) { key(i) { screens[i](ui!!) } } }
        }
        fun read(l: Language): List<Set<String>> {
            setLanguage(l)
            return screens.indices.map { n -> i = n; compose.waitForIdle(); texts() }
        }
        val english = read(Language.English)
        val indonesian = read(Language.Indonesian)
        assertTrue("the screens were really read", english.all { it.isNotEmpty() } && english.flatten().toSet().size > 200)
        val names = listOf("Cash", "GoPay", "Savings", "Freelance Client", "Kopi Kenangan", "Father", "Budi", "Sari", "PLN Electricity", "NASI")
        val shared = setOf("Total", "Transfer", "Bank", "E-wallet", "English", "Indonesia", "Language / Bahasa")
        val left = english.indices.flatMap { n -> (english[n] intersect indonesian[n]).filter { t ->
            t !in shared && names.fold(t) { a, name -> a.replace(name, "") }.replace("Rp", "").replace("20 Jan 2024", "").any(Char::isLetter)
        }.map { t -> "$n: $t" } }.filterNot { it.endsWith(": x") || it.endsWith(": F") || it.endsWith(": B") || it.endsWith(": S") || it.substringAfter(": ").matches(Regex("[A-Z]{1,2}")) }
        assertEquals(emptyList<String>(), left)
    }

    /** The add buttons, built-in categories and dates follow the language; what the user typed does not. */
    @Test fun homeInIndonesian() {
        seed(); setLanguage(Language.Indonesian); live(tab = 0)
        listOf("Pengeluaran", "Pemasukan", "Utang", "Makanan").forEach { waitText(it) }
        save("id-home-light")
        compose.onAllNodesWithText("Masuk")[0].performClick()
        waitText("Tanpa kategori, ke Cash, hari ini")
        field("Berapa").performTextInput("300000")
        field("Dari mana").performTextInput("sangu")
        waitText("Uang saku, ke Cash, hari ini")
        save("id-add-light")
        compose.onNodeWithText("Simpan").performClick()
        waitText("Sangu tersimpan")
        compose.waitForIdle()
        assertEquals("Uang saku", c.state.value!!.home.activity.first().badge.label)
        setLanguage(Language.English)
        assertEquals("Allowance", c.state.value!!.home.activity.first().badge.label)
    }

    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi", fontScale = 1.3f) fun homeInIndonesianLargeText() { seed(); setLanguage(Language.Indonesian); live(tab = 0); save("id-home-large-light") }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun statsInIndonesian() { seed(); setLanguage(Language.Indonesian); live(tab = 3); save("id-stats-light") }
    @Test fun owedInIndonesian() { seed(); setLanguage(Language.Indonesian); live(tab = 2); save("id-owed-light") }
    @Test @Config(qualifiers = "w360dp-h1000dp-xhdpi") fun editInIndonesian() { seed(); setLanguage(Language.Indonesian); val ui = c.state.value!!; shot("id-edit") { EntrySheet(ui.form!!, EntryDraft(EntryKind.Lent, "200000", editingId = "x"), {}) { _, _ -> } } }
    @Test @Config(qualifiers = "w360dp-h2600dp-hdpi") fun settingsInIndonesian() {
        seed(); setLanguage(Language.Indonesian); val s = c.state.value!!.settings!!
        shot("id-settings") { SettingsScreen(ThemeChoice.System, {}, "0.8.0", {}, s, SettingsActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {}), LanguageChoice.Indonesian, {}) }
    }

    // ---------- does every label fit ----------

    /** Labels that are cut off, broken inside a word, wrapped inside a button or tab, or shrunk until they are hard to read. */
    private fun misfits(): Set<String> {
        val out = mutableSetOf<String>()
        fun walk(n: SemanticsNode, control: Boolean) {
            val inControl = control || n.config.getOrNull(SemanticsProperties.Role) in listOf(Role.Button, Role.Tab, Role.RadioButton)
            val layouts = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            for (l in layouts) {
                val text = l.layoutInput.text.text
                if (text.isBlank()) continue
                val cut = (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) - l.getLineLeft(it) > n.size.width + 1 } || l.multiParagraph.height > n.size.height + 1
                val broken = (0 until l.lineCount - 1).any { i -> l.getLineEnd(i).let { e -> text[e - 1].isLetterOrDigit() && text.getOrNull(e)?.isLetterOrDigit() == true } }
                if (cut) out += "cut: $text"
                if (broken) out += "broken: $text"
                if (inControl && l.lineCount > 1 && text.length < 24 && "menunggu dicek" !in text && text !in listOf("Freelance Client", "Kopi Kenangan")) out += "wrapped: $text"
                if (l.layoutInput.style.fontSize.value * RuntimeEnvironment.getApplication().resources.configuration.fontScale < 9.5f) out += "tiny ${l.layoutInput.style.fontSize}: $text"
            }
            n.children.forEach { walk(it, inControl) }
        }
        walk(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode(), false)
        return out
    }

    private fun everythingFits() {
        seed()
        val screens = everyScreen()
        var i by mutableIntStateOf(0)
        compose.setContent {
            val ui by c.state.collectAsState()
            DompetinTheme(false) { Column(if (i >= screens.size - 1) Modifier else Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) { key(i) {
                if (i < screens.size) screens[i](ui!!)
                else DompetinShell(ui!!, AppActions({}, {}, null, null, {}, {}, ledger = c), "", initialTab = i - screens.size)
            } } }
        }
        val left = Language.entries.flatMap { l ->
            setLanguage(l)
            (0 until screens.size + 4).flatMap { n -> i = n; compose.waitForIdle(); misfits().map { "$l $it" } }
        }.toSortedSet()
        assertEquals("", left.joinToString("\n"))
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi") fun everyLabelFitsOnASmallPhone() = everythingFits()
    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.3f) fun everyLabelFitsWithLargeText() = everythingFits()
}
