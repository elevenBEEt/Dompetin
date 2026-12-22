package app.dompetin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.PillButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.motionSpec
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.Avatar
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.FitTxt
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.ProgressTrack
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface
import app.dompetin.designsystem.text
import app.dompetin.designsystem.touchTarget

/**
 * Home, top to bottom: how much can I spend, add an entry, what waits for me, how this month goes, what happened lately.
 * C2 (decided): Safe to Spend is the hero; Total Balance is the secondary line. The progress bar is the safe share of the
 * total balance (value supplied by Rust), so it sits right between the two numbers it compares.
 */
@Composable
fun HomeScreen(
    ui: HomeUi,
    filter: ActivityFilter,
    onFilter: (ActivityFilter) -> Unit,
    /** null hides the add buttons (the demo has no ledger to add to). */
    onAdd: ((EntryKind) -> Unit)?,
    onRow: ((ActivityRowUi) -> Unit)? = null,
    onSetup: (() -> Unit)? = null,
    onSeeAll: (() -> Unit)? = null,
    /** Receipts waiting in the Inbox. */
    receipts: Int = 0,
    onReceipts: () -> Unit = {},
    initialShowHow: Boolean = false,
) {
    val c = DompetinTheme.colors
    if (ui.needsSetup && onSetup != null) {
        // Nothing to show yet, so nothing but the first step.
        Column(Modifier.padding(top = 8.dp)) {
            Txt("How much can you safely spend?", DompetinType.h1, c.label, modifier = Modifier.padding(end = 40.dp))
            Txt(
                "Dompetin works it out from what you have, minus bills, debts and what you want to keep. Everything stays on this phone.",
                DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 10.dp, bottom = 20.dp),
            )
            Card {
                Txt("Start with one account", DompetinType.sheetTitle, c.label)
                Txt("Cash in your wallet, your bank or an e-wallet, with what's in it right now. You can add more later.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                PillButton("Add your first account", ButtonKind.Primary, onSetup, Modifier.fillMaxWidth())
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Hero(ui, initialShowHow)
        if (onAdd != null) AddButtons(onAdd)
        if (receipts > 0) ReceiptsWaiting(receipts, onReceipts)

        Column(Modifier.padding(top = 6.dp)) {
            SectionTitle("This month", if (!ui.monthActive) null else if (ui.monthUp) "${ui.monthDelta} left over" else "${ui.monthDelta} overspent")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Income", ui.income, IconKind.ArrowUp, if (ui.monthActive) c.safeText else c.label, Modifier.weight(1f))
                StatTile("Spent", ui.spent, IconKind.ArrowDown, c.label, Modifier.weight(1f))
            }
        }

        Column(Modifier.padding(top = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent activity", modifier = Modifier.weight(1f))
                if (onSeeAll != null && ui.activity.isNotEmpty()) Box(Modifier.clickable(role = Role.Button, onClick = onSeeAll).touchTarget().padding(horizontal = 4.dp)) { Txt("See all", DompetinType.button, c.safeText) }
            }
            if (ui.activity.isEmpty()) {
                Card {
                    Txt("No entries yet", DompetinType.rowTitle, c.label)
                    Txt("Bought something? Tap Spent above.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 2.dp))
                }
                return@Column
            }
            val shown = FILTERS.map { it.first }
            SegmentedControl(FILTERS.map { it.second }, shown.indexOf(filter).coerceAtLeast(0), { onFilter(shown[it]) })
            val rows = remember(ui.activity, filter) { (if (filter == ActivityFilter.All) ui.activity else ui.activity.filter { it.filter == filter }).take(RECENT) }
            Box(Modifier.padding(top = 8.dp)) {
                if (rows.isEmpty()) {
                    Card {
                        Txt(
                            when (filter) {
                                ActivityFilter.Spending -> "No recent spending."
                                ActivityFilter.Income -> "No recent income. Tap Got above to add some."
                                else -> "Nothing lent or borrowed recently. Tap Lend above to add it."
                            },
                            DompetinType.body, c.labelSecondary,
                        )
                    }
                } else Column(Modifier.fillMaxWidth().cardSurface()) {
                    rows.forEachIndexed { i, row ->
                        if (i > 0) Hairline(startInset = 66.dp, endInset = 16.dp)
                        ActivityRow(row, onRow)
                    }
                }
            }
        }
    }
}

/** Receipts aren't here: they wait in the Inbox, and until accepted they aren't activity. Transfers show under All. */
private val FILTERS = listOf(ActivityFilter.All to "All", ActivityFilter.Spending to "Spending", ActivityFilter.Income to "Income", ActivityFilter.Owed to "Owed")

/** Home shows the latest few; the full list with search is in Stats. */
private const val RECENT = 15

@Composable
private fun Hero(ui: HomeUi, initialShowHow: Boolean) {
    val c = DompetinTheme.colors
    var showHow by rememberSaveable { mutableStateOf(initialShowHow) }
    val turn = animateFloatAsState(if (showHow) 180f else 0f, motionSpec(240), label = "chevron")
    Column(Modifier.fillMaxWidth().cardSurface().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = if (ui.safeBreakdown.isEmpty()) 18.dp else 6.dp)) {
        Txt("Safe to Spend", DompetinType.heroLabel, c.labelSecondary)
        FitTxt(ui.safeToSpend, DompetinType.hero.copy(fontSize = 42.sp, lineHeight = 48.sp), c.label, modifier = Modifier.padding(top = 4.dp))
        if (ui.dailyLine != null) Txt(ui.dailyLine, DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 2.dp))
        ProgressTrack(ui.safeShare, Modifier.padding(top = 16.dp, bottom = 12.dp), height = 8.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HeroLine("Total Balance", ui.totalBalance, c.label)
            if (ui.hasOwed) HeroLine("Owed to Me", ui.owedToMe, c.owedText)
            if (ui.hasOwed) HeroLine("Total if everyone pays back", ui.inclOwed, c.label)
        }
        if (ui.safeBreakdown.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).clickable(role = Role.Button) { showHow = !showHow }
                    .semantics { stateDescription = if (showHow) "Expanded" else "Collapsed" }.touchTarget(),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("How Safe to Spend is worked out", DompetinType.chip, c.safeText)
                DompetinIcon(IconKind.ChevronDown, c.safeText, Modifier.graphicsLayer { rotationZ = turn.value }, size = 18.dp)
            }
            Expandable(showHow) {
                Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.safeBreakdown.forEachIndexed { i, (k, v) ->
                        val result = i == ui.safeBreakdown.lastIndex
                        if (result) Hairline()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Txt(k, if (result) DompetinType.button else DompetinType.caption13, if (result) c.label else c.labelSecondary)
                            Txt(v, if (result) DompetinType.button else DompetinType.caption13, c.label, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroLine(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt(label, DompetinType.body, DompetinTheme.colors.labelSecondary, Modifier.weight(1f))
        Txt(value, DompetinType.button, color)
    }
}

@Composable
private fun ReceiptsWaiting(count: Int, onClick: () -> Unit) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).cardSurface().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DompetinIcon(IconKind.Inbox, c.review, size = 22.dp)
        Txt(if (count == 1) "1 receipt waits in your Inbox" else "$count receipts wait in your Inbox", DompetinType.body, c.label, modifier = Modifier.weight(1f))
        Txt("Open", DompetinType.button, c.safeText)
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: IconKind, tone: Color, modifier: Modifier) {
    val c = DompetinTheme.colors
    Column(modifier.cardSurface().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DompetinIcon(icon, c.labelSecondary, size = 13.dp)
            Txt(label, DompetinType.caption13, c.labelSecondary)
        }
        FitTxt(value, DompetinType.sheetTitle.copy(fontSize = 17.sp), tone, modifier = Modifier.padding(top = 3.dp))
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
        Txt(row.amount, DompetinType.rowAmount, row.amountTone.amountColor(), maxLines = 1)
    }
}

/** Money colours in lists: moving money between your own accounts is quieter than money in or out. */
@Composable
internal fun Tone.amountColor(): Color = if (this == Tone.Transfer) DompetinTheme.colors.labelTertiary else text()
