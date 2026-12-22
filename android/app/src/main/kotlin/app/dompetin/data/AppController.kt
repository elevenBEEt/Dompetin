package app.dompetin.data

import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.Dashboard
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.Period
import app.dompetin.bridge.PeriodKind
import app.dompetin.bridge.QuickProblem
import app.dompetin.bridge.TxKind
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
import app.dompetin.ui.EntryDraft
import app.dompetin.ui.EntryFormUi
import app.dompetin.ui.EntryKind
import app.dompetin.ui.HomeUi
import app.dompetin.ui.LedgerActions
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
import app.dompetin.ui.QuickEntryUi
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
    private fun compact(m: Money) = engine.formatCompact(m)
    private fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate()
    private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    private val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
    /** The year is shown unless it is this year, so an old receipt never looks recent. */
    private fun dateText(d: LocalDate) = d.format(if (d.year == localDate(clock()).year) monthDay else monthDayYear)
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

    private fun whenText(ms: Long): String {
        val d = localDate(ms)
        val today = localDate(clock())
        val t = Instant.ofEpochMilli(ms).atZone(zone()).format(time)
        return when (d) {
            today -> "Today, $t"
            today.minusDays(1) -> "Yesterday, $t"
            else -> dateText(d)
        }
    }

    private fun dayText(day: Long): String {
        val today = repo.today()
        return when (day) {
            today -> "Today"
            today - 1 -> "Yesterday"
            else -> dateText(LocalDate.ofEpochDay(day))
        }
    }

    /** "Today" inside a sentence. Month names keep their capital. */
    private fun String.lowerToday() = if (this == "Today" || this == "Yesterday") lowercase(Locale.ENGLISH) else this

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
        TxKind.Expense -> "Expense"
        TxKind.Income -> "Income"
        TxKind.Transfer -> "Transfer"
        TxKind.MoneyLent -> "Lent"
        TxKind.MoneyBorrowed -> "Borrowed"
        TxKind.IouRepaymentReceived -> "Repaid to me"
        TxKind.IouRepaymentPaid -> "I repaid"
        TxKind.Refund -> "Refund"
        TxKind.BalanceAdjustment -> "Adjustment"
    }

    private fun accountKindLabel(k: String) = when (k) {
        AccountKind.Cash.name -> "Cash"
        AccountKind.Bank.name -> "Bank"
        AccountKind.EWallet.name -> "E-wallet"
        AccountKind.Savings.name -> "Savings"
        AccountKind.CreditCard.name -> "Credit card"
        else -> "Other"
    }

    // ---------- building the screens ----------

    private suspend fun refresh() {
        val d = repo.dashboard()
        lastDashboard = d
        val accounts = repo.accounts().filter { !it.archived }
        val accountNames = repo.accounts().associate { it.id to it.name }
        val balances = d.balances.associate { it.accountId to it.balance }
        val cats = repo.categories()
        val catNames = cats.associate { it.id to it.name }
        val recent = repo.recent(60)
        val saved = repo.bookmarks()
        val marks = saved.associate { it.sourceTransactionId to it.id }

        val rows = recent.map { row(it, catNames, accountNames) }
        val details = recent.associate { it.id to detail(it, catNames, accountNames, marks) }
        val bookmarks = saved.mapNotNull { bookmark(it, accountNames, accounts.map { a -> a.id }.toSet(), catNames) }

        val net = d.monthReport.net
        val netUp = net.minor >= 0
        val s = d.safe
        val home = HomeUi(
            safeToSpend = fmt(s.safe),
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
                "In your counted accounts" to s.available, "Bills due this period" to s.reservedBills,
                "Money you owe" to s.reservedDebts, "Savings reserve" to s.savingsReserve, "Safe to Spend" to s.safe,
            ).mapIndexedNotNull { i, (label, m) ->
                // Nothing to subtract, nothing to read.
                if (i in 1..3) (if (m.minor == 0L) null else label to "−${fmt(m)}") else label to fmt(m)
            },
            dailyLine = if (accounts.isEmpty()) null else when (s.remainingDays) {
                1L -> "${fmt(s.daily)} for today"
                else -> "${fmt(s.daily)} a day for ${s.remainingDays} days"
            },
            needsSetup = accounts.isEmpty(),
            monthActive = d.monthReport.income.minor != 0L || d.monthReport.spent.minor != 0L,
            hasOwed = d.owedToMe.minor != 0L,
        )

        val owedToMe = d.iou.filter { it.owedToMe.minor > 0 }.map { b ->
            OwedPersonUi(
                b.counterparty, initials(b.counterparty).take(1), b.counterparty,
                if (b.repaidToMe.minor == 0L) "Nothing paid back yet" else "Paid ${fmt(b.repaidToMe)} of ${fmt(b.lent)}", fmt(b.owedToMe),
                engine.ratioPermille(b.repaidToMe, b.lent) / 1000f, "Last entry ${dayText(b.lastDay).lowerToday()}",
                OwedDirection.OwedToMe,
            )
        }
        val iOwe = d.iou.filter { it.iOwe.minor > 0 }.map { b ->
            OwedPersonUi(
                b.counterparty, initials(b.counterparty).take(1), b.counterparty,
                if (b.repaidByMe.minor == 0L) "Nothing paid back yet" else "Repaid ${fmt(b.repaidByMe)} of ${fmt(b.borrowed)}", fmt(b.iOwe),
                engine.ratioPermille(b.repaidByMe, b.borrowed) / 1000f, "Last entry ${dayText(b.lastDay).lowerToday()}",
                OwedDirection.IOwe,
            )
        }
        val settled = d.iou.filter { it.owedToMe.minor == 0L && it.iOwe.minor == 0L }.map { b ->
            OwedPersonUi(b.counterparty, initials(b.counterparty).take(1), b.counterparty, "Settled", fmt(zero), 1f, "Last entry ${dayText(b.lastDay).lowerToday()}", settled = true)
        }
        val owed = OwedUi(fmt(d.owedToMe), owedToMe, fmt(d.iOwe), iOwe, settled)

        val bills = repo.bills().filter { it.paidTransactionId == null }.map { b ->
            val overdue = b.dueDay < repo.today()
            BillRowUi(
                b.id, b.name, fmt(Money(b.amountMinor, b.currencyCode, b.currencyScale)),
                (if (overdue) "Overdue since " else "Due ") + dateText(LocalDate.ofEpochDay(b.dueDay)) + (if (b.recurring) ", monthly" else ""),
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
                place?.autoFailed == true -> "The last automatic backup failed. Choose the folder again or tap Back up now."
                else -> repo.setting(BackupStore.LAST_BACKUP_KEY)?.toLongOrNull()?.let { "Last backup: ${localDateTime(it)}" } ?: "Not backed up yet"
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
            expenseCategories = cats.filter { it.transactionType == "Expense" }.map { ChoiceUi(it.id, it.name) },
            incomeCategories = cats.filter { it.transactionType == "Income" }.map { ChoiceUi(it.id, it.name) },
            people = repo.people(),
            defaultAccountId = defaultAccount,
            bookmarks = bookmarks,
            labels = labels(accounts.map { it.name }),
            yesterday = localDate(clock()).minusDays(1).format(dayFormat),
        )

        val cards = receipts?.let { receiptCards(it, catNames, defaultAccount) }
        _state.value = AppUi(home, emptyList(), owed, stats(d), emptyList(), settings, form, details, receipts = cards)
    }

    private fun row(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>): ActivityRowUi {
        val k = TxKind.valueOf(t.type)
        val title = title(t, k, accounts)
        val (amountTone, avatarTone) = tones(k)
        val badge = when (k) {
            TxKind.MoneyLent -> BadgeUi("Owed to Me", Tone.Owed)
            TxKind.MoneyBorrowed -> BadgeUi("I Owe", Tone.Review)
            TxKind.Transfer -> BadgeUi("Transfer", Tone.Transfer)
            else -> BadgeUi(t.categoryId?.let { cats[it] } ?: kindLabel(k), if (k == TxKind.Income) Tone.Safe else Tone.Neutral)
        }
        val filter = when (k) {
            TxKind.MoneyLent, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid -> ActivityFilter.Owed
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
        TxKind.MoneyLent, TxKind.IouRepaymentReceived -> Tone.Owed to Tone.Owed
        TxKind.MoneyBorrowed, TxKind.IouRepaymentPaid -> Tone.Review to Tone.Review
        TxKind.BalanceAdjustment -> Tone.Neutral to Tone.Neutral
    }

    /** "−Rp 25.000" / "+Rp 25.000": which way the money went. Moving it between your own accounts has no sign. */
    private fun signed(m: Money, k: TxKind) = when (k) {
        TxKind.Expense, TxKind.MoneyLent, TxKind.IouRepaymentPaid -> "−${fmt(m)}"
        TxKind.Income, TxKind.Refund, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived -> "+${fmt(m)}"
        TxKind.Transfer, TxKind.BalanceAdjustment -> fmt(m)
    }

    private fun title(t: TransactionEntity, k: TxKind, accounts: Map<String, String>): String =
        title(t.merchant, t.description, t.counterparty, t.destinationAccountId, k, accounts)

    private fun title(merchant: String?, description: String?, person: String?, toAccount: String?, k: TxKind, accounts: Map<String, String>): String =
        merchant?.takeIf { it.isNotBlank() } ?: description?.takeIf { it.isNotBlank() } ?: person
            ?: if (k == TxKind.Transfer) "To ${accounts[toAccount] ?: "account"}" else kindLabel(k)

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
            add("Type" to kindLabel(k))
            add("Date" to Instant.ofEpochMilli(t.transactionDate).atZone(zone()).format(fullDate))
            add("Account" to (accounts[t.accountId] ?: "—") + (t.destinationAccountId?.let { " → ${accounts[it] ?: "—"}" } ?: ""))
            t.categoryId?.let { cats[it] }?.let { add("Category" to it) }
            t.counterparty?.let { add("Person" to it) }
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
        return detail(t, repo.categories().associate { it.id to it.name }, repo.accounts().associate { it.id to it.name }, repo.bookmarks().associate { it.sourceTransactionId to it.id })
    }

    /** Runs off the main thread and can be cancelled by the next keystroke. Matching words is all Kotlin does; totals come from Rust. */
    override suspend fun history(query: HistoryQuery): HistoryUi = withContext(background) {
        val all = repo.accounts()
        val accounts = all.associate { it.id to it.name }
        val categories = repo.categories()
        val cats = categories.associate { it.id to it.name }
        val periodLabel = periodLabels[statsIndex]
        val accountChoices = all.map { ChoiceUi(it.id, if (it.archived) "${it.name} (archived)" else it.name) }
        val categoryChoices = when (query.mode) {
            StatsMode.All -> categories
            StatsMode.Spending -> categories.filter { it.transactionType == "Expense" }
            StatsMode.Income -> categories.filter { it.transactionType == "Income" }
            StatsMode.Owed -> emptyList()
        }.map { ChoiceUi(it.id, it.name) }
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
        val account = accounts[t.accountId].orEmpty() + (t.destinationAccountId?.let { " → ${accounts[it].orEmpty()}" } ?: "")
        return HistoryRowUi(r.id, r.title, r.badge, account, r.amount, r.amountTone)
    }

    private val headerSameYear = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val headerOtherYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)

    private fun dayHeader(d: LocalDate): String {
        val today = localDate(clock())
        return when (d) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> d.format(if (d.year == today.year) headerSameYear else headerOtherYear)
        }
    }

    private fun kindsOf(mode: StatsMode): Set<TxKind> = when (mode) {
        StatsMode.All -> TxKind.entries.toSet()
        StatsMode.Spending -> setOf(TxKind.Expense, TxKind.Refund)
        StatsMode.Income -> setOf(TxKind.Income)
        StatsMode.Owed -> setOf(TxKind.MoneyLent, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid)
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
            }
        }
        val (from, to) = when (q.range) {
            HistoryRange.Period -> statsPeriod(statsIndex, repo.today()).let { it.startDay to it.endDay }
            HistoryRange.AllTime -> null to null
            HistoryRange.Custom -> parseDay(q.fromText) to parseDay(q.toText)
        }
        if (from != null && to != null && from > to) throw UserError("The first date is after the last one.")
        val min = q.minText.takeIf { it.isNotBlank() }?.let { amountOrZero(it) }
        val max = q.maxText.takeIf { it.isNotBlank() }?.let { amountOrZero(it) }
        if (min != null && max != null && min.minor > max.minor) throw UserError("The lowest amount is above the highest.")
        return HistoryFilter(kinds, from, to, q.accountId, q.categoryId, min, max, q.bookmarked)
    }

    // ---------- bookmarks (PRD §14) ----------

    override fun bookmark(entryId: String, done: (String?) -> Unit) = run(done) { repo.bookmark(entryId) }

    /** The last bookmarks removed, for Undo. */
    private val removedBookmarks = mutableMapOf<String, BookmarkEntity>()

    override fun removeBookmark(id: String, done: (String?) -> Unit) = run(done) {
        removedBookmarks[id] = repo.removeBookmark(id) ?: throw UserError("That bookmark was already removed.")
    }

    override fun undoRemoveBookmark(id: String) = run({}) { removedBookmarks.remove(id)?.let { repo.restoreBookmark(it) } }

    private val periodLabels = listOf("This week", "This month", "Last month", "This year")

    private fun statsPeriod(i: Int, today: Long): Period = when (i) {
        0 -> engine.period(PeriodKind.Week, today)
        1 -> engine.period(PeriodKind.Month, today)
        2 -> engine.period(PeriodKind.Month, engine.period(PeriodKind.Month, today).startDay - 1)
        else -> LocalDate.ofEpochDay(today).year.let { y -> Period(engine.dayFromDate(y, 1, 1), engine.dayFromDate(y, 12, 31)) }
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
        return BreakdownUi(title, center, compact(sum(nonZero.map { it.second })), if (entries == 1) "1 item" else "$entries items", segs, empty)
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
            keptPct = when { kept == null -> "No income"; kept >= 0 -> "$kept% kept"; else -> "Overspent" },
            keptFraction = engine.ratioPermille(r.net, r.income) / 1000f,
            breakdowns = mapOf(
                StatsMode.All to breakdown("Spending & Income", "Volume", listOf("Income" to r.income, "Spending" to r.spent, "Lent Out" to r.lent, "Transfers" to r.transferred), count(StatsMode.All), "No activity in this period.", listOf(Tone.Safe, Tone.Review, Tone.Owed, Tone.Transfer)),
                StatsMode.Spending to breakdown("Spending Breakdown", "Spent", r.spendingByCategory.map { it.label to it.amount }, count(StatsMode.Spending), "No spending in this period."),
                StatsMode.Income to breakdown("Income Breakdown", "Income", r.incomeByCategory.map { it.label to it.amount }, count(StatsMode.Income), "No income in this period."),
                StatsMode.Owed to breakdown("Owed Breakdown", "Owed", d.iou.map { it.counterparty to it.owedToMe }, count(StatsMode.Owed), "Nobody owes you right now."),
            ),
            periodLabels = periodLabels,
            periodIndex = statsIndex,
            surplusTitle = (if (up) "Left over " else "Overspent ") + label.lowercase(Locale.ENGLISH),
            surplusFlat = r.net.minor == 0L,
            surplusUp = up,
            remainingLabel = "Days left",
        )
    }

    // ---------- events ----------

    private suspend fun amount(text: String): Money {
        if (text.isBlank()) throw UserError("Enter an amount, like 25000 or 25k.")
        return engine.parseQuickAdd(text, zero).amount
    }

    /** Balances and the reserve may be zero; entry amounts may not (Rust enforces > 0 when parsing). */
    private suspend fun amountOrZero(text: String): Money =
        if (text.isBlank() || text.trim().all { it == '0' || it == '.' || it == ',' }) zero else amount(text)

    override suspend fun amountText(text: String): String? = runCatching { fmt(amount(text)) }.getOrNull()

    /**
     * Names to offer in quick add. Only those the engine reads back as just that name: "Toko 88" would
     * become Rp 88 instead of asking for the amount, and "Budi pinjam" would be questioned after the amount is typed.
     */
    private suspend fun labels(accounts: List<String>): List<QuickLabelUi> {
        val since = clock() - RECENT_LABEL_DAYS * 86_400_000L
        return repo.labels(since).mapNotNull { l ->
            val label = l.label.trim()
            val alone = engine.parseQuickEntries(label, accounts, zero).singleOrNull()
            val complete = engine.parseQuickEntries("$label Rp10000", accounts, zero).singleOrNull()
            if (alone?.note?.equals(label, ignoreCase = true) != true || complete == null || complete.problem != null) null
            else QuickLabelUi(label, l.type == TxKind.Income.name, l.lastLogged >= since)
        }
    }

    /** The engine reads the text; this adds what the ledger knows: accounts, people, the category rules. Saves nothing. */
    override suspend fun readQuick(text: String, amounts: Map<String, String>): List<QuickEntryUi> {
        if (text.isBlank()) return emptyList()
        val accounts = repo.accounts().filter { !it.archived }
        val fallback = _state.value?.form?.defaultAccountId
        val categories = repo.categories()
        val people = repo.people()
        val names = accounts.map { it.name }
        val before = repo.labels(0).associateBy { it.label.trim().lowercase() }
        val asked = mutableSetOf<Int>()
        val unreadable = mutableSetOf<Int>()
        val typed = engine.parseQuickEntries(text, names, zero)
        // An entry without an amount is read again with the answer, so everything else about it is checked the same way.
        val read = typed.mapIndexed { i, e ->
            if (e.problem != QuickProblem.NoAmount) return@mapIndexed e
            asked += i
            val answer = amounts["$i:${e.text}"].orEmpty()
            if (answer.isBlank()) return@mapIndexed e
            val a = engine.parseQuickEntries(answer, emptyList(), zero).singleOrNull()
            val money = a?.amount ?: run { unreadable += i; return@mapIndexed e }
            val full = engine.parseQuickEntries("${e.text} Rp${money.minor}", names, zero).single()
            full.copy(problem = full.problem ?: a.problem)
        }
        return read.mapIndexed { i, e ->
            // The same name as before means the same as last time, unless this text says otherwise: "+" is always income.
            val known = before[e.note.trim().lowercase()]?.takeIf { e.kind == TxKind.Expense || e.kind == TxKind.Income }
            val txKind = if (known != null && '+' !in e.text) TxKind.valueOf(known.type) else e.kind
            val last = known?.takeIf { it.type == txKind.name }
            val kind = entryKind(txKind) ?: EntryKind.Expense
            val from = e.account?.let { accounts[it].id } ?: last?.accountId?.takeIf { id -> accounts.any { it.id == id } }
            val to = e.toAccount?.let { accounts[it].id }
            // Money is never moved out of the account it goes to: then the source has to be said.
            val account = from ?: fallback?.takeIf { it != to }
            val note = tidy(e.note)
            val person = e.person?.let { p -> people.firstOrNull { it.equals(p, ignoreCase = true) } ?: tidy(p, everyWord = true) }.orEmpty()
            val category = when (kind) {
                EntryKind.Expense, EntryKind.Income -> {
                    // The user's own rule first, then last time, then a guess from the words.
                    fun named(name: String?) = categories.firstOrNull { it.name == name && it.transactionType == kind.name }
                    named(repo.suggestCategory(note)) ?: categories.firstOrNull { it.id == last?.categoryId } ?: named(e.categoryHint)
                }
                else -> null
            }
            val accountNames = accounts.associate { it.id to it.name }
            val meta = listOfNotNull(
                kind.label, category?.name,
                when (kind) {
                    EntryKind.Transfer -> if (account != null && to != null) "${accountNames[account]} → ${accountNames[to]}" else null
                    EntryKind.Income, EntryKind.Borrowed -> accountNames[account]?.let { "into $it" }
                    else -> accountNames[account]?.let { "from $it" }
                },
            ).joinToString(", ")
            QuickEntryUi(
                draft = EntryDraft(kind, e.amount?.minor?.toString().orEmpty(), note, category?.id, account, to, person, newId = UUID.randomUUID().toString()),
                title = note.ifEmpty { null } ?: person.ifEmpty { null } ?: if (kind == EntryKind.Transfer && to != null) "To ${accountNames[to]}" else kind.label,
                meta = meta,
                amount = e.amount?.let { signed(it, txKind) },
                tone = tones(txKind).first,
                problem = when (e.problem) {
                    QuickProblem.NoAmount -> if (i in unreadable) "Type a number, like 25000." else "How much?"
                    QuickProblem.SmallAmount -> if (i in asked) "That's only ${e.amount?.let(::fmt)}. Type it in full, like 25000." else "That's only ${e.amount?.let(::fmt)}. For thousands, write k or rb after the number."
                    QuickProblem.TwoAmounts -> "Two amounts here. Put a comma between entries, or remove one."
                    QuickProblem.NoPerson -> if (kind == EntryKind.Lent) "Who did you lend it to?" else "Who did you borrow it from?"
                    QuickProblem.UnclearLoan -> "Start with “lent” or “borrowed” and the name, so it's clear who owes whom."
                    QuickProblem.NoAccount -> "To which account? Write “to” and one of your account names."
                    QuickProblem.SameAccount -> "Both sides are the same account."
                    QuickProblem.Repayment -> "Record repayments on the Owed screen, next to the person's name."
                    null -> if (account == null) (if (to != null) "From which account? Write “from” and its name." else "Choose an account.") else null
                },
                askAmount = i in asked,
                key = "$i:${typed[i].text}",
                rest = read.filterIndexed { j, _ -> j != i }.joinToString(", ") { it.text },
            )
        }
    }

    /** "lunch" → "Lunch"; anything already typed with a capital keeps its spelling. */
    private fun tidy(text: String, everyWord: Boolean = false): String {
        if (text != text.lowercase(Locale.ROOT)) return text
        fun up(w: String) = w.replaceFirstChar { it.titlecase(Locale.ROOT) }
        return if (everyWord) text.split(' ').joinToString(" ", transform = ::up) else up(text)
    }

    override fun saveQuick(drafts: List<EntryDraft>, done: (String?) -> Unit) = run(done) {
        repo.postAll(drafts.map { input(it, null) })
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
        val account = draft.accountId ?: throw UserError("Choose an account.")
        val kind = when (draft.kind) {
            EntryKind.Expense -> TxKind.Expense
            EntryKind.Income -> TxKind.Income
            EntryKind.Transfer -> TxKind.Transfer
            EntryKind.Lent -> TxKind.MoneyLent
            EntryKind.Borrowed -> TxKind.MoneyBorrowed
        }
        val iou = kind == TxKind.MoneyLent || kind == TxKind.MoneyBorrowed
        val person = draft.person.trim()
        if (iou && person.isEmpty()) throw UserError("Enter the person's name.")
        if (kind == TxKind.Transfer && draft.toAccountId == null) throw UserError("Choose the account to move money to.")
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
        if (!repo.void(id)) throw UserError("That entry was already deleted.")
    }

    override fun undoDelete(id: String) = run({}) { repo.restore(id) }

    override fun repay(person: String, direction: OwedDirection, amountText: String?, accountId: String?, done: (String?) -> Unit) = run(done) {
        val account = accountId ?: throw UserError("Choose an account.")
        val money = if (amountText == null) {
            val b = repo.dashboard().iou.firstOrNull { it.counterparty == person } ?: throw UserError("Nothing is outstanding with $person.")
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

    override fun addAccount(name: String, kind: AccountKindUi, balanceText: String, include: Boolean, done: (String?) -> Unit) = run(done) {
        val n = name.trim()
        if (n.isEmpty()) throw UserError("Give the account a name.")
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
        if (!repo.archiveAccount(id)) throw UserError("That account no longer exists.")
    }

    override fun addBill(name: String, amountText: String, dayOfMonthText: String, recurring: Boolean, done: (String?) -> Unit) = run(done) {
        val n = name.trim()
        if (n.isEmpty()) throw UserError("Give the bill a name.")
        val money = amount(amountText)
        val dom = dayOfMonthText.trim().toIntOrNull()?.takeIf { it in 1..31 } ?: throw UserError("Enter a day of the month from 1 to 31.")
        val today = LocalDate.ofEpochDay(repo.today())
        val thisMonth = today.withDayOfMonth(minOf(dom, today.lengthOfMonth()))
        val due = if (!thisMonth.isBefore(today)) thisMonth else today.plusMonths(1).let { it.withDayOfMonth(minOf(dom, it.lengthOfMonth())) }
        repo.addBill(UUID.randomUUID().toString(), n, money, due.toEpochDay(), recurring)
    }

    override fun payBill(id: String, accountId: String?, done: (String?) -> Unit) = run(done) {
        val account = accountId ?: throw UserError("Choose an account.")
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
    private fun store() = backups ?: throw UserError("Backup isn't available here.")
    private fun folder() = place?.takeIf { it.hasFolder } ?: throw UserError("Choose a backup folder first.")
    private val fileStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.ENGLISH)

    override fun chooseBackupFolder(folder: String, done: (String?) -> Unit) = run(done) {
        val p = place ?: throw UserError("Backup isn't available here.")
        val first = !p.hasFolder
        try { withContext(Dispatchers.IO) { p.chooseFolder(folder) } } catch (e: SecurityException) {
            throw UserError("Dompetin can't use that folder. Pick another one.")
        }
        if (first) p.auto = true // the point of a folder is daily backups; the switch is right there to turn off
        p.lastFingerprint = null // nothing is in this folder yet, as far as we know
        scope.launch { bringBackPhotos() }
    }

    override fun setAutoBackup(on: Boolean) = run({}) { place?.auto = on }

    override fun setBackupPassword(password: String?, done: (String?) -> Unit) = run(done) {
        val p = place ?: throw UserError("Backup isn't available here.")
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
            throw UserError("Couldn't save to the backup folder. Choose the folder again.")
        } catch (e: SecurityException) {
            throw UserError("Couldn't save to the backup folder. Choose the folder again.")
        } catch (e: IllegalArgumentException) { // how the system reports a folder that was deleted or moved
            throw UserError("Couldn't save to the backup folder. Choose the folder again.")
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
            note("Backing up receipt photos: ${i + 1} of ${todo.size}")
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
                        note("Bringing back receipt photos: ${i + 1} of ${todo.size}")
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
        val what = if (n == 1) "1 receipt photo isn't on this phone" else "$n receipt photos aren't on this phone"
        return if (place?.hasFolder == true) "$what or in the backup folder." else "$what. Choose the backup folder to bring ${if (n == 1) "it" else "them"} back."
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
                val accounts = if (p.accounts == 1) "1 account" else "${p.accounts} accounts"
                val entries = if (p.entries == 1) "1 entry" else "${p.entries} entries"
                BackupCheck.Ready("Backup from ${localDateTime(p.createdAt)} · $accounts · $entries")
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
        throw UserError("Couldn't save the file there. Try another place.")
    } catch (e: SecurityException) {
        throw UserError("Couldn't save the file there. Try another place.")
    }

    private fun backupMessage(t: Throwable): String = when (t) {
        is BackupException.NotABackup -> "That file isn't a Dompetin backup."
        is BackupException.TooNew -> "This backup was made by a newer version of Dompetin. Update the app first."
        is BackupException.Damaged -> "This backup file is damaged, so nothing was restored."
        is BackupException.WrongPassword -> "Wrong password."
        is BackupException.PasswordNeeded -> "This backup needs its password."
        is java.io.IOException, is SecurityException -> "Couldn't read or write that file. Nothing was changed."
        is UserError -> t.message ?: "Couldn't do that."
        else -> "The backup couldn't be restored. Your data wasn't changed."
    }

    // ---------- receipts (PRD §7.2, §20) ----------

    private fun receiptRepo() = receipts ?: throw UserError("Receipts aren't available here.")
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
            val category = if (state == ReceiptState.Review) r.suggestCategory(name, row.merchant, row.categoryHint)?.let { catNames[it] } else null
            val dup = state == ReceiptState.Review && duplicatesOf(r, row).any
            val needsCheck = row.extractedAmountMinor == null || conf["total"] == Confidence.Low ||
                warnings.any { warningText(it) != null } || dup
            ReceiptCardUi(
                id = row.id,
                title = name ?: if (state == ReceiptState.Waiting || state == ReceiptState.Reading) "New receipt" else "Receipt",
                amount = row.extractedAmountMinor?.let { fmt(Money(it, row.currencyCode, row.currencyScale)) },
                meta = when (state) {
                    ReceiptState.Waiting, ReceiptState.Reading -> "Reading the text on this phone…"
                    ReceiptState.Failed -> "Couldn't read it. Retry or type it in."
                    ReceiptState.Review -> listOfNotNull(dayText(scanDay(row)), category).joinToString(" · ")
                },
                state = state,
                badge = when {
                    state == ReceiptState.Failed -> BadgeUi("Failed", Tone.Error)
                    state != ReceiptState.Review -> BadgeUi("Reading", Tone.Neutral)
                    dup -> BadgeUi("Duplicate?", Tone.Error)
                    needsCheck -> BadgeUi("Check", Tone.Review)
                    else -> BadgeUi("Ready", Tone.Safe)
                },
                imagePath = receiptFiles?.path(row.localFileReference),
                quickAccept = state == ReceiptState.Review && !needsCheck && name != null && conf["merchant"] != Confidence.Low && defaultAccount != null,
            )
        }

    private fun stateOf(r: ReceiptEntity) = when (r.processingStatus) {
        ReceiptStatus.Imported.name -> ReceiptState.Waiting
        ReceiptStatus.Processing.name -> ReceiptState.Reading
        ReceiptStatus.Failed.name -> ReceiptState.Failed
        else -> ReceiptState.Review
    }

    private fun warningText(w: ReceiptWarning): String? = when (w) {
        ReceiptWarning.NoTotal -> "No total found. Enter the amount from the receipt."
        ReceiptWarning.NoTotalLabel -> "There's no “Total” line, so the amount is a best guess. Check it."
        ReceiptWarning.TotalsDisagree -> "The receipt shows more than one total. Check the amount."
        ReceiptWarning.CashChangeMismatch -> "Cash minus change doesn't match the total. Check the amount."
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
        val cats = repo.categories().filter { it.transactionType == "Expense" }
        val suggested = r.suggestCategory(name, row.merchant, row.categoryHint)
        val ordered = cats.sortedBy { if (it.id == suggested) 0 else 1 }.map { ChoiceUi(it.id, it.name) }
        val dups = duplicatesOf(r, row)
        val duplicate = when {
            dups.sameImage.isNotEmpty() -> "You've added this photo before. Saving it again would record the spending twice."
            dups.similarEntries.isNotEmpty() -> dups.similarEntries.first().let { t ->
                "There's already an entry for ${fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale))} on ${dateText(localDate(t.transactionDate))}" +
                    (t.merchant?.let { " ($it)" } ?: "") + ". Check it isn't the same purchase."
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
            ocrRows = row.extractedText.orEmpty().lines().filter { it.isNotBlank() },
            failure = if (state == ReceiptState.Failed) when (row.failureReason) {
                "no-text" -> "No text was found in this photo. Retake it in good light, or type the details in."
                "missing" -> "This photo isn't on this phone. Choose your backup folder in Settings to bring it back, or type the details in."
                else -> "This photo couldn't be read. Retry, or type the details in."
            } else null,
        )
    }

    override fun importReceipt(read: suspend () -> ByteArray, done: (String?) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val err = try {
                val r = receiptRepo()
                val files = receiptFiles ?: throw UserError("Receipts aren't available here.")
                val bytes = withContext(Dispatchers.IO) { read() }
                val id = UUID.randomUUID().toString()
                val stored = files.store(id, bytes)
                mutex.withLock { r.add(id, stored.fileName, stored.fingerprint); runCatching { refresh() } }
                null
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                when (t) {
                    is ImageRejected -> t.message
                    is UserError -> t.message
                    is java.io.IOException, is SecurityException -> "That file couldn't be opened."
                    else -> "Couldn't add that receipt."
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
        val d = runCatching { LocalDate.parse(t, dayParse) }.getOrNull() ?: throw UserError("Enter the date as day/month/year, like 21/12/2026.")
        return d.toEpochDay()
    }

    private fun day(text: String): Long? = parseDay(text)?.also { if (it > repo.today()) throw UserError("That date is in the future.") }

    private suspend fun postReceipt(id: String, draft: ReceiptDraft) {
        val r = receiptRepo()
        val money = amount(draft.amountText)
        val account = draft.accountId ?: throw UserError("Choose an account.")
        val row = r.get(id) ?: throw UserError("That receipt is no longer in the Inbox.")
        val txId = UUID.randomUUID().toString()
        val input = TransactionInput(
            LedgerTransaction(txId, ReceiptRepository.keyFor(id, txId), TxKind.Expense, money, account, null, TxStatus.Posted),
            occurredAt = day(draft.dateText).let { d -> if (d == scanDay(row)) minOf(row.createdAt, clock()) else r.occurredAt(d) },
            categoryId = draft.categoryId?.takeIf { c -> repo.categories().any { it.id == c && it.transactionType == "Expense" } },
            merchant = draft.merchant.trim().ifEmpty { null },
        )
        try { r.accept(id, input, row.merchant) } catch (e: IllegalStateException) { throw UserError("That receipt was discarded.") }
        repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, account)
    }

    override fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit) = run(done) { postReceipt(id, draft) }

    override fun quickAcceptReceipt(id: String, done: (String?) -> Unit) = run(done) {
        val v = review(id) ?: throw UserError("That receipt is no longer in the Inbox.")
        if (v.amount.check || v.duplicate != null) throw UserError("Open the receipt to check it first.")
        postReceipt(id, ReceiptDraft(v.merchant.text, v.amount.text, v.date, v.categoryId, v.accountId))
    }

    override fun undoAcceptReceipt(id: String) = run({}) { receiptRepo().unaccept(id) }

    override fun discardReceipt(id: String, done: (String?) -> Unit) = run(done) {
        val r = receiptRepo()
        val row = r.get(id)
        if (!r.discard(id)) throw UserError("That receipt can't be discarded.")
        row?.let { receiptFiles?.delete(it.localFileReference) }
    }

    override fun retryReceipt(id: String) {
        run({ processReceipts() }) { receiptRepo().requeue(id) }
    }

    private fun message(t: Throwable): String = when (t) {
        is UserError -> t.message ?: "Check the entry."
        is EngineException.InvalidAmountText -> "Enter an amount, like 25000 or 25k."
        is EngineException.InvalidAmount -> "The amount must be more than zero."
        is EngineException.RepaymentExceedsOutstanding -> "That's more than what's outstanding."
        is EngineException.ArchivedAccount -> "That account is archived."
        is EngineException.UnknownAccount -> "Choose an account."
        is EngineException.TransferSameAccount -> "Choose two different accounts."
        is EngineException.TransferNeedsDestination -> "Choose the account to move money to."
        is EngineException.InvalidCounterparty -> "Enter the person's name."
        is EngineException.Overflow -> "That amount is too large."
        is IllegalArgumentException -> t.message ?: "Check the entry."
        else -> "Couldn't save that. Nothing was changed."
    }

}
