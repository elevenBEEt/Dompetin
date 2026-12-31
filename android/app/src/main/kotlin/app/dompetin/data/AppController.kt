package app.dompetin.data

import app.dompetin.database.AccountEntity
import app.dompetin.bridge.MoneyMovement
import app.dompetin.ui.ReceiptKind
import app.dompetin.ui.MovementUi
import app.dompetin.designsystem.AppLanguage
import app.dompetin.designsystem.Language
import app.dompetin.designsystem.tr
import app.dompetin.ui.presetName
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.Dashboard
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.IouBalance
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.SafeToSpend
import app.dompetin.bridge.Period
import app.dompetin.bridge.PeriodKind
import app.dompetin.bridge.QuickProblem
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.isForgiven
import app.dompetin.bridge.TxStatus
import app.dompetin.bridge.nativeengine.EngineException
import app.dompetin.database.BackupException
import app.dompetin.database.BackupFormat
import app.dompetin.database.BookmarkEntity
import app.dompetin.database.HistoryFilter
import app.dompetin.database.PhotoVault
import app.dompetin.database.BackupStore
import app.dompetin.database.CsvExport
import app.dompetin.database.LedgerRepository
import app.dompetin.database.NewAccount
import app.dompetin.database.TransactionEntity
import app.dompetin.database.TransactionInput
import app.dompetin.designsystem.Tone
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.AccountRowUi
import app.dompetin.ui.ActivityFilter
import app.dompetin.ui.ActivityRowUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.BackupCheck
import app.dompetin.ui.BackupFileUi
import app.dompetin.ui.BackupSource
import app.dompetin.ui.BadgeUi
import app.dompetin.ui.BillRowUi
import app.dompetin.ui.BookmarkUi
import app.dompetin.ui.BreakdownUi
import app.dompetin.ui.HistoryDayUi
import app.dompetin.ui.HistoryQuery
import app.dompetin.ui.HistoryRange
import app.dompetin.ui.HistoryRowUi
import app.dompetin.ui.HistoryType
import app.dompetin.ui.HistoryUi
import app.dompetin.ui.ChoiceUi
import app.dompetin.ui.DaySpendUi
import app.dompetin.ui.EntryDraft
import app.dompetin.ui.EntryFormUi
import app.dompetin.ui.EntryKind
import app.dompetin.ui.HomeUi
import app.dompetin.ui.AmountUi
import app.dompetin.ui.LedgerActions
import app.dompetin.ui.NameDefaults
import app.dompetin.ui.OwedDirection
import app.dompetin.ui.OwedPersonUi
import app.dompetin.ui.OwedUi
import app.dompetin.ui.SettingsUi
import app.dompetin.ui.StatsMode
import app.dompetin.ui.StatsSegmentUi
import app.dompetin.ui.StatsUi
import app.dompetin.ui.TxDetailUi
import app.dompetin.bridge.Confidence
import app.dompetin.bridge.ReceiptWarning
import app.dompetin.database.ReceiptDuplicates
import app.dompetin.database.ReceiptEntity
import app.dompetin.database.ReceiptRepository
import app.dompetin.database.ReceiptStatus
import app.dompetin.ui.QuickLabelUi
import app.dompetin.ui.ReceiptActions
import app.dompetin.ui.ReceiptCardUi
import app.dompetin.ui.ReceiptDraft
import app.dompetin.ui.ReceiptFieldUi
import app.dompetin.ui.ReceiptReviewUi
import app.dompetin.ui.ReceiptState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** A sentence the user sees as-is (input problems found before the engine is asked). */
class UserError(message: String) : Exception(message)

/** Names not logged for this long are no longer offered by themselves; typing still finds them. */
private const val RECENT_LABEL_DAYS = 90

/**
 * Turns the ledger into screen models and screen events into repository calls. Every amount shown is formatted
 * by Rust and every number (totals, ratios, averages) comes from Rust; Kotlin only compares signs, picks labels and
 * formats dates. Never logs amounts or notes.
 */
class AppController(
    private val repo: LedgerRepository,
    private val engine: DompetinEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val backups: BackupStore? = null,
    private val place: BackupPlace? = null,
    private val receipts: ReceiptRepository? = null,
    private val receiptFiles: ReceiptFiles? = null,
    private val ocr: ReceiptOcr? = null,
    private val background: CoroutineDispatcher = Dispatchers.Default,
) : LedgerActions, ReceiptActions {
    private val _state = MutableStateFlow<AppUi?>(null)
    val state: StateFlow<AppUi?> = _state
    /** Serialises every read-modify-refresh; actions start undispatched so they queue in call order. */
    private val mutex = Mutex()
    private var statsIndex = 1 // This month
    private var lastDashboard: Dashboard? = null
    private val zero = Money.idr(0)

    fun start() = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        mutex.withLock {
            runCatching { repo.seedCategories() }
            receipts?.let { r ->
                runCatching { r.resetInterrupted() }
                runCatching { tidyPhotos(r) }
            }
            refresh()
        }
        processReceipts()
        bringBackPhotos()
    }

    fun refreshAsync() = scope.launch(start = CoroutineStart.UNDISPATCHED) { mutex.withLock { refresh() } }

    private fun run(done: (String?) -> Unit, block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val err = mutex.withLock {
                val e = try { block(); null } catch (t: Throwable) { if (t is kotlinx.coroutines.CancellationException) throw t; message(t) }
                runCatching { refresh() }
                e
            }
            done(err)
        }
    }

    // ---------- formatting helpers ----------

    private fun fmt(m: Money) = engine.format(m)
    private fun compact(m: Money) = engine.formatCompact(m, indonesian = AppLanguage.current == Language.Indonesian)
    private fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate()
    /** Month and day names, and their order, in the app's language. */
    private fun dates(en: String, id: String = en) =
        if (AppLanguage.current == Language.Indonesian) DateTimeFormatter.ofPattern(id, INDONESIAN) else DateTimeFormatter.ofPattern(en, Locale.ENGLISH)
    private val monthDay get() = dates("MMM d", "d MMM")
    private val monthDayYear get() = dates("MMM d, yyyy", "d MMM yyyy")
    /** The year is shown unless it is this year, so an old receipt never looks recent. */
    private fun dateText(d: LocalDate) = d.format(if (d.year == localDate(clock()).year) monthDay else monthDayYear)
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val fullDate get() = dates("d MMM yyyy, HH:mm")

    private fun whenText(ms: Long): String {
        val d = localDate(ms)
        val today = localDate(clock())
        val t = Instant.ofEpochMilli(ms).atZone(zone()).format(time)
        return when (d) {
            today -> tr("Today, $t", "Hari ini, $t")
            today.minusDays(1) -> tr("Yesterday, $t", "Kemarin, $t")
            else -> dateText(d)
        }
    }

    private fun dayText(day: Long): String {
        val today = repo.today()
        return when (day) {
            today -> tr("Today", "Hari ini")
            today - 1 -> tr("Yesterday", "Kemarin")
            else -> dateText(LocalDate.ofEpochDay(day))
        }
    }

    /** tr("Today", "Hari ini") inside a sentence. Month names keep their capital. */
    private fun String.lowerToday() = if (this == tr("Today", "Hari ini") || this == tr("Yesterday", "Kemarin")) lowercase(Locale.ENGLISH) else this

    private fun initials(title: String): String {
        val words = title.split(' ', '-', '_').filter { it.isNotBlank() }
        val s = when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}"
            words.size == 1 -> words[0].take(1)
            else -> "?"
        }
        return s.uppercase(Locale.ENGLISH)
    }

    private fun kindLabel(k: TxKind) = when (k) {
        TxKind.Expense -> tr("Expense", "Pengeluaran")
        TxKind.Income -> tr("Income", "Pemasukan")
        TxKind.Transfer -> tr("Transfer", "Transfer")
        TxKind.MoneyLent -> tr("Lent", "Dipinjamkan")
        TxKind.MoneyBorrowed -> tr("Borrowed", "Aku pinjam")
        TxKind.IouRepaymentReceived -> tr("Paid me back", "Dibayar ke aku")
        TxKind.IouRepaymentPaid -> tr("I paid back", "Aku bayar utang")
        TxKind.Refund -> tr("Refund", "Pengembalian")
        TxKind.BalanceAdjustment -> tr("Adjustment", "Penyesuaian")
        TxKind.LoanForgiven -> tr("I forgave", "Aku ikhlaskan")
        TxKind.DebtForgiven -> tr("Forgave me", "Diikhlaskan ke aku")
    }

    private fun accountKindLabel(k: String) = when (k) {
        AccountKind.Cash.name -> tr("Cash", "Tunai")
        AccountKind.Bank.name -> tr("Bank", "Bank")
        AccountKind.EWallet.name -> tr("E-wallet", "E-wallet")
        AccountKind.Savings.name -> tr("Savings", "Tabungan")
        AccountKind.CreditCard.name -> tr("Credit card", "Kartu kredit")
        else -> tr("Other", "Lainnya")
    }

    // ---------- building the screens ----------

    private suspend fun refresh() {
        val d = repo.dashboard()
        lastDashboard = d
        val accounts = repo.accounts().filter { !it.archived }
        val accountNames = repo.accounts().associate { it.id to it.name }
        val balances = d.balances.associate { it.accountId to it.balance }
        val cats = repo.categories().sortedBy { presetName(it.name) }
        val catNames = cats.associate { it.id to presetName(it.name) }
        val recent = repo.recent(60)
        val saved = repo.bookmarks()
        val marks = saved.associate { it.sourceTransactionId to it.id }

        val rows = recent.map { row(it, catNames, accountNames) }
        val details = recent.associate { it.id to detail(it, catNames, accountNames, marks) }
        val bookmarks = saved.mapNotNull { bookmark(it, accountNames, accounts.map { a -> a.id }.toSet(), catNames) }

        val net = d.monthReport.net
        val netUp = net.minor >= 0
        val s = d.safe
        val short = s.safe.minor < 0
        val days = repo.spentByDay(7)
        val safeText = fmt(if (short) engine.subtract(zero, s.safe) else s.safe)
        val home = HomeUi(
            safeToSpend = safeText,
            short = short,
            setAside = setAside(s),
            noBills = repo.bills().isEmpty(),
            monthDelta = fmt(if (netUp) net else engine.subtract(zero, net)),
            income = fmt(d.monthReport.income),
            spent = fmt(d.monthReport.spent),
            totalBalance = fmt(d.totalBalance),
            safeShare = d.safeSharePermille / 1000f,
            owedToMe = fmt(d.owedToMe),
            inclOwed = fmt(d.inclOwed),
            activity = rows,
            monthUp = netUp,
            safeBreakdown = if (accounts.isEmpty()) emptyList() else listOf(
                tr("Money in counted accounts", "Di rekening yang dihitung") to s.available, tr("Bills due this period", "Tagihan periode ini") to s.reservedBills,
                tr("Money you owe", "Utang kamu") to s.reservedDebts, tr("Savings set aside", "Tabungan yang disisihkan") to s.savingsReserve, (if (short) tr("Short by", "Kurang") else tr("You can spend", "Bisa dipakai")) to s.safe,
            ).mapIndexedNotNull { i, (label, m) ->
                if (i == 4) return@mapIndexedNotNull label to safeText
                // Nothing to subtract, nothing to read.
                if (i in 1..3) (if (m.minor == 0L) null else label to "−${fmt(m)}") else label to fmt(m)
            },
            dailyLine = if (accounts.isEmpty() || short) null else when (s.remainingDays) {
                1L -> tr("${fmt(s.daily)} for today", "${fmt(s.daily)} untuk hari ini")
                else -> tr("${fmt(s.daily)} a day for ${s.remainingDays} days", "${fmt(s.daily)} per hari selama ${s.remainingDays} hari")
            },
            needsSetup = accounts.isEmpty(),
            monthActive = d.monthReport.income.minor != 0L || d.monthReport.spent.minor != 0L,
            hasOwed = d.owedToMe.minor != 0L,
            week = week(days),
            todayLine = if (days.last().minor > 0) tr("Spent today ${fmt(days.last())}", "Keluar hari ini ${fmt(days.last())}") else tr("Nothing spent today", "Belum ada pengeluaran hari ini"),
        )

        suspend fun person(b: IouBalance, direction: OwedDirection): OwedPersonUi {
            val toMe = direction == OwedDirection.OwedToMe
            val (loan, paid, forgiven, left) = if (toMe) listOf(b.lent, b.repaidToMe, b.forgivenByMe, b.owedToMe) else listOf(b.borrowed, b.repaidByMe, b.forgivenToMe, b.iOwe)
            return OwedPersonUi(
                b.counterparty, initials(b.counterparty).take(1), b.counterparty,
                when {
                    paid.minor == 0L && forgiven.minor == 0L -> tr("Nothing paid back yet", "Belum dibayar")
                    paid.minor == 0L -> tr("Forgiven ${fmt(forgiven)} of ${fmt(loan)}", "Diikhlaskan ${fmt(forgiven)} dari ${fmt(loan)}")
                    else -> (if (toMe) tr("Paid ${fmt(paid)} of ${fmt(loan)}", "Dibayar ${fmt(paid)} dari ${fmt(loan)}") else tr("Repaid ${fmt(paid)} of ${fmt(loan)}", "Dibayar ${fmt(paid)} dari ${fmt(loan)}")) +
                        if (forgiven.minor == 0L) "" else tr(", ${fmt(forgiven)} forgiven", ", ${fmt(forgiven)} diikhlaskan")
                },
                fmt(left), engine.ratioPermille(engine.subtract(loan, left), loan) / 1000f,
                tr("Last entry ${dayText(b.lastDay).lowerToday()}", "Terakhir dicatat ${dayText(b.lastDay).lowerToday()}"), direction,
            )
        }
        val owedToMe = d.iou.filter { it.owedToMe.minor > 0 }.map { person(it, OwedDirection.OwedToMe) }
        val iOwe = d.iou.filter { it.iOwe.minor > 0 }.map { person(it, OwedDirection.IOwe) }
        val settled = d.iou.filter { it.owedToMe.minor == 0L && it.iOwe.minor == 0L }.map { b ->
            val forgiven = engine.add(b.forgivenByMe, b.forgivenToMe)
            val label = when {
                forgiven.minor == 0L -> tr("Paid back", "Lunas")
                b.repaidToMe.minor == 0L && b.repaidByMe.minor == 0L -> tr("Forgiven ${fmt(forgiven)}", "Diikhlaskan ${fmt(forgiven)}")
                else -> tr("Paid back, ${fmt(forgiven)} forgiven", "Dibayar, ${fmt(forgiven)} diikhlaskan")
            }
            OwedPersonUi(b.counterparty, initials(b.counterparty).take(1), b.counterparty, label, fmt(zero), 1f, tr("Last entry ${dayText(b.lastDay).lowerToday()}", "Terakhir dicatat ${dayText(b.lastDay).lowerToday()}"), settled = true)
        }
        val owed = OwedUi(fmt(d.owedToMe), owedToMe, fmt(d.iOwe), iOwe, settled)

        val bills = repo.bills().filter { it.paidTransactionId == null }.map { b ->
            val overdue = b.dueDay < repo.today()
            BillRowUi(
                b.id, b.name, fmt(Money(b.amountMinor, b.currencyCode, b.currencyScale)),
                (if (overdue) tr("Overdue since ", "Lewat jatuh tempo sejak ") else tr("Due ", "Jatuh tempo ")) + dateText(LocalDate.ofEpochDay(b.dueDay)) + (if (b.recurring) tr(", monthly", ", tiap bulan") else ""),
                b.recurring, overdue,
            )
        }
        val settings = SettingsUi(
            accounts = accounts.map { a ->
                AccountRowUi(a.id, a.name, accountKindLabel(a.type), fmt(balances[a.id] ?: Money(a.openingBalanceMinor, a.currencyCode, a.currencyScale)), a.includeInSafeToSpend)
            },
            bills = bills,
            reserve = fmt(repo.savingsReserve()),
            safePeriodIndex = repo.safePeriod().ordinal,
            lastBackup = photoNote ?: when {
                place?.autoFailed == true -> tr("The last automatic backup failed. Choose the folder again or tap Back up now.", "Pencadangan otomatis terakhir gagal. Pilih ulang foldernya atau ketuk Cadangkan sekarang.")
                else -> repo.setting(BackupStore.LAST_BACKUP_KEY)?.toLongOrNull()?.let { tr("Last backup: ${localDateTime(it)}", "Cadangan terakhir: ${localDateTime(it)}") } ?: tr("Not backed up yet", "Belum pernah dicadangkan")
            },
            backupFolder = place?.folderName,
            autoBackup = place?.auto == true,
            backupPassword = place?.password != null,
            backupFailed = place?.autoFailed == true,
            bookmarks = bookmarks,
            photosMissing = if (photoNote == null) missingPhotos() else null,
        )

        val defaultAccount = repo.setting(LedgerRepository.KEY_DEFAULT_ACCOUNT)?.takeIf { id -> accounts.any { it.id == id } }
            ?: accounts.firstOrNull { it.includeInSafeToSpend }?.id ?: accounts.firstOrNull()?.id
        val form = EntryFormUi(
            accounts = accounts.map { ChoiceUi(it.id, it.name) },
            expenseCategories = cats.filter { it.transactionType == "Expense" }.map { ChoiceUi(it.id, presetName(it.name)) },
            incomeCategories = cats.filter { it.transactionType == "Income" }.map { ChoiceUi(it.id, presetName(it.name)) },
            people = repo.people(),
            defaultAccountId = defaultAccount,
            bookmarks = bookmarks,
            labels = (clock() - RECENT_LABEL_DAYS * 86_400_000L).let { since -> repo.labels(since).map { QuickLabelUi(it.label.trim(), it.type == TxKind.Income.name, it.lastLogged >= since) } },
            yesterday = localDate(clock()).minusDays(1).format(dayFormat),
        )

        val cards = receipts?.let { receiptCards(it, catNames, defaultAccount) }
        _state.value = AppUi(home, emptyList(), owed, stats(d), emptyList(), settings, form, details, receipts = cards)
    }

    private suspend fun week(days: List<Money>): List<DaySpendUi> {
        val most = days.maxBy { it.minor }
        val first = repo.today() - days.lastIndex
        val names = tr("M,T,W,T,F,S,S", "S,S,R,K,J,S,M").split(",")
        return days.mapIndexed { i, m ->
            // A refund can make a day negative: nothing was spent then.
            DaySpendUi(names[LocalDate.ofEpochDay(first + i).dayOfWeek.ordinal], if (m.minor <= 0) 0f else engine.ratioPermille(m, most) / 1000f, "${dayText(first + i)} ${fmt(m)}")
        }
    }

    private fun row(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>): ActivityRowUi {
        val k = TxKind.valueOf(t.type)
        val title = title(t, k, accounts)
        val (amountTone, avatarTone) = tones(k)
        val badge = when (k) {
            TxKind.MoneyLent -> BadgeUi(tr("Lent", "Dipinjamkan"), Tone.Owed)
            TxKind.MoneyBorrowed -> BadgeUi(tr("Borrowed", "Aku pinjam"), Tone.Review)
            TxKind.Transfer -> BadgeUi(tr("Transfer", "Transfer"), Tone.Transfer)
            else -> BadgeUi(t.categoryId?.let { cats[it] } ?: kindLabel(k), if (k == TxKind.Income) Tone.Safe else Tone.Neutral)
        }
        val filter = when (k) {
            TxKind.MoneyLent, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid, TxKind.LoanForgiven, TxKind.DebtForgiven -> ActivityFilter.Owed
            TxKind.Transfer -> ActivityFilter.Transfer
            TxKind.Expense -> ActivityFilter.Spending
            TxKind.Income, TxKind.Refund -> ActivityFilter.Income
            TxKind.BalanceAdjustment -> ActivityFilter.All
        }
        return ActivityRowUi(t.id, initials(title), title, badge, whenText(t.transactionDate), signed(Money(t.amountMinor, t.currencyCode, t.currencyScale), k), amountTone, avatarTone, filter)
    }

    /** Amount and avatar colours. Ordinary spending is plain text: red is kept for things that need attention. */
    private fun tones(k: TxKind): Pair<Tone, Tone> = when (k) {
        TxKind.Expense -> Tone.Neutral to Tone.Neutral
        TxKind.Income, TxKind.Refund -> Tone.Safe to Tone.Safe
        TxKind.Transfer -> Tone.Transfer to Tone.Transfer
        TxKind.MoneyLent, TxKind.IouRepaymentReceived, TxKind.LoanForgiven -> Tone.Owed to Tone.Owed
        TxKind.MoneyBorrowed, TxKind.IouRepaymentPaid, TxKind.DebtForgiven -> Tone.Review to Tone.Review
        TxKind.BalanceAdjustment -> Tone.Neutral to Tone.Neutral
    }

    /** "−Rp 25.000" / "+Rp 25.000": which way the money went. Moving it between your own accounts or forgiving it has no sign. */
    private fun signed(m: Money, k: TxKind) = when (k) {
        TxKind.Expense, TxKind.MoneyLent, TxKind.IouRepaymentPaid -> "−${fmt(m)}"
        TxKind.Income, TxKind.Refund, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived -> "+${fmt(m)}"
        TxKind.Transfer, TxKind.BalanceAdjustment, TxKind.LoanForgiven, TxKind.DebtForgiven -> fmt(m)
    }

    private fun title(t: TransactionEntity, k: TxKind, accounts: Map<String, String>): String =
        title(t.merchant, t.description, t.counterparty, t.destinationAccountId, k, accounts)

    private fun title(merchant: String?, description: String?, person: String?, toAccount: String?, k: TxKind, accounts: Map<String, String>): String =
        merchant?.takeIf { it.isNotBlank() } ?: description?.takeIf { it.isNotBlank() } ?: person
            ?: if (k == TxKind.Transfer) (accounts[toAccount] ?: tr("account", "rekening")).let { tr("To $it", "Ke $it") } else kindLabel(k)

    /** The kinds the entry form can make; null for repayments, refunds and corrections. */
    private fun entryKind(k: TxKind) = when (k) {
        TxKind.Expense -> EntryKind.Expense
        TxKind.Income -> EntryKind.Income
        TxKind.Transfer -> EntryKind.Transfer
        TxKind.MoneyLent -> EntryKind.Lent
        TxKind.MoneyBorrowed -> EntryKind.Borrowed
        else -> null
    }

    /** An account or category that has been archived since is left for the user to choose again. */
    private fun bookmark(b: app.dompetin.database.Bookmark, accountNames: Map<String, String>, open: Set<String>, cats: Map<String, String>): BookmarkUi? {
        val t = b.template
        val k = runCatching { TxKind.valueOf(t.type) }.getOrNull() ?: return null
        val kind = entryKind(k) ?: return null
        val name = title(t.merchant, null, t.counterparty, t.destinationAccountId, k, accountNames)
        return BookmarkUi(
            b.id, "$name · ${fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale))}",
            EntryDraft(
                kind, t.amountMinor.toString(), t.merchant.orEmpty(), t.categoryId?.takeIf { it in cats },
                t.accountId.takeIf { it in open }, t.destinationAccountId?.takeIf { it in open }, t.counterparty.orEmpty(),
            ),
        )
    }

    private fun detail(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>, marks: Map<String, String>): TxDetailUi {
        val k = TxKind.valueOf(t.type)
        val lines = buildList {
            add(tr("Type", "Jenis") to kindLabel(k))
            add(tr("Date", "Tanggal") to Instant.ofEpochMilli(t.transactionDate).atZone(zone()).format(fullDate))
            if (!k.isForgiven) add(tr("Account", "Rekening") to (accounts[t.accountId] ?: "—") + (t.destinationAccountId?.let { " → ${accounts[it] ?: "—"}" } ?: ""))
            t.categoryId?.let { cats[it] }?.let { add(tr("Category", "Kategori") to it) }
            t.counterparty?.let { add(tr("Person", "Orang") to it) }
        }
        val entryKind = entryKind(k)
        val draft = EntryDraft(
            entryKind ?: EntryKind.Expense, t.amountMinor.toString(), t.merchant ?: "", t.categoryId,
            t.accountId, t.destinationAccountId, t.counterparty ?: "", t.id,
            dateText = localDate(t.transactionDate).format(dayFormat),
        )
        return TxDetailUi(t.id, title(t, k, accounts), fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale)), lines, draft,
            editable = entryKind != null && !t.idempotencyKey.startsWith("bill:"), repeatable = entryKind != null, bookmarkId = marks[t.id])
    }

    // ---------- history (PRD §7.5) ----------

    override suspend fun entry(id: String): TxDetailUi? {
        val t = repo.transaction(id)?.takeIf { it.status == TxStatus.Posted.name } ?: return null
        return detail(t, repo.categories().associate { it.id to presetName(it.name) }, repo.accounts().associate { it.id to it.name }, repo.bookmarks().associate { it.sourceTransactionId to it.id })
    }

    /** Runs off the main thread and can be cancelled by the next keystroke. Matching words is all Kotlin does; totals come from Rust. */
    override suspend fun history(query: HistoryQuery): HistoryUi = withContext(background) {
        val all = repo.accounts()
        val accounts = all.associate { it.id to it.name }
        val categories = repo.categories().sortedBy { presetName(it.name) }
        val cats = categories.associate { it.id to presetName(it.name) }
        val periodLabel = periodLabels[statsIndex]
        val accountChoices = all.map { ChoiceUi(it.id, if (it.archived) tr("${it.name} (archived)", "${it.name} (diarsipkan)") else it.name) }
        val categoryChoices = when (query.mode) {
            StatsMode.All -> categories
            StatsMode.Spending -> categories.filter { it.transactionType == "Expense" }
            StatsMode.Income -> categories.filter { it.transactionType == "Income" }
            StatsMode.Owed -> emptyList()
        }.map { ChoiceUi(it.id, presetName(it.name)) }
        val filter = try { historyFilter(query) } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            return@withContext HistoryUi(0, fmt(zero), fmt(zero), fmt(zero), true, emptyList(), 0, periodLabel, accountChoices, categoryChoices, message(t))
        }
        val words = query.text.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val found = repo.history(filter) { t ->
            words.isEmpty() || run {
                val k = TxKind.valueOf(t.type)
                val hay = listOfNotNull(t.merchant, t.description, t.counterparty, t.categoryId?.let { cats[it] }, accounts[t.accountId], t.destinationAccountId?.let { accounts[it] }, kindLabel(k))
                    .joinToString("\n").lowercase(Locale.ROOT)
                words.all { it in hay }
            }
        }
        val shown = found.entries.take(query.limit)
        val net = found.totals.net
        HistoryUi(
            total = found.entries.size,
            moneyIn = fmt(found.totals.moneyIn),
            moneyOut = fmt(found.totals.moneyOut),
            net = fmt(if (net.minor >= 0) net else engine.subtract(zero, net)),
            netUp = net.minor >= 0,
            days = shown.groupBy { localDate(it.transactionDate) }.map { (day, txs) -> HistoryDayUi(dayHeader(day), txs.map { historyRow(it, cats, accounts) }) },
            left = found.entries.size - shown.size,
            periodLabel = periodLabel,
            accounts = accountChoices,
            categories = categoryChoices,
        )
    }

    private fun historyRow(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>): HistoryRowUi {
        val r = row(t, cats, accounts)
        val account = if (TxKind.valueOf(t.type).isForgiven) "" else accounts[t.accountId].orEmpty() + (t.destinationAccountId?.let { " → ${accounts[it].orEmpty()}" } ?: "")
        return HistoryRowUi(r.id, r.title, r.badge, account, r.amount, r.amountTone)
    }

    private val headerSameYear get() = dates("EEE d MMM", "EEE, d MMM")
    private val headerOtherYear get() = dates("EEE d MMM yyyy", "EEE, d MMM yyyy")

    private fun dayHeader(d: LocalDate): String {
        val today = localDate(clock())
        return when (d) {
            today -> tr("Today", "Hari ini")
            today.minusDays(1) -> tr("Yesterday", "Kemarin")
            else -> d.format(if (d.year == today.year) headerSameYear else headerOtherYear)
        }
    }

    private fun kindsOf(mode: StatsMode): Set<TxKind> = when (mode) {
        StatsMode.All -> TxKind.entries.toSet()
        StatsMode.Spending -> setOf(TxKind.Expense, TxKind.Refund)
        StatsMode.Income -> setOf(TxKind.Income)
        StatsMode.Owed -> setOf(TxKind.MoneyLent, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid, TxKind.LoanForgiven, TxKind.DebtForgiven)
    }

    private suspend fun historyFilter(q: HistoryQuery): HistoryFilter {
        val kinds = when (q.mode) {
            StatsMode.Spending, StatsMode.Income, StatsMode.Owed -> kindsOf(q.mode)
            StatsMode.All -> when (q.type) {
                null -> kindsOf(q.mode)
                HistoryType.Expense -> setOf(TxKind.Expense)
                HistoryType.Income -> setOf(TxKind.Income)
                HistoryType.Transfer -> setOf(TxKind.Transfer)
                HistoryType.Lent -> setOf(TxKind.MoneyLent)
                HistoryType.Borrowed -> setOf(TxKind.MoneyBorrowed)
                HistoryType.Repayment -> setOf(TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid)
                HistoryType.Forgiven -> setOf(TxKind.LoanForgiven, TxKind.DebtForgiven)
            }
        }
        val (from, to) = when (q.range) {
            HistoryRange.Period -> statsPeriod(statsIndex, repo.today()).let { it.startDay to it.endDay }
            HistoryRange.AllTime -> null to null
            HistoryRange.Custom -> parseDay(q.fromText) to parseDay(q.toText)
        }
        if (from != null && to != null && from > to) throw UserError(tr("The first date is after the last one.", "Tanggal awal lebih akhir dari tanggal akhir."))
        val min = q.minText.takeIf { it.isNotBlank() }?.let { amountOrZero(it) }
        val max = q.maxText.takeIf { it.isNotBlank() }?.let { amountOrZero(it) }
        if (min != null && max != null && min.minor > max.minor) throw UserError(tr("The lowest amount is above the highest.", "Jumlah terkecil lebih besar dari jumlah terbesar."))
        return HistoryFilter(kinds, from, to, q.accountId, q.categoryId, min, max, q.bookmarked)
    }

    // ---------- bookmarks (PRD §14) ----------

    override fun bookmark(entryId: String, done: (String?) -> Unit) = run(done) { repo.bookmark(entryId) }

    /** The last bookmarks removed, for Undo. */
    private val removedBookmarks = mutableMapOf<String, BookmarkEntity>()

    override fun removeBookmark(id: String, done: (String?) -> Unit) = run(done) {
        removedBookmarks[id] = repo.removeBookmark(id) ?: throw UserError(tr("That bookmark was already removed.", "Tanda itu sudah dihapus."))
    }

    override fun undoRemoveBookmark(id: String) = run({}) { removedBookmarks.remove(id)?.let { repo.restoreBookmark(it) } }

    private val periodLabels get() = listOf(tr("This week", "Minggu ini"), tr("This month", "Bulan ini"), tr("Last month", "Bulan lalu"), tr("This year", "Tahun ini"))

    private fun statsPeriod(i: Int, today: Long): Period = when (i) {
        0 -> engine.period(PeriodKind.Week, today)
        1 -> engine.period(PeriodKind.Month, today)
        2 -> engine.period(PeriodKind.Month, engine.period(PeriodKind.Month, today).startDay - 1)
        else -> LocalDate.ofEpochDay(today).year.let { y -> Period(engine.dayFromDate(y, 1, 1), engine.dayFromDate(y, 12, 31)) }
    }

    /** "Rp 260.000 set aside for bills and debts": only what is really there is named. */
    private suspend fun setAside(s: SafeToSpend): String? {
        val parts = listOf(s.reservedBills to tr("bills", "tagihan"), s.reservedDebts to tr("debts", "utang"), s.savingsReserve to tr("savings", "tabungan")).filter { it.first.minor > 0 }
        if (parts.isEmpty()) return null
        val names = parts.map { it.second }
        val and = tr(" and ", " dan ")
        val what = if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + and + names.last()
        val total = fmt(sum(parts.map { it.first }))
        return tr("$total set aside for $what", "$total disisihkan untuk $what")
    }

    private suspend fun sum(xs: List<Money>): Money = xs.fold(zero) { a, b -> engine.add(a, b) }

    private suspend fun breakdown(title: String, center: String, items: List<Pair<String, Money>>, entries: Int, empty: String, own: List<Tone>? = null): BreakdownUi {
        // Colours go by what a row is, so one that is missing doesn't change the others.
        val palette = own ?: listOf(Tone.Safe, Tone.Owed, Tone.Review, Tone.Transfer, Tone.Error, Tone.Neutral)
        val nonZero = items.mapIndexed { i, (label, m) -> Triple(label, m, palette[i % palette.size]) }.filter { it.second.minor > 0 }
        val shares = engine.shares(nonZero.map { it.second })
        val segs = nonZero.zip(shares).map { (item, sh) ->
            StatsSegmentUi(item.first, "${sh.percent}%", fmt(item.second), sh.percent / 100f, sh.barPermille / 1000f, item.third)
        }
        return BreakdownUi(title, center, compact(sum(nonZero.map { it.second })), if (entries == 1) tr("1 entry", "1 catatan") else tr("$entries entries", "$entries catatan"), segs, empty)
    }

    private suspend fun stats(d: Dashboard): StatsUi {
        val today = repo.today()
        val p = statsPeriod(statsIndex, today)
        val r = repo.report(p)
        val kinds = repo.history(HistoryFilter(fromDay = p.startDay, toDay = p.endDay)).entries.map { TxKind.valueOf(it.type) }
        fun count(mode: StatsMode) = kindsOf(mode).let { of -> kinds.count { it in of } }
        val elapsed = (minOf(today, p.endDay) - p.startDay + 1).coerceAtLeast(1)
        val left = if (today in p.startDay..p.endDay) p.endDay - today + 1 else 0
        val up = r.net.minor >= 0
        val kept = engine.signedPercent(r.net, r.income)
        val label = periodLabels[statsIndex]
        return StatsUi(
            dailyAvg = compact(engine.dailyAverage(r.spent, elapsed)),
            remainingPct = left.toString(),
            entries = r.entries.toString(),
            surplus = fmt(if (up) r.net else engine.subtract(zero, r.net)),
            surplusIncome = fmt(r.income),
            surplusSpent = fmt(r.spent),
            keptPct = when { kept == null -> tr("No income", "Belum ada pemasukan"); kept >= 0 -> tr("$kept% left", "$kept% tersisa"); else -> tr("Overspent", "Lebih boros") },
            keptFraction = engine.ratioPermille(r.net, r.income) / 1000f,
            breakdowns = mapOf(
                StatsMode.All to breakdown(tr("Income & expenses", "Masuk & keluar"), tr("Total", "Total"), listOf(tr("Income", "Pemasukan") to r.income, tr("Expenses", "Pengeluaran") to r.spent, tr("Lent", "Dipinjamkan") to r.lent, tr("Transfers", "Transfer") to r.transferred), count(StatsMode.All), tr("No activity in this period.", "Tidak ada aktivitas di periode ini."), listOf(Tone.Safe, Tone.Review, Tone.Owed, Tone.Transfer)),
                StatsMode.Spending to breakdown(tr("Expenses by category", "Rincian pengeluaran"), tr("Total", "Total"), r.spendingByCategory.map { presetName(it.label) to it.amount }, count(StatsMode.Spending), tr("No expenses in this period.", "Tidak ada pengeluaran di periode ini.")),
                StatsMode.Income to breakdown(tr("Income by category", "Rincian pemasukan"), tr("Total", "Total"), r.incomeByCategory.map { presetName(it.label) to it.amount }, count(StatsMode.Income), tr("No income in this period.", "Tidak ada pemasukan di periode ini.")),
                StatsMode.Owed to breakdown(tr("Loans by person", "Rincian utang"), tr("Owed to me", "Dipinjam"), d.iou.map { it.counterparty to it.owedToMe }, count(StatsMode.Owed), tr("Nobody owes you right now.", "Sekarang tidak ada yang berutang ke kamu.")),
            ),
            periodLabels = periodLabels,
            periodIndex = statsIndex,
            surplusTitle = (if (up) tr("Left over ", "Sisa ") else tr("Overspent ", "Lebih boros ")) + label.lowercase(Locale.ENGLISH),
            surplusFlat = r.net.minor == 0L,
            surplusUp = up,
            remainingLabel = tr("Days left", "Sisa hari"),
        )
    }

    // ---------- events ----------

    private suspend fun amount(text: String): Money {
        if (text.isBlank()) throw UserError(tr("Enter an amount, like 25.000.", "Isi jumlahnya, misalnya 25.000."))
        return engine.parseQuickAdd(text, zero).amount
    }

    /** Balances and the reserve may be zero; entry amounts may not (Rust enforces > 0 when parsing). */
    private suspend fun amountOrZero(text: String): Money =
        if (text.isBlank() || text.trim().all { it == '0' || it == '.' || it == ',' }) zero else amount(text)

    private suspend fun amountText(text: String): String? = runCatching { fmt(amount(text)) }.getOrNull()

    override suspend fun readAmount(text: String): AmountUi? {
        val shown = amountText(text) ?: return null
        val small = engine.parseQuickEntries(text, emptyList(), zero).singleOrNull()?.problem == QuickProblem.SmallAmount
        return AmountUi(shown, if (small) tr("That's only $shown. Type the zeros too, like 25.000.", "Itu cuma $shown. Ketik juga nolnya, misalnya 25.000.") else null)
    }

    /** The user's own rule first, then last time, then a guess from the words. */
    override suspend fun defaultsFor(kind: EntryKind, name: String): NameDefaults {
        if (name.isBlank() || (kind != EntryKind.Expense && kind != EntryKind.Income)) return NameDefaults()
        val last = repo.labels(0).firstOrNull { it.label.trim().equals(name.trim(), ignoreCase = true) && it.type == kind.name }
        val categories = repo.categories().filter { it.transactionType == kind.name }
        fun named(c: String?) = categories.firstOrNull { it.name == c }?.id
        return NameDefaults(
            named(repo.suggestCategory(name)) ?: categories.firstOrNull { it.id == last?.categoryId }?.id
                ?: named(engine.parseQuickEntries(name, emptyList(), zero).singleOrNull()?.categoryHint),
            last?.accountId?.takeIf { id -> repo.accounts().any { it.id == id && !it.archived } },
        )
    }

    /** "lunch" → "Lunch"; anything already typed with a capital keeps its spelling. */
    private fun tidy(text: String, everyWord: Boolean = false): String {
        if (text != text.lowercase(Locale.ROOT)) return text
        fun up(w: String) = w.replaceFirstChar { it.titlecase(Locale.ROOT) }
        return if (everyWord) text.split(' ').joinToString(" ", transform = ::up) else up(text)
    }

    override fun add(draft: EntryDraft, accountPicked: Boolean, done: (String?) -> Unit) = run(done) {
        val who = draft.person.trim()
        // The same person, however it is typed.
        val person = repo.people().firstOrNull { it.equals(who, ignoreCase = true) } ?: tidy(who, everyWord = true)
        val input = input(draft.copy(note = tidy(draft.note.trim()), person = person), null)
        repo.post(input)
        if (accountPicked) repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, input.ledger.accountId)
    }

    override fun undoSave(ids: List<String>) = run({}) { repo.voidAll(ids) }

    override fun save(draft: EntryDraft, done: (String?) -> Unit) = run(done) {
        val old = draft.editingId?.let { repo.transaction(it) }
        val input = input(draft, old)
        if (old != null) repo.replace(old.id, input) else repo.post(input)
        repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, input.ledger.accountId)
    }

    /** Checks what a form can get wrong and turns it into an entry. The engine validates the rest when it is posted. */
    private suspend fun input(draft: EntryDraft, old: TransactionEntity?): TransactionInput {
        val money = amount(draft.amountText)
        val account = draft.accountId ?: throw UserError(tr("Choose an account.", "Pilih rekening."))
        val kind = when (draft.kind) {
            EntryKind.Expense -> TxKind.Expense
            EntryKind.Income -> TxKind.Income
            EntryKind.Transfer -> TxKind.Transfer
            EntryKind.Lent -> TxKind.MoneyLent
            EntryKind.Borrowed -> TxKind.MoneyBorrowed
        }
        val iou = kind == TxKind.MoneyLent || kind == TxKind.MoneyBorrowed
        val person = draft.person.trim()
        if (iou && person.isEmpty()) throw UserError(tr("Enter the person's name.", "Isi nama orangnya."))
        if (kind == TxKind.Transfer && draft.toAccountId == null) throw UserError(tr("Choose the account to move money to.", "Pilih rekening tujuan."))
        val id = draft.newId ?: UUID.randomUUID().toString()
        val day = day(draft.dateText)
        return TransactionInput(
            LedgerTransaction(
                id, draft.newId?.let { "copy:$it" } ?: UUID.randomUUID().toString(), kind, money, account,
                if (kind == TxKind.Transfer) draft.toAccountId else null, TxStatus.Posted,
                counterparty = if (iou) person else null,
            ),
            occurredAt = when {
                old != null && (day == null || day == repo.dayOf(old.transactionDate)) -> old.transactionDate
                day == null || day == repo.today() -> clock()
                else -> LocalDate.ofEpochDay(day).atTime(java.time.LocalTime.NOON).atZone(zone()).toInstant().toEpochMilli()
            },
            categoryId = if (kind == TxKind.Expense || kind == TxKind.Income) draft.categoryId else null,
            merchant = draft.note.trim().ifEmpty { null },
        )
    }

    override fun delete(id: String, done: (String?) -> Unit) = run(done) {
        if (!repo.void(id)) throw UserError(tr("That entry was already deleted.", "Catatan itu sudah dihapus."))
    }

    override fun undoDelete(id: String) = run({}) { repo.restore(id) }

    override fun repay(person: String, direction: OwedDirection, amountText: String?, accountId: String?, done: (String?) -> Unit) = run(done) {
        val account = accountId ?: throw UserError(tr("Choose an account.", "Pilih rekening."))
        val money = if (amountText == null) {
            val b = repo.dashboard().iou.firstOrNull { it.counterparty == person } ?: throw UserError(tr("Nothing is outstanding with $person.", "Tidak ada sisa utang dengan $person."))
            if (direction == OwedDirection.OwedToMe) b.owedToMe else b.iOwe
        } else amount(amountText)
        val kind = if (direction == OwedDirection.OwedToMe) TxKind.IouRepaymentReceived else TxKind.IouRepaymentPaid
        repo.post(
            TransactionInput(
                LedgerTransaction(UUID.randomUUID().toString(), UUID.randomUUID().toString(), kind, money, account, null, TxStatus.Posted, counterparty = person),
                occurredAt = clock(),
            ),
        )
    }

    override fun forgive(person: String, direction: OwedDirection, amountText: String?, id: String, done: (String?) -> Unit) = run(done) {
        val toMe = direction == OwedDirection.OwedToMe
        fun nothing(): Nothing = throw UserError(tr("Nothing is outstanding with $person.", "Tidak ada sisa utang dengan $person."))
        val account = repo.loanAccount(person, if (toMe) TxKind.MoneyLent else TxKind.MoneyBorrowed) ?: nothing()
        val money = if (amountText == null) {
            val b = repo.dashboard().iou.firstOrNull { it.counterparty == person } ?: nothing()
            (if (toMe) b.owedToMe else b.iOwe).also { if (it.minor <= 0) nothing() }
        } else amount(amountText)
        repo.post(
            TransactionInput(
                LedgerTransaction(id, "forgive:$id", if (toMe) TxKind.LoanForgiven else TxKind.DebtForgiven, money, account, null, TxStatus.Posted, counterparty = person),
                occurredAt = clock(),
            ),
        )
    }

    override fun addAccount(name: String, kind: AccountKindUi, balanceText: String, include: Boolean, done: (String?) -> Unit) = run(done) {
        val n = name.trim()
        if (n.isEmpty()) throw UserError(tr("Give the account a name.", "Beri nama rekeningnya."))
        val entered = amountOrZero(balanceText)
        val opening = if (kind == AccountKindUi.CreditCard) engine.subtract(zero, entered) else entered
        val id = UUID.randomUUID().toString()
        val first = repo.accounts().none { !it.archived }
        repo.createAccount(NewAccount(id, n, AccountKind.valueOf(kind.name), opening, include))
        if (first) repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, id)
    }

    override fun setIncluded(id: String, include: Boolean) = run({}) {
        val a = repo.accounts().firstOrNull { it.id == id } ?: return@run
        repo.updateAccount(id, a.name, include)
    }

    override fun archiveAccount(id: String, done: (String?) -> Unit) = run(done) {
        if (!repo.archiveAccount(id)) throw UserError(tr("That account no longer exists.", "Rekening itu sudah tidak ada."))
    }

    override fun addBill(name: String, amountText: String, dayOfMonthText: String, recurring: Boolean, done: (String?) -> Unit) = run(done) {
        val n = name.trim()
        if (n.isEmpty()) throw UserError(tr("Give the bill a name.", "Beri nama tagihannya."))
        val money = amount(amountText)
        val dom = dayOfMonthText.trim().toIntOrNull()?.takeIf { it in 1..31 } ?: throw UserError(tr("Enter a day of the month from 1 to 31.", "Isi tanggal dari 1 sampai 31."))
        val today = LocalDate.ofEpochDay(repo.today())
        val thisMonth = today.withDayOfMonth(minOf(dom, today.lengthOfMonth()))
        val due = if (!thisMonth.isBefore(today)) thisMonth else today.plusMonths(1).let { it.withDayOfMonth(minOf(dom, it.lengthOfMonth())) }
        repo.addBill(UUID.randomUUID().toString(), n, money, due.toEpochDay(), recurring)
    }

    override fun payBill(id: String, accountId: String?, done: (String?) -> Unit) = run(done) {
        val account = accountId ?: throw UserError(tr("Choose an account.", "Pilih rekening."))
        val billsCategory = repo.categories().firstOrNull { it.id == "cat-bills" }?.id
        repo.payBill(id, account, UUID.randomUUID().toString(), billsCategory)
    }

    override fun undoPayBill(id: String) = run({}) { repo.unpayBill(id) }

    override fun removeBill(id: String) = run({}) { repo.removeBill(id) }

    override fun setReserve(text: String, done: (String?) -> Unit) = run(done) {
        repo.setSavingsReserve(amountOrZero(text))
    }

    override fun setSafePeriod(index: Int) = run({}) { repo.setSafePeriod(PeriodKind.entries[index]) }

    override fun setStatsPeriod(index: Int) = run({}) { statsIndex = index.coerceIn(0, periodLabels.size - 1) }

    // ---------- backup (PRD §22, ADR 0008) ----------

    private fun localDateTime(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone()).format(fullDate)
    private fun store() = backups ?: throw UserError(tr("Backup isn't available here.", "Pencadangan tidak tersedia di sini."))
    private fun folder() = place?.takeIf { it.hasFolder } ?: throw UserError(tr("Choose a backup folder first.", "Pilih folder cadangan dulu."))
    private val fileStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.ENGLISH)

    override fun chooseBackupFolder(folder: String, done: (String?) -> Unit) = run(done) {
        val p = place ?: throw UserError(tr("Backup isn't available here.", "Pencadangan tidak tersedia di sini."))
        val first = !p.hasFolder
        try { withContext(Dispatchers.IO) { p.chooseFolder(folder) } } catch (e: SecurityException) {
            throw UserError(tr("Dompetin can't use that folder. Pick another one.", "Dompetin tidak bisa memakai folder itu. Pilih yang lain."))
        }
        if (first) p.auto = true // the point of a folder is daily backups; the switch is right there to turn off
        p.lastFingerprint = null // nothing is in this folder yet, as far as we know
        scope.launch { bringBackPhotos() }
    }

    override fun setAutoBackup(on: Boolean) = run({}) { place?.auto = on }

    override fun setBackupPassword(password: String?, done: (String?) -> Unit) = run(done) {
        val p = place ?: throw UserError(tr("Backup isn't available here.", "Pencadangan tidak tersedia di sini."))
        withContext(Dispatchers.Default) { p.setPassword(password?.takeIf { it.isNotEmpty() }) }
        p.lastFingerprint = null // the next automatic backup uses the new password even if nothing else changed
    }

    /** One backup, restore or photo transfer at a time. Separate from [mutex], so entries can be saved meanwhile. */
    private val backupLock = Mutex()
    /** Progress while photos are being copied; shown in Settings. */
    @Volatile private var photoNote: String? = null

    override fun backupNow(done: (String?) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val err = try { backupLock.withLock { backupToFolder() }; null } catch (t: Throwable) { if (t is kotlinx.coroutines.CancellationException) throw t; message(t) }
            refreshAsync().join()
            done(err)
        }
    }

    /** Called when the user leaves the app: one backup a day, only if something changed since the last one. */
    fun autoBackupIfDue() = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        backupLock.withLock {
            val p = place ?: return@withLock
            if (!p.auto || !p.hasFolder || backups == null) return@withLock
            val last = repo.setting(BackupStore.LAST_BACKUP_KEY)?.toLongOrNull()
            if (last != null && localDate(last) == localDate(clock())) return@withLock
            try {
                photoVault()
                if (withContext(Dispatchers.Default) { backups.fingerprint() } == p.lastFingerprint) return@withLock
                backupToFolder()
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                p.autoFailed = true
            }
        }
        refreshAsync().join()
    }

    private suspend fun backupToFolder() {
        val p = folder()
        val now = clock()
        val vault = photoVault()
        val made = withContext(Dispatchers.Default) { store().exportWithFingerprint(p.password) }
        val name = "${BackupPlace.PREFIX}${Instant.ofEpochMilli(now).atZone(zone()).format(fileStamp)}.${BackupFormat.FILE_EXTENSION}"
        try {
            withContext(Dispatchers.IO) {
                // Photos first: a backup file in the folder always has its photos next to it.
                backupPhotos(p, vault, made.receipts)
                p.write(name, made.bytes)
                p.list().drop(BackupPlace.KEEP).forEach { old -> runCatching { p.delete(old.id) } }
                runCatching { forgetDiscardedPhotos(p, vault, made.receipts) }
            }
        } catch (e: java.io.IOException) {
            throw UserError(tr("Couldn't save to the backup folder. Choose the folder again.", "Gagal menyimpan ke folder cadangan. Pilih ulang foldernya."))
        } catch (e: SecurityException) {
            throw UserError(tr("Couldn't save to the backup folder. Choose the folder again.", "Gagal menyimpan ke folder cadangan. Pilih ulang foldernya."))
        } catch (e: IllegalArgumentException) { // how the system reports a folder that was deleted or moved
            throw UserError(tr("Couldn't save to the backup folder. Choose the folder again.", "Gagal menyimpan ke folder cadangan. Pilih ulang foldernya."))
        } finally { photoNote = null }
        repo.putSetting(BackupStore.LAST_BACKUP_KEY, now.toString())
        p.lastFingerprint = made.fingerprint
        p.autoFailed = false
    }

    // ---------- receipt photos in the backup folder (ADR 0012) ----------

    /** The key the photos are sealed with; made once and kept with the data, so every backup carries it. */
    private suspend fun photoVault(): PhotoVault =
        PhotoVault.decode(repo.setting(PhotoVault.KEY_SETTING)) ?: PhotoVault.create().also { repo.putSetting(PhotoVault.KEY_SETTING, it.encodedKey()) }

    private fun note(text: String) {
        photoNote = text
        _state.update { s -> s?.copy(settings = s.settings?.copy(lastBackup = text, backupFailed = false, photosMissing = null)) }
    }

    /** Copies the photos the folder doesn't have yet, one at a time; a half-written one is replaced. */
    private suspend fun backupPhotos(p: BackupPlace, vault: PhotoVault, rows: List<ReceiptEntity>) {
        val files = receiptFiles ?: return
        val live = rows.filter { it.processingStatus != ReceiptStatus.Archived.name }.distinctBy { it.imageFingerprint }
        if (live.isEmpty()) return
        val have = p.photos()
        val todo = live.filter { r ->
            val size = files.size(r.localFileReference) ?: return@filter false // not on this phone
            val there = have[vault.fileName(r.imageFingerprint)]
            there == null || (there.size != null && there.size != size + PhotoVault.OVERHEAD)
        }
        todo.forEachIndexed { i, r ->
            kotlin.coroutines.coroutineContext.ensureActive()
            note(tr("Backing up receipt photos: ${i + 1} of ${todo.size}", "Mencadangkan foto struk: ${i + 1} dari ${todo.size}"))
            val photo = files.read(r.localFileReference) ?: return@forEachIndexed // discarded meanwhile
            val name = vault.fileName(r.imageFingerprint)
            have[name]?.let { p.deletePhoto(it.id) }
            p.writePhoto(name, vault.seal(photo, r.imageFingerprint))
        }
    }

    /** A discarded receipt's photo leaves the folder once every backup still there was made after the discard. */
    private fun forgetDiscardedPhotos(p: BackupPlace, vault: PhotoVault, rows: List<ReceiptEntity>) {
        val (gone, live) = rows.partition { it.processingStatus == ReceiptStatus.Archived.name }
        if (gone.isEmpty()) return
        val stamp = p.list().lastOrNull()?.name?.removePrefix(BackupPlace.PREFIX)?.removeSuffix(".${BackupFormat.FILE_EXTENSION}") ?: return
        val oldest = java.time.LocalDateTime.parse(stamp, fileStamp).atZone(zone()).toInstant().toEpochMilli()
        val inUse = live.map { it.imageFingerprint }.toSet()
        val have = p.photos()
        // The same photo can belong to several receipts: the last discard counts.
        gone.groupBy { it.imageFingerprint }.forEach { (print, receipts) ->
            if (print !in inUse && receipts.all { it.updatedAt < oldest }) have[vault.fileName(print)]?.let { p.deletePhoto(it.id) }
        }
    }

    /** Fetches photos this phone doesn't have (after a restore, or once the folder is chosen). Missing ones stay missing. */
    private suspend fun bringBackPhotos() {
        val p = place?.takeIf { it.hasFolder } ?: return
        val r = receipts ?: return
        val files = receiptFiles ?: return
        var found = false
        backupLock.withLock {
            try {
                withContext(Dispatchers.IO) {
                    val missing = r.withPhoto().filter { files.path(it.localFileReference) == null }
                    if (missing.isEmpty()) return@withContext
                    val vault = PhotoVault.decode(repo.setting(PhotoVault.KEY_SETTING)) ?: return@withContext
                    val have = p.photos()
                    val todo = missing.mapNotNull { row -> have[vault.fileName(row.imageFingerprint)]?.let { row to it } }
                    todo.forEachIndexed { i, (row, file) ->
                        ensureActive()
                        note(tr("Bringing back receipt photos: ${i + 1} of ${todo.size}", "Mengembalikan foto struk: ${i + 1} dari ${todo.size}"))
                        val photo = vault.open(p.readPhoto(file.id), row.imageFingerprint) ?: return@forEachIndexed
                        files.put(row.localFileReference, photo)
                        found = true
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                // Folder gone or phone full: Settings keeps saying how many photos are missing.
            } finally { photoNote = null }
        }
        refreshAsync().join()
        if (found) processReceipts()
    }

    private suspend fun missingPhotos(): String? {
        val r = receipts ?: return null
        val files = receiptFiles ?: return null
        val n = r.photoNames().count { files.path(it) == null }
        if (n == 0) return null
        val what = if (n == 1) tr("1 receipt photo isn't on this phone", "1 foto struk tidak ada di HP ini") else tr("$n receipt photos aren't on this phone", "$n foto struk tidak ada di HP ini")
        return if (place?.hasFolder == true) tr("$what or in the backup folder.", "$what maupun di folder cadangan.")
        else tr("$what. Choose the backup folder to bring ${if (n == 1) "it" else "them"} back.", "$what. Pilih folder cadangan untuk mengembalikannya.")
    }

    /** Deletes photos nothing refers to any more; the safety copies' photos count as referred to. */
    private suspend fun tidyPhotos(r: ReceiptRepository) {
        val files = receiptFiles ?: return
        val keep = r.fileNames() + withContext(Dispatchers.IO) { backups?.safetyPhotoNames().orEmpty() }
        files.keepOnly(keep)
    }

    override fun backupFiles(done: (List<BackupFileUi>) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val files = runCatching { withContext(Dispatchers.IO) { place?.takeIf { it.hasFolder }?.list().orEmpty() } }.getOrDefault(emptyList())
            done(files.map { f ->
                val kb = (f.size + 1023) / 1024
                BackupFileUi(f.id, if (f.modified > 0) localDateTime(f.modified) else f.name, if (kb >= 1024) "%.1f MB".format(Locale.ENGLISH, kb / 1024.0) else "$kb KB")
            })
        }
    }

    private suspend fun read(source: BackupSource): ByteArray = withContext(Dispatchers.IO) {
        when (source) {
            is BackupSource.Picked -> source.read()
            is BackupSource.InFolder -> folder().read(source.id)
        }
    }

    /** The password typed now, or else the one saved on this phone. */
    private fun passwordFor(typed: String?): String? = typed?.takeIf { it.isNotEmpty() } ?: place?.password

    override fun checkBackup(source: BackupSource, password: String?, done: (BackupCheck) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val typed = password?.takeIf { it.isNotEmpty() }
            val result = try {
                val bytes = read(source)
                val (_, p) = withContext(Dispatchers.Default) { store().inspect(bytes, passwordFor(typed)) }
                val accounts = if (p.accounts == 1) tr("1 account", "1 rekening") else tr("${p.accounts} accounts", "${p.accounts} rekening")
                val entries = if (p.entries == 1) tr("1 entry", "1 catatan") else tr("${p.entries} entries", "${p.entries} catatan")
                BackupCheck.Ready(tr("Backup from ${localDateTime(p.createdAt)} · $accounts · $entries", "Cadangan ${localDateTime(p.createdAt)} · $accounts · $entries"))
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                when (t) {
                    is BackupException.PasswordNeeded -> BackupCheck.NeedsPassword(wrongPassword = false)
                    // A saved password that doesn't fit (an older backup, say) just means: ask.
                    is BackupException.WrongPassword -> BackupCheck.NeedsPassword(wrongPassword = typed != null)
                    else -> BackupCheck.Failed(backupMessage(t))
                }
            }
            done(result)
        }
    }

    override fun restoreBackup(source: BackupSource, password: String?, done: (String?) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val err = backupLock.withLock { mutex.withLock {
                val e = try {
                    val bytes = read(source)
                    store().restore(bytes, passwordFor(password))
                    runCatching { repo.seedCategories() } // an older backup lacks categories added since
                    receipts?.let { r -> runCatching { r.resetInterrupted(); tidyPhotos(r) } }
                    place?.lastFingerprint = null
                    null
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    backupMessage(t)
                }
                runCatching { refresh() }
                e
            } }
            done(err)
            if (err == null) { bringBackPhotos(); processReceipts() }
        }
    }

    override fun exportCsv(write: suspend (ByteArray) -> Unit, done: (String?) -> Unit) = run(done) {
        val snapshot = store().snapshot()
        val day = DateTimeFormatter.ISO_LOCAL_DATE
        val bytes = CsvExport.write(snapshot) { ms -> localDate(ms).format(day) }
        writeFile(write, bytes)
    }

    private suspend fun writeFile(write: suspend (ByteArray) -> Unit, bytes: ByteArray) = try {
        withContext(Dispatchers.IO) { write(bytes) }
    } catch (e: java.io.IOException) {
        throw UserError(tr("Couldn't save the file there. Try another place.", "Gagal menyimpan file di sana. Coba tempat lain."))
    } catch (e: SecurityException) {
        throw UserError(tr("Couldn't save the file there. Try another place.", "Gagal menyimpan file di sana. Coba tempat lain."))
    }

    private fun backupMessage(t: Throwable): String = when (t) {
        is BackupException.NotABackup -> tr("That file isn't a Dompetin backup.", "File itu bukan cadangan Dompetin.")
        is BackupException.TooNew -> tr("This backup was made by a newer version of Dompetin. Update the app first.", "Cadangan ini dibuat oleh versi Dompetin yang lebih baru. Perbarui aplikasinya dulu.")
        is BackupException.Damaged -> tr("This backup file is damaged, so nothing was restored.", "File cadangan ini rusak, jadi tidak ada yang dipulihkan.")
        is BackupException.WrongPassword -> tr("Wrong password.", "Kata sandi salah.")
        is BackupException.PasswordNeeded -> tr("This backup needs its password.", "Cadangan ini butuh kata sandinya.")
        is java.io.IOException, is SecurityException -> tr("Couldn't read or write that file. Nothing was changed.", "File itu tidak bisa dibaca atau ditulis. Tidak ada yang berubah.")
        is UserError -> t.message ?: tr("Couldn't do that.", "Tidak berhasil.")
        else -> tr("The backup couldn't be restored. Your data wasn't changed.", "Cadangan tidak bisa dipulihkan. Data kamu tidak berubah.")
    }

    // ---------- receipts (PRD §7.2, §20) ----------

    private fun receiptRepo() = receipts ?: throw UserError(tr("Receipts aren't available here.", "Struk tidak tersedia di sini."))
    private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ENGLISH)
    private val dayParse = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ENGLISH).withResolverStyle(java.time.format.ResolverStyle.STRICT)

    /** A receipt's date is the day it was scanned, by the phone's clock (user's decision); the printed date is only offered. */
    private fun scanDay(row: ReceiptEntity): Long = minOf(localDate(row.createdAt).toEpochDay(), repo.today())

    /** The date printed on the receipt, if it was read clearly. */
    private fun printedDay(row: ReceiptEntity): Long? =
        row.extractedDate?.takeIf { ReceiptRepository.decodeConfidence(row.confidence)["date"] != Confidence.Low }

    /** An earlier entry for the same purchase may carry the day it was scanned or the printed date: look at both. */
    private suspend fun duplicatesOf(r: ReceiptRepository, row: ReceiptEntity): ReceiptDuplicates {
        val byDay = listOfNotNull(scanDay(row), row.extractedDate).distinct().map { r.duplicates(row.id, row.extractedAmountMinor, row.currencyCode, it) }
        return ReceiptDuplicates(byDay.first().sameImage, byDay.flatMap { it.similarEntries }.distinctBy { it.id })
    }

    private suspend fun receiptCards(r: ReceiptRepository, catNames: Map<String, String>, defaultAccount: String?): List<ReceiptCardUi> =
        r.open().map { row ->
            val state = stateOf(row)
            val conf = ReceiptRepository.decodeConfidence(row.confidence)
            val warnings = ReceiptRepository.decodeWarnings(row.warnings)
            val name = row.merchant?.let { m -> runCatching { r.alias(m)?.name }.getOrNull() ?: m }
            val movement = if (state == ReceiptState.Review) movementOf(rowsOf(row)) else null
            val category = if (state == ReceiptState.Review && movement == null) r.suggestCategory(name, row.merchant, row.categoryHint)?.let { catNames[it] } else null
            val dup = state == ReceiptState.Review && duplicatesOf(r, row).any
            val needsCheck = row.extractedAmountMinor == null || conf["total"] == Confidence.Low ||
                warnings.any { warningText(it) != null } || dup
            ReceiptCardUi(
                id = row.id,
                title = name ?: movement?.let { if (it.moneyIn) tr("Money in", "Uang masuk") else tr("Transfer", "Transfer") } ?: if (state == ReceiptState.Waiting || state == ReceiptState.Reading) tr("New receipt", "Struk baru") else tr("Receipt", "Struk"),
                amount = row.extractedAmountMinor?.let { fmt(Money(it, row.currencyCode, row.currencyScale)) },
                meta = when (state) {
                    ReceiptState.Waiting, ReceiptState.Reading -> tr("Reading the text on this phone…", "Membaca teksnya di HP ini…")
                    ReceiptState.Failed -> tr("Couldn't read it. Retry or type it in.", "Tidak terbaca. Coba lagi atau ketik sendiri.")
                    ReceiptState.Review -> listOfNotNull(dayText(scanDay(row)), category).joinToString(" · ")
                },
                state = state,
                badge = when {
                    state == ReceiptState.Failed -> BadgeUi(tr("Failed", "Gagal"), Tone.Error)
                    state != ReceiptState.Review -> BadgeUi(tr("Reading", "Dibaca"), Tone.Neutral)
                    dup -> BadgeUi(tr("Duplicate?", "Dobel?"), Tone.Error)
                    needsCheck -> BadgeUi(tr("Check", "Cek"), Tone.Review)
                    else -> BadgeUi(tr("Ready", "Siap"), Tone.Safe)
                },
                imagePath = receiptFiles?.path(row.localFileReference),
                quickAccept = state == ReceiptState.Review && !needsCheck && name != null && conf["merchant"] != Confidence.Low && defaultAccount != null && movement == null,
            )
        }

    private fun stateOf(r: ReceiptEntity) = when (r.processingStatus) {
        ReceiptStatus.Imported.name -> ReceiptState.Waiting
        ReceiptStatus.Processing.name -> ReceiptState.Reading
        ReceiptStatus.Failed.name -> ReceiptState.Failed
        else -> ReceiptState.Review
    }

    private fun warningText(w: ReceiptWarning): String? = when (w) {
        ReceiptWarning.NoTotal -> tr("No total found. Enter the amount from the receipt.", "Total tidak ditemukan. Isi jumlah dari struknya.")
        ReceiptWarning.NoTotalLabel -> tr("There's no “Total” line, so the amount is a best guess. Check it.", "Tidak ada baris “Total”, jadi jumlahnya perkiraan. Cek dulu.")
        ReceiptWarning.TotalsDisagree -> tr("The receipt shows more than one total. Check the amount.", "Ada lebih dari satu total di struk ini. Cek jumlahnya.")
        ReceiptWarning.CashChangeMismatch -> tr("Cash minus change doesn't match the total. Check the amount.", "Tunai dikurangi kembalian tidak cocok dengan total. Cek jumlahnya.")
        is ReceiptWarning.AmbiguousDate, ReceiptWarning.NoDate -> null // the date comes from the phone, not the receipt
        ReceiptWarning.NoMerchant -> null // the empty field already says so
    }

    private suspend fun review(id: String): ReceiptReviewUi? {
        val r = receipts ?: return null
        val row = r.get(id) ?: return null
        val state = stateOf(row)
        val conf = ReceiptRepository.decodeConfidence(row.confidence)
        val name = row.merchant?.let { m -> r.alias(m)?.name ?: m }
        val accounts = repo.accounts().filter { !it.archived }
        val defaultAccount = repo.setting(LedgerRepository.KEY_DEFAULT_ACCOUNT)?.takeIf { a -> accounts.any { it.id == a } }
            ?: accounts.firstOrNull { it.includeInSafeToSpend }?.id ?: accounts.firstOrNull()?.id
        val cats = repo.categories().filter { it.transactionType == "Expense" }.sortedBy { presetName(it.name) }
        val suggested = r.suggestCategory(name, row.merchant, row.categoryHint)
        val rows = rowsOf(row)
        val movement = movementOf(rows)?.let { m ->
            val (yours, other) = movementAccounts(rows, m, accounts, defaultAccount)
            MovementUi(m.moneyIn, m.fee?.minor?.toString().orEmpty(), yours, other)
        }
        val loans = repo.dashboard().iou
        val ordered = cats.sortedBy { if (it.id == suggested) 0 else 1 }.map { ChoiceUi(it.id, presetName(it.name)) }
        val dups = duplicatesOf(r, row)
        val duplicate = when {
            dups.sameImage.isNotEmpty() -> tr("You've added this photo before. Saving it again would record it twice.", "Foto ini sudah pernah kamu tambahkan. Kalau disimpan lagi, tercatat dua kali.")
            dups.similarEntries.isNotEmpty() -> dups.similarEntries.first().let { t ->
                val which = dateText(localDate(t.transactionDate)) + (t.merchant?.let { " ($it)" } ?: "")
                val money = fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale))
                tr("There's already an entry for $money on $which. Check it isn't the same one.", "Sudah ada catatan $money pada $which. Pastikan ini bukan hal yang sama.")
            }
            else -> null
        }
        return ReceiptReviewUi(
            id = id,
            imagePath = receiptFiles?.path(row.localFileReference),
            state = state,
            merchant = ReceiptFieldUi(name.orEmpty(), name == null || conf["merchant"] == Confidence.Low),
            amount = ReceiptFieldUi(row.extractedAmountMinor?.toString().orEmpty(), row.extractedAmountMinor == null || conf["total"] == Confidence.Low),
            date = LocalDate.ofEpochDay(scanDay(row)).format(dayFormat),
            printedDate = printedDay(row)?.takeIf { it != scanDay(row) && it <= repo.today() }?.let { LocalDate.ofEpochDay(it).format(dayFormat) },
            categoryId = suggested,
            categories = ordered,
            accounts = accounts.map { ChoiceUi(it.id, it.name) },
            accountId = defaultAccount,
            warnings = ReceiptRepository.decodeWarnings(row.warnings).mapNotNull(::warningText),
            duplicate = duplicate,
            ocrRows = rows,
            failure = if (state == ReceiptState.Failed) when (row.failureReason) {
                "no-text" -> tr("No text was found in this photo. Retake it in good light, or type the details in.", "Tidak ada teks di foto ini. Foto ulang di tempat terang, atau ketik sendiri rinciannya.")
                "missing" -> tr("This photo isn't on this phone. Choose your backup folder in Settings to bring it back, or type the details in.", "Foto ini tidak ada di HP ini. Pilih folder cadangan di Pengaturan untuk mengembalikannya, atau ketik sendiri rinciannya.")
                else -> tr("This photo couldn't be read. Retry, or type the details in.", "Foto ini tidak terbaca. Coba lagi, atau ketik sendiri rinciannya.")
            } else null,
            movement = movement,
            incomeCategories = repo.categories().filter { it.transactionType == "Income" }.sortedBy { presetName(it.name) }.map { ChoiceUi(it.id, presetName(it.name)) },
            owedToMe = loans.filter { it.owedToMe.minor > 0 }.map { it.counterparty },
            iOwe = loans.filter { it.iOwe.minor > 0 }.map { it.counterparty },
        )
    }

    private fun rowsOf(row: ReceiptEntity): List<String> = row.extractedText.orEmpty().lines().filter { it.isNotBlank() }

    private suspend fun movementOf(rows: List<String>): MoneyMovement? = if (rows.isEmpty()) null else engine.moneyMovement(rows)

    /**
     * The accounts a proof names, as (yours, the other one). Only a suggestion: both stay on screen and can be changed.
     * Yours is where money out came from, or money in arrived.
     */
    private fun movementAccounts(rows: List<String>, m: MoneyMovement, accounts: List<AccountEntity>, usual: String?): Pair<String?, String?> {
        fun words(s: String) = " " + s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "
        val lines = rows.map(::words)
        // Names of two letters or less match too much by accident.
        val named = accounts.mapNotNull { a ->
            val n = words(a.name)
            val at = if (n.length < 5) -1 else lines.indexOfFirst { n in it }
            if (at < 0) null else at to a.id
        }.sortedBy { it.first }
        if (m.withdrawal || m.deposit) {
            val cash = accounts.firstOrNull { it.type == AccountKindUi.Cash.name }?.id
            val bank = named.firstOrNull { it.second != cash }?.second ?: accounts.firstOrNull { it.type == AccountKindUi.Bank.name }?.id
            return if (m.withdrawal) bank to cash else cash to bank
        }
        if (named.size >= 2) return named.first().second to named.last().second
        val (at, only) = named.singleOrNull() ?: return usual to null
        if (m.moneyIn) return only to null
        // One name on money out: after "Penerima" or "Top Up" it is where the money went, otherwise where it came from.
        val before = lines.getOrElse(at - 1) { "" } + lines[at]
        val receives = listOf(" penerima ", " tujuan ", " recipient ", " beneficiary ", " ke ", " to ", " top up ", " isi saldo ").any { it in before }
        return if (receives) usual to only.takeIf { it != usual } else only to null
    }

    override fun importReceipt(read: suspend () -> ByteArray, done: (String?) -> Unit, added: (String) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val err = try {
                val r = receiptRepo()
                val files = receiptFiles ?: throw UserError(tr("Receipts aren't available here.", "Struk tidak tersedia di sini."))
                val bytes = withContext(Dispatchers.IO) { read() }
                val id = UUID.randomUUID().toString()
                val stored = files.store(id, bytes)
                mutex.withLock { r.add(id, stored.fileName, stored.fingerprint); runCatching { refresh() } }
                added(id)
                null
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                when (t) {
                    is ImageRejected -> t.message
                    is UserError -> t.message
                    is java.io.IOException, is SecurityException -> tr("That file couldn't be opened.", "File itu tidak bisa dibuka.")
                    else -> tr("Couldn't add that receipt.", "Struk itu tidak bisa ditambahkan.")
                }
            }
            done(err)
            if (err == null) processReceipts()
        }
    }

    private var worker: Job? = null
    @Volatile private var again = false

    /** Reads waiting receipts one at a time, off the main thread and outside the state lock (OCR can take seconds). */
    fun processReceipts() {
        val r = receipts ?: return
        val reader = ocr ?: return
        val files = receiptFiles ?: return
        again = true
        if (worker?.isActive == true) return
        worker = scope.launch(background) {
            while (again) {
                again = false
                val waiting = runCatching { r.open().filter { it.processingStatus == ReceiptStatus.Imported.name } }.getOrDefault(emptyList())
                for (row in waiting.sortedBy { it.createdAt }) {
                    if (!r.start(row.id)) continue
                    refreshAsync()
                    try {
                        val path = files.path(row.localFileReference) ?: throw OcrFailed("missing")
                        val extraction = engine.parseReceipt(reader.read(path))
                        r.saveExtraction(row.id, extraction.rows.joinToString("\n"), extraction)
                    } catch (t: Throwable) {
                        if (t is kotlinx.coroutines.CancellationException) { runCatching { r.resetInterrupted() }; throw t }
                        r.fail(row.id, (t as? OcrFailed)?.reason ?: "error")
                    }
                    refreshAsync()
                }
            }
        }
    }

    override fun openReceipt(id: String, done: (ReceiptReviewUi?) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { done(mutex.withLock { runCatching { review(id) }.getOrNull() }) }
    }

    private fun parseDay(text: String): Long? {
        val t = text.trim().replace('-', '/').replace('.', '/')
        if (t.isEmpty()) return null
        val d = runCatching { LocalDate.parse(t, dayParse) }.getOrNull() ?: throw UserError(tr("Enter the date as day/month/year, like 21/12/2026.", "Isi tanggal sebagai hari/bulan/tahun, misalnya 21/12/2026."))
        return d.toEpochDay()
    }

    private fun day(text: String): Long? = parseDay(text)?.also { if (it > repo.today()) throw UserError(tr("That date is in the future.", "Tanggal itu belum terjadi.")) }

    private suspend fun postReceipt(id: String, draft: ReceiptDraft) {
        val r = receiptRepo()
        val kind = draft.kind ?: throw UserError(tr("Choose what this was.", "Pilih ini apa."))
        val money = amount(draft.amountText)
        val account = draft.accountId ?: throw UserError(tr("Choose an account.", "Pilih rekening."))
        val own = kind == ReceiptKind.OwnOut || kind == ReceiptKind.OwnIn
        val other = if (own) draft.otherAccountId ?: throw UserError(tr("Choose the other account.", "Pilih rekening satunya.")) else null
        val (ledgerKind, category) = when (kind) {
            ReceiptKind.Spending -> TxKind.Expense to "Expense"
            ReceiptKind.Income -> TxKind.Income to "Income"
            ReceiptKind.OwnOut, ReceiptKind.OwnIn -> TxKind.Transfer to null
            ReceiptKind.Lent -> TxKind.MoneyLent to null
            ReceiptKind.Borrowed -> TxKind.MoneyBorrowed to null
            ReceiptKind.PaidBack -> TxKind.IouRepaymentReceived to null
            ReceiptKind.PayBack -> TxKind.IouRepaymentPaid to null
        }
        val person = draft.person.trim()
        val withPerson = ledgerKind == TxKind.MoneyLent || ledgerKind == TxKind.MoneyBorrowed || ledgerKind == TxKind.IouRepaymentReceived || ledgerKind == TxKind.IouRepaymentPaid
        if (withPerson && person.isEmpty()) {
            throw UserError(if (kind == ReceiptKind.Lent || kind == ReceiptKind.Borrowed) tr("Enter the person's name.", "Isi nama orangnya.") else tr("Choose who this is.", "Pilih orangnya."))
        }
        val fee = draft.feeText.trim().takeIf { !kind.moneyIn && it.trimStart('0').isNotEmpty() }?.let { amount(it) }
        val row = r.get(id) ?: throw UserError(tr("That receipt is no longer in the list.", "Struk itu sudah tidak ada di daftar."))
        val occurredAt = day(draft.dateText).let { d -> if (d == scanDay(row)) minOf(row.createdAt, clock()) else r.occurredAt(d) }
        val txId = UUID.randomUUID().toString()
        val input = TransactionInput(
            LedgerTransaction(
                txId, ReceiptRepository.keyFor(id, txId), ledgerKind, money,
                if (kind == ReceiptKind.OwnIn) other!! else account,
                when (kind) { ReceiptKind.OwnOut -> other; ReceiptKind.OwnIn -> account; else -> null },
                TxStatus.Posted, counterparty = if (withPerson) person else null,
            ),
            occurredAt = occurredAt,
            categoryId = draft.categoryId?.takeIf { c -> category != null && repo.categories().any { it.id == c && it.transactionType == category } },
            // A move between own accounts and a loan are named by their accounts and person, not by a shop.
            merchant = if (category != null) draft.merchant.trim().ifEmpty { null } else null,
        )
        val feeInput = fee?.let {
            val feeId = UUID.randomUUID().toString()
            TransactionInput(
                LedgerTransaction(feeId, ReceiptRepository.keyFor(id, feeId), TxKind.Expense, it, account, null, TxStatus.Posted),
                occurredAt = occurredAt,
                merchant = tr("Admin fee", "Biaya admin"),
            )
        }
        try { r.accept(id, input, row.merchant, feeInput) } catch (e: IllegalStateException) { throw UserError(tr("That receipt was discarded.", "Struk itu sudah dibuang.")) }
        repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, account)
    }

    override fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit) = run(done) { postReceipt(id, draft) }

    override fun quickAcceptReceipt(id: String, done: (String?) -> Unit) = run(done) {
        val v = review(id) ?: throw UserError(tr("That receipt is no longer in the list.", "Struk itu sudah tidak ada di daftar."))
        if (v.amount.check || v.duplicate != null || v.movement != null) throw UserError(tr("Open the receipt to check it first.", "Buka struknya dan cek dulu."))
        postReceipt(id, ReceiptDraft(v.merchant.text, v.amount.text, v.date, v.categoryId, v.accountId))
    }

    override fun undoAcceptReceipt(id: String) = run({}) { receiptRepo().unaccept(id) }

    override fun discardReceipt(id: String, done: (String?) -> Unit) = run(done) {
        val r = receiptRepo()
        val row = r.get(id)
        if (!r.discard(id)) throw UserError(tr("That receipt can't be discarded.", "Struk itu tidak bisa dibuang."))
        row?.let { receiptFiles?.delete(it.localFileReference) }
    }

    override fun retryReceipt(id: String) {
        run({ processReceipts() }) { receiptRepo().requeue(id) }
    }

    private fun message(t: Throwable): String = when (t) {
        is UserError -> t.message ?: tr("Check the entry.", "Cek lagi catatannya.")
        is EngineException.InvalidAmountText -> tr("Enter an amount, like 25.000.", "Isi jumlahnya, misalnya 25.000.")
        is EngineException.InvalidAmount -> tr("The amount must be more than zero.", "Jumlahnya harus lebih dari nol.")
        is EngineException.RepaymentExceedsOutstanding -> tr("That's more than what's outstanding.", "Itu lebih dari sisa utangnya.")
        is EngineException.LoanAlreadySettled -> tr("Some of this loan was already paid back or forgiven. Delete those entries first.", "Utang ini sudah dibayar atau diikhlaskan sebagian. Hapus catatan itu dulu.")
        is EngineException.ArchivedAccount -> tr("That account is archived.", "Rekening itu sudah diarsipkan.")
        is EngineException.UnknownAccount -> tr("Choose an account.", "Pilih rekening.")
        is EngineException.TransferSameAccount -> tr("Choose two different accounts.", "Pilih dua rekening yang berbeda.")
        is EngineException.TransferNeedsDestination -> tr("Choose the account to move money to.", "Pilih rekening tujuan.")
        is EngineException.InvalidCounterparty -> tr("Enter the person's name.", "Isi nama orangnya.")
        is EngineException.Overflow -> tr("That amount is too large.", "Jumlah itu terlalu besar.")
        is IllegalArgumentException -> tr("Check the entry.", "Cek lagi catatannya.")
        else -> tr("Couldn't save that. Nothing was changed.", "Gagal menyimpan. Tidak ada yang berubah.")
    }

}

private val INDONESIAN: Locale = Locale.forLanguageTag("id-ID")
