package app.dompetin.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.dompetin.demo.DemoData
import app.dompetin.designsystem.Tone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** One press of Back closes what is on top and leaves what is under it alone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class BackTest {
    @get:Rule val compose = createComposeRule()
    private var activity: ComponentActivity? = null

    private val card = ReceiptCardUi("r1", "Toko Contoh", "Rp 10.000", "Today", ReceiptState.Review, BadgeUi("Check", Tone.Review), null, false)

    private val receipts = object : ReceiptActions {
        override fun importReceipt(read: suspend () -> ByteArray, done: (String?) -> Unit, added: (String) -> Unit) = Unit
        override fun openReceipt(id: String, done: (ReceiptReviewUi?) -> Unit) = done(
            ReceiptReviewUi(id, null, ReceiptState.Review, ReceiptFieldUi("Toko Contoh", false), ReceiptFieldUi("10000", false), "31/12/2026",
                categoryId = null, categories = emptyList(), accounts = emptyList(), accountId = null, warnings = emptyList(), duplicate = null,
                ocrRows = emptyList(), failure = null),
        )
        override fun acceptReceipt(id: String, draft: ReceiptDraft, done: (String?) -> Unit) = Unit
        override fun quickAcceptReceipt(id: String, done: (String?) -> Unit) = Unit
        override fun undoAcceptReceipt(id: String) = Unit
        override fun discardReceipt(id: String, done: (String?) -> Unit) = Unit
        override fun retryReceipt(id: String) = Unit
    }

    private fun launch(tab: Int) = compose.setContent {
        activity = LocalContext.current as ComponentActivity
        DompetinShell(DemoData.appUi().copy(receipts = listOf(card)), AppActions({}, {}, {}, {}, {}, {}, receipts = receipts),
            versionName = "test", initialTab = tab, initialTheme = ThemeChoice.Light)
    }

    private fun back() {
        compose.runOnUiThread { activity!!.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun gone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test fun backClosesTheReceiptReviewAndStaysOnReceipts() {
        launch(tab = 1)
        compose.onNodeWithText("Check & save").performClick()
        compose.onNodeWithText("Check this receipt").assertIsDisplayed()
        back()
        gone("Check this receipt")
        compose.onNodeWithText("Toko Contoh").assertIsDisplayed()
    }

    @Test fun backClosesTheCameraOrGalleryChoiceAndStaysOnReceipts() {
        launch(tab = 1)
        compose.onNodeWithContentDescription("Scan a receipt").performClick()
        compose.onNodeWithText("Take a photo").assertIsDisplayed()
        back()
        gone("Take a photo")
        compose.onNodeWithText("Toko Contoh").assertIsDisplayed()
    }

    @Test fun backLeavesSettingsAndThenAnyOtherTabForHome() {
        launch(tab = 1)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        back()
        gone("Appearance")
        compose.onNodeWithText("Toko Contoh").assertIsDisplayed()
        back()
        gone("Toko Contoh")
    }
}
