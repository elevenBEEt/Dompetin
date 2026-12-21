package app.dompetin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
fun StatsScreen(ui: StatsUi, initialMode: StatsMode = StatsMode.All) {
    val c = DompetinTheme.colors
    var seg by rememberSaveable { mutableIntStateOf(initialMode.ordinal) }
    val mode = StatsMode.entries[seg]
    val b = ui.breakdowns.getValue(mode)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Stats")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("Daily Avg", ui.dailyAvg, c.label, Modifier.weight(1f))
            Kpi("Remaining", ui.remainingPct, c.safeText, Modifier.weight(1f))
            Kpi("Entries", ui.entries, c.label, Modifier.weight(1f))
        }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Monthly Surplus", DompetinType.heroLabel, c.labelSecondary)
                Row(
                    Modifier.clip(DompetinShapes.pill).background(c.safeTint).padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) { DompetinIcon(IconKind.ArrowUp, c.safeText, size = 14.dp); Txt("Up", DompetinType.badge, c.safeText) }
            }
            Row(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                DompetinIcon(IconKind.ArrowUp, c.safe, size = 18.dp)
                Txt(ui.surplus, DompetinType.hero, c.safeText)
            }
            ProgressTrack(ui.keptFraction)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Row { Txt("Income ", DompetinType.caption13, c.labelSecondary); Txt(ui.surplusIncome, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.safeText, maxLines = 1) }
                Row { Txt("Spent ", DompetinType.caption13, c.labelSecondary); Txt(ui.surplusSpent, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.errorText, maxLines = 1) }
                Txt(ui.keptPct, DompetinType.caption13.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), c.safeText, maxLines = 1)
            }
        }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(b.title, DompetinType.heroLabel, c.labelSecondary)
                Txt(b.itemCount, DompetinType.body, c.labelSecondary)
            }
            Box(Modifier.padding(top = 10.dp)) { SegmentedControl(StatsMode.entries.map { it.label }, seg, { seg = it }) }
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
