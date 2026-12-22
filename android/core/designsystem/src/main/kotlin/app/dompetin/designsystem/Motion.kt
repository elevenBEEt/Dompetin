package app.dompetin.designsystem

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Mockup easings: spring cubic-bezier(.22,1,.36,1), snappy (.32,.72,0,1). */
object DompetinMotion {
    val spring = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val snappy = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}

/** Honors "remove animations" / animator scale 0 (PRD §16.3): returns snap() then. */
@Composable
fun <T> motionSpec(durationMillis: Int, easing: Easing = DompetinMotion.spring): FiniteAnimationSpec<T> {
    val context = LocalContext.current
    val enabled = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    return if (enabled) tween(durationMillis, easing = easing) else snap()
}

/**
 * A section that opens and closes in place (how it's worked out, history, filters, quick-add preview). The content is
 * clipped while it grows, and its text doesn't reflow because only the visible height is animated.
 */
@Composable
fun Expandable(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible, modifier,
        enter = expandVertically(motionSpec(260), expandFrom = Alignment.Top) + fadeIn(motionSpec(200)),
        exit = shrinkVertically(motionSpec(220), shrinkTowards = Alignment.Top) + fadeOut(motionSpec(140)),
    ) { content() }
}

/**
 * Press feedback for everything tappable: the thing you touch dims in its own shape and recovers when released. It is
 * drawn over the element's real pixels, so rounded buttons never flash a square (Compose's default does).
 */
internal object PressDim : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private val alpha = Animatable(1f)
        private val paint = Paint()

        override fun onAttach() {
            coroutineScope.launch {
                var presses = 0
                source.interactions.collect { i ->
                    when (i) {
                        is PressInteraction.Press -> presses++
                        is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                        else -> return@collect
                    }
                    val target = if (presses > 0) PRESSED else 1f
                    launch { alpha.animateTo(target, tween(if (presses > 0) 60 else 180)) }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            val a = alpha.value
            if (a >= 1f) return drawContent()
            val m = 12.dp.toPx() // room for a card's shadow
            paint.alpha = a
            drawContext.canvas.saveLayer(Rect(-m, -m, size.width + m, size.height + m), paint)
            drawContent()
            drawContext.canvas.restore()
        }
    }

    private const val PRESSED = 0.55f
}
