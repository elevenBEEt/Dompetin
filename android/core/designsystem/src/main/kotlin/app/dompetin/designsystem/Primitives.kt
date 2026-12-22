package app.dompetin.designsystem

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

/** Semantic tone → colours. Colour is never the only signal: badges always carry text. */
enum class Tone { Safe, Owed, Review, Transfer, Error, Neutral }

@Composable
fun Tone.fg(): Color = with(DompetinTheme.colors) {
    when (this@fg) { Tone.Safe -> safe; Tone.Owed -> owed; Tone.Review -> review; Tone.Transfer -> transfer; Tone.Error -> error; Tone.Neutral -> label }
}

/** Colour for TEXT in this tone: the fill colours of Safe/Review/Error/Transfer/dark Owed fail 4.5:1 as text on their tints (v0.1.3 contrast fix). Fills/dots keep [fg]. */
@Composable
fun Tone.text(): Color = with(DompetinTheme.colors) {
    when (this@text) { Tone.Safe -> safeText; Tone.Owed -> owedText; Tone.Review -> reviewText; Tone.Transfer -> transferText; Tone.Error -> errorText; Tone.Neutral -> label }
}

@Composable
fun Tone.tint(): Color = with(DompetinTheme.colors) {
    when (this@tint) { Tone.Safe -> safeTint; Tone.Owed -> owedTint; Tone.Review -> reviewTint; Tone.Transfer -> transferTint; Tone.Error -> errorTint; Tone.Neutral -> secondary }
}

/** Keeps the visual size but reports at least [min] so the hit area is 48dp (C7). Apply right after clickable(). */
fun Modifier.touchTarget(min: Dp = DompetinSpacing.minTouchTarget): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val minPx = min.roundToPx()
    val w = max(p.width, minPx)
    val h = max(p.height, minPx)
    layout(w, h) { p.place((w - p.width) / 2, (h - p.height) / 2) }
}

@Composable
fun Modifier.cardSurface(shape: Shape = DompetinShapes.card, color: Color = DompetinTheme.colors.surface): Modifier {
    val c = DompetinTheme.colors
    val shadow = if (c.isDark) Color.Black else Color(0xFF1D1D1F)
    return this
        .shadow(if (c.isDark) 4.dp else 3.dp, shape, clip = false, ambientColor = shadow.copy(alpha = if (c.isDark) .35f else .06f), spotColor = shadow.copy(alpha = if (c.isDark) .35f else .08f))
        .clip(shape)
        .background(color)
        .border(0.5.dp, c.hairline, shape)
}

@Composable
fun Txt(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Unspecified,
) = BasicText(text, modifier, style.copy(color = color, textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

/** One line that shrinks to fit instead of being cut off: amounts are always readable in full, also with large text. */
@Composable
fun FitTxt(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Unspecified, min: TextUnit = 11.sp) = BasicText(
    text, modifier, style.copy(color = color, textAlign = align, lineHeight = TextUnit.Unspecified), maxLines = 1, softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = style.fontSize, stepSize = 0.5.sp),
)

@Composable
fun Badge(text: String, tone: Tone, modifier: Modifier = Modifier, dot: Boolean = false) {
    Row(
        modifier.clip(DompetinShapes.pill).background(tone.tint()).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (dot) Box(Modifier.size(6.dp).clip(CircleShape).background(tone.fg()))
        Txt(text, DompetinType.badge, tone.text())
    }
}

@Composable
fun Avatar(initials: String, tone: Tone, modifier: Modifier = Modifier, size: Dp = 38.dp) {
    Box(modifier.size(size).clip(CircleShape).background(tone.tint()), contentAlignment = Alignment.Center) {
        Txt(initials, DompetinType.chip.copy(fontSize = DompetinType.chip.fontSize), tone.text())
    }
}

enum class ButtonKind { Primary, Secondary, Owed, Subtle }

@Composable
fun PillButton(text: String, kind: ButtonKind, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = DompetinTheme.colors
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> c.safe to Color.White
        ButtonKind.Secondary -> c.secondary to c.label
        ButtonKind.Owed -> c.owedTint to c.owedText
        ButtonKind.Subtle -> Color.Transparent to c.labelSecondary
    }
    Box(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .touchTarget()
            .alpha(if (enabled) 1f else .45f)
            .heightIn(min = 44.dp)
            .clip(DompetinShapes.pill)
            .background(bg)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { FitTxt(text, DompetinType.button, fg, align = TextAlign.Center, min = 10.sp) }
}

@Composable
fun CircleIconButton(kind: IconKind, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, visual: Dp = 38.dp, background: Color = DompetinTheme.colors.surface, tint: Color = DompetinTheme.colors.label) {
    Box(
        modifier.clickable(role = Role.Button, onClick = onClick).touchTarget().cardSurface(CircleShape, background).size(visual),
        contentAlignment = Alignment.Center,
    ) { DompetinIcon(kind, tint, size = 20.dp, description = description) }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = Tone.Safe) {
    val c = DompetinTheme.colors
    val on = androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, motionSpec(200), label = "chip")
    val (off, tint, edge) = Triple(c.secondary, tone.tint(), tone.fg())
    val fg = if (selected) (if (tone == Tone.Transfer) c.label else tone.text()) else c.labelSecondary
    Box(
        modifier
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { stateDescription = if (selected) tr("Selected", "Dipilih") else tr("Not selected", "Tidak dipilih") }
            .heightIn(min = 40.dp)
            .clip(DompetinShapes.pill)
            .drawBehind {
                drawRect(off, alpha = 1f - on.value)
                drawRect(tint, alpha = on.value)
                val w = 1.dp.toPx()
                drawRoundRect(edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2), Stroke(w), alpha = .25f * on.value)
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(text, if (selected) DompetinType.chip.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else DompetinType.chip, fg) }
}

@Composable
fun ProgressTrack(fraction: Float, modifier: Modifier = Modifier, fill: Color = DompetinTheme.colors.safe, height: Dp = 6.dp) {
    val c = DompetinTheme.colors
    val animated = androidx.compose.animation.core.animateFloatAsState(fraction.coerceIn(0f, 1f), motionSpec(420), label = "progress")
    Box(
        modifier.fillMaxWidth().height(height).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(c.secondary, cornerRadius = r)
            // Never narrower than a dot: a small share is still a share.
            if (animated.value > 0f) drawRoundRect(fill, size = Size((size.width * animated.value).coerceAtLeast(size.height), size.height), cornerRadius = r)
        },
    )
}

@Composable
fun DompetinSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = DompetinTheme.colors
    val on = androidx.compose.animation.core.animateFloatAsState(if (checked) 1f else 0f, motionSpec(200), label = "knob")
    Box(
        modifier
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Switch) { onCheckedChange(!checked) }
            .semantics { contentDescription = label; toggleableState = if (checked) ToggleableState.On else ToggleableState.Off }
            .touchTarget()
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(lerp(c.switchOff, c.safe, on.value)) },
    ) {
        Box(Modifier.padding(2.dp).graphicsLayer { translationX = 20.dp.toPx() * on.value }.size(24.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}
