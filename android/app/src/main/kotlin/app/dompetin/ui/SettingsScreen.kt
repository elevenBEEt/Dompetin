package app.dompetin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.CircleIconButton
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Txt

/**
 * PROPOSED screen (C8 – not in the mockup; needs your approval). Only holds things that are real today:
 * theme choice (moves here from the demo header, C9) and factual privacy statements.
 * Accounts / bills / savings reserve / backup are added with the milestones that implement them.
 */
@Composable
fun SettingsScreen(theme: ThemeChoice, onTheme: (ThemeChoice) -> Unit, versionName: String, onBack: () -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircleIconButton(IconKind.Back, "Back", onBack)
            Txt("Settings", DompetinType.h1, c.label)
        }
        SectionTitle("Appearance")
        Card {
            Txt("Theme", DompetinType.button, c.label)
            Txt("System follows your phone's light or dark setting.", DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            SegmentedControl(listOf("System", "Light", "Dark"), theme.ordinal, { onTheme(ThemeChoice.entries[it]) })
        }
        SectionTitle("Privacy")
        Card {
            Txt("Stored on this device only", DompetinType.button, c.label)
            Txt("Dompetin has no account, no cloud sync and no internet permission. Receipts are read on your phone and never uploaded.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        SectionTitle("About")
        Card { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Txt("Version", DompetinType.body, c.label); Txt(versionName, DompetinType.body, c.labelSecondary) } }
    }
}
