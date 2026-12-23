package app.dompetin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.TargetApi
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import java.time.Duration
import java.time.Instant
import kotlin.math.hypot

/**
 * The end of the launch screen (drawable/splash_dompetin.xml): waits until the name is written, then the coin on the "i"
 * grows until it fills the screen in the app's own background colour, and the app appears. Android 12 and later only;
 * older versions have no system launch screen. With animations turned off the app is simply shown.
 */
internal fun Activity.openFromLaunchScreen(dark: Boolean, canvas: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LaunchExit.install(this, dark, canvas)
}

@TargetApi(Build.VERSION_CODES.S)
private object LaunchExit {
    // Where the coin lies in splash_dompetin.xml, as a share of the icon's width, measured from its centre.
    private const val COIN_X = 0.22089f
    private const val COIN_Y = -0.0429f
    private const val COIN_RADIUS = 0.01242f

    fun install(activity: Activity, dark: Boolean, canvas: Int) {
        activity.splashScreen.setOnExitAnimationListener { splash ->
            val icon = splash.iconView
            if (icon == null || icon.width == 0 || !ValueAnimator.areAnimatorsEnabled()) {
                splash.remove()
            } else {
                splash.postDelayed({ if (splash.isAttachedToWindow) grow(splash, icon, dark, canvas) }, remaining(splash))
            }
        }
    }

    /** Milliseconds until the icon has finished; never more than its whole length, whatever the clock does. */
    private fun remaining(splash: SplashScreenView): Long {
        val length = splash.iconAnimationDuration?.toMillis() ?: return 0
        val start = splash.iconAnimationStart ?: return 0
        return (length - Duration.between(start, Instant.now()).toMillis()).coerceIn(0, length.coerceAtLeast(0))
    }

    private fun grow(splash: SplashScreenView, icon: View, dark: Boolean, canvas: Int) {
        val at = IntArray(2).also(icon::getLocationInWindow)
        val origin = IntArray(2).also(splash::getLocationInWindow)
        val x = at[0] - origin[0] + icon.width * (0.5f + COIN_X)
        val y = at[1] - origin[1] + icon.height * 0.5f + icon.width * COIN_Y
        val coin = Coin(splash.context, x, y, icon.width * COIN_RADIUS, dark, canvas)
        splash.addView(coin, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            addUpdateListener {
                coin.progress = it.animatedValue as Float
                // The system may draw the icon on a layer of its own, above the coin: gone as soon as the coin covers it.
                if (coin.covers(icon.width.toFloat())) icon.visibility = View.INVISIBLE
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    splash.animate().alpha(0f).setDuration(160).withEndAction { splash.remove() }
                }
            })
            start()
        }
    }

    /** The coin. In the dark theme the app's black follows inside it, so the screen ends black and never flashes. */
    private class Coin(
        context: Context, private val x: Float, private val y: Float, private val start: Float,
        private val dark: Boolean, private val canvas: Int,
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ease = PathInterpolator(0.7f, 0f, 0.3f, 1f)
        var progress = 0f
            set(v) { field = v; invalidate() }

        private fun full() = hypot(maxOf(x, width - x), maxOf(y, height - y))
        private fun radius() = start + (full() - start) * ease.getInterpolation((progress / 0.87f).coerceAtMost(1f))
        fun covers(distance: Float) = width > 0 && radius() >= distance

        override fun onDraw(c: Canvas) {
            paint.color = if (dark) Color.WHITE else canvas
            c.drawCircle(x, y, radius(), paint)
            if (dark) {
                paint.color = canvas
                c.drawCircle(x, y, full() * ease.getInterpolation(((progress - 0.13f) / 0.87f).coerceAtLeast(0f)), paint)
            }
        }
    }
}
