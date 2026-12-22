package app.dompetin.designsystem

import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Scrim + bottom sheet (28 radius, grabber, drag-to-dismiss, 92% max). [target] is what the sheet shows; null closes it.
 * The last target stays on screen while the sheet slides away, so it leaves whole instead of emptying first.
 * Movement happens in the layout and draw phases only: neither sliding nor the keyboard rebuilds the form inside.
 * Callers wire system back to [onDismiss].
 */
@Composable
fun <T : Any> BottomSheet(target: T?, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val c = DompetinTheme.colors
    val visible = target != null
    var last by remember { mutableStateOf(target) }
    if (target != null && target != last) last = target
    val focus = LocalFocusManager.current
    // How far the sheet is pulled down. Letting go hides it from there, or puts it back.
    val drag = remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }
    LaunchedEffect(visible) { if (last != null) focus.clearFocus() } // the keyboard never belongs to what is behind or gone

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(motionSpec(250)), exit = fadeOut(motionSpec(200))) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = 1f - (drag.floatValue / height).coerceIn(0f, 1f) }.background(c.scrim)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(motionSpec(340, DompetinMotion.snappy)) { it },
            exit = slideOutVertically(motionSpec(250, DompetinMotion.snappy)) { it },
        ) {
            DisposableEffect(Unit) { onDispose { drag.floatValue = 0f } }
            val settle = motionSpring()
            val dismiss = rememberUpdatedState(onDismiss)
            suspend fun release(velocity: Float) {
                if (drag.floatValue > height * 0.3f || (drag.floatValue > 0f && velocity > 1800f)) dismiss.value()
                else animate(drag.floatValue, 0f, velocity, settle) { v, _ -> drag.floatValue = v.coerceAtLeast(0f) }
            }
            // Pulling down anywhere works, not just on the grabber: what the scrolled form doesn't use moves the sheet.
            val pull = remember {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (available.y >= 0f || drag.floatValue <= 0f) return Offset.Zero
                        val used = maxOf(available.y, -drag.floatValue)
                        drag.floatValue += used
                        return Offset(0f, used)
                    }
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                        drag.floatValue += available.y
                        return Offset(0f, available.y)
                    }
                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (drag.floatValue <= 0f) return Velocity.Zero
                        release(available.y)
                        return available
                    }
                }
            }
            // imePadding: the sheet sits above the keyboard (and its scroll area shrinks) instead of being covered by it.
            Column(
                Modifier.imePadding().maxHeightFraction(0.92f).fillMaxWidth()
                    .onSizeChanged { height = it.height.coerceAtLeast(1) }
                    .graphicsLayer { translationY = drag.floatValue }
                    .clip(DompetinShapes.sheet).background(c.elevated)
                    .nestedScroll(pull)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { drag.floatValue = (drag.floatValue + it).coerceAtLeast(0f) },
                        onDragStopped = { velocity -> release(velocity) },
                    ),
            ) {
                Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(38.dp).height(5.dp).clip(DompetinShapes.pill).background(c.switchOff))
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
                    last?.let { content(it) }
                }
            }
        }
    }
}

/** Limits the height to a share of what is available, without composing again when that changes (keyboard frames). */
private fun Modifier.maxHeightFraction(fraction: Float) = layout { measurable, constraints ->
    val max = if (constraints.hasBoundedHeight) (constraints.maxHeight * fraction).toInt() else constraints.maxHeight
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = max))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** What a toast says; [actionLabel] null = nothing to undo. */
data class ToastContent(val message: String, val actionLabel: String?, val onAction: () -> Unit)

/** The toast rises in and sinks away. The last message stays readable while it leaves. */
@Composable
fun ToastHost(toast: ToastContent?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(toast) }
    if (toast != null && toast != last) last = toast
    AnimatedVisibility(
        toast != null, modifier,
        enter = slideInVertically(motionSpec(280)) { it / 2 } + fadeIn(motionSpec(180)),
        exit = slideOutVertically(motionSpec(200)) { it / 2 } + fadeOut(motionSpec(160)),
    ) { last?.let { UndoToast(it.message, it.actionLabel, it.onAction) } }
}

@Composable
fun UndoToast(message: String, actionLabel: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    // Inverted colours as in the mockup toast.
    val bg = if (c.isDark) Color(0xFFF5F5F7) else Color(0xFF1D1D1F)
    val fg = if (c.isDark) Color(0xFF1D1D1F) else Color(0xFFF5F5F7)
    Row(
        modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
            .shadow(12.dp, DompetinShapes.toast, clip = false).clip(DompetinShapes.toast).background(bg)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(message, DompetinType.body, fg, modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp).padding(vertical = 14.dp), maxLines = 2)
        if (actionLabel != null) {
            Box(Modifier.clickable(role = Role.Button, onClick = onAction).touchTarget().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Txt(actionLabel, DompetinType.button, if (c.isDark) c.safe else Color(0xFF34C759))
            }
        }
    }
}
