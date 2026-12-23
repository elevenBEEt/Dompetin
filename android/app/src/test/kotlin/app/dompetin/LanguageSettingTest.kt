package app.dompetin

import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import app.dompetin.designsystem.AppLanguage
import app.dompetin.designsystem.Language
import app.dompetin.ui.LanguageChoice
import app.dompetin.ui.ThemeChoice
import app.dompetin.ui.WidgetLook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real activity: Settings changes the language at once, and it is still that language after a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class LanguageSettingTest {
    @get:Rule val compose = createEmptyComposeRule()
    @After fun tearDown() { AppLanguage.current = Language.English }

    private fun waitText(t: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }

    @Test fun changesInSettingsAndIsRemembered() {
        val app = RuntimeEnvironment.getApplication() as DompetinApp
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("Add your first account")
            // Nothing else may be about to refresh, or it would hide a missing refresh after the change.
            app.controller.refreshAsync().let { job -> repeat(1000) { if (!job.isCompleted) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) } }; assertTrue(job.isCompleted) }
            compose.onNodeWithContentDescription("Settings").performClick()
            waitText("Language / Bahasa")
            compose.onNodeWithText("Indonesia").performClick()
            waitText("Pengaturan")
            waitText("Belum ada rekening.")
            waitText("Belum pernah dicadangkan") // a sentence the controller prepares, not the screen
            compose.onAllNodes(hasText("Gelap") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick) // the bar at the bottom may cover it; the second one is the widget's text colour
            compose.waitForIdle()
        }
        assertEquals(LanguageChoice.Indonesian to ThemeChoice.Dark, app.look.language to app.look.theme)
        assertEquals("only the theme changes", WidgetLook(), app.look.widgetLook)
        AppLanguage.current = Language.English // what a new process starts with
        ActivityScenario.launch(MainActivity::class.java).use { waitText("Tambah rekening pertama") }
    }
}
