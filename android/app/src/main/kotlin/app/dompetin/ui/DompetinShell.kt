package app.dompetin.ui

import android.widget.Toast
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.slideInHorizontally
import app.dompetin.designsystem.tr
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.BottomSheet
import app.dompetin.designsystem.CircleIconButton
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.FloatingNav
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.NavItem
import app.dompetin.designsystem.ToastContent
import app.dompetin.designsystem.ToastHost
import app.dompetin.designsystem.motionSpec
import kotlinx.coroutines.delay
import java.io.IOException
import java.time.LocalDate

/** Everything the shell shows. Produced by the data layer (demo fixtures only exist in the debug source set). */
data class AppUi(
    val home: HomeUi,
    val inbox: List<InboxItemUi>,
    val owed: OwedUi,
    val stats: StatsUi,
    val reviewCategories: List<String>,
    /** Real-data parts; null/empty in the demo. */
    val settings: SettingsUi? = null,
    val form: EntryFormUi? = null,
    val details: Map<String, TxDetailUi> = emptyMap(),
    /** The real receipt queue; null in the demo (which shows [inbox]). */
    val receipts: List<ReceiptCardUi>? = null,
)

/** Events out of the UI. The data layer owns all state changes and financial effects. */
data class AppActions(
    val onAccept: (InboxItemUi) -> Unit,
    val onUndoAccept: (InboxItemUi) -> Unit,
    /** null hides Scan / Upload (no OCR in this build: no button may do nothing). */
    val onScan: (() -> Unit)?,
    val onUpload: (() -> Unit)?,
    val onPartialPay: (OwedPersonUi) -> Unit,
    val onMarkRepaid: (OwedPersonUi) -> Unit,
    /** Real ledger; when set, the add buttons / rows / Owed / Settings open the real forms. */
    val ledger: LedgerActions? = null,
    /** Real receipt queue (camera, gallery, review); null in the demo. */
    val receipts: ReceiptActions? = null,
)

private val draftSaver = listSaver<EntryDraft?, String?>(
    save = { d -> if (d == null) emptyList() else listOf(d.kind.name, d.amountText, d.note, d.categoryId, d.accountId, d.toAccountId, d.person, d.editingId, d.dateText, d.newId, d.duplicate.toString()) },
    restore = { l -> if (l.isEmpty()) null else EntryDraft(EntryKind.valueOf(l[0]!!), l[1] ?: "", l[2] ?: "", l[3], l[4], l[5], l[6] ?: "", l[7], l[8] ?: "", l[9], l[10] == "true") },
)

/** Result of an image shared into the app; a new instance (new [seq]) shows again even with the same text. */
data class SharedNotice(val seq: Int, val message: String, val openInbox: Boolean)

/** What a button on the Home screen widget opens. */
enum class QuickOpen { Scan, Expense, Income, Loan, Transfer, Bill }

/** One tap on the widget; a new instance (new [seq]) opens again even for the same button. */
data class OpenRequest(val seq: Int, val what: QuickOpen)

/** Everything the ledger sheet shows, kept together so the sheet leaves with the contents it had. */
private data class LedgerTarget(val route: String, val draft: EntryDraft?, val detail: TxDetailUi?)

private data class ToastUi(val message: String, val undo: (() -> Unit)?)

private const val SETTINGS = -1
/** Long enough for the sheet to slide away before the Home screen is touchable again. */
private const val OVERLAY_LEAVES = 280L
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
    /** Remembers the theme for the next start. */
    onTheme: (ThemeChoice) -> Unit = {},
    language: LanguageChoice = LanguageChoice.Phone,
    /** null hides the language setting (the demo is English only). */
    onLanguage: ((LanguageChoice) -> Unit)? = null,
    shared: SharedNotice? = null,
    open: OpenRequest? = null,
    /** null hides the widget settings (the demo has no widget). */
    widget: WidgetSettings? = null,
    /** Set when only the form of [open] is shown, over the phone's Home screen; called once it is closed. */
    onOverlayDone: (() -> Unit)? = null,
) {
    var theme by rememberSaveable { mutableStateOf(initialTheme) }
    val dark = when (theme) { ThemeChoice.System -> isSystemInDarkTheme(); ThemeChoice.Light -> false; ThemeChoice.Dark -> true }
    DompetinTheme(dark) {
        ShellContent(ui, actions, theme, { theme = it; onTheme(it) }, language, onLanguage, versionName, notice, initialTab, initialReviewId, shared, open, widget, onOverlayDone)
    }
}

@Composable
private fun ShellContent(ui: AppUi, actions: AppActions, theme: ThemeChoice, onTheme: (ThemeChoice) -> Unit, language: LanguageChoice, onLanguage: ((LanguageChoice) -> Unit)?, versionName: String, notice: String?, initialTab: Int, initialReviewId: String?, shared: SharedNotice?, open: OpenRequest?, widget: WidgetSettings?, onOverlayDone: (() -> Unit)?) {
    val c = DompetinTheme.colors
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.All) }
    var reviewId by rememberSaveable { mutableStateOf(initialReviewId) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var ownTransfer by rememberSaveable { mutableStateOf(false) }
    var alwaysAsk by rememberSaveable { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ToastUi?>(notice?.let { ToastUi(it, null) }) }
    // Real-data sheet route: "entry", "detail:<id>", "repay:<dir>:<full>:<person>", "account", "bill", "paybill:<id>", "reserve".
    var route by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf<EntryDraft?>(null) }
    val ledger = actions.ledger
    val form = ui.form
    fun openEntry(d: EntryDraft) {
        // A new entry gets its id now: saving twice can't post twice, and Undo knows what to take back.
        draft = if (d.editingId == null && d.newId == null) d.copy(newId = java.util.UUID.randomUUID().toString()) else d
        route = "entry"
    }
    fun closed(message: String?, undo: (() -> Unit)? = null): (String?) -> Unit = { err ->
        if (err == null) { route = null; if (message != null) toast = ToastUi(message, undo?.let { u -> { u(); toast = null } }) }
    }
    // Back closes whatever is on top. The handler registered last wins, so the two for the screens underneath come first,
    // and every sheet's own handler below them outranks them.
    BackHandler(tab != TAB_HOME) { tab = TAB_HOME }
    BackHandler(settingsOpen) { settingsOpen = false }
    BackHandler(route != null) { route = null }
    // An entry opened from history can be older than the ones the screens hold, so it is read on its own.
    var openedEntry by remember { mutableStateOf<TxDetailUi?>(null) }
    LaunchedEffect(route, ui) {
        val id = route?.takeIf { it.startsWith("detail:") }?.removePrefix("detail:")
        if (id != null && ledger != null) openedEntry = ledger.entry(id)
    }
    // History search (PRD §7.5). A new keystroke cancels the search still running.
    var historyQuery by rememberSaveable(stateSaver = historyQuerySaver) { mutableStateOf(HistoryQuery()) }
    var history by remember { mutableStateOf<HistoryUi?>(null) }
    var searchedText by remember { mutableStateOf("") }
    LaunchedEffect(historyQuery, ui, tab) {
        if (ledger == null || tab != TAB_STATS) return@LaunchedEffect
        if (historyQuery.text != searchedText) delay(120)
        searchedText = historyQuery.text
        history = ledger.history(historyQuery)
    }

    // Backup/restore flow (ADR 0008). A typed password and the picked file live only in memory (never saved state):
    // after process death the flow simply closes and nothing has changed.
    val resolver = LocalContext.current.contentResolver
    var fileSheet by remember { mutableStateOf<String?>(null) } // "password", "restore-list", "restore-pw", "restore-pw-wrong", "restore-confirm"
    var restoreSource by remember { mutableStateOf<BackupSource?>(null) }
    var restorePassword by remember { mutableStateOf<String?>(null) }
    var restoreSummary by remember { mutableStateOf("") }
    var restoreFiles by remember { mutableStateOf<List<BackupFileUi>?>(null) }
    var afterFolder by remember { mutableStateOf<String?>(null) } // what to do once a folder is chosen: "backup" or "auto"
    fun closeFileSheet() { fileSheet = null; restorePassword = null; restoreSource = null; restoreFiles = null }
    fun message(err: String?, ok: String) { toast = ToastUi(err ?: ok, null) }
    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val then = afterFolder
        afterFolder = null
        if (uri != null && ledger != null) ledger.chooseBackupFolder(uri.toString()) { err ->
            when {
                err != null -> message(err, "")
                then == "backup" -> ledger.backupNow { e -> message(e, tr("Backup saved", "Cadangan tersimpan")) }
                then == "auto" -> { ledger.setAutoBackup(true); message(null, tr("Daily backup is on", "Pencadangan harian aktif")) }
                else -> message(null, tr("Backups will be saved there", "Cadangan akan disimpan di sana"))
            }
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null && ledger != null) ledger.exportCsv({ bytes ->
            (resolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")).use { it.write(bytes) }
        }) { err -> message(err, tr("Exported. This file isn't encrypted.", "Sudah diekspor. File ini tidak dienkripsi.")) }
    }
    fun check(source: BackupSource, password: String?) {
        restoreSource = source
        ledger?.checkBackup(source, password) { result ->
            when (result) {
                is BackupCheck.Ready -> { restoreSummary = result.summary; fileSheet = "restore-confirm" }
                is BackupCheck.NeedsPassword -> fileSheet = if (result.wrongPassword) "restore-pw-wrong" else "restore-pw"
                is BackupCheck.Failed -> { closeFileSheet(); message(result.message, "") }
            }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            restorePassword = null
            check(BackupSource.Picked { (resolver.openInputStream(uri) ?: throw IOException("no stream")).use { it.readBytes() } }, null)
        }
    }
    BackHandler(fileSheet != null) { closeFileSheet() }

    // Receipts (PRD §7.2). The camera writes into an app-private cache file shared only with the camera app for that
    // one capture; its path is saved so a capture survives the app being killed while the camera is open.
    val receiptActions = actions.receipts
    val context = LocalContext.current
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    var receiptId by rememberSaveable { mutableStateOf<String?>(null) }
    var receiptReview by remember { mutableStateOf<ReceiptReviewUi?>(null) }
    // Over the Home screen nothing else shows that something is still coming, so these keep it from closing.
    var picking by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val overlay = onOverlayDone != null
    fun importDone(err: String?) { importing = false; if (overlay && err == null) return; toast = ToastUi(err ?: tr("Receipt added. Reading it now…", "Struk ditambahkan. Sedang dibaca…"), null); if (err == null) { tab = TAB_INBOX; settingsOpen = false } }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = cameraFile
        cameraFile = null
        if (path != null) {
            val file = java.io.File(path)
            if (ok && receiptActions != null) receiptActions.importReceipt({ try { file.readBytes() } finally { file.delete() } }, ::importDone, { if (overlay) receiptId = it }).also { importing = true } else file.delete()
        }
    }
    // "Any image" request: the phone offers its own choice (Gallery / Files…), and Gallery opens straight to your photos.
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        picking = false
        if (uri != null && receiptActions != null) importing = true
        if (uri != null && receiptActions != null) receiptActions.importReceipt({ (resolver.openInputStream(uri) ?: throw IOException("no stream")).use { it.readBytes() } }, ::importDone, { if (overlay) receiptId = it })
    }
    fun scan() {
        val file = runCatching { ReceiptCamera.newFile(context) }.getOrNull() ?: run { toast = ToastUi(tr("Not enough space for a photo.", "Ruang tidak cukup untuk foto."), null); return }
        cameraFile = file.absolutePath
        val launched = runCatching { takePicture.launch(ReceiptCamera.uriFor(context, file)) }.isSuccess
        if (!launched) { cameraFile = null; file.delete(); toast = ToastUi(tr("No camera app found. Choose a photo instead.", "Aplikasi kamera tidak ditemukan. Pilih foto saja."), null) }
    }
    fun upload() {
        picking = runCatching { pickImage.launch("image/*") }.isSuccess
        if (!picking) toast = ToastUi(tr("No gallery or file app found on this phone.", "Tidak ada aplikasi galeri atau file di HP ini."), null)
    }
    // A receipt shared into Dompetin from another app (screenshot → Share → Dompetin) lands here.
    LaunchedEffect(shared) {
        val s = shared ?: return@LaunchedEffect
        toast = ToastUi(s.message, null)
        if (s.openInbox) { tab = TAB_INBOX; settingsOpen = false }
    }
    // The scan button asks how: camera or gallery (like a QRIS scanner's gallery button).
    var addSheet by rememberSaveable { mutableStateOf(false) }
    BackHandler(addSheet) { addSheet = false }
    // A button on the Home screen widget: its form, on top of whatever was open.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(open) {
        val what = open?.what ?: return@LaunchedEffect
        opened = true
        reviewId = null; receiptId = null; addSheet = false; closeFileSheet()
        val kind = when (what) {
            QuickOpen.Scan -> { route = null; addSheet = true; return@LaunchedEffect }
            QuickOpen.Bill -> { route = "bill"; return@LaunchedEffect }
            QuickOpen.Expense -> EntryKind.Expense
            QuickOpen.Income -> EntryKind.Income
            QuickOpen.Loan -> EntryKind.Lent
            QuickOpen.Transfer -> EntryKind.Transfer
        }
        if (ui.home.needsSetup) route = "account"
        // The same new entry is still open, maybe half typed: it stays as it is.
        else if (route != "entry" || draft?.kind != kind || draft?.editingId != null || draft?.duplicate == true) openEntry(EntryDraft(kind = kind))
    }
    val onScan: (() -> Unit)? = if (receiptActions != null) { { addSheet = true } } else actions.onScan
    val onUpload: (() -> Unit)? = if (receiptActions != null) ::upload else actions.onUpload
    // The open receipt is re-read whenever the queue changes (e.g. it finished reading while the sheet was open).
    LaunchedEffect(receiptId, ui.receipts) {
        val id = receiptId
        if (id == null || receiptActions == null) receiptReview = null
        else receiptActions.openReceipt(id) { r -> receiptReview = r; if (r == null) receiptId = null }
    }
    BackHandler(receiptId != null) { receiptId = null }

    val reviewItem = ui.inbox.firstOrNull { it.id == reviewId }
    val sheetVisible = reviewItem != null && route == null
    BackHandler(sheetVisible) { reviewId = null }

    LaunchedEffect(toast) {
        val t = toast ?: return@LaunchedEffect
        if (overlay) Toast.makeText(context.applicationContext, t.message, Toast.LENGTH_LONG).show() // outlives the form
        else delay(5000)
        toast = null
    }
    val overlayDone = overlay && opened && route == null && !addSheet && receiptId == null && cameraFile == null && !picking && !importing
    LaunchedEffect(overlayDone) { if (overlayDone) { delay(OVERLAY_LEAVES); onOverlayDone?.invoke() } }

    fun accept(item: InboxItemUi) {
        actions.onAccept(item)
        reviewId = null
        toast = ToastUi("Saved ${item.title} · ${item.amount}", undo = { actions.onUndoAccept(item); toast = null })
    }

    val pages = rememberSaveableStateHolder()
    Box(if (overlay) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(c.canvas)) {
        if (!overlay) Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                StoredLocallyPill()
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    onScan?.let { CircleIconButton(IconKind.Scan, tr("Scan a receipt", "Pindai struk"), it) }
                    CircleIconButton(IconKind.Settings, tr("Settings", "Pengaturan"), { settingsOpen = true })
                }
            }
            Box(Modifier.weight(1f)) {
                // The old screen goes at once and the new one comes in from the side its tab is on: two half-visible screens on
                // top of each other is both unreadable and twice the drawing. Each screen keeps its scroll position and state.
                val fade = motionSpec<Float>(200)
                val move = motionSpec<IntOffset>(300)
                val shift = with(LocalDensity.current) { 28.dp.roundToPx() }
                AnimatedContent(
                    if (settingsOpen) SETTINGS else tab,
                    transitionSpec = {
                        val fromRight = targetState == SETTINGS || (initialState != SETTINGS && targetState > initialState)
                        ((slideInHorizontally(move) { if (fromRight) shift else -shift } + fadeIn(fade)) togetherWith ExitTransition.None).apply { targetContentZIndex = 1f } using null
                    },
                    label = "screen",
                ) { page -> pages.SaveableStateProvider(page) {
                    Column(Modifier.fillMaxSize().background(c.canvas).imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 116.dp)) {
                        when (page) {
                            SETTINGS -> SettingsScreen(theme, onTheme, versionName, { settingsOpen = false }, ui.settings, ledger?.let { l ->
                                SettingsActions(
                                    onAddAccount = { route = "account" },
                                    onIncluded = { a, inc -> l.setIncluded(a.id, inc) },
                                    onArchive = { a -> l.archiveAccount(a.id) { err -> toast = ToastUi(err ?: tr("Archived ${a.name}", "${a.name} diarsipkan"), null) } },
                                    onAddBill = { route = "bill" },
                                    onPayBill = { b -> route = "paybill:${b.id}" },
                                    onRemoveBill = { b -> l.removeBill(b.id); toast = ToastUi(tr("Removed ${b.name}", "${b.name} dihapus"), null) },
                                    onReserve = { route = "reserve" },
                                    onSafePeriod = l::setSafePeriod,
                                    onBackup = {
                                        if (ui.settings?.backupFolder == null) { afterFolder = "backup"; chooseFolder.launch(null) }
                                        else l.backupNow { err -> message(err, tr("Backup saved", "Cadangan tersimpan")) }
                                    },
                                    onRestore = {
                                        if (ui.settings?.backupFolder == null) openBackup.launch(arrayOf("*/*"))
                                        else { restoreFiles = null; fileSheet = "restore-list"; l.backupFiles { restoreFiles = it } }
                                    },
                                    onChooseFolder = { afterFolder = null; chooseFolder.launch(null) },
                                    onAutoBackup = { on ->
                                        if (on && ui.settings?.backupFolder == null) { afterFolder = "auto"; chooseFolder.launch(null) }
                                        else l.setAutoBackup(on)
                                    },
                                    onPassword = { fileSheet = "password" },
                                    onRemoveBookmark = { b -> l.removeBookmark(b.id) { err -> toast = if (err != null) ToastUi(err, null) else ToastUi(tr("Bookmark removed", "Tanda dihapus")) { l.undoRemoveBookmark(b.id); toast = null } } },
                                    onExportCsv = { saveCsv.launch("dompetin-entries-${LocalDate.now()}.csv") },
                                )
                            }, language, onLanguage, widget)
                            TAB_HOME -> HomeScreen(
                                ui.home, filter, { filter = it }, onAdd = if (ledger != null) { k -> openEntry(EntryDraft(kind = k)) } else null,
                                onRow = if (ledger != null) { row -> if (ui.details.containsKey(row.id)) route = "detail:${row.id}" } else null,
                                onSetup = if (ledger != null) { { route = "account" } } else null,
                                onSeeAll = if (ledger != null) { { historyQuery = HistoryQuery(open = true); tab = TAB_STATS } } else null,
                                receipts = ui.receipts?.size ?: 0, onReceipts = { tab = TAB_INBOX },
                                onAddBill = if (ledger != null) { { route = "bill" } } else null,
                            )
                            TAB_INBOX -> if (receiptActions != null && ui.receipts != null) ReceiptInboxScreen(
                                ui.receipts,
                                onOpen = { receiptId = it.id },
                                onQuickAccept = { card ->
                                    receiptActions.quickAcceptReceipt(card.id) { err ->
                                        toast = if (err != null) ToastUi(err, null)
                                        else ToastUi((card.title + (card.amount?.let { " · $it" } ?: "")).let { tr("Saved $it", "$it tersimpan") }) { receiptActions.undoAcceptReceipt(card.id); toast = null }
                                    }
                                },
                                onScan = ::scan, onUpload = ::upload,
                            ) else InboxScreen(ui.inbox, onReview = { reviewId = it.id; category = null; ownTransfer = false; alwaysAsk = it.chip.label == "Always Ask" }, onAccept = ::accept, onUpload = onUpload)
                            TAB_OWED -> if (ledger != null) OwedScreen(
                                ui.owed,
                                onPartial = { p -> route = "repay:${p.direction.name}:part:${p.id}" },
                                onMarkAll = { p -> route = "repay:${p.direction.name}:full:${p.id}" },
                                onAdd = { if (ui.home.needsSetup) route = "account" else openEntry(EntryDraft(kind = EntryKind.Lent)) },
                                onForgive = { p -> route = "forgive:${p.direction.name}:${p.id}" },
                            ) else OwedScreen(ui.owed, actions.onPartialPay, actions.onMarkRepaid)
                            else -> StatsScreen(
                                ui.stats, onPeriod = ledger?.let { it::setStatsPeriod },
                                history = history, query = if (ledger != null) historyQuery else null, onQuery = { historyQuery = it },
                                onOpen = { row -> route = "detail:${row.id}" },
                            )
                        }
                    }
                } }
            }
        }

        if (!overlay) Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToastHost(toast?.let { t -> ToastContent(t.message, if (t.undo != null) tr("Undo", "Batalkan") else null) { t.undo?.invoke() } })
            FloatingNav(
                listOf(NavItem(tr("Home", "Beranda"), IconKind.Home), NavItem(tr("Receipts", "Struk"), IconKind.Inbox, badge = ui.receipts?.size ?: ui.inbox.size), NavItem(tr("Loans", "Utang"), IconKind.Users), NavItem(tr("Stats", "Statistik"), IconKind.Chart)),
                selectedIndex = tab,
                onSelect = { tab = it; settingsOpen = false },
            )
        }

        BottomSheet(reviewItem.takeIf { sheetVisible }, onDismiss = { reviewId = null }) { item ->
            run {
                ReviewSheetContent(
                    ReviewSheetUi(item, ui.reviewCategories, category ?: ui.reviewCategories.first(), ownTransfer, alwaysAsk),
                    onCategory = { category = it }, onOwnTransfer = { ownTransfer = it }, onAlwaysAsk = { alwaysAsk = it },
                    onLater = { reviewId = null }, onAccept = { accept(item) },
                )
            }
        }

        // An older entry is read first, then its sheet opens with everything in it.
        val detail = route?.takeIf { it.startsWith("detail:") }?.removePrefix("detail:")?.let { id -> openedEntry?.takeIf { it.id == id } ?: ui.details[id] }
        val sheet = route?.takeIf { !it.startsWith("detail:") || detail != null }?.let { LedgerTarget(it, draft, detail) }
        if (ledger != null) BottomSheet(sheet, onDismiss = { route = null }) { t ->
            key(t.route, t.draft?.newId) { LedgerSheet(t.route, ui, ledger, t.draft, t.detail, onClose = { route = null }, openEntry = ::openEntry, closed = ::closed, showToast = { m, u -> toast = ToastUi(m, u?.let { f -> { f(); toast = null } }) }) }
        }

        if (receiptActions != null) BottomSheet(Unit.takeIf { addSheet }, onDismiss = { addSheet = false }) {
            AddReceiptSheet(
                onCamera = { addSheet = false; scan() },
                onGallery = { addSheet = false; upload() },
            )
        }

        if (receiptActions != null) BottomSheet(receiptReview.takeIf { receiptId != null }, onDismiss = { receiptId = null }) { r ->
            key(r.id) {
                ReceiptReviewSheet(
                    r, onClose = { receiptId = null },
                    onAccept = { draft, report ->
                        receiptActions.acceptReceipt(r.id, draft) { err ->
                            report(err)
                            if (err == null) {
                                receiptId = null
                                // Only a purchase or income is named after its text; a transfer or loan would show the wrong name.
                                val shop = draft.merchant.trim().takeIf { draft.kind == ReceiptKind.Spending || draft.kind == ReceiptKind.Income }.orEmpty()
                                val name = shop.ifEmpty { tr("receipt", "struk") }
                                toast = ToastUi(tr("Saved $name", "$name tersimpan")) { receiptActions.undoAcceptReceipt(r.id); toast = null }
                            }
                        }
                    },
                    onDiscard = { receiptActions.discardReceipt(r.id) { err -> if (err == null) receiptId = null; toast = ToastUi(err ?: tr("Receipt discarded", "Struk dibuang"), null) } },
                    onRetry = { receiptActions.retryReceipt(r.id) },
                )
            }
        }

        if (ledger != null) BottomSheet(fileSheet, onDismiss = ::closeFileSheet) { file ->
            key(file) {
                when (file) {
                    "password" -> BackupPasswordSheet(ui.settings?.backupPassword == true, ::closeFileSheet) { pw, report ->
                        ledger.setBackupPassword(pw) { err ->
                            report(err)
                            if (err == null) { closeFileSheet(); message(null, if (pw == null) tr("Password turned off", "Kata sandi dimatikan") else tr("Password saved", "Kata sandi tersimpan")) }
                        }
                    }
                    "restore-list" -> RestoreListSheet(restoreFiles, ::closeFileSheet, onPick = { f -> restorePassword = null; check(BackupSource.InFolder(f.id), null) }) {
                        fileSheet = null
                        openBackup.launch(arrayOf("*/*"))
                    }
                    "restore-pw", "restore-pw-wrong" -> RestorePasswordSheet(file == "restore-pw-wrong", ::closeFileSheet) { pw ->
                        restorePassword = pw
                        restoreSource?.let { check(it, pw) } ?: closeFileSheet()
                    }
                    "restore-confirm" -> RestoreConfirmSheet(restoreSummary, ::closeFileSheet) { report ->
                        val source = restoreSource
                        if (source == null) closeFileSheet() else ledger.restoreBackup(source, restorePassword) { err ->
                            report(err)
                            if (err == null) { closeFileSheet(); toast = ToastUi(tr("Restored", "Sudah dipulihkan"), null) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerSheet(
    route: String,
    ui: AppUi,
    ledger: LedgerActions,
    draft: EntryDraft?,
    detail: TxDetailUi?,
    onClose: () -> Unit,
    openEntry: (EntryDraft) -> Unit,
    closed: (String?, (() -> Unit)?) -> (String?) -> Unit,
    showToast: (String, (() -> Unit)?) -> Unit,
) {
    val form = ui.form ?: return
    val parts = route.split(":", limit = 4)
    when (parts[0]) {
        "entry" -> if (draft == null || (draft.editingId == null && !draft.duplicate)) AddSheet(form, draft ?: EntryDraft(), onClose, ledger) { d, picked, report ->
            ledger.add(d, picked) { err ->
                report(err)
                closed(d.person.ifBlank { d.note }.trim().replaceFirstChar { it.uppercase() }.let { tr("Saved $it", if (it.isEmpty()) "Tersimpan" else "$it tersimpan").trim() }, d.newId?.let { id -> { ledger.undoSave(listOf(id)) } })(err)
            }
        } else EntrySheet(form, draft, onClose) { d, report ->
            ledger.save(d) { err ->
                report(err)
                val undo = d.newId?.takeIf { d.editingId == null }?.let { id -> { ledger.undoSave(listOf(id)) } }
                closed(when { d.editingId != null -> tr("Changes saved", "Perubahan tersimpan"); d.duplicate -> tr("Duplicated", "Sudah diduplikat"); else -> tr("Saved", "Tersimpan") }, undo)(err)
            }
        }
        "detail" -> {
            if (detail == null) return
            DetailSheet(detail, onClose, onEdit = { openEntry(detail.draft) }, onDelete = {
                ledger.delete(detail.id) { err ->
                    if (err == null) { onClose(); showToast(tr("Deleted ${detail.title}", "${detail.title} dihapus")) { ledger.undoDelete(detail.id) } } else showToast(err, null)
                }
            }, onDuplicate = {
                openEntry(detail.draft.copy(editingId = null, dateText = "", newId = java.util.UUID.randomUUID().toString(), duplicate = true))
            }, onBookmark = {
                val mark = detail.bookmarkId
                if (mark == null) ledger.bookmark(detail.id) { err -> if (err == null) onClose(); showToast(err ?: tr("Bookmarked. Pick it when you add a new entry.", "Ditandai. Pilih saat kamu menambah catatan baru."), null) }
                else ledger.removeBookmark(mark) { err ->
                    if (err == null) { onClose(); showToast(tr("Bookmark removed", "Tanda dihapus")) { ledger.undoRemoveBookmark(mark) } } else showToast(err, null)
                }
            })
        }
        "repay" -> {
            val dir = OwedDirection.valueOf(parts[1])
            val full = parts[2] == "full"
            val list = if (dir == OwedDirection.OwedToMe) ui.owed.people else ui.owed.iOwe
            val person = remember { list.firstOrNull { it.id == parts.getOrNull(3) } } ?: return // stays as it was when opened, also once settled
            RepaySheet(person, full, form.accounts, form.defaultAccountId, onClose) { amount, account, report ->
                ledger.repay(person.name, dir, amount, account) { err -> report(err); closed(tr("Repayment saved", "Pembayaran tersimpan"), null)(err) }
            }
        }
        "forgive" -> {
            val dir = OwedDirection.valueOf(parts[1])
            val list = if (dir == OwedDirection.OwedToMe) ui.owed.people else ui.owed.iOwe
            val person = remember { list.firstOrNull { it.id == route.split(":", limit = 3).getOrNull(2) } } ?: return // stays as it was when opened, also once settled
            val id = rememberSaveable { java.util.UUID.randomUUID().toString() }
            ForgiveSheet(person, onClose) { amount, report ->
                ledger.forgive(person.name, dir, amount, id) { err ->
                    report(err)
                    closed(if (dir == OwedDirection.OwedToMe) tr("Forgave ${person.name}", "Utang ${person.name} diikhlaskan") else tr("Debt to ${person.name} forgiven", "Utang ke ${person.name} diikhlaskan")) { ledger.undoSave(listOf(id)) }(err)
                }
            }
        }
        "account" -> AccountSheet(ui.home.needsSetup, onClose) { name, kind, bal, inc, report ->
            ledger.addAccount(name, kind, bal, inc) { err -> report(err); closed(tr("Added $name", "$name ditambahkan"), null)(err) }
        }
        "bill" -> BillSheet(onClose) { name, amount, day, monthly, report ->
            ledger.addBill(name, amount, day, monthly) { err -> report(err); closed(tr("Added $name", "$name ditambahkan"), null)(err) }
        }
        "paybill" -> {
            val bill = remember { ui.settings?.bills?.firstOrNull { it.id == parts.getOrNull(1) } } ?: return // stays as it was when opened, also once paid
            PayBillSheet(bill, form.accounts, form.defaultAccountId, onClose) { account, report ->
                ledger.payBill(bill.id, account) { err -> report(err); closed(tr("Paid ${bill.name}", "${bill.name} dibayar")) { ledger.undoPayBill(bill.id) }(err) }
            }
        }
        "reserve" -> ReserveSheet(ui.settings?.reserve ?: "", onClose) { text, report ->
            ledger.setReserve(text) { err -> report(err); closed(tr("Savings updated", "Jumlah disisihkan diperbarui"), null)(err) }
        }
    }
}
