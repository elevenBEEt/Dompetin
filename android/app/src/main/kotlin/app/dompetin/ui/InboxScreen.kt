package app.dompetin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.touchTarget

@Composable
fun InboxScreen(items: List<InboxItemUi>, onReview: (InboxItemUi) -> Unit, onAccept: (InboxItemUi) -> Unit, onUpload: (() -> Unit)?) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            ScreenTitle("Inbox") {
                if (onUpload != null) Row(
                    Modifier.clickable(role = Role.Button, onClick = onUpload).touchTarget()
                        .clip(DompetinShapes.pill).background(c.safeTint).border(1.dp, c.safe.copy(alpha = .25f), DompetinShapes.pill).padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DompetinIcon(IconKind.Upload, c.safe, size = 18.dp)
                    Txt("Upload", DompetinType.button, c.safeText)
                }
            }
            Txt("New or Always-Ask transfers pause here. Tap once to confirm—nothing leaves your device.", DompetinType.body, c.labelSecondary)
        }
        if (items.isEmpty()) {
            Card {
                Txt("Inbox is clear", DompetinType.sheetTitle, c.label)
                Txt("Scanned or imported receipts wait here for your review. Nothing changes your balance until you accept it.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
                if (onUpload == null) Txt(
                    "Receipt scanning isn't in this build yet. Add entries from Home for now.",
                    DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        items.forEach { item -> InboxCard(item, onReview, onAccept) }
    }
}

@Composable
private fun InboxCard(item: InboxItemUi, onReview: (InboxItemUi) -> Unit, onAccept: (InboxItemUi) -> Unit) {
    val c = DompetinTheme.colors
    Card(padding = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ReceiptThumb()
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(item.title, DompetinType.sheetTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)), c.label, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    Badge(item.chip.label, item.chip.tone, dot = true)
                }
                Txt(item.amount, DompetinType.h1.copy(fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)), c.label)
                Txt(item.meta, DompetinType.body, c.labelSecondary, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Review", ButtonKind.Secondary, { onReview(item) }, Modifier.weight(1f))
            PillButton(item.acceptLabel, ButtonKind.Primary, { onAccept(item) }, Modifier.weight(1f))
        }
    }
}

@Composable
fun ReceiptThumb(scanning: Boolean = false) {
    val c = DompetinTheme.colors
    Box(Modifier.size(width = 48.dp, height = 60.dp).clip(DompetinShapes.receiptThumb).background(c.secondary)) {
        Column(Modifier.padding(start = 6.dp, top = 12.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(34, 22, 34, 20).forEach { w -> Box(Modifier.width(w.dp).height(2.dp).clip(DompetinShapes.pill).background(c.labelTertiary.copy(alpha = .55f))) }
        }
        if (scanning) Box(Modifier.padding(top = 31.dp).fillMaxWidth().height(2.dp).background(c.safe))
    }
}
