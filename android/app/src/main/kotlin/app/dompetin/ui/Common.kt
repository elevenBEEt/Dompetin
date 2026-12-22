package app.dompetin.ui

import app.dompetin.designsystem.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.cardSurface

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Txt(text, DompetinType.h1, DompetinTheme.colors.label)
        trailing()
    }
}

@Composable
fun SectionTitle(text: String, trailing: String? = null, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Txt(text, DompetinType.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)), c.labelSecondary)
        if (trailing != null) Txt(trailing, DompetinType.body, c.labelSecondary)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: androidx.compose.ui.unit.Dp = 18.dp, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().cardSurface().padding(padding)) { content() }
}

@Composable
fun Hairline(startInset: androidx.compose.ui.unit.Dp = 0.dp, endInset: androidx.compose.ui.unit.Dp = 0.dp) {
    Box(Modifier.fillMaxWidth().padding(start = startInset, end = endInset).height(0.5.dp).background(DompetinTheme.colors.hairline))
}

@Composable
fun StoredLocallyPill(modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    Row(
        modifier.cardSurface(DompetinShapes.pill).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DompetinIcon(IconKind.Lock, c.safe, size = 16.dp)
        Txt(tr("Only on this phone", "Tersimpan di HP"), DompetinType.chip, c.labelSecondary)
    }
}
