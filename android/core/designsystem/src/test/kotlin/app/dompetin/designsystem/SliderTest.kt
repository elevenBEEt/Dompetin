package app.dompetin.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class SliderTest {
    @get:Rule val compose = createComposeRule()
    private var value by mutableIntStateOf(50)
    private val seen = mutableListOf<Int>()
    private val done = mutableListOf<Int>()
    private val scroll = ScrollState(0)
    private val slider get() = compose.onNodeWithContentDescription("Fade")

    /** 226 wide: the 26dp knob travels exactly 200, so 2dp is one percent. */
    @Before fun show() = compose.setContent {
        DompetinTheme(false) {
            Column(Modifier.verticalScroll(scroll).padding(20.dp)) {
                DompetinSlider(value, { value = it; seen += it }, { done += it }, "Fade", Modifier.width(226.dp))
                Spacer(Modifier.height(2000.dp))
            }
        }
    }
    private fun at(percent: Int) = Offset(13f + percent * 2, 24f)

    @Test fun followsTheFingerAndReportsOnceAtTheEnd() {
        slider.performTouchInput { down(at(50)); for (p in 52..80) moveTo(at(p)) }
        compose.waitForIdle()
        assertEquals(80, value); assertTrue("moved in small steps: $seen", seen.size > 10 && seen == seen.sorted()); assertEquals(emptyList<Int>(), done)
        slider.performTouchInput { up() }; compose.waitForIdle()
        assertEquals(listOf(80), done)
    }

    @Test fun stopsAtBothEnds() {
        slider.performTouchInput { down(at(50)); moveTo(at(90)); moveTo(Offset(500f, 24f)); up() }; compose.waitForIdle()
        assertEquals(listOf(100), done)
        slider.performTouchInput { down(at(100)); moveTo(at(40)); moveTo(Offset(-200f, 24f)); up() }; compose.waitForIdle()
        assertEquals(listOf(100, 0), done)
    }

    @Test fun aTapJumpsThere() {
        slider.performTouchInput { click(at(20)) }; compose.waitForIdle()
        assertEquals(20, value); assertEquals(listOf(20), done)
    }

    @Test fun scrollingThePageOverItChangesNothing() {
        slider.performTouchInput { down(at(20)); for (y in 1..30) moveTo(Offset(at(20).x, 24f - y * 6)); up() }; compose.waitForIdle()
        assertTrue("the page scrolls", scroll.value > 50)
        assertEquals(50, value); assertEquals(emptyList<Int>(), done)
    }

    @Test fun talkBackMovesItInFives() {
        slider.assertHeightIsAtLeast(48.dp)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(57f) }; compose.waitForIdle()
        assertEquals(55, value); assertEquals(listOf(55), done)
        compose.onNode(hasStateDescription("55%")).assertExists()
    }
}
