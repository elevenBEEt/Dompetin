package app.dompetin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.PillButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.Avatar
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.ProgressTrack
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface
import app.dompetin.designsystem.fg
import app.dompetin.designsystem.text
import app.dompetin.designsystem.touchTarget

/**
 * Home. C2 (decided): Safe to Spend is the hero; Total Balance is the secondary line. Card style, tiles and
 * list rows are the mockup's. The progress bar shows safe share of total balance (value supplied by Rust).
 */
@Composable
fun HomeScreen(
    ui: HomeUi,
    filter: ActivityFilter,
    onFilter: (ActivityFilter) -> Unit,
    quickText: String,
    onQuickText: (String) -> Unit,
    onQuickSubmit: () -> Unit,
    onRow: ((ActivityRowUi) -> Unit)? = null,
    onSetup: (() -> Unit)? = null,
    initialShowHow: Boolean = false,
) {
    val c = DompetinTheme.colors
    var showHow by rememberSaveable { mutableStateOf(initialShowHow) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (ui.needsSetup && onSetup != null) {
            Card {
                Txt("Welcome to Dompetin", DompetinType.sheetTitle, c.label)
                Txt(
                    "Add the accounts you use (cash, bank, e-wallet) with what's in them today. Safe to Spend is worked out from them, minus bills, debts and your savings reserve.",
                    DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                PillButton("Add your first account", ButtonKind.Primary, onSetup, Modifier.fillMaxWidth())
            }
        }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Safe to Spend", DompetinType.heroLabel, c.labelSecondary)
                Row(
                    Modifier.clip(DompetinShapes.pill).background(c.safeTint).padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DompetinIcon(if (ui.monthUp) IconKind.ArrowUp else IconKind.ArrowDown, if (ui.monthUp) c.safe else c.error, size = 14.dp, description = if (ui.monthUp) "Net this month, up" else "Net this month, down")
                    Txt(ui.monthDelta, DompetinType.badge, if (ui.monthUp) c.safeText else c.errorText)
                }
            }
            Txt(ui.safeToSpend, DompetinType.hero, c.label, modifier = Modifier.padding(top = 6.dp, bottom = if (ui.dailyLine != null) 2.dp else 12.dp))
            if (ui.dailyLine != null) Txt(ui.dailyLine, DompetinType.caption13, c.labelSecondary, modifier = Modifier.padding(bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Income", ui.income, IconKind.ArrowUp, c.safeText, Modifier.weight(1f))
                StatTile("Spent", ui.spent, IconKind.ArrowDown, c.errorText, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Total Balance", DompetinType.body, c.labelSecondary)
                Txt(ui.totalBalance, DompetinType.button, c.label)
            }
            ProgressTrack(ui.safeShare)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Row {
                    Txt("Owed to Me ", DompetinType.caption, c.labelSecondary)
                    Txt(ui.owedToMe, DompetinType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.owedText)
                }
                Txt("Incl. Owed: ${ui.inclOwed}", DompetinType.caption, c.labelSecondary)
            }
            if (ui.safeBreakdown.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button) { showHow = !showHow }.touchTarget().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt("How Safe to Spend is worked out", DompetinType.caption13, c.safeText)
                    DompetinIcon(IconKind.ChevronDown, c.safeText, size = 16.dp)
                }
                if (showHow) {
                    Column(Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ui.safeBreakdown.forEach { (k, v) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Txt(k, DompetinType.caption13, c.labelSecondary)
                                Txt(v, DompetinType.caption13, c.label, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        QuickAdd(quickText, onQuickText, onQuickSubmit)

        SegmentedControl(listOf("All", "Review", "Owed", "Transfer"), filter.ordinal, { onFilter(ActivityFilter.entries[it]) })

        val rows = if (filter == ActivityFilter.All) ui.activity else ui.activity.filter { it.filter == filter }
        SectionTitle("Recent Activity", if (rows.size == 1) "1 item" else "${rows.size} items")
        if (rows.isEmpty()) {
            Card { Txt("Nothing here yet. Add your first entry above.", DompetinType.body, c.labelSecondary) }
        } else {
            Column(Modifier.fillMaxWidth().cardSurface()) {
                rows.forEachIndexed { i, row ->
                    if (i > 0) Hairline(startInset = 64.dp, endInset = 16.dp)
                    ActivityRow(row, onRow)
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: IconKind, tone: Color, modifier: Modifier) {
    val c = DompetinTheme.colors
    Column(modifier.clip(DompetinShapes.tile).background(c.secondary).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Txt(label, DompetinType.caption, c.labelSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            DompetinIcon(icon, tone, size = 14.dp)
            Txt(value, DompetinType.rowAmount, tone, maxLines = 1)
        }
    }
}

@Composable
private fun QuickAdd(text: String, onText: (String) -> Unit, onSubmit: () -> Unit) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().cardSurface(DompetinShapes.pill).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(1f).heightIn(min = 34.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Txt("Try \"lunch 35k\" or \"lent Father 100k\"", DompetinType.body, c.labelTertiary, maxLines = 1)
            BasicTextField(
                value = text, onValueChange = onText, singleLine = true,
                textStyle = DompetinType.body.copy(color = c.label),
                cursorBrush = SolidColor(c.safe),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(
            Modifier.clickable(role = Role.Button, onClick = onSubmit).touchTarget().size(34.dp).clip(CircleShape).background(c.safe),
            contentAlignment = Alignment.Center,
        ) { DompetinIcon(IconKind.Plus, Color.White, size = 20.dp, description = "Add entry") }
    }
}

@Composable
private fun ActivityRow(row: ActivityRowUi, onRow: ((ActivityRowUi) -> Unit)?) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().then(if (onRow != null) Modifier.clickable(role = Role.Button) { onRow(row) } else Modifier).heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(row.initials, row.avatarTone)
        Column(Modifier.weight(1f)) {
            Txt(row.title, DompetinType.rowTitle, c.label, maxLines = 1)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(row.badge.label, row.badge.tone)
                Txt(row.whenText, DompetinType.caption, c.labelSecondary, maxLines = 1)
            }
        }
        Txt(row.amount, DompetinType.rowAmount, if (row.amountTone == Tone.Transfer) c.labelTertiary else row.amountTone.text(), maxLines = 1)
    }
}
