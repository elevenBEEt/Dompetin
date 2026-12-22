package app.dompetin.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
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
fun QuickAdd(actions: QuickAddActions, refreshKey: Any?, labels: List<QuickLabelUi> = emptyList()) {
    val c = DompetinTheme.colors
    val focus = LocalFocusManager.current
    var text by actions.text
    var entries by remember { mutableStateOf(emptyList<QuickEntryUi>()) }
    /** Answers to "How much?", by entry. */
    var amounts by rememberSaveable { mutableStateOf(HashMap<String, String>()) }
    /** What [entries] was read from: only an up-to-date preview can be saved. */
    var readFrom by remember { mutableStateOf<Pair<String, Map<String, String>>?>(null) }
    val amountBox = remember { FocusRequester() }
    /** A button was tapped: go straight to its amount once it has been read. */
    var askNext by remember { mutableStateOf(false) }
    // Keeps the cursor at the end when a button, not the keyboard, changed the text.
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saves by remember { mutableIntStateOf(0) }
    LaunchedEffect(saves) { if (saves > 0) focus.clearFocus() } // the keyboard makes room for the result
    var focused by remember { mutableStateOf(false) }
    var hint by rememberSaveable { mutableIntStateOf(-1) }
    val ring = animateFloatAsState(if (focused) 1f else 0f, motionSpec(180), label = "ring")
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

    LaunchedEffect(askNext, current, asking?.key) {
        if (askNext && current) { if (asking != null) amountBox.requestFocus(); askNext = false }
    }
    val offers = if (actions.read == null) emptyList() else remember(text, labels) { offersFor(text, labels) }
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

    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).onFocusChanged { if (it.hasFocus && !focused) hint++; focused = it.hasFocus }.cardSurface(DompetinShapes.nav)
            .drawWithContent {
                drawContent()
                val w = 1.5.dp.toPx() // a thin green edge while typing
                if (ring.value > 0f) drawOutline(DompetinShapes.nav.createOutline(size, layoutDirection, this), c.safe, alpha = ring.value, style = Stroke(w * 2)) // the outer half is clipped away
            }) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, top = 5.dp, bottom = 5.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Txt(if (focused && actions.read != null) HINTS[hint % HINTS.size] else "What did you spend?", DompetinType.body, c.labelTertiary, maxLines = 1)
                BasicTextField(
                    value = field, onValueChange = { field = it; text = it.text }, singleLine = true,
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
        Expandable(focused && offers.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { offers.forEach { l -> Offer(l) { text = withOffer(text, l.label); askNext = true } } }
        }
        Expandable(text.isNotBlank() && entries.isNotEmpty() && actions.read != null) {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                entries.forEach { e -> Hairline(18.dp, 18.dp)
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

/** What is being typed now: the text after the last entry's comma. */
private fun lastPart(text: String) = text.substring(text.indexOfLast { it == ',' || it == ';' } + 1)

/** Names logged before that fit what is being typed; with nothing typed yet, the ones used lately. */
internal fun offersFor(text: String, labels: List<QuickLabelUi>): List<QuickLabelUi> {
    val part = lastPart(text).trim()
    if (part.isEmpty()) return labels.filter { it.recent }.take(8)
    if (labels.any { it.label.equals(part, ignoreCase = true) }) return emptyList() // it's there already
    return labels.filter { l -> l.label.startsWith(part, ignoreCase = true) || l.label.contains(" $part", ignoreCase = true) }.take(8)
}

/** Puts [label] in place of what is being typed; entries before it stay. */
internal fun withOffer(text: String, label: String): String {
    val before = text.dropLast(lastPart(text).length)
    return if (before.isEmpty()) label else "$before $label"
}

/** One name to use again. Income carries a plus, as everywhere else. */
@Composable
private fun Offer(l: QuickLabelUi, onClick: () -> Unit) {
    val c = DompetinTheme.colors
    Box(Modifier.clickable(role = Role.Button, onClickLabel = "Add again", onClick = onClick).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.clip(CircleShape).background(c.secondary).padding(horizontal = 14.dp, vertical = 9.dp)) {
            Txt(if (l.income) "+ ${l.label}" else l.label, DompetinType.chip, if (l.income) Tone.Safe.text() else c.label, modifier = Modifier.widthIn(max = 180.dp), maxLines = 1)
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

/** Shown one at a time inside the empty box, a new one each time it is opened: teaches without taking any room. */
internal val HINTS = listOf("Try “kopi 25k”", "Try “kopi 25k, bus 5k”", "Try “lent Budi 50k”", "Try “salary +1,5 juta”")

/** Money colours in lists: moving money between your own accounts is quieter than money in or out. */
@Composable
internal fun Tone.amountColor(): Color = if (this == Tone.Transfer) DompetinTheme.colors.labelTertiary else text()
