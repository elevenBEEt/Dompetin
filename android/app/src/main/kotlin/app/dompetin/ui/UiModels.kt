package app.dompetin.ui

import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.tr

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

enum class ActivityFilter { All, Spending, Income, Owed, Transfer }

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
    /** Money in or out was logged this month; without any, the net isn't shown as a gain. */
    val monthActive: Boolean = true,
    /** Someone owes the user something; hides the "Owed to me" lines otherwise. */
    val hasOwed: Boolean = true,
    /** Why the big number is lower than the balance, e.g. "Rp 210.000 set aside for bills"; null when nothing is. */
    val setAside: String? = null,
    /** No bill was ever added, so the big number may promise too much. */
    val noBills: Boolean = false,
    /** More is due than there is: [safeToSpend] is then the amount missing. */
    val short: Boolean = false,
    /** The last seven days, today last (Home screen widget). */
    val week: List<DaySpendUi> = emptyList(),
    /** "Spent today Rp 35.000". */
    val todayLine: String = "",
)

/** One day's spending: [share] of the biggest day, 0 when nothing was spent; [spoken] is for TalkBack. */
data class DaySpendUi(val letter: String, val share: Float, val spoken: String)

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

enum class StatsMode(private val en: String, private val id: String) {
    All("All", "Semua"), Spending("Expenses", "Keluar"), Income("Income", "Masuk"), Owed("Loans", "Utang");

    val label get() = tr(en, id)
}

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
    /** Income and spending are equal (usually both zero): neither good nor bad news. */
    val surplusFlat: Boolean = false,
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

enum class EntryKind(private val en: String, private val id: String) {
    Expense("Expense", "Keluar"), Income("Income", "Masuk"), Transfer("Transfer", "Transfer"), Lent("Lent", "Pinjamkan"), Borrowed("Borrowed", "Pinjam");

    val label get() = tr(en, id)
}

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
    /** "dd/mm/yyyy"; empty = now (or, when editing, unchanged). */
    val dateText: String = "",
    /** Set for a duplicate: the id the new entry will get, so saving twice can't post twice and Undo knows it. */
    val newId: String? = null,
    /** Opened with Duplicate (only changes what the form says). */
    val duplicate: Boolean = false,
)

/** A saved entry to use again (PRD §14). */
data class BookmarkUi(val id: String, val label: String, val draft: EntryDraft)

/** Something logged before, offered as a button when adding. Its category and account come back when it's used again. */
data class QuickLabelUi(
    val label: String,
    val income: Boolean,
    /** Logged lately. Others are only found by typing. */
    val recent: Boolean,
)

/** [categoryId] and [accountId] to start with for a name; null = nothing known. */
data class NameDefaults(val categoryId: String? = null, val accountId: String? = null)

/** An amount as it will be saved, e.g. "Rp 25.000". */
data class AmountUi(val text: String, val warning: String? = null)

data class EntryFormUi(
    val accounts: List<ChoiceUi>,
    val expenseCategories: List<ChoiceUi>,
    val incomeCategories: List<ChoiceUi>,
    val people: List<String>,
    val defaultAccountId: String?,
    val bookmarks: List<BookmarkUi> = emptyList(),
    val labels: List<QuickLabelUi> = emptyList(),
    /** Yesterday as the form's date text. */
    val yesterday: String = "",
)

data class TxDetailUi(
    val id: String,
    val title: String,
    val amount: String,
    val lines: List<Pair<String, String>>,
    val draft: EntryDraft,
    /** Bill payments are undone from the bill, repayments from Owed; both can still be deleted. */
    val editable: Boolean,
    /** Can be duplicated and bookmarked (everything except repayments, which belong to one debt). */
    val repeatable: Boolean = false,
    /** Set when this entry is bookmarked. */
    val bookmarkId: String? = null,
)

// ---------- History (PRD §7.5; mockup Stats drawer) ----------

enum class HistoryType(private val en: String, private val id: String) {
    Expense("Expense", "Pengeluaran"), Income("Income", "Pemasukan"), Transfer("Transfer", "Transfer"),
    Lent("Lent", "Dipinjamkan"), Borrowed("Borrowed", "Aku pinjam"), Repayment("Repayment", "Pelunasan"),
    Forgiven("Forgiven", "Diikhlaskan");

    val label get() = tr(en, id)
}

/** [Period] follows the period chosen at the top of Stats. */
enum class HistoryRange { AllTime, Period, Custom }

data class HistoryQuery(
    val open: Boolean = false,
    val filtersOpen: Boolean = false,
    val mode: StatsMode = StatsMode.All,
    val text: String = "",
    val type: HistoryType? = null,
    val categoryId: String? = null,
    val accountId: String? = null,
    val range: HistoryRange = HistoryRange.AllTime,
    val fromText: String = "",
    val toText: String = "",
    val minText: String = "",
    val maxText: String = "",
    val bookmarked: Boolean = false,
    val limit: Int = FIRST,
) {
    val filterCount: Int
        get() = listOf(type != null && mode == StatsMode.All, categoryId != null, accountId != null, range != HistoryRange.AllTime, minText.isNotBlank() || maxText.isNotBlank(), bookmarked).count { it }

    fun cleared() = HistoryQuery(open = open, filtersOpen = filtersOpen, mode = mode, text = text)

    companion object {
        const val FIRST = 5
        const val MORE = 20
    }
}

data class HistoryRowUi(val id: String, val title: String, val badge: BadgeUi, val meta: String, val amount: String, val amountTone: Tone)

data class HistoryDayUi(val label: String, val rows: List<HistoryRowUi>)

data class HistoryUi(
    /** All matches, not just the ones in [days]. */
    val total: Int,
    val moneyIn: String,
    val moneyOut: String,
    val net: String,
    val netUp: Boolean,
    val days: List<HistoryDayUi>,
    val left: Int,
    val periodLabel: String,
    /** For the filters; includes archived accounts, whose entries are still history. */
    val accounts: List<ChoiceUi>,
    val categories: List<ChoiceUi>,
    /** A filter that can't be used as typed (an unfinished date, say): shown instead of rows. */
    val problem: String? = null,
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
    val bookmarks: List<BookmarkUi> = emptyList(),
    /** Set when receipt photos are missing on this phone: what to do about it. */
    val photosMissing: String? = null,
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

enum class AccountKindUi(private val en: String, private val id: String) {
    Cash("Cash", "Tunai"), Bank("Bank", "Bank"), EWallet("E-wallet", "E-wallet"), Savings("Savings", "Tabungan"),
    CreditCard("Credit card", "Kartu kredit"), Other("Other", "Lainnya");

    val label get() = tr(en, id)
}

/**
 * Everything the real-data screens can ask for. Each call that can fail reports back through `done(error)`:
 * null = saved, otherwise a plain sentence for the form. All money decisions happen behind this interface.
 */
interface LedgerActions {
    /** What to fill in for a name: its category and account from last time, else what the user's rules or its words suggest. */
    suspend fun defaultsFor(kind: EntryKind, name: String): NameDefaults
    /** Saves a new entry; saving the same draft twice posts it once. [accountPicked]: the account becomes the usual one. */
    fun add(draft: EntryDraft, accountPicked: Boolean, done: (String?) -> Unit)
    /** The amount as it will be saved, with a warning when it looks like the zeros were left out; null if it can't be read yet. */
    suspend fun readAmount(text: String): AmountUi?
    fun undoSave(ids: List<String>)
    fun save(draft: EntryDraft, done: (String?) -> Unit)
    fun delete(id: String, done: (String?) -> Unit)
    fun undoDelete(id: String)
    /** Any entry, however old (null = gone). */
    suspend fun entry(id: String): TxDetailUi?
    suspend fun history(query: HistoryQuery): HistoryUi
    fun bookmark(entryId: String, done: (String?) -> Unit)
    fun removeBookmark(id: String, done: (String?) -> Unit)
    fun undoRemoveBookmark(id: String)
    fun repay(person: String, direction: OwedDirection, amountText: String?, accountId: String?, done: (String?) -> Unit)
    /** Lets go of (part of) a debt: no money moves. [amountText] null = all that is left. [id] is the entry's, for Undo; the same one is saved once. */
    fun forgive(person: String, direction: OwedDirection, amountText: String?, id: String, done: (String?) -> Unit)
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

// ---------- Receipts (PRD §7.2, §20) ----------

enum class ReceiptState { Waiting, Reading, Review, Failed }

/** One receipt in the Inbox queue. [imagePath] null = the image isn't on this phone (restored from a backup). */
data class ReceiptCardUi(
    val id: String,
    val title: String,
    /** Preformatted, or null when no amount was read. */
    val amount: String?,
    val meta: String,
    val state: ReceiptState,
    val badge: BadgeUi,
    val imagePath: String?,
    /** True when the card may offer a one-tap Accept: amount and merchant read with confidence, no warnings. */
    val quickAccept: Boolean,
)

/** One reviewed field: the text to edit and whether it needs a look ("Check this"). */
data class ReceiptFieldUi(val text: String, val check: Boolean)

data class ReceiptReviewUi(
    val id: String,
    val imagePath: String?,
    val state: ReceiptState,
    val merchant: ReceiptFieldUi,
    /** Whole rupiah as digits ("25000"), empty when OCR found none. */
    val amount: ReceiptFieldUi,
    /** "dd/mm/yyyy"; empty when no date could be read for sure. */
    /** The day it was scanned (phone's clock), dd/mm/yyyy. */
    val date: String,
    /** The date printed on the receipt when it was read clearly and is another day; offered, never applied by itself. */
    val printedDate: String? = null,
    val categoryId: String?,
    /** The suggested category first, then the rest. */
    val categories: List<ChoiceUi>,
    val accounts: List<ChoiceUi>,
    val accountId: String?,
    /** Plain sentences: what to check and why. */
    val warnings: List<String>,
    /** Set when this may already be recorded (same photo, or an entry with the same amount and date). */
    val duplicate: String?,
    /** The text as read, one row per line (for checking against the photo). */
    val ocrRows: List<String>,
    /** Set when reading failed; the receipt can still be typed in by hand. */
    val failure: String?,
    /** Set when the receipt shows money moving (a transfer, income…) rather than a purchase. */
    val movement: MovementUi? = null,
    val incomeCategories: List<ChoiceUi> = emptyList(),
    /** People with an open loan either way: who a repayment can be from or to. */
    val owedToMe: List<String> = emptyList(),
    val iOwe: List<String> = emptyList(),
)

/** Suggestions for a money movement. [fee] is digits or empty; the accounts are those the proof names, if any. */
data class MovementUi(val moneyIn: Boolean, val fee: String, val accountId: String?, val otherAccountId: String?)

/** What a receipt records; [moneyIn] is the side of the screen it is listed on. */
enum class ReceiptKind(val moneyIn: Boolean, private val en: String, private val id: String) {
    Spending(false, "Spending", "Pengeluaran"),
    OwnOut(false, "To my own account", "Ke rekeningku sendiri"),
    Lent(false, "I lent it", "Aku pinjamkan"),
    PayBack(false, "Paying back a debt", "Bayar utang"),
    Income(true, "Income", "Pemasukan"),
    OwnIn(true, "From my own account", "Dari rekeningku sendiri"),
    PaidBack(true, "Paid back to me", "Utangnya dibayar ke aku"),
    Borrowed(true, "I borrowed it", "Aku pinjam");

    val label get() = tr(en, id)
}

/** What the user confirms. Amount stays text until Rust parses it. */
data class ReceiptDraft(
    val merchant: String,
    val amountText: String,
    val dateText: String,
    val categoryId: String?,
    /** The user's account: paid from for money out, received in for money in. */
    val accountId: String?,
    /** Null until the user says what a money movement was. */
    val kind: ReceiptKind? = ReceiptKind.Spending,
    /** The other side of a move between own accounts. */
    val otherAccountId: String? = null,
    /** Who, for a loan or a repayment. */
    val person: String = "",
    /** A transfer fee, saved as its own expense. Money out only. */
    val feeText: String = "",
)

/** Receipt queue actions. All money decisions and posting happen behind this interface. */
interface ReceiptActions {
    /** Stores the image, then reads it in the background. [done] gets an error sentence, or null once it's queued. */
    fun importReceipt(read: suspend () -> ByteArray, done: (String?) -> Unit, /** Its id, just before [done]. */ added: (String) -> Unit = {})
    fun openReceipt(id: String, done: (ReceiptReviewUi?) -> Unit)
    fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit)
    /** One-tap accept from the Inbox card with the suggested values. */
    fun quickAcceptReceipt(id: String, done: (String?) -> Unit)
    fun undoAcceptReceipt(id: String)
    fun discardReceipt(id: String, done: (String?) -> Unit)
    fun retryReceipt(id: String)
}
