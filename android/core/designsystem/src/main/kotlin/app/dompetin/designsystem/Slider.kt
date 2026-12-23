package app.dompetin.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val KNOB = 26.dp

/**
 * 0 to 100 percent, in the style of [DompetinSwitch]. The knob stays under the finger; [onChange] is called while it moves,
 * [onDone] once it is let go, tapped, or moved by TalkBack (in steps of 5).
 */
@Composable
fun DompetinSlider(value: Int, onChange: (Int) -> Unit, onDone: (Int) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val knob = with(LocalDensity.current) { KNOB.toPx() }
    var way by remember { mutableFloatStateOf(1f) } // how far the knob can travel, in pixels
    var finger by remember { mutableStateOf<Float?>(null) }
    val at = animateFloatAsState(finger ?: (value / 100f), if (finger != null) snap() else motionSpec(200), label = "slider")
    fun percent(share: Float) = (share * 100).roundToInt()
    fun under(x: Float) = ((x - knob / 2) / way).coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(48.dp)
            .onSizeChanged { way = (it.width - knob).coerceAtLeast(1f) }
            .semantics {
                contentDescription = label
                stateDescription = "$value%"
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..100f, 19)
                setProgress { to ->
                    val v = ((to / 5).roundToInt() * 5).coerceIn(0, 100)
                    if (v == value) false else { change(v); done(v); true }
                }
            }
            .pointerInput(knob) { detectTapGestures { val v = percent(under(it.x)); change(v); done(v) } }
            .draggable(
                rememberDraggableState { d -> finger = ((finger ?: (value / 100f)) + d / way).coerceIn(0f, 1f).also { change(percent(it)) } },
                Orientation.Horizontal,
                onDragStarted = { p -> finger = under(p.x).also { change(percent(it)) } },
                onDragStopped = { finger?.let { done(percent(it)) }; finger = null },
            )
            .drawBehind {
                val high = 6.dp.toPx(); val top = (size.height - high) / 2; val round = CornerRadius(high / 2)
                drawRoundRect(c.switchOff, Offset(0f, top), Size(size.width, high), round)
                drawRoundRect(c.safe, Offset(0f, top), Size(knob / 2 + way * at.value, high), round)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.graphicsLayer { translationX = way * at.value }.size(KNOB).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** A made-up wallpaper, dark on one side and bright on the other, to judge something see-through on. The same in light and dark mode. */
@Composable
fun SampleWallpaper(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).drawBehind {
            drawRect(Brush.linearGradient(0f to Color(0xFF0E2A33), .42f to Color(0xFF2F6E73), .7f to Color(0xFFE2B27C), 1f to Color(0xFFFBEBD0), start = Offset(0f, size.height), end = Offset(size.width, 0f)))
            drawCircle(Color(0x59FFF6E3), size.height * .34f, Offset(size.width * .86f, size.height * .24f))
            drawCircle(Color(0x66081A20), size.height * .95f, Offset(size.width * .18f, size.height * 1.45f))
            drawCircle(Color(0x33081A20), size.height * 1.1f, Offset(size.width * .72f, size.height * 1.75f))
        }.padding(14.dp),
        contentAlignment = Alignment.Center, content = content,
    )
}
