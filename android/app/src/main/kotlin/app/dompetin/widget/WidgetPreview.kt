package app.dompetin.widget

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.dompetin.designsystem.tr
import app.dompetin.ui.AppUi
import app.dompetin.ui.WidgetLook

private const val WIDE = 340
private const val HIGH = 170

/** The widget itself, made by the same code as the one on the Home screen, a little smaller. Taps do nothing. */
@Composable
fun WidgetPreview(ui: AppUi, amounts: Boolean, look: WidgetLook) {
    val name = tr("Preview of the widget", "Pratinjau widget")
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val scale = (maxWidth / WIDE.dp).coerceAtMost(1f)
        BoxWithConstraints(Modifier.fillMaxWidth().height(HIGH.dp * scale), contentAlignment = Alignment.Center) {
            AndroidView(
                { Still(it) },
                Modifier.requiredSize(WIDE.dp, HIGH.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clearAndSetSemantics { contentDescription = name },
            ) { it.show(QuickAddWidget.content(ui, amounts), look) }
        }
    }
}

/** Holds the drawn widget the way a Home screen does: redraws in place while the layout stays the same. */
internal class Still(context: Context) : FrameLayout(context) {
    private var layout = 0

    init { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }

    fun show(content: QuickAddWidget.Content, look: WidgetLook) {
        val sent = QuickAddWidget.views(context, WIDE, HIGH, content, look)
        if (childCount > 0 && layout == sent.layoutId) sent.reapply(context, getChildAt(0)) else {
            removeAllViews()
            addView(sent.apply(context, this))
            layout = sent.layoutId
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true
}
