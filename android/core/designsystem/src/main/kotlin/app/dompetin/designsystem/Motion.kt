package app.dompetin.designsystem

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Mockup easings: spring cubic-bezier(.22,1,.36,1), snappy (.32,.72,0,1). */
object DompetinMotion {
    val spring = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val snappy = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}

/** Honors "remove animations" / animator scale 0 (PRD §16.3): returns snap() then. */
@Composable
fun <T> motionSpec(durationMillis: Int): FiniteAnimationSpec<T> {
    val context = LocalContext.current
    val enabled = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    return if (enabled) tween(durationMillis, easing = DompetinMotion.spring) else snap()
}
