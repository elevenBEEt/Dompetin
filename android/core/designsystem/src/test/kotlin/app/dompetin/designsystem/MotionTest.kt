package app.dompetin.designsystem

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
}
