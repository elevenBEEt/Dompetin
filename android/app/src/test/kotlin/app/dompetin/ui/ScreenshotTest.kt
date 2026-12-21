package app.dompetin.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.dompetin.demo.DemoData
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import app.dompetin.designsystem.DompetinTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders each mockup screen with demo fixtures at the reference size (390x844 @ 3x here; mockup refs are @2x). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val actions = AppActions({}, {}, {}, {}, {}, {}, {})

    private fun shot(name: String, tab: Int = 0, review: String? = null, dark: Boolean) {
        compose.setContent {
            DompetinShell(
                DemoData.appUi(), actions, versionName = "test", initialTab = tab, initialReviewId = review,
                initialTheme = if (dark) ThemeChoice.Dark else ThemeChoice.Light,
            )
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name-${if (dark) "dark" else "light"}.png")
    }

    @Test fun homeLight() = shot("home", 0, dark = false)
    @Test fun homeDark() = shot("home", 0, dark = true)
    @Test fun inboxLight() = shot("inbox", 1, dark = false)
    @Test fun inboxDark() = shot("inbox", 1, dark = true)
    @Test fun owedLight() = shot("owed", 2, dark = false)
    @Test fun owedDark() = shot("owed", 2, dark = true)
    @Test fun statsLight() = shot("stats", 3, dark = false)
    @Test fun statsDark() = shot("stats", 3, dark = true)
    @Test fun reviewLight() = shot("review", 1, "i1", dark = false)
    @Test fun reviewDark() = shot("review", 1, "i1", dark = true)

    private fun statsMode(mode: StatsMode) {
        compose.setContent {
            DompetinTheme(dark = false) {
                androidx.compose.foundation.layout.Box(Modifier.padding(16.dp)) { StatsScreen(DemoData.stats, mode) }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stats-${mode.name.lowercase()}-light.png")
    }

    @Test fun statsSpendingLight() = statsMode(StatsMode.Spending)
    @Test fun statsOwedLight() = statsMode(StatsMode.Owed)

    /** Launcher icon preview: foreground over background at 108dp, as the launcher composes it (before mask). */
    @Test fun launcherIcon() {
        compose.setContent {
            androidx.compose.foundation.layout.Box(Modifier.padding(16.dp)) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.dompetin.R.drawable.ic_launcher_background), null, Modifier.size(216.dp))
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.dompetin.R.drawable.ic_launcher_foreground), null, Modifier.size(216.dp))
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/launcher-icon.png")
    }
}
