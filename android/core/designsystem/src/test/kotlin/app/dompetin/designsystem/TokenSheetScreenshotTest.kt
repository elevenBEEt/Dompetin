package app.dompetin.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pipeline proof + token sheet: renders colours/type so they can be inspected against the mockup. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class TokenSheetScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tokenSheetLight() = render(dark = false, "build/outputs/roborazzi/token-sheet-light.png")
    @Test fun tokenSheetDark() = render(dark = true, "build/outputs/roborazzi/token-sheet-dark.png")

    private fun render(dark: Boolean, path: String) {
        compose.setContent { DompetinTheme(dark = dark) { TokenSheet() } }
        compose.onRoot().captureRoboImage(path)
    }
}

@Composable
private fun TokenSheet() {
    val c = DompetinTheme.colors
    Column(Modifier.fillMaxWidth().background(c.canvas).padding(16.dp)) {
        BasicText("Safe to Spend", style = DompetinType.heroLabel.copy(color = c.labelSecondary))
        BasicText("Rp 3.250.000", style = DompetinType.hero.copy(color = c.label))
        Box(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(DompetinShapes.card).background(c.surface).padding(18.dp)) {
            BasicText("Recent activity", style = DompetinType.sectionTitle.copy(color = c.labelSecondary))
            BasicText("Indomaret  -Rp 42.500", style = DompetinType.rowAmount.copy(color = c.label))
            BasicText("Transfer to Budi", style = DompetinType.caption.copy(color = c.labelTertiary))
        }
        Box(Modifier.height(14.dp))
        Row {
            listOf(c.safe to "Safe", c.owed to "Owed", c.review to "Review", c.transfer to "Move", c.error to "Error").forEach { (col, _) ->
                Box(Modifier.padding(end = 8.dp).size(48.dp).clip(DompetinShapes.tile).background(col))
            }
        }
    }
}
