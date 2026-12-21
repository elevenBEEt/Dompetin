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
fun OwedScreen(ui: OwedUi, onPartial: (OwedPersonUi) -> Unit, onMarkAll: (OwedPersonUi) -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Owed")
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Total Owed to Me", DompetinType.heroLabel, c.labelSecondary)
                Txt("Non-Income", DompetinType.heroLabel, c.labelSecondary)
            }
            Txt(ui.total, DompetinType.hero, c.owedText, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
            Txt("Repayments lower this balance without inflating your monthly income or spending.", DompetinType.body, c.labelSecondary)
        }
        SectionTitle("By Person")
        if (ui.people.isEmpty()) {
            Card {
                Txt("Nobody owes you", DompetinType.sheetTitle, c.label)
                Txt("Log \"lent Budi 50k\" on Home and the person shows up here with a repayment tracker.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        ui.people.forEach { p ->
            Card {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Avatar(p.initial, Tone.Owed, size = 38.dp)
                    Column(Modifier.weight(1f)) {
                        Txt(p.name, DompetinType.rowTitle, c.label)
                        Txt(p.progressLabel, DompetinType.caption13, c.labelSecondary)
                    }
                    Txt(p.amount, DompetinType.sheetTitle, c.owedText, maxLines = 1)
                }
                ProgressTrack(p.paidFraction, Modifier.padding(vertical = 14.dp), fill = c.owed)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Partial pay", ButtonKind.Secondary, { onPartial(p) }, Modifier.weight(0.38f))
                    PillButton("Mark All Repaid", ButtonKind.Owed, { onMarkAll(p) }, Modifier.weight(0.62f))
                }
                Hairline()
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt(p.lentMeta, DompetinType.caption13, c.labelSecondary)
                    Txt(p.amount, DompetinType.button, c.owedText)
                }
            }
        }
    }
}
