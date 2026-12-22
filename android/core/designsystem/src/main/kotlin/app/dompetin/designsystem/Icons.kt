package app.dompetin.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class IconKind { Lock, Scan, Settings, Home, Inbox, Users, Chart, Upload, ChevronDown, ArrowUp, ArrowDown, Plus, Check, Back, Swap }

/** Line icons on a 24-unit grid, 1.8 stroke, round caps (matches the mockup's inline SVG style). */
@Composable
fun DompetinIcon(kind: IconKind, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp, description: String? = null) {
    val m = if (description != null) modifier.semantics { contentDescription = description } else modifier
    Canvas(m.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun p(block: Path.() -> Unit) = drawPath(Path().apply(block), tint, style = stroke)
            when (kind) {
                IconKind.Lock -> {
                    p { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(5f, 11f, 19f, 20.5f), 2.5f, 2.5f)) }
                    p { moveTo(8f, 11f); lineTo(8f, 8f); arcTo(Rect(8f, 4f, 16f, 12f), 180f, 180f, false); lineTo(16f, 11f) }
                }
                IconKind.Scan -> {
                    p { moveTo(4f, 8f); lineTo(4f, 6f); arcTo(Rect(4f, 4f, 8f, 8f), 180f, 90f, false); lineTo(8f, 4f) }
                    p { moveTo(16f, 4f); lineTo(18f, 4f); arcTo(Rect(16f, 4f, 20f, 8f), 270f, 90f, false); lineTo(20f, 8f) }
                    p { moveTo(20f, 16f); lineTo(20f, 18f); arcTo(Rect(16f, 16f, 20f, 20f), 0f, 90f, false); lineTo(16f, 20f) }
                    p { moveTo(8f, 20f); lineTo(6f, 20f); arcTo(Rect(4f, 16f, 8f, 20f), 90f, 90f, false); lineTo(4f, 16f) }
                    p { moveTo(8f, 12f); lineTo(16f, 12f) }
                }
                IconKind.Settings -> {
                    p { addOval(Rect(Offset(12f, 12f), 2.8f)) }
                    p { addOval(Rect(Offset(12f, 12f), 6.2f)) }
                    for (i in 0 until 8) {
                        val a = Math.toRadians(i * 45.0)
                        val (c, s) = Math.cos(a).toFloat() to Math.sin(a).toFloat()
                        p { moveTo(12f + 6.2f * c, 12f + 6.2f * s); lineTo(12f + 8.6f * c, 12f + 8.6f * s) }
                    }
                }
                IconKind.Home -> {
                    p { moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f); lineTo(20f, 19f); quadraticTo(20f, 20f, 19f, 20f); lineTo(5f, 20f); quadraticTo(4f, 20f, 4f, 19f); close() }
                    p { moveTo(10f, 20f); lineTo(10f, 15f); lineTo(14f, 15f); lineTo(14f, 20f) }
                }
                IconKind.Inbox -> {
                    p { moveTo(4f, 13f); lineTo(6.5f, 5.5f); lineTo(17.5f, 5.5f); lineTo(20f, 13f); lineTo(20f, 18f); quadraticTo(20f, 19.5f, 18.5f, 19.5f); lineTo(5.5f, 19.5f); quadraticTo(4f, 19.5f, 4f, 18f); close() }
                    p { moveTo(4f, 13f); lineTo(8f, 13f); lineTo(9f, 15f); lineTo(15f, 15f); lineTo(16f, 13f); lineTo(20f, 13f) }
                }
                IconKind.Users -> {
                    p { addOval(Rect(Offset(9f, 8f), 3.2f)) }
                    p { moveTo(3.5f, 19.5f); arcTo(Rect(3.5f, 13.5f, 14.5f, 24.5f), 180f, 180f, false) }
                    p { addOval(Rect(Offset(17f, 9f), 2.4f)) }
                    p { moveTo(16.5f, 14f); quadraticTo(20.5f, 14f, 20.5f, 18.5f) }
                }
                IconKind.Chart -> {
                    p { moveTo(7f, 20f); lineTo(7f, 13f) }
                    p { moveTo(12f, 20f); lineTo(12f, 5f) }
                    p { moveTo(17f, 20f); lineTo(17f, 10f) }
                }
                IconKind.Upload -> {
                    p { moveTo(12f, 16f); lineTo(12f, 5f) }
                    p { moveTo(7.5f, 9.5f); lineTo(12f, 5f); lineTo(16.5f, 9.5f) }
                    p { moveTo(5f, 15f); lineTo(5f, 18f); quadraticTo(5f, 19f, 6f, 19f); lineTo(18f, 19f); quadraticTo(19f, 19f, 19f, 18f); lineTo(19f, 15f) }
                }
                IconKind.ChevronDown -> p { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
                IconKind.ArrowUp -> { p { moveTo(12f, 19f); lineTo(12f, 5f) }; p { moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f) } }
                IconKind.ArrowDown -> { p { moveTo(12f, 5f); lineTo(12f, 19f) }; p { moveTo(6f, 13f); lineTo(12f, 19f); lineTo(18f, 13f) } }
                IconKind.Plus -> { p { moveTo(12f, 5f); lineTo(12f, 19f) }; p { moveTo(5f, 12f); lineTo(19f, 12f) } }
                IconKind.Check -> p { moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f) }
                IconKind.Swap -> {
                    p { moveTo(5f, 9f); lineTo(19f, 9f) }; p { moveTo(15f, 5f); lineTo(19f, 9f); lineTo(15f, 13f) }
                    p { moveTo(19f, 16f); lineTo(5f, 16f) }; p { moveTo(9f, 12f); lineTo(5f, 16f); lineTo(9f, 20f) }
                }
                IconKind.Back -> p { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
            }
        }
    }
}

private fun Rect(center: Offset, r: Float) = Rect(center.x - r, center.y - r, center.x + r, center.y + r)
