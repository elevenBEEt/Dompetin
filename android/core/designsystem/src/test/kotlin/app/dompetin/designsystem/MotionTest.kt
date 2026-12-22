package app.dompetin.designsystem

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What made animations stutter or look broken, checked without a phone. Real smoothness still needs one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class MotionTest {
    @get:Rule val compose = createComposeRule()

    /** How often a component's code ran: its list or its modifier is read every time it is composed, never while drawing. */
    private var runs = 0
    private inner class Counted<T>(private val items: List<T>) : AbstractList<T>() {
        override val size get() = items.size.also { runs++ }
        override fun get(index: Int) = items[index]
    }
    private inner class CountedModifier : Modifier.Element {
        override fun then(other: Modifier): Modifier { runs++; return super.then(other) }
    }

    /** Frames of an animation may only lay out and draw. Counts the runs of a component while [change] plays. */
    private fun runsDuring(change: () -> Unit): Int {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { change(); Snapshot.sendApplyNotifications() }
        runs = 0
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        check(runs > 0) { "the change itself must run the component, or this counts nothing" }
        runs = 0
        repeat(8) { compose.mainClock.advanceTimeByFrame() }
        return runs
    }

    private fun theme(content: @Composable () -> Unit) = compose.setContent { DompetinTheme(false, content) }

    @Test fun segmentedThumbSlidesWithoutComposing() {
        var selected by mutableIntStateOf(0)
        theme { val abc = remember { Counted(listOf("A", "B", "C")) }; SegmentedControl(abc, selected, {}) }
        assertEquals(0, runsDuring { selected = 2 })
    }

    @Test fun navThumbSlidesWithoutComposing() {
        var selected by mutableIntStateOf(0)
        theme { val items = remember { Counted(listOf(NavItem("A", IconKind.Home), NavItem("B", IconKind.Inbox))) }; FloatingNav(items, selected, {}) }
        assertEquals(0, runsDuring { selected = 1 })
    }

    @Test fun progressMovesWithoutComposing() {
        var full by mutableStateOf(false)
        theme { val m = remember { CountedModifier() }; ProgressTrack(if (full) 1f else 0f, m) }
        assertEquals(0, runsDuring { full = true })
    }

    @Test fun switchMovesWithoutComposing() {
        var on by mutableStateOf(false)
        theme { val m = remember { CountedModifier() }; DompetinSwitch(on, {}, "Switch", m) }
        assertEquals(0, runsDuring { on = true })
    }

    /** A press dims the button inside its own shape. The default feedback darkens the whole square hit area. */
    @Test fun pressStaysInsideTheButtonsShape() {
        compose.setContent {
            DompetinTheme(false) {
                Box(Modifier.fillMaxSize().background(Color.White).padding(20.dp)) { PillButton("Save", ButtonKind.Primary, {}, Modifier.width(200.dp).height(48.dp)) }
            }
        }
        fun shot(): IntArray {
            val f = java.io.File("build/outputs/roborazzi/press.png")
            f.delete()
            compose.onRoot().captureRoboImage(f.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) // always write it
            val b = BitmapFactory.decodeFile(f.path)
            return intArrayOf(b.getPixel(21, 22), b.getPixel(60, 44)) // corner of the hit area, middle of the pill
        }
        val idle = shot()
        compose.onNodeWithText("Save").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        val pressed = shot()
        assertEquals("the corner outside the pill must not change", idle[0], pressed[0])
        assertNotEquals("the pill itself must react", idle[1], pressed[1])
    }

    @Test fun chipFadesWithoutComposing() {
        var on by mutableStateOf(false)
        theme { val m = remember { CountedModifier() }; Chip("Food", on, {}, m) }
        assertEquals(0, runsDuring { on = true })
    }

    private fun frames(ms: Long) = compose.mainClock.advanceTimeBy(ms)
    private fun change(block: () -> Unit) { compose.runOnUiThread { block(); Snapshot.sendApplyNotifications() }; compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame() }
    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    /** A new row opens a gap, a removed one closes it, and both are the row itself, not a jump. */
    @Test fun rowsOpenAndCloseInPlace() {
        var items by mutableStateOf(listOf("A", "B", "C"))
        var scope by mutableIntStateOf(0)
        theme { AnimatedRows(items, { it }, scope) { _, t -> Box(Modifier.height(50.dp)) { Txt(t, DompetinType.body, Color.Black) } } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        assertEquals(50f, top("B"), 1f) // the first list is simply there

        change { items = listOf("N", "A", "B", "C") }
        frames(60)
        assert(top("A") in 1f..49f) { "opening: ${top("A")}" }
        frames(600)
        assertEquals(50f, top("A"), 1f)

        change { items = listOf("N", "A", "C") }
        frames(60)
        compose.onNodeWithText("B").assertExists() // leaving, in its own place
        assert(top("C") in 101f..149f) { "closing: ${top("C")}" }
        frames(600)
        compose.onNodeWithText("B").assertDoesNotExist()
        assertEquals(100f, top("C"), 1f)

        change { items = listOf("X", "Y"); scope = 1 } // another filter
        assertEquals(50f, top("Y"), 1f)
        compose.onNodeWithText("A").assertDoesNotExist()
    }

    /** A row deleted and brought back with Undo while it is still closing must stay. */
    @Test fun aRowThatComesBackStays() {
        var items by mutableStateOf(listOf("A", "B"))
        theme { AnimatedRows(items, { it }) { _, t -> Box(Modifier.height(50.dp)) { Txt(t, DompetinType.body, Color.Black) } } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        change { items = listOf("B") }
        frames(60)
        change { items = listOf("A", "B") }
        frames(1000)
        assertEquals(50f, top("B"), 1f)
        compose.onNodeWithText("A").assertExists()
    }

    private fun sheet(tall: Boolean, closed: () -> Unit) {
        var open by mutableStateOf(true)
        theme { BottomSheet(Unit.takeIf { open }, { open = false; closed() }) { Txt("Title", DompetinType.body, Color.Black, Modifier.fillMaxWidth().height(if (tall) 2000.dp else 400.dp)) } }
        compose.waitForIdle()
    }

    /** Pulling down on the form itself closes the sheet; a small pull lets it spring back. */
    @Test fun sheetFollowsAPullAnywhere() {
        var closed = 0
        sheet(tall = false) { closed++ }
        val at = top("Title")
        compose.onNodeWithText("Title").performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, 10f), 40) } }
        assert(top("Title") > at + 40f) { "it must follow the finger" }
        compose.onNodeWithText("Title").performTouchInput { advanceEventTime(300); up() }
        compose.waitForIdle()
        assertEquals(0, closed); assertEquals(at, top("Title"), 1f)
        compose.onNodeWithText("Title").performTouchInput { down(topCenter); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 30f), 40) }; advanceEventTime(300); up() }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    /** A form scrolled down scrolls back first; it must not close under the finger. */
    @Test fun aScrolledSheetScrollsBeforeItMoves() {
        var closed = 0
        sheet(tall = true) { closed++ }
        fun drag(dy: Float) = compose.onRoot().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, dy), 40) }; advanceEventTime(300); up() }
        drag(-35f); compose.waitForIdle()
        val scrolled = compose.onNodeWithText("Title").fetchSemanticsNode().positionInRoot.y
        drag(25f); compose.waitForIdle()
        assertEquals(0, closed)
        assert(compose.onNodeWithText("Title").fetchSemanticsNode().positionInRoot.y > scrolled + 100f)
    }
}
