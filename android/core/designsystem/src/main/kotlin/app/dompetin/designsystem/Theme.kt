package app.dompetin.designsystem

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalColors = staticCompositionLocalOf { LightColors }

object DompetinTheme {
    val colors: DompetinColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
}

/** Mockup-faithful theme. Deliberately not MaterialTheme: no Material defaults leak into the look. */
@Composable
fun DompetinTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColors provides if (dark) DarkColors else LightColors, LocalIndication provides PressDim, content = content)
}
