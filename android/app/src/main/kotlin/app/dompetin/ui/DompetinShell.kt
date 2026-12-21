package app.dompetin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.BottomSheet
import app.dompetin.designsystem.CircleIconButton
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.FloatingNav
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.NavItem
import app.dompetin.designsystem.UndoToast
import app.dompetin.designsystem.motionSpec
import kotlinx.coroutines.delay

/** Everything the shell shows. Produced by the data layer (demo fixtures only exist in the debug source set). */
data class AppUi(
    val home: HomeUi,
    val inbox: List<InboxItemUi>,
    val owed: OwedUi,
    val stats: StatsUi,
    val reviewCategories: List<String>,
)

/** Events out of the UI. The data layer owns all state changes and financial effects. */
data class AppActions(
    val onAccept: (InboxItemUi) -> Unit,
    val onUndoAccept: (InboxItemUi) -> Unit,
    val onQuickAdd: (String) -> Unit,
    val onScan: () -> Unit,
    val onUpload: () -> Unit,
    val onPartialPay: (OwedPersonUi) -> Unit,
    val onMarkRepaid: (OwedPersonUi) -> Unit,
)

private data class ToastUi(val message: String, val undo: (() -> Unit)?)

private const val TAB_HOME = 0
private const val TAB_INBOX = 1
private const val TAB_OWED = 2
private const val TAB_STATS = 3

@Composable
fun DompetinShell(
    ui: AppUi,
    actions: AppActions,
    versionName: String,
    notice: String? = null,
    initialTab: Int = 0,
    initialReviewId: String? = null,
    initialTheme: ThemeChoice = ThemeChoice.System,
) {
    var theme by rememberSaveable { mutableStateOf(initialTheme) }
    val dark = when (theme) { ThemeChoice.System -> isSystemInDarkTheme(); ThemeChoice.Light -> false; ThemeChoice.Dark -> true }
    DompetinTheme(dark) {
        ShellContent(ui, actions, theme, { theme = it }, versionName, notice, initialTab, initialReviewId)
    }
}

@Composable
private fun ShellContent(ui: AppUi, actions: AppActions, theme: ThemeChoice, onTheme: (ThemeChoice) -> Unit, versionName: String, notice: String?, initialTab: Int, initialReviewId: String?) {
    val c = DompetinTheme.colors
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.All) }
    var quick by rememberSaveable { mutableStateOf("") }
    var reviewId by rememberSaveable { mutableStateOf(initialReviewId) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var ownTransfer by rememberSaveable { mutableStateOf(false) }
    var alwaysAsk by rememberSaveable { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ToastUi?>(notice?.let { ToastUi(it, null) }) }

    val reviewItem = ui.inbox.firstOrNull { it.id == reviewId }
    val sheetVisible = reviewItem != null
    BackHandler(sheetVisible) { reviewId = null }
    BackHandler(settingsOpen && !sheetVisible) { settingsOpen = false }
    BackHandler(tab != TAB_HOME && !settingsOpen && !sheetVisible) { tab = TAB_HOME }

    LaunchedEffect(toast) { if (toast != null) { delay(5000); toast = null } }

    fun accept(item: InboxItemUi) {
        actions.onAccept(item)
        reviewId = null
        toast = ToastUi("Saved ${item.title} · ${item.amount}", undo = { actions.onUndoAccept(item); toast = null })
    }

    Box(Modifier.fillMaxSize().background(c.canvas)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                StoredLocallyPill()
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    CircleIconButton(IconKind.Scan, "Scan a receipt", actions.onScan)
                    CircleIconButton(IconKind.Settings, "Settings", { settingsOpen = true })
                }
            }
            Box(Modifier.weight(1f)) {
                Crossfade(if (settingsOpen) -1 else tab, animationSpec = motionSpec(200), label = "screen") { page ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 116.dp)) {
                        when (page) {
                            -1 -> SettingsScreen(theme, onTheme, versionName) { settingsOpen = false }
                            TAB_HOME -> HomeScreen(ui.home, filter, { filter = it }, quick, { quick = it }, { actions.onQuickAdd(quick); quick = "" })
                            TAB_INBOX -> InboxScreen(ui.inbox, onReview = { reviewId = it.id; category = null; ownTransfer = false; alwaysAsk = it.chip.label == "Always Ask" }, onAccept = ::accept, onUpload = actions.onUpload)
                            TAB_OWED -> OwedScreen(ui.owed, actions.onPartialPay, actions.onMarkRepaid)
                            else -> StatsScreen(ui.stats)
                        }
                    }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            toast?.let { UndoToast(it.message, if (it.undo != null) "Undo" else null, { it.undo?.invoke() }) }
            FloatingNav(
                listOf(NavItem("Home", IconKind.Home), NavItem("Inbox", IconKind.Inbox, badge = ui.inbox.size), NavItem("Owed", IconKind.Users), NavItem("Stats", IconKind.Chart)),
                selectedIndex = tab,
                onSelect = { tab = it; settingsOpen = false },
            )
        }

        BottomSheet(sheetVisible, onDismiss = { reviewId = null }) {
            reviewItem?.let { item ->
                ReviewSheetContent(
                    ReviewSheetUi(item, ui.reviewCategories, category ?: ui.reviewCategories.first(), ownTransfer, alwaysAsk),
                    onCategory = { category = it }, onOwnTransfer = { ownTransfer = it }, onAlwaysAsk = { alwaysAsk = it },
                    onLater = { reviewId = null }, onAccept = { accept(item) },
                )
            }
        }
    }
}
