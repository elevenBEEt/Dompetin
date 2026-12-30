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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinSwitch
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt

/** Shows 200000 as 200.000 while it is typed. Only the display: the field keeps the digits, and Rust still reads the amount. */
internal object Thousands : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        if (digits.length < 4 || !digits.all { it in '0'..'9' }) return TransformedText(text, OffsetMapping.Identity)
        val out = StringBuilder()
        // Where the cursor goes for each place between the digits: before a dot, never after it.
        val shownAt = IntArray(digits.length + 1)
        digits.forEachIndexed { i, d ->
            if (i > 0 && (digits.length - i) % 3 == 0) out.append('.')
            out.append(d)
            shownAt[i + 1] = out.length
        }
        return TransformedText(AnnotatedString(out.toString()), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = shownAt[offset]
            override fun transformedToOriginal(offset: Int) = shownAt.indexOfLast { it <= offset }
        })
    }
}

/** The dots come by themselves, so one typed by hand is ignored, and a pasted "200.000" or "Rp 200.000" keeps its digits. */
internal fun typedAmount(old: String, new: String): String {
    val digits = new.filter { it in '0'..'9' }
    val dotTyped = new.length == old.length + 1 && digits == old
    val grouped = Regex("(Rp ?)?\\d{1,3}([.,]\\d{3})+").matches(new.trim())
    return if (dotTyped || grouped) digits else new
}

/** Labelled single-line input in the pill style. */
@Composable
fun Field(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    placeholder: String = "",
    numeric: Boolean = false,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    /** For the number a form is about. */
    large: Boolean = false,
    focus: FocusRequester? = null,
    /** What the keyboard's own button does; [last] = it finishes the form instead of going on. */
    onIme: (() -> Unit)? = null,
    last: Boolean = false,
) {
    val c = DompetinTheme.colors
    val style = if (large) DompetinType.h1.copy(fontSize = 24.sp, lineHeight = 30.sp) else DompetinType.body
    Column(modifier.fillMaxWidth()) {
        Txt(label, DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Box(
            Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).heightIn(min = 46.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Txt(placeholder, style, c.labelTertiary, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = { onValue(if (numeric) typedAmount(value, it) else it) }, singleLine = true,
                textStyle = style.copy(color = c.label),
                cursorBrush = SolidColor(c.safe),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when { numeric -> KeyboardType.Number; password -> KeyboardType.Password; else -> KeyboardType.Text },
                    capitalization = if (numeric || password) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = !password,
                    imeAction = when { onIme == null -> ImeAction.Unspecified; last -> ImeAction.Done; else -> ImeAction.Next },
                ),
                keyboardActions = if (onIme == null) KeyboardActions.Default else KeyboardActions { onIme() },
                visualTransformation = when { password -> PasswordVisualTransformation(); numeric -> Thousands; else -> VisualTransformation.None },
                modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label },
            )
        }
    }
}

@Composable
fun ChoiceRow(label: String, choices: List<ChoiceUi>, selected: String?, onSelect: (String) -> Unit, tone: Tone = Tone.Safe) {
    val c = DompetinTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Txt(label, DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { ch -> Chip(ch.label, ch.id == selected, { onSelect(ch.id) }, tone = tone) }
        }
    }
}

@Composable
internal fun SheetHeader(title: String, subtitle: String? = null) {
    val c = DompetinTheme.colors
    Txt(title, DompetinType.sheetTitle, c.label)
    if (subtitle != null) Txt(subtitle, DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 2.dp))
}

/** A sentence that opens where it belongs, and is still readable while it closes. */
@Composable
internal fun Note(text: String?, content: @Composable (String) -> Unit) {
    var last by remember { mutableStateOf(text) }
    if (text != null && text != last) last = text
    Expandable(text != null) { last?.let { content(it) } }
}

@Composable
internal fun ErrorLine(error: String?) {
    Note(error) { Txt(it, DompetinType.body, DompetinTheme.colors.errorText) }
}

@Composable
private fun SaveRow(saveLabel: String, onCancel: () -> Unit, onSave: () -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton(tr("Cancel", "Batal"), ButtonKind.Secondary, onCancel, Modifier.weight(1f))
        PillButton(saveLabel, ButtonKind.Primary, onSave, Modifier.weight(1f), enabled = enabled)
    }
}

/** Edit or duplicate an entry, with every field open; new ones start in [AddSheet]. Rust parses the amount and validates everything on save. */
@Composable
fun EntrySheet(
    form: EntryFormUi,
    initial: EntryDraft,
    onCancel: () -> Unit,
    onSave: (EntryDraft, (String?) -> Unit) -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var amount by rememberSaveable { mutableStateOf(initial.amountText) }
    var note by rememberSaveable { mutableStateOf(initial.note) }
    var category by rememberSaveable { mutableStateOf(initial.categoryId) }
    var account by rememberSaveable { mutableStateOf(initial.accountId ?: form.defaultAccountId) }
    var toAccount by rememberSaveable { mutableStateOf(initial.toAccountId) }
    var person by rememberSaveable { mutableStateOf(initial.person) }
    var date by rememberSaveable { mutableStateOf(initial.dateText) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (initial.duplicate) SheetHeader(tr("Duplicate entry", "Duplikat catatan"), tr("Saved as a new entry. The original stays as it is.", "Disimpan sebagai catatan baru. Yang asli tidak berubah.")) else SheetHeader(tr("Edit entry", "Ubah catatan"))
        SegmentedControl(EntryKind.entries.map { it.label }, kind.ordinal, { kind = EntryKind.entries[it]; error = null })
        Field(tr("Amount", "Jumlah"), amount, { amount = it; error = null }, placeholder = "25.000", numeric = true, large = true)
        when (kind) {
            EntryKind.Lent, EntryKind.Borrowed -> {
                Field(if (kind == EntryKind.Lent) tr("Lent to", "Siapa yang pinjam") else tr("Borrowed from", "Pinjam ke siapa"), person, { person = it; error = null }, placeholder = tr("Name", "Nama"))
                if (form.people.isNotEmpty()) ChoiceRow(tr("People you've added", "Orang yang pernah dicatat"), form.people.map { ChoiceUi(it, it) }, person, { person = it }, Tone.Owed)
            }
            else -> {}
        }
        Field(if (kind == EntryKind.Expense) tr("What for", "Untuk apa") else tr("Note", "Catatan"), note, { note = it }, placeholder = if (kind == EntryKind.Income) tr("Allowance", "Uang saku") else if (kind == EntryKind.Expense) tr("Lunch", "Makan siang") else tr("Optional", "Boleh kosong"))
        when (kind) {
            EntryKind.Expense -> ChoiceRow(tr("Category", "Kategori"), form.expenseCategories, category, { category = if (category == it) null else it })
            EntryKind.Income -> ChoiceRow(tr("Category", "Kategori"), form.incomeCategories, category, { category = if (category == it) null else it })
            else -> {}
        }
        val accountLabel = when (kind) {
            EntryKind.Income, EntryKind.Borrowed -> tr("Into account", "Masuk ke")
            EntryKind.Transfer -> tr("From account", "Dari rekening")
            else -> tr("Paid from", "Dibayar dari")
        }
        ChoiceRow(accountLabel, form.accounts, account, { account = it; error = null })
        if (kind == EntryKind.Transfer) ChoiceRow(tr("To account", "Ke rekening"), form.accounts.filter { it.id != account }, toAccount, { toAccount = it; error = null }, Tone.Transfer)
        DateChoice(date, form.yesterday) { date = it; error = null }
        ErrorLine(error)
        SaveRow(if (initial.editingId != null) tr("Save changes", "Simpan perubahan") else tr("Save", "Simpan"), onCancel, {
            saving = true
            val cat = category?.takeIf { id ->
                (kind == EntryKind.Expense && form.expenseCategories.any { it.id == id }) || (kind == EntryKind.Income && form.incomeCategories.any { it.id == id })
            }
            onSave(EntryDraft(kind, amount, note, cat, account, toAccount, person, initial.editingId, date, initial.newId, initial.duplicate)) { error = it; saving = false }
        }, enabled = !saving)
    }
}

/** Today or yesterday with one tap; any other day is typed. [value] is the form's date text, empty = today. */
@Composable
internal fun DateChoice(value: String, yesterday: String, onValue: (String) -> Unit) {
    var other by rememberSaveable { mutableStateOf(value.isNotEmpty() && value != yesterday) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceRow(
            tr("Date", "Tanggal"), listOf(ChoiceUi("today", tr("Today", "Hari ini")), ChoiceUi("yesterday", tr("Yesterday", "Kemarin")), ChoiceUi("other", tr("Another day", "Hari lain"))),
            when { other -> "other"; value.isEmpty() -> "today"; else -> "yesterday" },
            { id ->
                other = id == "other"
                onValue(if (id == "yesterday") yesterday else if (other && value != yesterday) value else "")
            },
        )
        Expandable(other) { Field(tr("Day", "Tanggal"), value, onValue, placeholder = tr("dd/mm/yyyy", "hh/bb/tttt")) }
    }
}

@Composable
fun DetailSheet(detail: TxDetailUi, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onDuplicate: () -> Unit = {}, onBookmark: () -> Unit = {}) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeader(detail.title)
        Txt(detail.amount, DompetinType.hero, c.label)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            detail.lines.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt(k, DompetinType.body, c.labelSecondary)
                    Txt(v, DompetinType.body, c.label, maxLines = 1)
                }
            }
        }
        if (detail.repeatable) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("Duplicate", "Duplikat"), ButtonKind.Secondary, onDuplicate, Modifier.weight(1f))
            PillButton(if (detail.bookmarkId == null) tr("Bookmark", "Tandai") else tr("Unbookmark", "Hapus tanda"), ButtonKind.Secondary, onBookmark, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("Delete", "Hapus"), ButtonKind.Secondary, onDelete, Modifier.weight(1f))
            if (detail.editable) PillButton(tr("Edit", "Ubah"), ButtonKind.Primary, onEdit, Modifier.weight(1f))
            else PillButton(tr("Close", "Tutup"), ButtonKind.Primary, onClose, Modifier.weight(1f))
        }
    }
}

/** Partial or full repayment. Full posts exactly what is outstanding; Rust rejects more than that. */
@Composable
fun RepaySheet(person: OwedPersonUi, full: Boolean, accounts: List<ChoiceUi>, defaultAccount: String?, onCancel: () -> Unit, onSave: (String?, String?, (String?) -> Unit) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var account by rememberSaveable { mutableStateOf(defaultAccount) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val toMe = person.direction == OwedDirection.OwedToMe
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(
            if (toMe) tr("${person.name} paid you back", "${person.name} bayar utang ke kamu") else tr("Pay back ${person.name}", "Bayar utang ke ${person.name}"),
            tr("Still owed: ${person.amount}", "Sisa utang: ${person.amount}"),
        )
        if (!full) Field(tr("Amount", "Jumlah"), amount, { amount = it; error = null }, placeholder = "50.000", numeric = true)
        ChoiceRow(if (toMe) tr("Into account", "Masuk ke") else tr("Paid from", "Dibayar dari"), accounts, account, { account = it; error = null }, Tone.Owed)
        ErrorLine(error)
        SaveRow(if (full) tr("Paid in full", "Lunas") else tr("Save repayment", "Simpan pembayaran"), onCancel, { onSave(if (full) null else amount, account) { error = it } })
    }
}

/** Letting go of a debt, all of it or part. Nothing is posted before Forgive is tapped here; Rust rejects more than is owed. */
@Composable
fun ForgiveSheet(person: OwedPersonUi, onCancel: () -> Unit, onSave: (String?, (String?) -> Unit) -> Unit) {
    var part by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val toMe = person.direction == OwedDirection.OwedToMe
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(
            if (toMe) tr("Forgive ${person.name}", "Ikhlaskan utang ${person.name}") else tr("${person.name} forgave you", "Utangmu diikhlaskan ${person.name}"),
            tr("Still owed: ${person.amount}", "Sisa utang: ${person.amount}"),
        )
        ChoiceRow(
            tr("How much", "Berapa"), listOf(ChoiceUi("all", tr("All of it", "Semuanya")), ChoiceUi("part", tr("Part of it", "Sebagian"))),
            if (part) "part" else "all", { part = it == "part"; error = null }, Tone.Owed,
        )
        Expandable(part) { Field(tr("Amount", "Jumlah"), amount, { amount = it; error = null }, placeholder = "50.000", numeric = true) }
        Txt(
            if (toMe) tr("This lowers what ${person.name} owes you. Your balances stay the same, and it doesn't count as spending.", "Utang ${person.name} ke kamu berkurang. Saldo kamu tetap, dan ini tidak dihitung sebagai pengeluaran.")
            else tr("This lowers what you owe, so less is set aside. Your balances stay the same, and it doesn't count as income.", "Utangmu berkurang, jadi yang perlu disisihkan juga berkurang. Saldo kamu tetap, dan ini tidak dihitung sebagai pemasukan."),
            DompetinType.body, DompetinTheme.colors.labelSecondary,
        )
        ErrorLine(error)
        SaveRow(if (toMe) tr("Forgive", "Ikhlaskan") else tr("Save", "Simpan"), onCancel, { onSave(if (part) amount else null) { error = it } })
    }
}

@Composable
fun AccountSheet(firstRun: Boolean, onCancel: () -> Unit, onSave: (String, AccountKindUi, String, Boolean, (String?) -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(AccountKindUi.Cash) }
    var balance by rememberSaveable { mutableStateOf("") }
    var include by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(
            if (firstRun) tr("Add your first account", "Tambah rekening pertama") else tr("Add account", "Tambah rekening"),
            tr("Start with what you have right now. Dompetin counts every entry from this balance.", "Mulai dari uang yang kamu punya sekarang. Dompetin menghitung setiap catatan dari saldo ini."),
        )
        Field(tr("Name", "Nama"), name, { name = it; error = null }, placeholder = tr("Cash, BCA, GoPay…", "Tunai, BCA, GoPay…"))
        ChoiceRow(tr("Type", "Jenis"), AccountKindUi.entries.map { ChoiceUi(it.name, it.label) }, kind.name, {
            kind = AccountKindUi.valueOf(it)
            include = kind != AccountKindUi.Savings
        })
        Field(if (kind == AccountKindUi.CreditCard) tr("Amount owed on the card", "Tagihan kartu saat ini") else tr("Current balance", "Saldo sekarang"), balance, { balance = it; error = null }, placeholder = "0", numeric = true)
        LabeledSwitch(include, { include = it }, tr("Count as money I can spend", "Hitung sebagai uang yang bisa dipakai"))
        ErrorLine(error)
        SaveRow(tr("Add account", "Tambah rekening"), onCancel, { onSave(name, kind, balance, include) { error = it } })
    }
}

@Composable
fun BillSheet(onCancel: () -> Unit, onSave: (String, String, String, Boolean, (String?) -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    var monthly by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(tr("Add bill", "Tambah tagihan"), tr("Until it's paid, a bill due this period is taken off what you can spend.", "Selama belum dibayar, tagihan yang jatuh tempo di periode ini dikurangi dari uang yang bisa dipakai."))
        Field(tr("Name", "Nama"), name, { name = it; error = null }, placeholder = tr("Rent, electricity…", "Kos, listrik…"))
        Field(tr("Amount", "Jumlah"), amount, { amount = it; error = null }, placeholder = "500.000", numeric = true)
        Field(tr("Due on day of month", "Jatuh tempo tanggal"), day, { day = it; error = null }, placeholder = "25", numeric = true)
        LabeledSwitch(monthly, { monthly = it }, tr("Repeats every month", "Berulang tiap bulan"))
        ErrorLine(error)
        SaveRow(tr("Add bill", "Tambah tagihan"), onCancel, { onSave(name, amount, day, monthly) { error = it } })
    }
}

@Composable
fun PayBillSheet(bill: BillRowUi, accounts: List<ChoiceUi>, defaultAccount: String?, onCancel: () -> Unit, onSave: (String?, (String?) -> Unit) -> Unit) {
    var account by rememberSaveable { mutableStateOf(defaultAccount) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(tr("Pay ${bill.name}", "Bayar ${bill.name}"), "${bill.amount} · ${bill.due}")
        ChoiceRow(tr("Paid from", "Dibayar dari"), accounts, account, { account = it; error = null })
        ErrorLine(error)
        SaveRow(tr("Mark paid", "Sudah dibayar"), onCancel, { onSave(account) { error = it } })
    }
}

@Composable
fun ReserveSheet(current: String, onCancel: () -> Unit, onSave: (String, (String?) -> Unit) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(tr("Savings set aside", "Tabungan yang disisihkan"), tr("Taken off what you can spend. Now: $current", "Ini tidak dihitung. Sekarang: $current"))
        Field(tr("Amount to set aside", "Jumlah disisihkan"), amount, { amount = it; error = null }, placeholder = "0", numeric = true)
        ErrorLine(error)
        SaveRow(tr("Save", "Simpan"), onCancel, { onSave(amount) { error = it } })
    }
}

@Composable
private fun LabeledSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DompetinSwitch(checked, onChange, label)
        Txt(label, DompetinType.body, DompetinTheme.colors.label, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Sets or changes the backup password saved on this phone (ADR 0008). Never shown again once saved. */
@Composable
fun BackupPasswordSheet(hasPassword: Boolean, onCancel: () -> Unit, onSave: (password: String?, report: (String?) -> Unit) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(
            if (hasPassword) tr("Change backup password", "Ganti kata sandi cadangan") else tr("Set a backup password", "Buat kata sandi cadangan"),
            tr("Backups from now on are locked with it. It's saved on this phone, so automatic backups don't need you.", "Mulai sekarang cadangan dikunci dengan kata sandi ini. Tersimpan di HP ini, jadi pencadangan otomatis tetap jalan sendiri."),
        )
        Field(tr("Password", "Kata sandi"), pw, { pw = it; error = null }, password = true)
        Field(tr("Repeat password", "Ulangi kata sandi"), again, { again = it; error = null }, password = true)
        Txt(
            tr("If you lose this phone, you need this password to open your backups. Nobody can recover it, so write it down somewhere safe.", "Kalau HP ini hilang, kamu butuh kata sandi ini untuk membuka cadangan. Tidak ada yang bisa memulihkannya, jadi catat di tempat aman."),
            DompetinType.caption, DompetinTheme.colors.labelSecondary,
        )
        ErrorLine(error)
        SaveRow(tr("Save password", "Simpan kata sandi"), onCancel, {
            when {
                pw.length < 4 -> error = tr("Use at least 4 characters.", "Pakai minimal 4 karakter.")
                pw != again -> error = tr("The passwords don't match.", "Kata sandinya tidak sama.")
                else -> onSave(pw) { err -> error = err }
            }
        })
        if (hasPassword) {
            PillButton(tr("Turn password off", "Matikan kata sandi"), ButtonKind.Subtle, { onSave(null) { err -> error = err } }, Modifier.fillMaxWidth())
        }
    }
}

/** Restore: the backups in the chosen folder, newest first, or any other file. */
@Composable
fun RestoreListSheet(files: List<BackupFileUi>?, onCancel: () -> Unit, onPick: (BackupFileUi) -> Unit, onOther: () -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetHeader(tr("Restore from a backup", "Pulihkan dari cadangan"), tr("Pick the backup to bring back. You'll see what's in it before anything changes.", "Pilih cadangan yang mau dipulihkan. Isinya ditampilkan dulu sebelum ada yang berubah."))
        when {
            files == null -> Txt(tr("Looking in your backup folder…", "Mencari di folder cadangan…"), DompetinType.body, c.labelSecondary)
            files.isEmpty() -> Txt(tr("No Dompetin backups in your backup folder yet.", "Belum ada cadangan Dompetin di folder ini."), DompetinType.body, c.labelSecondary)
            else -> Column(Modifier.clip(DompetinShapes.card).background(c.surface)) {
                files.forEachIndexed { i, f ->
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Hairline() }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onPick(f) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Txt(f.title, DompetinType.rowTitle, c.label, modifier = Modifier.weight(1f))
                        Txt(f.detail, DompetinType.caption13, c.labelSecondary)
                    }
                }
            }
        }
        PillButton(tr("Choose another file", "Pilih file lain"), ButtonKind.Secondary, onOther, Modifier.fillMaxWidth())
        PillButton(tr("Cancel", "Batal"), ButtonKind.Subtle, onCancel, Modifier.fillMaxWidth())
    }
}

@Composable
fun RestorePasswordSheet(wrong: Boolean, onCancel: () -> Unit, onSubmit: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(tr("Enter the backup password", "Masukkan kata sandi cadangan"), tr("This backup was saved with a password.", "Cadangan ini disimpan dengan kata sandi."))
        Field(tr("Password", "Kata sandi"), pw, { pw = it }, password = true)
        ErrorLine(if (wrong) tr("Wrong password. Try again.", "Kata sandi salah. Coba lagi.") else null)
        SaveRow(tr("Continue", "Lanjut"), onCancel, { if (pw.isNotEmpty()) onSubmit(pw) }, enabled = pw.isNotEmpty())
    }
}

@Composable
fun RestoreConfirmSheet(summary: String, onCancel: () -> Unit, onRestore: (report: (String?) -> Unit) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(tr("Restore this backup?", "Pulihkan cadangan ini?"), summary)
        Txt(
            tr("Everything in Dompetin now will be replaced by this backup. A copy of your current data is kept on this phone first, and if anything goes wrong nothing is changed.", "Semua isi Dompetin sekarang akan diganti dengan cadangan ini. Salinan data kamu saat ini disimpan dulu di HP ini, dan kalau ada yang gagal tidak ada yang berubah."),
            DompetinType.body, DompetinTheme.colors.label,
        )
        ErrorLine(error)
        SaveRow(if (busy) tr("Restoring…", "Memulihkan…") else tr("Restore", "Pulihkan"), onCancel, {
            busy = true
            onRestore { err -> busy = false; error = err }
        }, enabled = !busy)
    }
}
