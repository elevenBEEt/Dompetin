package app.dompetin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Avatar
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.ProgressTrack
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt

@Composable
fun OwedScreen(
    ui: OwedUi,
    onPartial: (OwedPersonUi) -> Unit,
    onMarkAll: (OwedPersonUi) -> Unit,
    onAdd: (() -> Unit)? = null,
) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Owed") { if (onAdd != null) PillButton("Add IOU", ButtonKind.Owed, onAdd) }
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Total Owed to Me", DompetinType.heroLabel, c.labelSecondary)
                Txt("Non-Income", DompetinType.heroLabel, c.labelSecondary)
            }
            Txt(ui.total, DompetinType.hero, c.owedText, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
            if (ui.iOweTotal != null) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt("I owe", DompetinType.body, c.labelSecondary)
                    Txt(ui.iOweTotal, DompetinType.button, c.label)
                }
            }
            Txt("Repayments lower this balance without inflating your monthly income or spending.", DompetinType.body, c.labelSecondary)
        }
        SectionTitle(if (ui.iOweTotal != null) "Owed to Me" else "By Person")
        if (ui.people.isEmpty()) {
            Card {
                Txt("Nobody owes you", DompetinType.sheetTitle, c.label)
                Txt("Log \"lent Budi 50k\" on Home and the person shows up here with a repayment tracker.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        ui.people.forEach { p -> PersonCard(p, onPartial, onMarkAll) }
        if (ui.iOweTotal != null && ui.iOwe.isNotEmpty()) {
            SectionTitle("I Owe")
            ui.iOwe.forEach { p -> PersonCard(p, onPartial, onMarkAll) }
        }
        if (ui.settled.isNotEmpty()) {
            SectionTitle("Settled")
            Card {
                ui.settled.forEachIndexed { i, p ->
                    if (i > 0) Hairline()
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.initial, Tone.Neutral, size = 32.dp)
                        Column(Modifier.weight(1f)) {
                            Txt(p.name, DompetinType.rowTitle, c.label)
                            Txt(p.lentMeta, DompetinType.caption13, c.labelSecondary)
                        }
                        Txt(p.progressLabel, DompetinType.caption13, c.labelSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonCard(p: OwedPersonUi, onPartial: (OwedPersonUi) -> Unit, onMarkAll: (OwedPersonUi) -> Unit) {
    val c = DompetinTheme.colors
    val toMe = p.direction == OwedDirection.OwedToMe
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(p.initial, if (toMe) Tone.Owed else Tone.Review, size = 38.dp)
            Column(Modifier.weight(1f)) {
                Txt(p.name, DompetinType.rowTitle, c.label)
                Txt(p.progressLabel, DompetinType.caption13, c.labelSecondary)
            }
            Txt(p.amount, DompetinType.sheetTitle, if (toMe) c.owedText else c.label, maxLines = 1)
        }
        ProgressTrack(p.paidFraction, Modifier.padding(vertical = 14.dp), fill = if (toMe) c.owed else c.review)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(if (toMe) "Partial pay" else "Pay part", ButtonKind.Secondary, { onPartial(p) }, Modifier.weight(0.38f))
            PillButton(if (toMe) "Mark All Repaid" else "Pay in full", ButtonKind.Owed, { onMarkAll(p) }, Modifier.weight(0.62f))
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(p.lentMeta, DompetinType.caption13, c.labelSecondary)
            Txt(p.amount, DompetinType.button, if (toMe) c.owedText else c.label)
        }
    }
}
