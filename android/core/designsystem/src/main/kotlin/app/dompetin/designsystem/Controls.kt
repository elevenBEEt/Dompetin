package app.dompetin.designsystem

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Mockup segmented control: 38dp visual, sliding thumb, 48dp hit rows (C7). */
@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp)) {
        val itemW: Dp = (maxWidth - 6.dp) / options.size
        val thumbX = animateDpAsState(3.dp + itemW * selectedIndex, motionSpec(280), label = "seg").value
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(38.dp).clip(DompetinShapes.pill).background(c.secondary))
        Box(
            Modifier.align(Alignment.CenterStart).offset(x = thumbX).width(itemW).height(32.dp)
                .cardSurface(DompetinShapes.pill, c.surface),
        )
        Row(Modifier.fillMaxSize().padding(horizontal = 3.dp)) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Tab) { onSelect(i) }
                        .semantics { selected = i == selectedIndex },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(label, if (i == selectedIndex) DompetinType.button else DompetinType.button.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), if (i == selectedIndex) c.label else c.labelSecondary, maxLines = 1)
                }
            }
        }
    }
}

data class NavItem(val label: String, val icon: IconKind, val badge: Int = 0)

/** Floating bottom nav (mockup: 28 radius, thumb 22 radius, review badge). Glass blur falls back to translucent fill (C11). */
@Composable
fun FloatingNav(items: List<NavItem>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    // No backdrop blur on this path (C11): near-opaque fill so content behind never competes with the labels.
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 14.dp).height(65.dp).cardSurface(DompetinShapes.nav, c.glass.copy(alpha = 0.95f))) {
        val itemW = (maxWidth - 12.dp) / items.size
        val thumbX = animateDpAsState(6.dp + itemW * selectedIndex, motionSpec(280), label = "nav").value
        Box(Modifier.offset(x = thumbX, y = 7.dp).width(itemW).height(51.dp).clip(DompetinShapes.navThumb).background(c.secondary))
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
            items.forEachIndexed { i, item ->
                val active = i == selectedIndex
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Tab) { onSelect(i) }
                        .semantics { selected = active },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box {
                        DompetinIcon(item.icon, if (active) c.label else c.labelSecondary, size = 24.dp)
                        if (item.badge > 0) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-6).dp).widthIn(min = 16.dp).height(16.dp)
                                    .clip(CircleShape).background(c.review),
                                contentAlignment = Alignment.Center,
                            ) { Txt(item.badge.toString(), DompetinType.badge.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)), androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(horizontal = 4.dp)) }
                        }
                    }
                    Txt(item.label, if (active) DompetinType.navLabelActive else DompetinType.navLabel, if (active) c.label else c.labelSecondary, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
                }
            }
        }
    }
}
