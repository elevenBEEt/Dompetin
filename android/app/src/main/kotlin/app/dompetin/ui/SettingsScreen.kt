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
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.CircleIconButton
import app.dompetin.designsystem.DompetinSwitch
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.SegmentedControl
import app.dompetin.designsystem.Txt

/** Callbacks for the money settings; null in the demo, where only theme and privacy are shown. */
data class SettingsActions(
    val onAddAccount: () -> Unit,
    val onIncluded: (AccountRowUi, Boolean) -> Unit,
    val onArchive: (AccountRowUi) -> Unit,
    val onAddBill: () -> Unit,
    val onPayBill: (BillRowUi) -> Unit,
    val onRemoveBill: (BillRowUi) -> Unit,
    val onReserve: () -> Unit,
    val onSafePeriod: (Int) -> Unit,
    val onBackup: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onExportCsv: () -> Unit = {},
    val onChooseFolder: () -> Unit = {},
    val onAutoBackup: (Boolean) -> Unit = {},
    val onPassword: () -> Unit = {},
    val onRemoveBookmark: (BookmarkUi) -> Unit = {},
)

/** Settings (C8, designed in the mockup's style). */
@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    onTheme: (ThemeChoice) -> Unit,
    versionName: String,
    onBack: () -> Unit,
    ui: SettingsUi? = null,
    actions: SettingsActions? = null,
) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircleIconButton(IconKind.Back, "Back", onBack)
            Txt("Settings", DompetinType.h1, c.label)
        }
        if (ui != null && actions != null) {
            SectionTitle("Accounts")
            Card {
                if (ui.accounts.isEmpty()) Txt("No accounts yet.", DompetinType.body, c.labelSecondary)
                ui.accounts.forEachIndexed { i, a ->
                    if (i > 0) Hairline()
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Txt(a.name, DompetinType.rowTitle, c.label, maxLines = 1)
                                Txt(a.kind, DompetinType.caption13, c.labelSecondary)
                            }
                            Txt(a.balance, DompetinType.rowAmount, c.label, maxLines = 1)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            DompetinSwitch(a.included, { actions.onIncluded(a, it) }, "Count toward Safe to Spend")
                            Txt(
                                if (a.included) "Counts toward Safe to Spend" else "Not counted",
                                DompetinType.caption13, c.labelSecondary,
                                modifier = Modifier.weight(1f).padding(start = 10.dp),
                            )
                            PillButton("Archive", ButtonKind.Subtle, { actions.onArchive(a) })
                        }
                    }
                }
                PillButton("Add account", ButtonKind.Secondary, actions.onAddAccount, Modifier.fillMaxWidth().padding(top = 8.dp))
            }

            SectionTitle("Safe to Spend")
            Card {
                Txt("Period", DompetinType.button, c.label)
                Txt("Bills due inside this period are set aside; the daily amount spreads the rest over its remaining days.", DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                SegmentedControl(listOf("Today", "This week", "This month"), ui.safePeriodIndex, actions.onSafePeriod)
                Hairline()
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Savings reserve", DompetinType.button, c.label)
                        Txt(ui.reserve, DompetinType.caption13, c.labelSecondary)
                    }
                    PillButton("Change", ButtonKind.Secondary, actions.onReserve)
                }
            }

            SectionTitle("Bills")
            Card {
                if (ui.bills.isEmpty()) Txt("No bills yet. Add rent, electricity or subscriptions so Safe to Spend sets them aside.", DompetinType.body, c.labelSecondary)
                ui.bills.forEachIndexed { i, b ->
                    if (i > 0) Hairline()
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Txt(b.name, DompetinType.rowTitle, c.label, maxLines = 1)
                                Txt(b.due, DompetinType.caption13, if (b.overdue) c.errorText else c.labelSecondary)
                            }
                            Txt(b.amount, DompetinType.rowAmount, c.label, maxLines = 1)
                        }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("Mark paid", ButtonKind.Primary, { actions.onPayBill(b) })
                            PillButton("Remove", ButtonKind.Subtle, { actions.onRemoveBill(b) })
                        }
                    }
                }
                PillButton("Add bill", ButtonKind.Secondary, actions.onAddBill, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        if (ui != null && actions != null) {
            if (ui.bookmarks.isNotEmpty()) {
                SectionTitle("Bookmarks")
                Card {
                    Txt("Entries you use again. Pick one when you add a new entry.", DompetinType.caption, c.labelSecondary)
                    ui.bookmarks.forEachIndexed { i, b ->
                        if (i > 0) Hairline()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(b.label, DompetinType.button, c.label, Modifier.weight(1f).padding(end = 10.dp), maxLines = 1)
                            PillButton("Remove", ButtonKind.Subtle, { actions.onRemoveBookmark(b) })
                        }
                    }
                }
            }
            SectionTitle("Backup")
            Card {
                Txt(ui.lastBackup, DompetinType.button, if (ui.backupFailed) c.errorText else c.label)
                Txt(
                    "Backups go to a folder you choose, for example in Downloads or Google Drive. Receipt photos go into dompetin-photos inside it; keep the two together. Keep the folder somewhere safe: uninstalling Dompetin deletes its data.",
                    DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                if (ui.photosMissing != null) Txt(ui.photosMissing, DompetinType.caption13, c.reviewText, modifier = Modifier.padding(bottom = 10.dp))
                SettingRow("Backup folder", ui.backupFolder ?: "Not chosen yet", if (ui.backupFolder == null) "Choose" else "Change", actions.onChooseFolder)
                Hairline()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Txt("Back up every day", DompetinType.button, c.label)
                        Txt("When you leave the app, if anything changed. Keeps the last 7.", DompetinType.caption13, c.labelSecondary)
                    }
                    DompetinSwitch(ui.autoBackup, actions.onAutoBackup, "Back up every day")
                }
                Hairline()
                SettingRow(
                    "Password",
                    if (ui.backupPassword) "On. Saved on this phone; you need it to open backups." else "Off. Anyone with the file can read it.",
                    if (ui.backupPassword) "Change" else "Set",
                    actions.onPassword,
                )
                PillButton("Back up now", ButtonKind.Primary, actions.onBackup, Modifier.fillMaxWidth().padding(top = 10.dp))
                PillButton("Restore from a backup", ButtonKind.Secondary, actions.onRestore, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp))
                Hairline()
                Txt("Export entries as CSV", DompetinType.button, c.label, modifier = Modifier.padding(top = 12.dp))
                Txt("A spreadsheet of your entries. It isn't encrypted, so anyone with the file can read it.", DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                PillButton("Export CSV", ButtonKind.Secondary, actions.onExportCsv, Modifier.fillMaxWidth())
            }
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

@Composable
private fun SettingRow(title: String, value: String, button: String, onClick: () -> Unit) {
    val c = DompetinTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Txt(title, DompetinType.button, c.label)
            Txt(value, DompetinType.caption13, c.labelSecondary, maxLines = 2)
        }
        PillButton(button, ButtonKind.Secondary, onClick)
    }
}
