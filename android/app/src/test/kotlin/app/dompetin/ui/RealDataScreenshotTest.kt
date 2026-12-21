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
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
}
