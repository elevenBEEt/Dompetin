package app.dompetin.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinSwitch
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt

/** Labelled single-line input in the quick-add pill style. */
@Composable
fun Field(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    placeholder: String = "",
    numeric: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val c = DompetinTheme.colors
    Column(modifier.fillMaxWidth()) {
        Txt(label, DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Box(
            Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).heightIn(min = 46.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Txt(placeholder, DompetinType.body, c.labelTertiary, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onValue, singleLine = true,
                textStyle = DompetinType.body.copy(color = c.label),
                cursorBrush = SolidColor(c.safe),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                    capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                ),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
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
private fun SheetHeader(title: String, subtitle: String? = null) {
    val c = DompetinTheme.colors
    Txt(title, DompetinType.sheetTitle, c.label)
    if (subtitle != null) Txt(subtitle, DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun ErrorLine(error: String?) {
    if (error != null) Txt(error, DompetinType.body, DompetinTheme.colors.errorText)
}

@Composable
private fun SaveRow(saveLabel: String, onCancel: () -> Unit, onSave: () -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Cancel", ButtonKind.Secondary, onCancel, Modifier.weight(1f))
        PillButton(saveLabel, ButtonKind.Primary, onSave, Modifier.weight(1f), enabled = enabled)
    }
}

/** Add or edit an entry. Rust parses the amount and validates everything on save. */
@Composable
fun EntrySheet(form: EntryFormUi, initial: EntryDraft, onCancel: () -> Unit, onSave: (EntryDraft, (String?) -> Unit) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var amount by rememberSaveable { mutableStateOf(initial.amountText) }
    var note by rememberSaveable { mutableStateOf(initial.note) }
    var category by rememberSaveable { mutableStateOf(initial.categoryId) }
    var account by rememberSaveable { mutableStateOf(initial.accountId ?: form.defaultAccountId) }
    var toAccount by rememberSaveable { mutableStateOf(initial.toAccountId) }
    var person by rememberSaveable { mutableStateOf(initial.person) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SheetHeader(if (initial.editingId != null) "Edit entry" else "New entry")
        SegmentedControl(EntryKind.entries.map { it.label }, kind.ordinal, { kind = EntryKind.entries[it]; error = null })
        Field("Amount", amount, { amount = it; error = null }, placeholder = "25000", numeric = true)
        when (kind) {
            EntryKind.Lent, EntryKind.Borrowed -> {
                Field(if (kind == EntryKind.Lent) "Lent to" else "Borrowed from", person, { person = it; error = null }, placeholder = "Name")
                if (form.people.isNotEmpty()) ChoiceRow("People you've logged", form.people.map { ChoiceUi(it, it) }, person, { person = it }, Tone.Owed)
            }
            else -> {}
        }
        Field("Note", note, { note = it }, placeholder = if (kind == EntryKind.Income) "Salary" else "Lunch")
        val accountLabel = when (kind) {
            EntryKind.Income, EntryKind.Borrowed -> "Into account"
            EntryKind.Transfer -> "From account"
            else -> "Paid from"
        }
        ChoiceRow(accountLabel, form.accounts, account, { account = it; error = null })
        if (kind == EntryKind.Transfer) ChoiceRow("To account", form.accounts.filter { it.id != account }, toAccount, { toAccount = it; error = null }, Tone.Transfer)
        when (kind) {
            EntryKind.Expense -> ChoiceRow("Category", form.expenseCategories, category, { category = if (category == it) null else it }, Tone.Neutral)
            EntryKind.Income -> ChoiceRow("Category", form.incomeCategories, category, { category = if (category == it) null else it }, Tone.Neutral)
            else -> {}
        }
        ErrorLine(error)
        SaveRow(if (initial.editingId != null) "Save changes" else "Save", onCancel, {
            saving = true
            val cat = category?.takeIf { id ->
                (kind == EntryKind.Expense && form.expenseCategories.any { it.id == id }) || (kind == EntryKind.Income && form.incomeCategories.any { it.id == id })
            }
            onSave(EntryDraft(kind, amount, note, cat, account, toAccount, person, initial.editingId)) { error = it; saving = false }
        }, enabled = !saving)
    }
}

@Composable
fun DetailSheet(detail: TxDetailUi, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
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
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        SaveRow(if (full) "Mark all repaid" else "Save repayment", onCancel, { onSave(if (full) null else amount, account) { error = it } })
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
