package app.dompetin.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlin.math.abs
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Mockup `attachPillSwipe`: a mostly-horizontal drag of at least 18dp steps the control by one. Matching the mockup,
 * a swipe to the right steps to the NEXT item (+1) and to the left to the previous one (-1). Observes in the Initial pass
 * without consuming, so taps on children are unaffected.
 */
fun Modifier.pillSwipe(onStep: (Int) -> Unit): Modifier = pointerInput(onStep) {
    val minPx = 18.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var multi = false
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.size > 1) multi = true
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (ch.changedToUp()) {
                val dx = ch.position.x - down.position.x
                val dy = ch.position.y - down.position.y
                if (!multi && abs(dx) >= minPx && abs(dx) >= abs(dy) * 0.85f) onStep(if (dx > 0) 1 else -1)
                break
            }
            if (!ch.pressed) break
        }
    }
}

/** Mockup segmented control: 38dp visual, sliding thumb, 48dp hit rows (C7). The thumb moves in the draw phase only. */
@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    val at = animateFloatAsState(selectedIndex.toFloat(), motionSpec(280), label = "seg")
    Box(
        modifier.fillMaxWidth().height(48.dp).pillSwipe { d -> (selectedIndex + d).takeIf { it in options.indices }?.let(onSelect) },
    ) {
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(38.dp).clip(DompetinShapes.pill).background(c.secondary))
        Box(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 3.dp).fillMaxWidth(1f / options.size).height(32.dp)
                .graphicsLayer { translationX = size.width * at.value }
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
                    FitTxt(label, if (i == selectedIndex) DompetinType.button else DompetinType.button.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), if (i == selectedIndex) c.label else c.labelSecondary, Modifier.padding(horizontal = 3.dp), min = 7.5.sp)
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
    // No backdrop blur on this path (C11): an opaque fill, so content behind never competes with the labels.
    val at = animateFloatAsState(selectedIndex.toFloat(), motionSpec(280), label = "nav")
    Box(
        modifier.fillMaxWidth().padding(horizontal = 14.dp).height(65.dp)
            .pillSwipe { d -> (selectedIndex + d).takeIf { it in items.indices }?.let(onSelect) }
            .cardSurface(DompetinShapes.nav, c.glass.copy(alpha = 1f)),
    ) {
        Box(Modifier.align(Alignment.CenterStart).padding(horizontal = 6.dp).fillMaxWidth(1f / items.size).height(51.dp).graphicsLayer { translationX = size.width * at.value }.clip(DompetinShapes.navThumb).background(c.secondary))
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
