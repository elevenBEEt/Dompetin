package app.dompetin.data

import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.Dashboard
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.Period
import app.dompetin.bridge.PeriodKind
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import app.dompetin.bridge.nativeengine.EngineException
import app.dompetin.database.BackupException
import app.dompetin.database.BackupFormat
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
import app.dompetin.ui.BreakdownUi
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
import app.dompetin.database.ReceiptEntity
import app.dompetin.database.ReceiptRepository
import app.dompetin.database.ReceiptStatus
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
                runCatching { receiptFiles?.keepOnly(r.fileNames()) }
            }
            refresh()
        }
        processReceipts()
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
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

    private fun whenText(ms: Long): String {
        val d = localDate(ms)
        val today = localDate(clock())
        val t = Instant.ofEpochMilli(ms).atZone(zone()).format(time)
        return when (d) {
            today -> "Today, $t"
            today.minusDays(1) -> "Yesterday, $t"
            else -> d.format(monthDay)
        }
    }

    private fun dayText(day: Long): String {
        val today = repo.today()
        return when (day) {
            today -> "Today"
            today - 1 -> "Yesterday"
            else -> LocalDate.ofEpochDay(day).format(monthDay)
        }
    }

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

        val rows = recent.map { row(it, catNames, accountNames) }
        val details = recent.associate { it.id to detail(it, catNames, accountNames) }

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
                "In counted accounts" to fmt(s.available),
                "Bills due this period" to "− ${fmt(s.reservedBills)}",
                "Money I owe" to "− ${fmt(s.reservedDebts)}",
                "Savings reserve" to "− ${fmt(s.savingsReserve)}",
                "Safe to Spend" to fmt(s.safe),
            ),
            dailyLine = if (accounts.isEmpty()) null else when (s.remainingDays) {
                1L -> "${fmt(s.daily)} for today"
                else -> "${fmt(s.daily)} a day for ${s.remainingDays} days"
            },
            needsSetup = accounts.isEmpty(),
        )

        val owedToMe = d.iou.filter { it.owedToMe.minor > 0 }.map { b ->
            OwedPersonUi(
                b.counterparty, initials(b.counterparty).take(1), b.counterparty,
                "Paid ${fmt(b.repaidToMe)} of ${fmt(b.lent)}", fmt(b.owedToMe),
                engine.ratioPermille(b.repaidToMe, b.lent) / 1000f, "Lent · ${dayText(b.lastDay)}",
                OwedDirection.OwedToMe,
            )
        }
        val iOwe = d.iou.filter { it.iOwe.minor > 0 }.map { b ->
            OwedPersonUi(
                b.counterparty, initials(b.counterparty).take(1), b.counterparty,
                "Repaid ${fmt(b.repaidByMe)} of ${fmt(b.borrowed)}", fmt(b.iOwe),
                engine.ratioPermille(b.repaidByMe, b.borrowed) / 1000f, "Borrowed · ${dayText(b.lastDay)}",
                OwedDirection.IOwe,
            )
        }
        val settled = d.iou.filter { it.owedToMe.minor == 0L && it.iOwe.minor == 0L }.map { b ->
            OwedPersonUi(b.counterparty, initials(b.counterparty).take(1), b.counterparty, "Settled", fmt(zero), 1f, "Last entry ${dayText(b.lastDay)}", settled = true)
        }
        val owed = OwedUi(fmt(d.owedToMe), owedToMe, fmt(d.iOwe), iOwe, settled)

        val bills = repo.bills().filter { it.paidTransactionId == null }.map { b ->
            val overdue = b.dueDay < repo.today()
            BillRowUi(
                b.id, b.name, fmt(Money(b.amountMinor, b.currencyCode, b.currencyScale)),
                (if (overdue) "Overdue since " else "Due ") + LocalDate.ofEpochDay(b.dueDay).format(monthDay) + (if (b.recurring) ", monthly" else ""),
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
            lastBackup = when {
                place?.autoFailed == true -> "The last automatic backup failed. Choose the folder again or tap Back up now."
                else -> repo.setting(BackupStore.LAST_BACKUP_KEY)?.toLongOrNull()?.let { "Last backup: ${localDateTime(it)}" } ?: "Not backed up yet"
            },
            backupFolder = place?.folderName,
            autoBackup = place?.auto == true,
            backupPassword = place?.password != null,
            backupFailed = place?.autoFailed == true,
        )

        val defaultAccount = repo.setting(LedgerRepository.KEY_DEFAULT_ACCOUNT)?.takeIf { id -> accounts.any { it.id == id } }
            ?: accounts.firstOrNull { it.includeInSafeToSpend }?.id ?: accounts.firstOrNull()?.id
        val form = EntryFormUi(
            accounts = accounts.map { ChoiceUi(it.id, it.name) },
            expenseCategories = cats.filter { it.transactionType == "Expense" }.map { ChoiceUi(it.id, it.name) },
            incomeCategories = cats.filter { it.transactionType == "Income" }.map { ChoiceUi(it.id, it.name) },
            people = repo.people(),
            defaultAccountId = defaultAccount,
        )

        val cards = receipts?.let { receiptCards(it, catNames, defaultAccount) }
        _state.value = AppUi(home, emptyList(), owed, stats(d), emptyList(), settings, form, details, receipts = cards)
    }

    private fun row(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>): ActivityRowUi {
        val k = TxKind.valueOf(t.type)
        val title = title(t, k, accounts)
        val (amountTone, avatarTone) = when (k) {
            TxKind.Expense -> Tone.Error to Tone.Neutral
            TxKind.Income, TxKind.Refund -> Tone.Safe to Tone.Safe
            TxKind.Transfer -> Tone.Transfer to Tone.Transfer
            TxKind.MoneyLent, TxKind.IouRepaymentReceived -> Tone.Owed to Tone.Owed
            TxKind.MoneyBorrowed, TxKind.IouRepaymentPaid -> Tone.Review to Tone.Review
            TxKind.BalanceAdjustment -> Tone.Neutral to Tone.Neutral
        }
        val badge = when (k) {
            TxKind.MoneyLent -> BadgeUi("Owed to Me", Tone.Owed)
            TxKind.MoneyBorrowed -> BadgeUi("I Owe", Tone.Review)
            TxKind.Transfer -> BadgeUi("Transfer", Tone.Transfer)
            else -> BadgeUi(t.categoryId?.let { cats[it] } ?: kindLabel(k), if (k == TxKind.Income) Tone.Safe else Tone.Neutral)
        }
        val filter = when (k) {
            TxKind.MoneyLent, TxKind.MoneyBorrowed, TxKind.IouRepaymentReceived, TxKind.IouRepaymentPaid -> ActivityFilter.Owed
            TxKind.Transfer -> ActivityFilter.Transfer
            else -> ActivityFilter.All
        }
        return ActivityRowUi(t.id, initials(title), title, badge, whenText(t.transactionDate), fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale)), amountTone, avatarTone, filter)
    }

    private fun title(t: TransactionEntity, k: TxKind, accounts: Map<String, String>): String =
        t.merchant?.takeIf { it.isNotBlank() } ?: t.description?.takeIf { it.isNotBlank() } ?: t.counterparty
            ?: if (k == TxKind.Transfer) "To ${accounts[t.destinationAccountId] ?: "account"}" else kindLabel(k)

    private fun detail(t: TransactionEntity, cats: Map<String, String>, accounts: Map<String, String>): TxDetailUi {
        val k = TxKind.valueOf(t.type)
        val lines = buildList {
            add("Type" to kindLabel(k))
            add("Date" to Instant.ofEpochMilli(t.transactionDate).atZone(zone()).format(fullDate))
            add("Account" to (accounts[t.accountId] ?: "—") + (t.destinationAccountId?.let { " → ${accounts[it] ?: "—"}" } ?: ""))
            t.categoryId?.let { cats[it] }?.let { add("Category" to it) }
            t.counterparty?.let { add("Person" to it) }
        }
        val entryKind = when (k) {
            TxKind.Expense -> EntryKind.Expense
            TxKind.Income -> EntryKind.Income
            TxKind.Transfer -> EntryKind.Transfer
            TxKind.MoneyLent -> EntryKind.Lent
            TxKind.MoneyBorrowed -> EntryKind.Borrowed
            else -> null
        }
        val draft = EntryDraft(
            entryKind ?: EntryKind.Expense, t.amountMinor.toString(), t.merchant ?: "", t.categoryId,
            t.accountId, t.destinationAccountId, t.counterparty ?: "", t.id,
        )
        return TxDetailUi(t.id, title(t, k, accounts), fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale)), lines, draft,
            editable = entryKind != null && !t.idempotencyKey.startsWith("bill:"))
    }

    private val periodLabels = listOf("This week", "This month", "Last month", "This year")

    private fun statsPeriod(i: Int, today: Long): Period = when (i) {
        0 -> engine.period(PeriodKind.Week, today)
        1 -> engine.period(PeriodKind.Month, today)
        2 -> engine.period(PeriodKind.Month, engine.period(PeriodKind.Month, today).startDay - 1)
        else -> LocalDate.ofEpochDay(today).year.let { y -> Period(engine.dayFromDate(y, 1, 1), engine.dayFromDate(y, 12, 31)) }
    }

    private suspend fun sum(xs: List<Money>): Money = xs.fold(zero) { a, b -> engine.add(a, b) }

    private suspend fun breakdown(title: String, center: String, items: List<Pair<String, Money>>, empty: String): BreakdownUi {
        val nonZero = items.filter { it.second.minor > 0 }
        val shares = engine.shares(nonZero.map { it.second })
        val tones = listOf(Tone.Safe, Tone.Owed, Tone.Review, Tone.Transfer, Tone.Error, Tone.Neutral)
        val segs = nonZero.zip(shares).mapIndexed { i, (item, sh) ->
            StatsSegmentUi(item.first, "${sh.percent}%", fmt(item.second), sh.percent / 100f, sh.barPermille / 1000f, tones[i % tones.size])
        }
        val n = segs.size
        return BreakdownUi(title, center, compact(sum(nonZero.map { it.second })), if (n == 1) "1 item" else "$n items", segs, empty)
    }

    private suspend fun stats(d: Dashboard): StatsUi {
        val today = repo.today()
        val p = statsPeriod(statsIndex, today)
        val r = repo.report(p)
        val elapsed = (minOf(today, p.endDay) - p.startDay + 1).coerceAtLeast(1)
        val left = if (today in p.startDay..p.endDay) p.endDay - today + 1 else 0
        val up = r.net.minor >= 0
        val kept = engine.signedPercent(r.net, r.income)
        val label = periodLabels[statsIndex]
        return StatsUi(
            dailyAvg = compact(engine.dailyAverage(r.spent, elapsed)),
            remainingPct = if (left == 1L) "1 day" else "$left days",
            entries = r.entries.toString(),
            surplus = fmt(if (up) r.net else engine.subtract(zero, r.net)),
            surplusIncome = fmt(r.income),
            surplusSpent = fmt(r.spent),
            keptPct = when { kept == null -> "No income"; kept >= 0 -> "$kept% kept"; else -> "Overspent" },
            keptFraction = engine.ratioPermille(r.net, r.income) / 1000f,
            breakdowns = mapOf(
                StatsMode.All to breakdown("Spending & Income", "Volume", listOf("Income" to r.income, "Spending" to r.spent, "Lent Out" to r.lent, "Transfers" to r.transferred), "No activity in this period."),
                StatsMode.Spending to breakdown("Spending Breakdown", "Spent", r.spendingByCategory.map { it.label to it.amount }, "No spending in this period."),
                StatsMode.Income to breakdown("Income Breakdown", "Income", r.incomeByCategory.map { it.label to it.amount }, "No income in this period."),
                StatsMode.Owed to breakdown("Owed Breakdown", "Owed", d.iou.map { it.counterparty to it.owedToMe }, "Nobody owes you right now."),
            ),
            periodLabels = periodLabels,
            periodIndex = statsIndex,
            surplusTitle = if (up) "Surplus, ${label.lowercase(Locale.ENGLISH)}" else "Deficit, ${label.lowercase(Locale.ENGLISH)}",
            surplusUp = up,
            remainingLabel = "Days Left",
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

    override fun prefill(text: String, done: (EntryDraft) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val draft = mutex.withLock {
                val q = runCatching { engine.parseQuickAdd(text, zero) }.getOrNull()
                    ?: return@withLock EntryDraft(note = text.trim())
                val words = q.note.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                val first = words.firstOrNull()?.lowercase(Locale.ENGLISH)
                val (kind, person, note) = when {
                    first in setOf("lent", "pinjamkan", "minjemin") && words.size >= 2 ->
                        Triple(EntryKind.Lent, words.drop(1).joinToString(" "), "")
                    first in setOf("borrowed", "pinjam", "ngutang") && words.size >= 2 -> {
                        val rest = words.drop(1).let { if (it.firstOrNull()?.lowercase(Locale.ENGLISH) in setOf("from", "dari") && it.size > 1) it.drop(1) else it }
                        Triple(EntryKind.Borrowed, rest.joinToString(" "), "")
                    }
                    q.isIncome -> Triple(EntryKind.Income, "", q.note)
                    else -> Triple(EntryKind.Expense, "", q.note)
                }
                val suggested = if (kind == EntryKind.Expense || kind == EntryKind.Income) {
                    runCatching { repo.suggestCategory(note) }.getOrNull()?.let { name -> repo.categories().firstOrNull { it.name == name }?.id }
                } else null
                EntryDraft(kind, q.amount.minor.toString(), note, suggested, person = person)
            }
            done(draft)
        }
    }

    override fun save(draft: EntryDraft, done: (String?) -> Unit) = run(done) {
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
        val id = UUID.randomUUID().toString()
        val old = draft.editingId?.let { repo.transaction(it) }
        val input = TransactionInput(
            LedgerTransaction(
                id, UUID.randomUUID().toString(), kind, money, account,
                if (kind == TxKind.Transfer) draft.toAccountId else null, TxStatus.Posted,
                counterparty = if (iou) person else null,
            ),
            occurredAt = old?.transactionDate ?: clock(),
            categoryId = if (kind == TxKind.Expense || kind == TxKind.Income) draft.categoryId else null,
            merchant = draft.note.trim().ifEmpty { null },
        )
        if (old != null) repo.replace(old.id, input) else repo.post(input)
        repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, account)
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
    }

    override fun setAutoBackup(on: Boolean) = run({}) { place?.auto = on }

    override fun setBackupPassword(password: String?, done: (String?) -> Unit) = run(done) {
        val p = place ?: throw UserError("Backup isn't available here.")
        withContext(Dispatchers.Default) { p.setPassword(password?.takeIf { it.isNotEmpty() }) }
        p.lastFingerprint = null // the next automatic backup uses the new password even if nothing else changed
    }

    override fun backupNow(done: (String?) -> Unit) = run(done) { backupToFolder() }

    /** Called when the user leaves the app: one backup a day, only if something changed since the last one. */
    fun autoBackupIfDue() = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        mutex.withLock {
            val p = place ?: return@withLock
            if (!p.auto || !p.hasFolder || backups == null) return@withLock
            val last = repo.setting(BackupStore.LAST_BACKUP_KEY)?.toLongOrNull()
            if (last != null && localDate(last) == localDate(clock())) return@withLock
            try {
                if (withContext(Dispatchers.Default) { backups.fingerprint() } == p.lastFingerprint) return@withLock
                backupToFolder()
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                p.autoFailed = true
            }
            runCatching { refresh() }
        }
    }

    private suspend fun backupToFolder() {
        val p = folder()
        val now = clock()
        val (bytes, fingerprint) = withContext(Dispatchers.Default) { store().exportWithFingerprint(p.password) }
        val name = "${BackupPlace.PREFIX}${Instant.ofEpochMilli(now).atZone(zone()).format(fileStamp)}.${BackupFormat.FILE_EXTENSION}"
        try {
            withContext(Dispatchers.IO) {
                p.write(name, bytes)
                p.list().drop(BackupPlace.KEEP).forEach { old -> runCatching { p.delete(old.id) } }
            }
        } catch (e: java.io.IOException) {
            throw UserError("Couldn't save to the backup folder. Choose the folder again.")
        } catch (e: SecurityException) {
            throw UserError("Couldn't save to the backup folder. Choose the folder again.")
        }
        repo.putSetting(BackupStore.LAST_BACKUP_KEY, now.toString())
        p.lastFingerprint = fingerprint
        p.autoFailed = false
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
            val err = mutex.withLock {
                val e = try {
                    val bytes = read(source)
                    store().restore(bytes, passwordFor(password))
                    receipts?.let { r -> runCatching { receiptFiles?.keepOnly(r.fileNames()) } }
                    place?.lastFingerprint = null
                    null
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    backupMessage(t)
                }
                runCatching { refresh() }
                e
            }
            done(err)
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

    private suspend fun receiptCards(r: ReceiptRepository, catNames: Map<String, String>, defaultAccount: String?): List<ReceiptCardUi> =
        r.open().map { row ->
            val state = stateOf(row)
            val conf = ReceiptRepository.decodeConfidence(row.confidence)
            val warnings = ReceiptRepository.decodeWarnings(row.warnings)
            val name = row.merchant?.let { m -> runCatching { r.alias(m)?.name }.getOrNull() ?: m }
            val category = if (state == ReceiptState.Review) r.suggestCategory(name, row.merchant, row.categoryHint)?.let { catNames[it] } else null
            val dup = state == ReceiptState.Review && r.duplicates(row.id, row.extractedAmountMinor, row.currencyCode, row.extractedDate).any
            val needsCheck = row.extractedAmountMinor == null || conf["total"] == Confidence.Low || row.extractedDate == null ||
                conf["date"] == Confidence.Low || warnings.any { it !is ReceiptWarning.NoMerchant } || dup
            ReceiptCardUi(
                id = row.id,
                title = name ?: if (state == ReceiptState.Waiting || state == ReceiptState.Reading) "New receipt" else "Receipt",
                amount = row.extractedAmountMinor?.let { fmt(Money(it, row.currencyCode, row.currencyScale)) },
                meta = when (state) {
                    ReceiptState.Waiting, ReceiptState.Reading -> "Reading the text on this phone…"
                    ReceiptState.Failed -> "Couldn't read it. Retry or type it in."
                    ReceiptState.Review -> listOfNotNull(row.extractedDate?.let { dayText(it) } ?: "No date", category).joinToString(" · ")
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
        is ReceiptWarning.AmbiguousDate -> "The date “${w.text}” can be read two ways. Enter the right one."
        ReceiptWarning.NoDate -> "No date found. It's saved as today unless you change it."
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
        val dups = r.duplicates(id, row.extractedAmountMinor, row.currencyCode, row.extractedDate)
        val duplicate = when {
            dups.sameImage.isNotEmpty() -> "You've added this photo before. Saving it again would record the spending twice."
            dups.similarEntries.isNotEmpty() -> dups.similarEntries.first().let { t ->
                "There's already an entry for ${fmt(Money(t.amountMinor, t.currencyCode, t.currencyScale))} on ${localDate(t.transactionDate).format(monthDay)}" +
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
            date = ReceiptFieldUi(row.extractedDate?.let { LocalDate.ofEpochDay(it).format(dayFormat) }.orEmpty(), row.extractedDate == null || conf["date"] == Confidence.Low),
            categoryId = suggested,
            categories = ordered,
            accounts = accounts.map { ChoiceUi(it.id, it.name) },
            accountId = defaultAccount,
            warnings = ReceiptRepository.decodeWarnings(row.warnings).mapNotNull(::warningText),
            duplicate = duplicate,
            ocrRows = row.extractedText.orEmpty().lines().filter { it.isNotBlank() },
            failure = if (state == ReceiptState.Failed) when (row.failureReason) {
                "no-text" -> "No text was found in this photo. Retake it in good light, or type the details in."
                "missing" -> "This photo isn't on this phone (backups don't include photos yet). Type the details in."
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

    private fun day(text: String): Long? {
        val t = text.trim().replace('-', '/').replace('.', '/')
        if (t.isEmpty()) return null
        val d = runCatching { LocalDate.parse(t, dayParse) }.getOrNull() ?: throw UserError("Enter the date as day/month/year, like 21/12/2026.")
        if (d.toEpochDay() > repo.today()) throw UserError("That date is in the future.")
        return d.toEpochDay()
    }

    private suspend fun postReceipt(id: String, draft: ReceiptDraft) {
        val r = receiptRepo()
        val money = amount(draft.amountText)
        val account = draft.accountId ?: throw UserError("Choose an account.")
        val row = r.get(id) ?: throw UserError("That receipt is no longer in the Inbox.")
        val txId = UUID.randomUUID().toString()
        val input = TransactionInput(
            LedgerTransaction(txId, ReceiptRepository.keyFor(id, txId), TxKind.Expense, money, account, null, TxStatus.Posted),
            occurredAt = r.occurredAt(day(draft.dateText)),
            categoryId = draft.categoryId?.takeIf { c -> repo.categories().any { it.id == c && it.transactionType == "Expense" } },
            merchant = draft.merchant.trim().ifEmpty { null },
        )
        try { r.accept(id, input, row.merchant) } catch (e: IllegalStateException) { throw UserError("That receipt was discarded.") }
        repo.putSetting(LedgerRepository.KEY_DEFAULT_ACCOUNT, account)
    }

    override fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit) = run(done) { postReceipt(id, draft) }

    override fun quickAcceptReceipt(id: String, done: (String?) -> Unit) = run(done) {
        val v = review(id) ?: throw UserError("That receipt is no longer in the Inbox.")
        if (v.amount.check || v.date.check || v.duplicate != null) throw UserError("Open the receipt to check it first.")
        postReceipt(id, ReceiptDraft(v.merchant.text, v.amount.text, v.date.text, v.categoryId, v.accountId))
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
