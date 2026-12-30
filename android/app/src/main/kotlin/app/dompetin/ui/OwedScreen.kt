package app.dompetin.ui

import app.dompetin.designsystem.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Avatar
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.FitTxt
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
    onForgive: ((OwedPersonUi) -> Unit)? = null,
) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle(tr("Loans", "Utang")) { if (onAdd != null) PillButton(tr("Add", "Tambah"), ButtonKind.Owed, onAdd) }
        Card {
            Txt(tr("Total owed to me", "Total dipinjam orang"), DompetinType.heroLabel, c.labelSecondary)
            FitTxt(ui.total, DompetinType.hero, c.owedText, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
            if (ui.iOweTotal != null) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt(tr("I owe", "Utang kamu"), DompetinType.body, c.labelSecondary)
                    Txt(ui.iOweTotal, DompetinType.button, c.label)
                }
            }
            Txt(tr("Lending and paying back never count as income or expenses.", "Pinjam-meminjam dan pelunasannya tidak dihitung sebagai pemasukan atau pengeluaran."), DompetinType.body, c.labelSecondary)
        }
        if (ui.iOweTotal == null || ui.people.isNotEmpty()) SectionTitle(if (ui.iOweTotal != null) tr("Owed to me", "Dipinjam orang") else tr("By person", "Per orang"))
        if (ui.people.isEmpty()) {
            Card {
                Txt(tr("Nobody owes you", "Tidak ada yang berutang ke kamu"), DompetinType.sheetTitle, c.label)
                Txt(tr("Tap Loan on Home, or Add here. Whoever borrowed from you shows up here until it's paid back.", "Ketuk Utang di Beranda, atau Tambah di sini. Orang yang pinjam ke kamu muncul di sini sampai lunas."), DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        ui.people.forEach { p -> PersonCard(p, onPartial, onMarkAll, onForgive) }
        if (ui.iOweTotal != null && ui.iOwe.isNotEmpty()) {
            SectionTitle(tr("I owe", "Utang kamu"))
            ui.iOwe.forEach { p -> PersonCard(p, onPartial, onMarkAll, onForgive) }
        }
        if (ui.settled.isNotEmpty()) {
            SectionTitle(tr("Settled", "Sudah lunas"))
            Card {
                ui.settled.forEachIndexed { i, p ->
                    if (i > 0) Hairline()
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.initial, Tone.Neutral, size = 32.dp)
                        Column(Modifier.weight(1f)) {
                            Txt(p.name, DompetinType.rowTitle, c.label)
                            Txt(p.progressLabel, DompetinType.caption13, c.labelSecondary)
                            Txt(p.lentMeta, DompetinType.caption13, c.labelSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonCard(p: OwedPersonUi, onPartial: (OwedPersonUi) -> Unit, onMarkAll: (OwedPersonUi) -> Unit, onForgive: ((OwedPersonUi) -> Unit)?) {
    val c = DompetinTheme.colors
    val toMe = p.direction == OwedDirection.OwedToMe
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(p.initial, if (toMe) Tone.Owed else Tone.Review, size = 38.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Txt(p.name, DompetinType.rowTitle, c.label, Modifier.weight(1f))
                    Txt(p.amount, DompetinType.sheetTitle, if (toMe) c.owedText else c.label, maxLines = 1)
                }
                Txt(p.lentMeta, DompetinType.caption13, c.labelSecondary)
            }
        }
        ProgressTrack(p.paidFraction, Modifier.padding(top = 14.dp, bottom = 8.dp), fill = if (toMe) c.owed else c.review)
        Txt(p.progressLabel, DompetinType.caption13, c.labelSecondary, modifier = Modifier.padding(bottom = 10.dp))
        // One row for everything that can be done with a debt; the usual one is tinted. Where three words would be cut (large
        // text on a narrow phone), forgiving gets a row of its own, a button like the others.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val oneRow = maxWidth / LocalDensity.current.fontScale >= 280.dp
            val forgive: @Composable (Modifier) -> Unit = { m ->
                if (onForgive != null) PillButton(if (toMe) tr("Forgive", "Ikhlaskan") else tr("Forgiven", "Diikhlaskan"), ButtonKind.Secondary, { onForgive(p) }, m)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (oneRow) forgive(Modifier.weight(0.34f))
                    PillButton(if (toMe) tr("Paid part", "Sebagian") else tr("Pay part", "Sebagian"), ButtonKind.Secondary, { onPartial(p) }, Modifier.weight(0.3f))
                    PillButton(if (toMe) tr("Paid in full", "Sudah lunas") else tr("Pay in full", "Lunasi"), ButtonKind.Owed, { onMarkAll(p) }, Modifier.weight(0.36f))
                }
                if (!oneRow) forgive(Modifier.fillMaxWidth())
            }
        }
    }
}
