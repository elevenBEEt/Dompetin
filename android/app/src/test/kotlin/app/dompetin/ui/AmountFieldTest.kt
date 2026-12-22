package app.dompetin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.Language
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Amounts get their dots while they are typed, and the phone's language decides until the user does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AmountFieldTest {
    @get:Rule val compose = createComposeRule()

    private fun shown(t: String) = Thousands.filter(AnnotatedString(t))

    @Test fun everyLengthIsGrouped() {
        val expected = mapOf("" to "", "0" to "0", "200" to "200", "2000" to "2.000", "20000" to "20.000", "200000" to "200.000", "2000000" to "2.000.000", "25k" to "25k")
        expected.forEach { (raw, text) -> assertEquals(text, shown(raw).text.text) }
    }

    /** A wrong cursor position crashes the text field or puts the next digit in the wrong place. */
    @Test fun theCursorStaysBetweenTheSameDigits() {
        for (n in 0..13) {
            val raw = "1234567890123".take(n)
            val t = shown(raw)
            for (i in 0..n) {
                val at = t.offsetMapping.originalToTransformed(i)
                assertEquals(raw.take(i), t.text.text.take(at).filter(Char::isDigit))
                assertEquals(i, t.offsetMapping.transformedToOriginal(at))
            }
            for (at in 0..t.text.length) assertEquals(t.text.text.take(at).count(Char::isDigit), t.offsetMapping.transformedToOriginal(at))
        }
    }

    @Test fun separatorsTypedOrPastedAreNotDoubled() {
        assertEquals("25", typedAmount("25", "25."))
        assertEquals("25", typedAmount("25", "2,5"))
        assertEquals("200000", typedAmount("", "200.000"))
        assertEquals("1200000", typedAmount("", "Rp 1.200.000"))
        assertEquals("2500", typedAmount("250", "2500"))
        assertEquals("1,5 juta", typedAmount("", "1,5 juta")) // left for the engine to read
        assertEquals("25.000,00", typedAmount("", "25.000,00")) // never a hundred times too much
    }

    @Test fun typingShowsTheDotsAndKeepsTheDigits() {
        var value by mutableStateOf("")
        compose.setContent { DompetinTheme(false) { Field("How much", value, { value = it }, numeric = true) } }
        "200000".forEach { compose.onNodeWithContentDescription("How much").performTextInput(it.toString()) }
        compose.onNodeWithContentDescription("How much").assertTextContains("200.000")
        assertEquals("200000", value)
    }

    @Test fun thePhonesLanguageCountsOnlyUntilOneIsChosen() {
        for (code in listOf("in", "id")) assertEquals(Language.Indonesian, languageFor(LanguageChoice.Phone, Locale(code, "ID")))
        assertEquals(Language.English, languageFor(LanguageChoice.Phone, Locale.GERMANY))
        assertEquals(Language.English, languageFor(LanguageChoice.English, Locale("in", "ID")))
        assertEquals(Language.Indonesian, languageFor(LanguageChoice.Indonesian, Locale.US))
    }
}
