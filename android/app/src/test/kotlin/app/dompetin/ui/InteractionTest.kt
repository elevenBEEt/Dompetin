package app.dompetin.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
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
    private val actions = AppActions({ accepted += it.id }, { undone += it.id }, {}, {}, {}, {})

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
        compose.onAllNodesWithText("Loans")[0].performClick()
        compose.onNodeWithText("Father").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Kopi Kenangan").fetchSemanticsNodes().size)
    }

    @Test fun settingsOpensFromHeaderAndThemeCanChange() {
        launch(tab = 0)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        compose.onNodeWithText("Dark").performClick()
        compose.onNodeWithText("Stored only on this phone").assertIsDisplayed()
    }

    @Test fun statsTabsSwitchTheBreakdown() {
        launch(tab = 3)
        compose.onNodeWithText("Spending & Income").assertIsDisplayed()
        compose.onAllNodesWithText("Expenses")[0].performClick()
        compose.onNodeWithText("Spending Breakdown").assertIsDisplayed()
        compose.onAllNodesWithText("Bills")[0].assertIsDisplayed()
        compose.onAllNodesWithText("Income")[0].performClick()
        compose.onNodeWithText("Income Breakdown").assertIsDisplayed()
        compose.onAllNodesWithText("Freelance Client")[0].assertIsDisplayed()
        compose.onAllNodesWithText("Loans")[0].performClick()
        compose.onNodeWithText("Owed Breakdown").assertIsDisplayed()
    }

    @Test fun swipingTheStatsPillStepsTheBreakdown() {
        launch(tab = 3)
        // Mockup: swipe right = next, swipe left = previous.
        compose.onAllNodesWithText("All")[0].performTouchInput { swipe(center, center + Offset(150f, 0f)) }
        compose.onNodeWithText("Spending Breakdown").assertIsDisplayed()
        compose.onAllNodesWithText("Expenses")[0].performTouchInput { swipe(center, center - Offset(150f, 0f)) }
        compose.onNodeWithText("Spending & Income").assertIsDisplayed()
    }

    @Test fun swipingTheHomePillStepsTheFilter() {
        launch(tab = 0)
        assertEquals(1, compose.onAllNodesWithText("Freelance Client").fetchSemanticsNodes().size)
        compose.onAllNodesWithText("All")[0].performTouchInput { swipe(center, center + Offset(150f, 0f)) } // All -> Spending
        assertEquals(0, compose.onAllNodesWithText("Freelance Client").fetchSemanticsNodes().size)
    }

    /** Nav labels render after page content, so the last match is the nav item (page titles can repeat the word). */
    private fun navLabel(text: String) = compose.onAllNodesWithText(text).let { it[it.fetchSemanticsNodes().size - 1] }

    @Test fun swipingTheNavStepsTheTab() {
        launch(tab = 0)
        navLabel("Receipts").performTouchInput { swipe(center, center + Offset(150f, 0f)) }
        compose.onNodeWithText("Accept Food").assertIsDisplayed() // Home -> Inbox
        navLabel("Receipts").performTouchInput { swipe(center, center + Offset(150f, 0f)) }
        compose.onNodeWithText("Total owed to me").assertIsDisplayed() // Inbox -> Owed
        navLabel("Loans").performTouchInput { swipe(center, center - Offset(150f, 0f)) }
        compose.onNodeWithText("Accept Food").assertIsDisplayed() // Owed -> Inbox
    }

    private class NoReceipts : ReceiptActions {
        override fun importReceipt(read: suspend () -> ByteArray, done: (String?) -> Unit, added: (String) -> Unit) = Unit
        override fun openReceipt(id: String, done: (ReceiptReviewUi?) -> Unit) = done(null)
        override fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit) = Unit
        override fun quickAcceptReceipt(id: String, done: (String?) -> Unit) = Unit
        override fun undoAcceptReceipt(id: String) = Unit
        override fun discardReceipt(id: String, done: (String?) -> Unit) = Unit
        override fun retryReceipt(id: String) = Unit
    }

    /** Scan offers camera or gallery; the gallery asks Android for "any image" (GET_CONTENT), like bank QRIS scanners. */
    @Test fun scanOffersCameraOrGalleryAndGalleryAsksForAnyImage() {
        val real = actions.copy(receipts = NoReceipts())
        var activity: android.app.Activity? = null
        compose.setContent { activity = androidx.compose.ui.platform.LocalContext.current as android.app.Activity; DompetinShell(DemoData.appUi().copy(receipts = emptyList()), real, versionName = "test", initialTab = 0, initialTheme = ThemeChoice.Light) }
        compose.onNodeWithContentDescription("Scan a receipt").performClick()
        compose.onNodeWithText("Take a photo").assertIsDisplayed()
        compose.onNodeWithText("Choose from gallery").performClick()
        compose.waitForIdle()
        val started = org.robolectric.Shadows.shadowOf(activity!!).nextStartedActivityForResult?.intent
        assertEquals(android.content.Intent.ACTION_GET_CONTENT, started?.action)
        assertEquals("image/*", started?.type)
        assertEquals(0, compose.onAllNodesWithText("Take a photo").fetchSemanticsNodes().size)
    }
}
