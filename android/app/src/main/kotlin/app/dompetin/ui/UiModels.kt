package app.dompetin.ui

import app.dompetin.designsystem.Tone

/**
 * Presentation models. Every amount is a pre-formatted string produced by the data layer
 * (Rust `finance` + formatter); the UI never computes or formats money itself (CLAUDE.md non-negotiable).
 */
data class BadgeUi(val label: String, val tone: Tone)

data class ActivityRowUi(
    val id: String,
    val initials: String,
    val title: String,
    val badge: BadgeUi,
    val whenText: String,
    val amount: String,
    val amountTone: Tone,
    val avatarTone: Tone,
    val filter: ActivityFilter,
)

enum class ActivityFilter { All, Review, Owed, Transfer }

data class HomeUi(
    val safeToSpend: String,
    val monthDelta: String,
    val income: String,
    val spent: String,
    val totalBalance: String,
    val safeShare: Float,
    val owedToMe: String,
    val inclOwed: String,
    val activity: List<ActivityRowUi>,
    /** Net this month is ≥ 0 (arrow up) or negative (arrow down). */
    val monthUp: Boolean = true,
    /** "How it's worked out": label → preformatted amount, top to bottom. Empty hides the breakdown. */
    val safeBreakdown: List<Pair<String, String>> = emptyList(),
    /** e.g. "Rp 75.400 a day for 12 days". */
    val dailyLine: String? = null,
    /** True until the first account exists: Home shows the setup card. */
    val needsSetup: Boolean = false,
)

data class InboxItemUi(
    val id: String,
    val title: String,
    val chip: BadgeUi,
    val amount: String,
    val meta: String,
    val acceptLabel: String,
)

enum class OwedDirection { OwedToMe, IOwe }

data class OwedPersonUi(
    val id: String,
    val initial: String,
    val name: String,
    val progressLabel: String,
    val amount: String,
    val paidFraction: Float,
    val lentMeta: String,
    val direction: OwedDirection = OwedDirection.OwedToMe,
    val settled: Boolean = false,
)

data class OwedUi(
    val total: String,
    val people: List<OwedPersonUi>,
    /** null hides the "I owe" section (demo). */
    val iOweTotal: String? = null,
    val iOwe: List<OwedPersonUi> = emptyList(),
    val settled: List<OwedPersonUi> = emptyList(),
)

/** [fraction] = share of the whole (donut, percent); [barFraction] = amount relative to the largest row (bar width, as in the mockup). */
data class StatsSegmentUi(val label: String, val percent: String, val amount: String, val fraction: Float, val barFraction: Float, val tone: Tone)

enum class StatsMode(val label: String) { All("All"), Spending("Spending"), Income("Income"), Owed("Owed") }

/** One tab of the Stats breakdown. All numbers arrive preformatted from the data layer (never computed in Kotlin). */
data class BreakdownUi(
    val title: String,
    val centerLabel: String,
    val volume: String,
    val itemCount: String,
    val segments: List<StatsSegmentUi>,
    val emptyText: String,
)

data class StatsUi(
    val dailyAvg: String,
    val remainingPct: String,
    val entries: String,
    val surplus: String,
    val surplusIncome: String,
    val surplusSpent: String,
    val keptPct: String,
    val keptFraction: Float,
    val breakdowns: Map<StatsMode, BreakdownUi>,
    /** Period selector (PRD §7.4). Empty hides it. */
    val periodLabels: List<String> = emptyList(),
    val periodIndex: Int = 0,
    val surplusTitle: String = "Monthly Surplus",
    val surplusUp: Boolean = true,
    val remainingLabel: String = "Remaining",
)

data class ReviewSheetUi(
    val item: InboxItemUi,
    val categories: List<String>,
    val selectedCategory: String,
    val ownTransfer: Boolean,
    val alwaysAsk: Boolean,
)

enum class ThemeChoice { System, Light, Dark }

// ---------- Real-data forms (M3b) ----------

data class ChoiceUi(val id: String, val label: String)

enum class EntryKind(val label: String) { Expense("Expense"), Income("Income"), Transfer("Transfer"), Lent("Lent"), Borrowed("Borrowed") }

/** What the entry form holds. Amounts stay text until Rust parses them. */
data class EntryDraft(
    val kind: EntryKind = EntryKind.Expense,
    val amountText: String = "",
    val note: String = "",
    val categoryId: String? = null,
    val accountId: String? = null,
    val toAccountId: String? = null,
    val person: String = "",
    /** Set when editing an existing entry. */
    val editingId: String? = null,
)

data class EntryFormUi(
    val accounts: List<ChoiceUi>,
    val expenseCategories: List<ChoiceUi>,
    val incomeCategories: List<ChoiceUi>,
    val people: List<String>,
    val defaultAccountId: String?,
)

data class TxDetailUi(
    val id: String,
    val title: String,
    val amount: String,
    val lines: List<Pair<String, String>>,
    val draft: EntryDraft,
    /** Bill payments are undone from the bill, repayments from Owed; both can still be deleted. */
    val editable: Boolean,
)

data class AccountRowUi(val id: String, val name: String, val kind: String, val balance: String, val included: Boolean)

data class BillRowUi(val id: String, val name: String, val amount: String, val due: String, val recurring: Boolean, val overdue: Boolean)

data class SettingsUi(
    val accounts: List<AccountRowUi>,
    val bills: List<BillRowUi>,
    val reserve: String,
    val safePeriodIndex: Int,
    val lastBackup: String = "Not backed up yet",
    /** Name of the chosen backup folder, or null if none yet. */
    val backupFolder: String? = null,
    val autoBackup: Boolean = false,
    /** A backup password is saved on this phone. */
    val backupPassword: Boolean = false,
    /** The last automatic backup failed ([lastBackup] then says what to do). */
    val backupFailed: Boolean = false,
)

/** A backup in the chosen folder, for the restore list. */
data class BackupFileUi(val id: String, val title: String, val detail: String)

/** Where a backup to restore comes from: a file picked by hand, or one in the backup folder. */
sealed class BackupSource {
    class Picked(val read: suspend () -> ByteArray) : BackupSource()
    data class InFolder(val id: String) : BackupSource()
}

/** Result of reading a backup file before restoring it. */
sealed class BackupCheck {
    /** [summary] e.g. "Backup from 21 Dec 2026, 10:00 · 3 accounts · 42 entries". */
    data class Ready(val summary: String) : BackupCheck()
    data class NeedsPassword(val wrongPassword: Boolean) : BackupCheck()
    data class Failed(val message: String) : BackupCheck()
}

enum class AccountKindUi(val label: String) { Cash("Cash"), Bank("Bank"), EWallet("E-wallet"), Savings("Savings"), CreditCard("Credit card"), Other("Other") }

/**
 * Everything the real-data screens can ask for. Each call that can fail reports back through `done(error)`:
 * null = saved, otherwise a plain sentence for the form. All money decisions happen behind this interface.
 */
interface LedgerActions {
    fun prefill(text: String, done: (EntryDraft) -> Unit)
    fun save(draft: EntryDraft, done: (String?) -> Unit)
    fun delete(id: String, done: (String?) -> Unit)
    fun undoDelete(id: String)
    fun repay(person: String, direction: OwedDirection, amountText: String?, accountId: String?, done: (String?) -> Unit)
    fun addAccount(name: String, kind: AccountKindUi, balanceText: String, include: Boolean, done: (String?) -> Unit)
    fun setIncluded(id: String, include: Boolean)
    fun archiveAccount(id: String, done: (String?) -> Unit)
    fun addBill(name: String, amountText: String, dayOfMonthText: String, recurring: Boolean, done: (String?) -> Unit)
    fun payBill(id: String, accountId: String?, done: (String?) -> Unit)
    fun undoPayBill(id: String)
    fun removeBill(id: String)
    fun setReserve(text: String, done: (String?) -> Unit)
    fun setSafePeriod(index: Int)
    fun setStatsPeriod(index: Int)
    /** Backup (PRD §22, ADR 0008). [folder] is a document-tree URI from the system folder picker. */
    fun chooseBackupFolder(folder: String, done: (String?) -> Unit)
    fun setAutoBackup(on: Boolean)
    /** Saves (or with null/empty, removes) the backup password on this phone. */
    fun setBackupPassword(password: String?, done: (String?) -> Unit)
    fun backupNow(done: (String?) -> Unit)
    fun backupFiles(done: (List<BackupFileUi>) -> Unit)
    /** [password] null = use the one saved on this phone, if any. */
    fun checkBackup(source: BackupSource, password: String?, done: (BackupCheck) -> Unit)
    fun restoreBackup(source: BackupSource, password: String?, done: (String?) -> Unit)
    fun exportCsv(write: suspend (ByteArray) -> Unit, done: (String?) -> Unit)
}
