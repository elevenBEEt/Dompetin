package app.dompetin.designsystem

import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedContent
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

/** For things let go of by a finger: carries on from the speed it had. Snaps when animations are off. */
@Composable
fun motionSpring(): AnimationSpec<Float> = if (motionSpec<Float>(1) is SnapSpec) snap() else spring(dampingRatio = 0.86f, stiffness = 420f)

/** A value that changed because of something the user did: the old one leaves upwards, the new one comes in from below. */
@Composable
fun Rolling(text: String, modifier: Modifier = Modifier, content: @Composable (String) -> Unit) {
    val move = motionSpec<IntOffset>(320)
    val fade = motionSpec<Float>(200)
    AnimatedContent(
        text, modifier,
        transitionSpec = { (slideInVertically(move) { it / 2 } + fadeIn(fade)) togetherWith (slideOutVertically(move) { -it / 2 } + fadeOut(fade)) using null },
        label = "value",
    ) { content(it) }
}

/**
 * Rows that open when one is added and close when one is removed, so it is visible what changed. The first list, and a
 * list of something else (another [scope], a filter say), is simply shown.
 */
@Composable
fun <T : Any> AnimatedRows(items: List<T>, id: (T) -> String, scope: Any? = Unit, row: @Composable (index: Int, item: T) -> Unit) {
    val rows = remember(scope) { RowHolder<T>() }
    var cleaned by remember(scope) { mutableIntStateOf(0) }
    val shown = remember(rows, items, cleaned) { rows.update(items, id) }
    Column {
        shown.forEachIndexed { i, r ->
            key(r.id) {
                AnimatedVisibility(
                    r.visible,
                    enter = expandVertically(motionSpec(300), expandFrom = Alignment.Top) + fadeIn(motionSpec(260)),
                    exit = shrinkVertically(motionSpec(240), shrinkTowards = Alignment.Top) + fadeOut(motionSpec(160)),
                ) { row(i, r.item) }
                if (!r.visible.targetState) LaunchedEffect(r) {
                    snapshotFlow { r.visible.isIdle && !r.visible.currentState }.first { it }
                    cleaned++
                }
            }
        }
    }
}

private class RowHolder<T : Any> {
    data class Row<T>(val id: String, val item: T, val visible: MutableTransitionState<Boolean>)
    private var rows: List<Row<T>>? = null

    fun update(items: List<T>, id: (T) -> String): List<Row<T>> {
        val before = rows
        val old = before.orEmpty().associateBy { it.id }
        val now = items.map { item ->
            val key = id(item)
            Row(key, item, (old[key]?.visible ?: MutableTransitionState(before == null)).also { it.targetState = true })
        }.toMutableList()
        val present = now.mapTo(HashSet()) { it.id }
        // One that is leaving keeps its place, right after the row that was above it.
        before.orEmpty().forEachIndexed { i, r ->
            if (r.id in present || (r.visible.isIdle && !r.visible.currentState)) return@forEachIndexed
            r.visible.targetState = false
            val above = before.orEmpty().take(i).lastOrNull { b -> now.any { it.id == b.id } }
            now.add(if (above == null) 0 else now.indexOfFirst { it.id == above.id } + 1, r)
        }
        return now.also { rows = it }
    }
}

/**
 * Press feedback for everything tappable: the thing you touch sinks in a little, dims, and recovers when released. It is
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
                    launch { alpha.animateTo(target, tween(if (presses > 0) 70 else 240, easing = DompetinMotion.spring)) }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            val a = alpha.value
            if (a >= 1f) return drawContent()
            // The same few pixels for a chip and a full-width button; a fixed share would make wide things lurch.
            val s = 1f - (1f - a) / (1f - PRESSED) * minOf(5.dp.toPx() / size.maxDimension, 0.05f)
            val m = 12.dp.toPx() // room for a card's shadow
            paint.alpha = a
            drawContext.canvas.saveLayer(Rect(-m, -m, size.width + m, size.height + m), paint)
            scale(s) { this@draw.drawContent() }
            drawContext.canvas.restore()
        }
    }

    private const val PRESSED = 0.7f
}
