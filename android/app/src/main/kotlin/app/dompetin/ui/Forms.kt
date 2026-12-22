package app.dompetin.ui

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
import androidx.compose.runtime.produceState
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
    /** How the app understood what was typed, shown at the end of the field. */
    hint: String? = null,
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
                value = value, onValueChange = onValue, singleLine = true,
                textStyle = style.copy(color = c.label),
                cursorBrush = SolidColor(c.safe),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when { numeric -> KeyboardType.Number; password -> KeyboardType.Password; else -> KeyboardType.Text },
                    capitalization = if (numeric || password) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = !password,
                    imeAction = when { onIme == null -> ImeAction.Unspecified; last -> ImeAction.Done; else -> ImeAction.Next },
                ),
                keyboardActions = if (onIme == null) KeyboardActions.Default else KeyboardActions { onIme() },
                visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label },
            )
            if (hint != null) Txt(hint, DompetinType.button, c.labelSecondary, modifier = Modifier.align(Alignment.CenterEnd), maxLines = 1)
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

@Composable
internal fun ErrorLine(error: String?) {
    if (error != null) Txt(error, DompetinType.body, DompetinTheme.colors.errorText)
}

@Composable
private fun SaveRow(saveLabel: String, onCancel: () -> Unit, onSave: () -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Cancel", ButtonKind.Secondary, onCancel, Modifier.weight(1f))
        PillButton(saveLabel, ButtonKind.Primary, onSave, Modifier.weight(1f), enabled = enabled)
    }
}

/** Edit or duplicate an entry, with every field open; new ones start in [AddSheet]. Rust parses the amount and validates everything on save. */
@Composable
fun EntrySheet(
    form: EntryFormUi,
    initial: EntryDraft,
    onCancel: () -> Unit,
    amountText: suspend (String) -> String? = { null },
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
        if (initial.duplicate) SheetHeader("Duplicate entry", "Saved as a new entry. The original stays as it is.") else SheetHeader("Edit entry")
        SegmentedControl(EntryKind.entries.map { it.label }, kind.ordinal, { kind = EntryKind.entries[it]; error = null })
        val readAs by produceState<String?>(null, amount) { value = if (amount.isBlank()) null else amountText(amount) }
        Field("Amount", amount, { amount = it; error = null }, placeholder = "25000", numeric = true, large = true, hint = readAs)
        when (kind) {
            EntryKind.Lent, EntryKind.Borrowed -> {
                Field(if (kind == EntryKind.Lent) "Lent to" else "Borrowed from", person, { person = it; error = null }, placeholder = "Name")
                if (form.people.isNotEmpty()) ChoiceRow("People you've logged", form.people.map { ChoiceUi(it, it) }, person, { person = it }, Tone.Owed)
            }
            else -> {}
        }
        Field(if (kind == EntryKind.Expense) "What for" else "Note", note, { note = it }, placeholder = if (kind == EntryKind.Income) "Salary" else if (kind == EntryKind.Expense) "Lunch" else "Optional")
        when (kind) {
            EntryKind.Expense -> ChoiceRow("Category", form.expenseCategories, category, { category = if (category == it) null else it })
            EntryKind.Income -> ChoiceRow("Category", form.incomeCategories, category, { category = if (category == it) null else it })
            else -> {}
        }
        val accountLabel = when (kind) {
            EntryKind.Income, EntryKind.Borrowed -> "Into account"
            EntryKind.Transfer -> "From account"
            else -> "Paid from"
        }
        ChoiceRow(accountLabel, form.accounts, account, { account = it; error = null })
        if (kind == EntryKind.Transfer) ChoiceRow("To account", form.accounts.filter { it.id != account }, toAccount, { toAccount = it; error = null }, Tone.Transfer)
        DateChoice(date, form.yesterday) { date = it; error = null }
        ErrorLine(error)
        SaveRow(if (initial.editingId != null) "Save changes" else "Save", onCancel, {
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
            "Date", listOf(ChoiceUi("today", "Today"), ChoiceUi("yesterday", "Yesterday"), ChoiceUi("other", "Another day")),
            when { other -> "other"; value.isEmpty() -> "today"; else -> "yesterday" },
            { id ->
                other = id == "other"
                onValue(if (id == "yesterday") yesterday else if (other && value != yesterday) value else "")
            },
        )
        Expandable(other) { Field("Day", value, onValue, placeholder = "dd/mm/yyyy") }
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
            PillButton("Duplicate", ButtonKind.Secondary, onDuplicate, Modifier.weight(1f))
            PillButton(if (detail.bookmarkId == null) "Bookmark" else "Unbookmark", ButtonKind.Secondary, onBookmark, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Delete", ButtonKind.Secondary, onDelete, Modifier.weight(1f))
            if (detail.editable) PillButton("Edit", ButtonKind.Primary, onEdit, Modifier.weight(1f))
            else PillButton("Close", ButtonKind.Primary, onClose, Modifier.weight(1f))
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
            if (toMe) "${person.name} paid you back" else "Pay back ${person.name}",
            "Outstanding: ${person.amount}",
        )
        if (!full) Field("Amount", amount, { amount = it; error = null }, placeholder = "50000", numeric = true)
        ChoiceRow(if (toMe) "Into account" else "Paid from", accounts, account, { account = it; error = null }, Tone.Owed)
        ErrorLine(error)
        SaveRow(if (full) "Paid in full" else "Save repayment", onCancel, { onSave(if (full) null else amount, account) { error = it } })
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
            if (firstRun) "Add your first account" else "Add account",
            "Start with what you have right now. Dompetin counts every entry from this balance.",
        )
        Field("Name", name, { name = it; error = null }, placeholder = "Cash, BCA, GoPay…")
        ChoiceRow("Type", AccountKindUi.entries.map { ChoiceUi(it.name, it.label) }, kind.name, {
            kind = AccountKindUi.valueOf(it)
            include = kind != AccountKindUi.Savings
        })
        Field(if (kind == AccountKindUi.CreditCard) "Amount owed on the card" else "Current balance", balance, { balance = it; error = null }, placeholder = "0", numeric = true)
        LabeledSwitch(include, { include = it }, "Count toward Safe to Spend")
        ErrorLine(error)
        SaveRow("Add account", onCancel, { onSave(name, kind, balance, include) { error = it } })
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
        SheetHeader("Add bill", "Unpaid bills due this period are set aside from Safe to Spend.")
        Field("Name", name, { name = it; error = null }, placeholder = "Rent, electricity…")
        Field("Amount", amount, { amount = it; error = null }, placeholder = "500000", numeric = true)
        Field("Due on day of month", day, { day = it; error = null }, placeholder = "25", numeric = true)
        LabeledSwitch(monthly, { monthly = it }, "Repeats every month")
        ErrorLine(error)
        SaveRow("Add bill", onCancel, { onSave(name, amount, day, monthly) { error = it } })
    }
}

@Composable
fun PayBillSheet(bill: BillRowUi, accounts: List<ChoiceUi>, defaultAccount: String?, onCancel: () -> Unit, onSave: (String?, (String?) -> Unit) -> Unit) {
    var account by rememberSaveable { mutableStateOf(defaultAccount) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader("Pay ${bill.name}", "${bill.amount} · ${bill.due}")
        ChoiceRow("Paid from", accounts, account, { account = it; error = null })
        ErrorLine(error)
        SaveRow("Mark paid", onCancel, { onSave(account) { error = it } })
    }
}

@Composable
fun ReserveSheet(current: String, onCancel: () -> Unit, onSave: (String, (String?) -> Unit) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader("Savings reserve", "Kept out of Safe to Spend. Now: $current")
        Field("Reserve", amount, { amount = it; error = null }, placeholder = "0", numeric = true)
        ErrorLine(error)
        SaveRow("Save", onCancel, { onSave(amount) { error = it } })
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
            if (hasPassword) "Change backup password" else "Set a backup password",
            "Backups from now on are locked with it. It's saved on this phone, so automatic backups don't need you.",
        )
        Field("Password", pw, { pw = it; error = null }, password = true)
        Field("Repeat password", again, { again = it; error = null }, password = true)
        Txt(
            "If you lose this phone, you need this password to open your backups. Nobody can recover it, so write it down somewhere safe.",
            DompetinType.caption, DompetinTheme.colors.labelSecondary,
        )
        ErrorLine(error)
        SaveRow("Save password", onCancel, {
            when {
                pw.length < 4 -> error = "Use at least 4 characters."
                pw != again -> error = "The passwords don't match."
                else -> onSave(pw) { err -> error = err }
            }
        })
        if (hasPassword) {
            PillButton("Turn password off", ButtonKind.Subtle, { onSave(null) { err -> error = err } }, Modifier.fillMaxWidth())
        }
    }
}

/** Restore: the backups in the chosen folder, newest first, or any other file. */
@Composable
fun RestoreListSheet(files: List<BackupFileUi>?, onCancel: () -> Unit, onPick: (BackupFileUi) -> Unit, onOther: () -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetHeader("Restore from a backup", "Pick the backup to bring back. You'll see what's in it before anything changes.")
        when {
            files == null -> Txt("Looking in your backup folder…", DompetinType.body, c.labelSecondary)
            files.isEmpty() -> Txt("No Dompetin backups in your backup folder yet.", DompetinType.body, c.labelSecondary)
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
        PillButton("Choose another file", ButtonKind.Secondary, onOther, Modifier.fillMaxWidth())
        PillButton("Cancel", ButtonKind.Subtle, onCancel, Modifier.fillMaxWidth())
    }
}

@Composable
fun RestorePasswordSheet(wrong: Boolean, onCancel: () -> Unit, onSubmit: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader("Enter the backup password", "This backup was saved with a password.")
        Field("Password", pw, { pw = it }, password = true)
        ErrorLine(if (wrong) "Wrong password. Try again." else null)
        SaveRow("Continue", onCancel, { if (pw.isNotEmpty()) onSubmit(pw) }, enabled = pw.isNotEmpty())
    }
}

@Composable
fun RestoreConfirmSheet(summary: String, onCancel: () -> Unit, onRestore: (report: (String?) -> Unit) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader("Restore this backup?", summary)
        Txt(
            "Everything in Dompetin now will be replaced by this backup. A copy of your current data is kept on this phone first, and if anything goes wrong nothing is changed.",
            DompetinType.body, DompetinTheme.colors.label,
        )
        ErrorLine(error)
        SaveRow(if (busy) "Restoring…" else "Restore", onCancel, {
            busy = true
            onRestore { err -> busy = false; error = err }
        }, enabled = !busy)
    }
}
