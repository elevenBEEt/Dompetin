package app.dompetin.ui

import app.dompetin.designsystem.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.FitTxt
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface
import app.dompetin.designsystem.text
import app.dompetin.designsystem.tint

/** The four things you can add. The kind is chosen first, so it is never guessed. */
@Composable
fun AddButtons(onAdd: (EntryKind) -> Unit) {
    val c = DompetinTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(EntryKind.Expense, IconKind.ArrowDown, Tone.Neutral),
            Triple(EntryKind.Income, IconKind.ArrowUp, Tone.Safe),
            Triple(EntryKind.Lent, IconKind.Users, Tone.Owed),
            Triple(EntryKind.Transfer, IconKind.Swap, Tone.Neutral),
        ).forEach { (kind, icon, tone) ->
            Column(
                Modifier.weight(1f).cardSurface().clickable(role = Role.Button) { onAdd(kind) }.padding(horizontal = 3.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val plain = tone == Tone.Neutral
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (plain) c.secondary else tone.tint()), contentAlignment = Alignment.Center) {
                    DompetinIcon(icon, if (plain) c.label else tone.text(), size = 20.dp)
                }
                FitTxt(label(kind), DompetinType.button, c.label, min = 7.5.sp)
            }
        }
    }
}

/** On the button there is room for one short word; the sheet it opens has the full one. */
internal fun label(kind: EntryKind) = when (kind) {
    EntryKind.Expense -> tr("Expense", "Keluar")
    EntryKind.Income -> tr("Income", "Masuk")
    else -> title(kind)
}

private fun title(kind: EntryKind) = when (kind) {
    EntryKind.Expense -> tr("Expense", "Pengeluaran")
    EntryKind.Income -> tr("Income", "Pemasukan")
    EntryKind.Lent, EntryKind.Borrowed -> tr("Loan", "Utang")
    EntryKind.Transfer -> tr("Transfer", "Transfer")
}

/** Names to offer while [typed] is typed: the ones used lately, or everything that fits it. */
internal fun offersFor(typed: String, names: List<QuickLabelUi>): List<String> {
    val part = typed.trim()
    val fits = if (part.isEmpty() || names.any { it.label.equals(part, ignoreCase = true) }) names.filter { it.recent || it.label.equals(part, ignoreCase = true) }
    else names.filter { it.label.startsWith(part, ignoreCase = true) || it.label.contains(" $part", ignoreCase = true) }
    return fits.take(8).map { it.label }
}

/**
 * Adds one entry of a kind that was already chosen: how much, what it was, Save. Category, account and day are filled in
 * (from the last time this name was used) and shown in one line; tapping the line changes them.
 */
@Composable
fun AddSheet(
    form: EntryFormUi,
    initial: EntryDraft,
    onCancel: () -> Unit,
    ledger: LedgerActions,
    onSave: (EntryDraft, accountPicked: Boolean, report: (String?) -> Unit) -> Unit,
) {
    val c = DompetinTheme.colors
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var amount by rememberSaveable { mutableStateOf(initial.amountText) }
    var name by rememberSaveable { mutableStateOf(initial.person.ifEmpty { initial.note }) }
    var note by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(initial.categoryId) }
    var account by rememberSaveable { mutableStateOf(initial.accountId ?: form.defaultAccountId) }
    var toAccount by rememberSaveable { mutableStateOf(initial.toAccountId) }
    var date by rememberSaveable { mutableStateOf("") }
    /** Chosen by hand: a name no longer changes it. */
    var categoryPicked by rememberSaveable { mutableStateOf(false) }
    var accountPicked by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    var bookmark by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    /** The name [category] and [account] were looked up for: Save waits for it, so it never stores another name's. */
    var lookedUp by remember { mutableStateOf<String?>(null) }

    val loan = kind == EntryKind.Lent || kind == EntryKind.Borrowed
    val transfer = kind == EntryKind.Transfer
    LaunchedEffect(kind, name) {
        val d = ledger.defaultsFor(kind, name)
        if (!categoryPicked) category = d.categoryId
        if (!accountPicked) account = d.accountId ?: form.defaultAccountId
        lookedUp = name
    }
    val targets = form.accounts.filter { it.id != account }
    val target = toAccount?.takeIf { id -> targets.any { it.id == id } } ?: targets.singleOrNull()?.id
    val amountFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (amount.isEmpty()) amountFocus.requestFocus() }

    fun save() {
        if (saving || lookedUp != name) return
        saving = true
        onSave(
            EntryDraft(
                kind, amount, if (loan) note else if (transfer) "" else name, category.takeIf { !loan && !transfer }, account,
                target.takeIf { transfer }, if (loan) name else "", dateText = date, newId = initial.newId,
            ),
            accountPicked,
        ) { error = it; saving = false }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(title(kind))
        if (loan) SegmentedControl(listOf(tr("I lent", "Dia pinjam ke aku"), tr("I borrowed", "Aku pinjam ke dia")), if (kind == EntryKind.Lent) 0 else 1, { kind = if (it == 0) EntryKind.Lent else EntryKind.Borrowed; error = null })
        val marks = form.bookmarks.filter { it.draft.kind == kind }
        if (marks.isNotEmpty()) ChoiceRow(tr("Bookmarks", "Tersimpan"), marks.map { ChoiceUi(it.id, it.label) }, bookmark, { id ->
            val d = marks.first { it.id == id }.draft
            bookmark = id
            amount = d.amountText; name = if (loan) d.person else d.note; note = if (loan) d.note else ""
            category = d.categoryId; categoryPicked = true
            if (d.accountId != null) { account = d.accountId; accountPicked = true }
            toAccount = d.toAccountId; error = null
        }, Tone.Neutral)

        val read by produceState<AmountUi?>(null, amount) { value = if (amount.isBlank()) null else ledger.readAmount(amount) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(
                tr("How much", "Berapa"), amount, { amount = it; error = null }, placeholder = "0", numeric = true, large = true,
                focus = amountFocus, onIme = { if (transfer) save() else nameFocus.requestFocus() }, last = transfer,
            )
            Note(read?.warning) { Txt(it, DompetinType.caption13, c.reviewText, modifier = Modifier.padding(start = 4.dp)) }
        }
        if (transfer) {
            ChoiceRow(tr("From", "Dari"), form.accounts, account, { account = it; accountPicked = true; error = null })
            if (form.accounts.size > 1) ChoiceRow(tr("To", "Ke"), targets, target, { toAccount = it; error = null })
            else Txt(tr("To move money you need a second account. Add one in Settings.", "Untuk memindahkan uang kamu butuh rekening kedua. Tambahkan di Pengaturan."), DompetinType.body, c.labelSecondary)
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(
                when (kind) { EntryKind.Expense -> tr("What for", "Untuk apa"); EntryKind.Income -> tr("Where from", "Dari mana"); EntryKind.Lent -> tr("Lent to", "Siapa yang pinjam"); else -> tr("Borrowed from", "Pinjam ke siapa") },
                name, { name = it; error = null }, placeholder = when (kind) { EntryKind.Expense -> tr("Lunch", "Makan siang"); EntryKind.Income -> tr("Allowance", "Uang saku"); else -> tr("Name", "Nama") },
                focus = nameFocus, onIme = ::save, last = true,
            )
            val names = if (loan) form.people.map { QuickLabelUi(it, income = false, recent = true) } else form.labels.filter { it.income == (kind == EntryKind.Income) }
            val offers = offersFor(name, names)
            Expandable(offers.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    offers.forEach { o -> Chip(o, o.equals(name.trim(), ignoreCase = true), { name = o; error = null }, tone = if (loan) Tone.Owed else Tone.Safe) }
                }
            }
        }

        val day = when (date) { "" -> tr("today", "hari ini"); form.yesterday -> tr("yesterday", "kemarin"); else -> date }
        val into = kind == EntryKind.Income || kind == EntryKind.Borrowed
        val line = listOfNotNull(
            if (loan || transfer) null else (form.expenseCategories + form.incomeCategories).firstOrNull { it.id == category }?.label ?: tr("No category", "Tanpa kategori"),
            if (transfer) null else form.accounts.firstOrNull { it.id == account }?.let { (if (into) tr("into ", "ke ") else tr("from ", "dari ")) + it.label } ?: tr("choose an account", "pilih rekening"),
            day,
        ).joinToString(", ").replaceFirstChar { it.uppercase() }
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Txt(line, DompetinType.body, c.labelSecondary, modifier = Modifier.weight(1f))
            Txt(if (more) tr("Done", "Selesai") else tr("Change", "Ubah"), DompetinType.button, c.safeText)
        }
        Expandable(more) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!loan && !transfer) ChoiceRow(tr("Category", "Kategori"), if (kind == EntryKind.Income) form.incomeCategories else form.expenseCategories, category, { category = if (category == it) null else it; categoryPicked = true })
                if (!transfer) ChoiceRow(if (into) tr("Into account", "Masuk ke") else tr("Paid from", "Dibayar dari"), form.accounts, account, { account = it; accountPicked = true; error = null })
                DateChoice(date, form.yesterday) { date = it; error = null }
                if (loan) Field(tr("Note", "Catatan"), note, { note = it }, placeholder = tr("Optional", "Boleh kosong"))
            }
        }
        ErrorLine(error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("Cancel", "Batal"), ButtonKind.Secondary, onCancel, Modifier.weight(1f))
            PillButton(tr("Save", "Simpan"), ButtonKind.Primary, ::save, Modifier.weight(1f), enabled = !saving && lookedUp == name)
        }
    }
}
