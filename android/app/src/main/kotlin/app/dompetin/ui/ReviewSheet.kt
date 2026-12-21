package app.dompetin.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinSwitch
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.Txt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewSheetContent(
    ui: ReviewSheetUi,
    onCategory: (String) -> Unit,
    onOwnTransfer: (Boolean) -> Unit,
    onAlwaysAsk: (Boolean) -> Unit,
    onLater: () -> Unit,
    onAccept: () -> Unit,
) {
    val c = DompetinTheme.colors
    var splitOpen by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ReceiptThumb(scanning = true)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(ui.item.title, DompetinType.sheetTitle, c.label, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    Badge(ui.item.chip.label, ui.item.chip.tone, dot = true)
                }
                Txt(ui.item.amount, DompetinType.h1.copy(fontSize = androidx.compose.ui.unit.TextUnit(30f, androidx.compose.ui.unit.TextUnitType.Sp)), c.label)
                Txt(ui.item.meta.substringBefore(" · "), DompetinType.body, c.labelSecondary)
            }
        }
        Txt("Tag this receipt", DompetinType.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)), c.labelSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.categories.forEach { cat -> Chip(cat, cat == ui.selectedCategory, { onCategory(cat) }) }
        }
        ToggleRow("Own-account Transfer", "Excluded from spending & income totals", ui.ownTransfer, onOwnTransfer)
        ToggleRow("Always ask for ${ui.item.title}", "Turn on for family or multi-purpose accounts", ui.alwaysAsk, onAlwaysAsk)
        Column(Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary)) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { splitOpen = !splitOpen }.padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Split receipt across categories", DompetinType.button.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), c.label)
                DompetinIcon(IconKind.ChevronDown, c.label, size = 20.dp, description = if (splitOpen) "Collapse split" else "Expand split")
            }
            if (splitOpen) Txt(
                "Split lines must add up to the receipt total. The engine checks this when splits are enabled.",
                DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Later", ButtonKind.Secondary, onLater, Modifier.weight(0.36f))
            PillButton("Accept & Save", ButtonKind.Primary, onAccept, Modifier.weight(0.64f))
        }
    }
}

@Composable
private fun ToggleRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Txt(title, DompetinType.button.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), c.label)
            Txt(hint, DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp))
        }
        DompetinSwitch(checked, onChange, title)
    }
}
