package app.dompetin.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Scrim + bottom sheet (28 radius, grabber, drag-to-dismiss, 92% max). Callers wire system back to [onDismiss]. */
@Composable
fun BottomSheet(visible: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = DompetinTheme.colors
    // imePadding: the sheet sits above the keyboard (and its scroll area shrinks) instead of being covered by it.
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        val maxSheetHeight = maxHeight * 0.92f
        AnimatedVisibility(visible, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize().background(c.scrim)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(340, easing = DompetinMotion.snappy)) { it },
            exit = slideOutVertically(tween(250, easing = DompetinMotion.snappy)) { it },
        ) {
            var drag by remember { mutableFloatStateOf(0f) }
            Column(
                Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)
                    .offset { IntOffset(0, drag.roundToInt().coerceAtLeast(0)) }
                    .shadow(24.dp, DompetinShapes.sheet, clip = false)
                    .clip(DompetinShapes.sheet).background(c.elevated)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { drag += it },
                        onDragStopped = { if (drag > 140f) onDismiss(); drag = 0f },
                    ),
            ) {
                Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(38.dp).height(5.dp).clip(DompetinShapes.pill).background(c.switchOff))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp)) { content() }
            }
        }
    }
}

@Composable
fun UndoToast(message: String, actionLabel: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    // Inverted colours as in the mockup toast.
    val bg = if (c.isDark) Color(0xFFF5F5F7) else Color(0xFF1D1D1F)
    val fg = if (c.isDark) Color(0xFF1D1D1F) else Color(0xFFF5F5F7)
    Row(
        modifier.semantics { liveRegion = LiveRegionMode.Polite }
            .shadow(12.dp, DompetinShapes.toast, clip = false).clip(DompetinShapes.toast).background(bg)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(message, DompetinType.body, fg, modifier = Modifier.padding(vertical = 14.dp), maxLines = 2)
        if (actionLabel != null) {
            Box(Modifier.clickable(role = Role.Button, onClick = onAction).touchTarget().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Txt(actionLabel, DompetinType.button, if (c.isDark) c.safe else Color(0xFF34C759))
            }
        }
    }
}
