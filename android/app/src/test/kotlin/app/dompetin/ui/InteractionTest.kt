package app.dompetin.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.dompetin.demo.DemoData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class InteractionTest {
    @get:Rule val compose = createComposeRule()

    private val accepted = mutableListOf<String>()
    private val undone = mutableListOf<String>()
    private val actions = AppActions({ accepted += it.id }, { undone += it.id }, {}, {}, {}, {}, {})

    private fun launch(tab: Int = 1) = compose.setContent {
        DompetinShell(DemoData.appUi(), actions, versionName = "test", initialTab = tab, initialTheme = ThemeChoice.Light)
    }

    @Test fun reviewOpensSheetAndAcceptReportsTheItem() {
        launch()
        compose.onAllNodesWithText("Review")[0].performClick()
        compose.onNodeWithText("Tag this receipt").assertIsDisplayed()
        compose.onNodeWithText("Accept & Save").performClick()
        assertEquals(listOf("i1"), accepted)
    }

    @Test fun acceptShowsToastAndUndoReportsTheItem() {
        launch()
        compose.onNodeWithText("Accept Food").performClick()
        compose.onNodeWithText("Undo").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        assertEquals(listOf("i1"), undone)
    }

    @Test fun homeFilterShowsOnlyOwedRows() {
        launch(tab = 0)
        compose.onAllNodesWithText("Owed")[0].performClick()
        compose.onNodeWithText("Father").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Kopi Kenangan").fetchSemanticsNodes().size)
    }

    @Test fun settingsOpensFromHeaderAndThemeCanChange() {
        launch(tab = 0)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        compose.onNodeWithText("Dark").performClick()
        compose.onNodeWithText("Stored on this device only").assertIsDisplayed()
    }
}
