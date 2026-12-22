package app.dompetin.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface
import app.dompetin.designsystem.motionSpec
import app.dompetin.designsystem.text
import app.dompetin.designsystem.touchTarget
import kotlinx.coroutines.delay

/** What the quick-add box can do. [text] is held above so only the box itself reacts to typing. */
class QuickAddActions(
    val text: MutableState<String>,
    /** Reads the text without saving; null in the demo, which has no ledger to read it with. */
    val read: (suspend (String, Map<String, String>) -> List<QuickEntryUi>)?,
    /** Saves all entries at once. */
    val save: (List<QuickEntryUi>, report: (String?) -> Unit) -> Unit,
    /** Opens the full form with what was understood so far (null = empty form). */
    val edit: (QuickEntryUi?) -> Unit,
)

/**
 * Quick add (PRD §9): type one or several entries, see exactly what will be saved, save with one tap. Anything unclear
 * says what is missing and opens the full form when tapped; nothing is saved on a guess.
 * [refreshKey] changes when accounts, people or rules do, so the preview never shows an old account.
 */
@Composable
fun QuickAdd(actions: QuickAddActions, refreshKey: Any?) {
    val c = DompetinTheme.colors
    val focus = LocalFocusManager.current
    var text by actions.text
    var entries by remember { mutableStateOf(emptyList<QuickEntryUi>()) }
    /** Answers to "How much?", by entry. */
    var amounts by rememberSaveable { mutableStateOf(HashMap<String, String>()) }
    /** What [entries] was read from: only an up-to-date preview can be saved. */
    var readFrom by remember { mutableStateOf<Pair<String, Map<String, String>>?>(null) }
    val amountBox = remember { FocusRequester() }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saves by remember { mutableIntStateOf(0) }
    LaunchedEffect(saves) { if (saves > 0) focus.clearFocus() } // the keyboard makes room for the result
    var focused by remember { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }

    LaunchedEffect(text, amounts, refreshKey) {
        error = null
        val typed = text
        val answers = amounts
        if (typed.isBlank()) { if (typed.isEmpty() && answers.isNotEmpty()) amounts = HashMap() } else entries = actions.read?.invoke(typed, answers).orEmpty()
        readFrom = typed to answers
    }
    val current = readFrom == text to amounts && text.isNotBlank()
    /** The first entry whose amount still has to be asked. */
    val asking = entries.firstOrNull { it.askAmount && it.problem != null }
    val ready = current && entries.isNotEmpty() && entries.all { it.problem == null }

    fun save() {
        if (!ready || saving) return
        saving = true
        actions.save(entries) { err -> saving = false; error = err; if (err == null) { text = ""; saves++ } }
    }
    fun submit() = when {
        text.isBlank() || actions.read == null -> actions.edit(null)
        ready -> save()
        // Fix what is unclear in the form; a missing amount is asked right here.
        current && asking != null && asking.amount == null -> amountBox.requestFocus()
        current -> entries.firstOrNull { it.problem != null }?.let(actions.edit) ?: Unit
        else -> Unit // still reading: the preview answers in a moment
    }

    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).onFocusChanged { focused = it.hasFocus }.cardSurface(DompetinShapes.nav)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, top = 5.dp, bottom = 5.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Txt("What did you spend? Try “lunch 35k”", DompetinType.body, c.labelTertiary, maxLines = 1)
                BasicTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    textStyle = DompetinType.body.copy(color = c.label),
                    cursorBrush = SolidColor(c.safe),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Quick add" },
                )
            }
            // Plus opens the full form; once there is text it turns into a cross that clears it.
            val typing = text.isNotEmpty() && actions.read != null
            val turn = animateFloatAsState(if (typing) 45f else 0f, motionSpec(220), label = "plus")
            Box(
                Modifier.clickable(role = Role.Button) { if (typing) text = "" else submit() }.touchTarget().size(38.dp).clip(CircleShape).background(if (typing) c.secondary else c.safe),
                contentAlignment = Alignment.Center,
            ) { DompetinIcon(IconKind.Plus, if (typing) c.labelSecondary else Color.White, Modifier.graphicsLayer { rotationZ = turn.value }, size = 20.dp, description = if (typing) "Clear" else "Add entry") }
        }
        Expandable(focused && text.isBlank() && actions.read != null) { Examples() }
        Expandable(text.isNotBlank() && entries.isNotEmpty() && actions.read != null) {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                entries.forEach { e -> Hairline(18.dp, 18.dp); 
                    QuickRow(
                        e, amounts[e.key].orEmpty(), { a -> amounts = HashMap(amounts).apply { put(e.key, a) } }, ::submit,
                        if (e === asking) Modifier.focusRequester(amountBox) else Modifier,
                    ) { actions.edit(e) }
                }
                Box(Modifier.padding(horizontal = 18.dp)) { ErrorLine(error) }
                PillButton(
                    when { entries.size > 1 -> "Save ${entries.size} entries"; else -> "Save" },
                    ButtonKind.Primary, ::save, Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp), enabled = ready && !saving,
                )
            }
        }
    }
    // The preview grows downwards, towards the keyboard: keep it in sight.
    LaunchedEffect(focused, entries.size, text.isBlank()) { if (focused) { delay(300); view.bringIntoView() } }
}

@Composable
private fun QuickRow(e: QuickEntryUi, answer: String, onAnswer: (String) -> Unit, onDone: () -> Unit, box: Modifier, onEdit: () -> Unit) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change", onClick = onEdit).heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Txt(e.title, DompetinType.rowTitle, c.label, maxLines = 1)
            val waiting = e.askAmount && answer.isBlank() // nothing is wrong yet, it's only being asked
            val problem = e.problem.takeIf { !waiting }
            Txt(problem ?: e.meta, DompetinType.caption13, if (problem != null) c.reviewText else c.labelSecondary, modifier = Modifier.padding(top = 1.dp))
        }
        if (e.askAmount) Column(horizontalAlignment = Alignment.End) {
            AmountBox(e.title, answer, onAnswer, onDone, box)
            if (e.amount != null) Txt(e.amount, DompetinType.chip, e.tone.amountColor(), modifier = Modifier.padding(top = 3.dp, end = 4.dp), maxLines = 1)
        } else {
            if (e.amount != null) Txt(e.amount, DompetinType.rowAmount, e.tone.amountColor(), maxLines = 1)
            Txt("Edit", DompetinType.chip, c.labelSecondary)
        }
    }
}

/** "How much?" with the number keyboard, in the row of the entry it belongs to. */
@Composable
private fun AmountBox(entry: String, value: String, onValue: (String) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val c = DompetinTheme.colors
    Box(
        Modifier.width(128.dp).clip(DompetinShapes.tile).background(c.secondary).heightIn(min = 48.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Txt("How much?", DompetinType.body, c.labelSecondary, maxLines = 1)
        BasicTextField(
            value, onValue, modifier.fillMaxWidth().semantics { contentDescription = "Amount for $entry" }, singleLine = true,
            textStyle = DompetinType.rowAmount.copy(color = c.label), cursorBrush = SolidColor(c.safe),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
        )
    }
}

/** Shown while the box is empty and focused: the kinds of entry it understands. */
@Composable
private fun Examples() {
    val c = DompetinTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf(
            "kopi" to "Asks how much",
            "kopi 25k, bus 5k" to "Two at once",
            "salary +1,5 juta" to "Money in",
            "lent Budi 50k" to "Budi owes you",
            "transfer cash to gopay 100k" to "Between accounts",
        ).forEach { (typed, means) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(typed, DompetinType.caption13, c.label)
                Txt(means, DompetinType.caption13, c.labelSecondary)
            }
        }
    }
}

/** Money colours in lists: moving money between your own accounts is quieter than money in or out. */
@Composable
internal fun Tone.amountColor(): Color = if (this == Tone.Transfer) DompetinTheme.colors.labelTertiary else text()
