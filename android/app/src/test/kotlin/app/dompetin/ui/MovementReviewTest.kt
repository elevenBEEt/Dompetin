package app.dompetin.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.dompetin.designsystem.DompetinTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the review screen asks for when a receipt shows money moving, and what it sends when saved. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class MovementReviewTest {
    @get:Rule val compose = createComposeRule()
    private val saved = mutableListOf<ReceiptDraft>()

    private fun launch(movement: MovementUi?, merchant: String = "Andi") = compose.setContent {
        DompetinTheme(false) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ReceiptReviewSheet(
                    ReceiptReviewUi(
                        "r1", null, ReceiptState.Review, ReceiptFieldUi(merchant, false), ReceiptFieldUi("150000", false), "31/12/2026",
                        categoryId = "cat-food", categories = listOf(ChoiceUi("cat-food", "Food")),
                        accounts = listOf(ChoiceUi("cash", "Cash"), ChoiceUi("bca", "BCA"), ChoiceUi("gopay", "GoPay")), accountId = "cash",
                        warnings = emptyList(), duplicate = null, ocrRows = emptyList(), failure = null,
                        movement = movement, incomeCategories = listOf(ChoiceUi("cat-salary", "Salary")), owedToMe = listOf("Andi", "Budi"), iOwe = emptyList(),
                    ),
                    {}, { d, done -> saved += d; done(null) }, {}, {},
                )
            }
        }
    }

    private val out = MovementUi(moneyIn = false, fee = "2500", accountId = "bca", otherAccountId = "gopay")
    private val incoming = MovementUi(moneyIn = true, fee = "", accountId = "bca", otherAccountId = null)
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun there(text: String) = compose.onNodeWithText(text).assertExists()
    private fun absent(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test fun aTransferProofAsksWhatItWasAndChoosesNothingByItself() {
        launch(out)
        listOf("Money out", "Money in", "Spending", "To my own account", "I lent it", "Paying back a debt").forEach(::there)
        absent("Income")
        compose.onNodeWithText("Spending").assert(hasStateDescription("Not selected"))
        tap("Save")
        assertNull(saved.single().kind)
    }

    @Test fun toMyOwnAccountSendsBothSidesAndTheFee() {
        launch(out)
        tap("To my own account")
        there("From"); there("To"); absent("Shop")
        tap("Save")
        val d = saved.single()
        assertEquals(ReceiptKind.OwnOut, d.kind)
        assertEquals("bca" to "gopay", d.accountId to d.otherAccountId)
        assertEquals("2500", d.feeText)
    }

    @Test fun theDirectionCanBeSwitchedAndMoneyInOffersItsOwnChoices() {
        launch(out)
        tap("To my own account")
        tap("Money in")
        listOf("Income", "From my own account", "Paid back to me", "I borrowed it").forEach(::there)
        absent("Spending"); absent("Admin fee (Rp)")
        tap("Save")
        assertNull("the choice for the other direction doesn't carry over", saved.single().kind)
    }

    @Test fun beingPaidBackPicksThePersonNamedOnTheProof() {
        launch(incoming, merchant = "ANDI")
        tap("Paid back to me")
        there("Budi")
        tap("Save")
        assertEquals("Andi", saved.single().person)
        assertEquals("bca", saved.single().accountId)
    }

    @Test fun payingBackWithNothingOwedSaysSo() {
        launch(out)
        tap("Paying back a debt")
        there("You don't owe anyone right now.")
    }

    @Test fun aShopReceiptLooksAsBeforeAndSavesAsSpending() {
        launch(null, merchant = "Toko Contoh")
        there("Shop"); absent("Money out"); absent("Admin fee (Rp)")
        tap("Save")
        assertEquals(ReceiptKind.Spending, saved.single().kind)
        assertEquals("cash", saved.single().accountId)
    }

    @Test fun aShopReceiptCanStillBeChangedToSomethingElse() {
        launch(null, merchant = "Toko Contoh")
        tap("Not spending?")
        there("Money out"); there("Money in")
        tap("I lent it")
        tap("Save")
        assertEquals(ReceiptKind.Lent, saved.single().kind)
        assertEquals("Toko Contoh", saved.single().person)
    }
}
