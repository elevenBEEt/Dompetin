package app.dompetin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.ProgressTrack
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface
import app.dompetin.designsystem.fg

@Composable
fun StatsScreen(
    ui: StatsUi,
    initialMode: StatsMode = StatsMode.All,
    onPeriod: ((Int) -> Unit)? = null,
    /** Real data only; without it (the demo) the card has no history. */
    history: HistoryUi? = null,
    query: HistoryQuery? = null,
    onQuery: (HistoryQuery) -> Unit = {},
    onOpen: (HistoryRowUi) -> Unit = {},
) {
    val c = DompetinTheme.colors
    var local by rememberSaveable { mutableIntStateOf(initialMode.ordinal) }
    val seg = query?.mode?.ordinal ?: local
    // Categories differ per tab, so a category filter doesn't carry over (nor does a type).
    val onSeg: (Int) -> Unit = { i ->
        if (query != null) onQuery(query.copy(mode = StatsMode.entries[i], type = null, categoryId = null, limit = HistoryQuery.FIRST)) else local = i
    }
    val mode = StatsMode.entries[seg]
    val b = ui.breakdowns.getValue(mode)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Stats")
        if (ui.periodLabels.isNotEmpty() && onPeriod != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.periodLabels.forEachIndexed { i, l -> app.dompetin.designsystem.Chip(l, i == ui.periodIndex, { onPeriod(i) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("Daily Avg", ui.dailyAvg, c.label, Modifier.weight(1f))
            Kpi(ui.remainingLabel, ui.remainingPct, c.safeText, Modifier.weight(1f))
            Kpi("Entries", ui.entries, c.label, Modifier.weight(1f))
        }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt(ui.surplusTitle, DompetinType.heroLabel, c.labelSecondary)
                Row(
                    Modifier.clip(DompetinShapes.pill).background(c.safeTint).padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DompetinIcon(if (ui.surplusUp) IconKind.ArrowUp else IconKind.ArrowDown, if (ui.surplusUp) c.safeText else c.errorText, size = 14.dp)
                    Txt(if (ui.surplusUp) "Up" else "Down", DompetinType.badge, if (ui.surplusUp) c.safeText else c.errorText)
                }
            }
            Row(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                DompetinIcon(if (ui.surplusUp) IconKind.ArrowUp else IconKind.ArrowDown, if (ui.surplusUp) c.safe else c.error, size = 18.dp)
                Txt(ui.surplus, DompetinType.hero, if (ui.surplusUp) c.safeText else c.errorText)
            }
            ProgressTrack(ui.keptFraction)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Row { Txt("Income ", DompetinType.caption13, c.labelSecondary); Txt(ui.surplusIncome, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.safeText, maxLines = 1) }
                Row { Txt("Spent ", DompetinType.caption13, c.labelSecondary); Txt(ui.surplusSpent, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.errorText, maxLines = 1) }
                Txt(ui.keptPct, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), if (ui.surplusUp) c.safeText else c.errorText, maxLines = 1)
            }
        }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(b.title, DompetinType.heroLabel, c.labelSecondary)
                Txt(history?.takeIf { it.problem == null }?.let { if (it.total == 1) "1 item" else "${it.total} items" } ?: b.itemCount, DompetinType.body, c.labelSecondary)
            }
            Box(Modifier.padding(top = 10.dp)) { SegmentedControl(StatsMode.entries.map { it.label }, seg, onSeg) }
            if (b.segments.isEmpty()) {
                Txt(b.emptyText, DompetinType.body, c.labelSecondary, Modifier.padding(vertical = 24.dp).fillMaxWidth(), align = TextAlign.Center)
            } else Column {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Donut(b)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    b.segments.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(s.tone.fg()))
                            Txt(s.label, DompetinType.body.copy(fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp)), c.label, Modifier.weight(1f), maxLines = 1)
                            Txt(s.percent, DompetinType.body, c.labelSecondary)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                b.segments.forEach { s ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Txt(s.label, DompetinType.body.copy(fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp)), c.label)
                            Txt(s.amount, DompetinType.rowAmount, c.label)
                        }
                        ProgressTrack(s.barFraction, Modifier.padding(top = 6.dp), fill = s.tone.fg())
                    }
                }
            }
            }
            if (history != null && query != null) HistoryDrawer(history, query, onQuery, onOpen)
        }
    }
}

@Composable
private fun Kpi(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val c = DompetinTheme.colors
    Column(modifier.cardSurface().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(label, DompetinType.caption, c.labelSecondary)
        Txt(value, DompetinType.sheetTitle, valueColor, modifier = Modifier.padding(top = 4.dp), align = TextAlign.Center)
    }
}

@Composable
private fun Donut(ui: BreakdownUi) {
    val c = DompetinTheme.colors
    val colors = ui.segments.map { it.tone.fg() }
    Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(110.dp)) {
            val stroke = 18.dp.toPx()
            val d = Size(size.width - stroke, size.height - stroke)
            var start = -90f
            ui.segments.forEachIndexed { i, s ->
                val sweep = 360f * s.fraction
                drawArc(colors[i], start, sweep, false, Offset(stroke / 2, stroke / 2), d, style = Stroke(stroke))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(ui.centerLabel, DompetinType.caption, c.labelSecondary)
            Txt(ui.volume, DompetinType.rowAmount, c.label)
        }
    }
}
