package app.dompetin.ui

import app.dompetin.designsystem.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.CircleIconButton
import app.dompetin.designsystem.DompetinSlider
import app.dompetin.designsystem.DompetinSwitch
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.SampleWallpaper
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

/** The Home screen widget's settings. [preview] draws the real widget, with a look that is still being chosen. */
class WidgetSettings(
    val money: Boolean,
    val onMoney: (Boolean) -> Unit,
    val look: WidgetLook,
    val onLook: (WidgetLook) -> Unit,
    val preview: @Composable (WidgetLook) -> Unit,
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
    language: LanguageChoice = LanguageChoice.Phone,
    onLanguage: ((LanguageChoice) -> Unit)? = null,
    widget: WidgetSettings? = null,
) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircleIconButton(IconKind.Back, tr("Back", "Kembali"), onBack)
            Txt(tr("Settings", "Pengaturan"), DompetinType.h1, c.label)
        }
        if (onLanguage != null) {
            // First, and titled in both languages: whoever needs it may not read the language the app is in.
            SectionTitle("Language / Bahasa")
            Card {
                SegmentedControl(listOf(tr("Phone", "Ikut HP"), "English", "Indonesia"), language.ordinal, { onLanguage(LanguageChoice.entries[it]) })
                Txt(tr("Phone uses Indonesian if your phone does, otherwise English.", "Ikut HP memakai bahasa Indonesia kalau HP kamu juga, selain itu Inggris."), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (ui != null && actions != null) {
            SectionTitle(tr("Accounts", "Rekening"))
            Card {
                if (ui.accounts.isEmpty()) Txt(tr("No accounts yet.", "Belum ada rekening."), DompetinType.body, c.labelSecondary)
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
                            DompetinSwitch(a.included, { actions.onIncluded(a, it) }, tr("Count as money I can spend", "Hitung sebagai uang yang bisa dipakai"))
                            Txt(
                                if (a.included) tr("Money I can spend", "Bisa dipakai") else tr("Not counted", "Tidak dihitung"),
                                DompetinType.caption13, c.labelSecondary,
                                modifier = Modifier.weight(1f).padding(start = 10.dp),
                            )
                            PillButton(tr("Archive", "Arsipkan"), ButtonKind.Subtle, { actions.onArchive(a) })
                        }
                    }
                }
                PillButton(tr("Add account", "Tambah rekening"), ButtonKind.Secondary, actions.onAddAccount, Modifier.fillMaxWidth().padding(top = 8.dp))
            }

            SectionTitle(tr("What you can spend", "Uang yang bisa dipakai"))
            Card {
                Txt(tr("Period", "Periode"), DompetinType.button, c.label)
                Txt(tr("Bills due inside this period are set aside; the daily amount spreads the rest over its remaining days.", "Tagihan yang jatuh tempo di periode ini disisihkan; sisanya dibagi rata ke hari yang tersisa."), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                SegmentedControl(listOf(tr("Today", "Hari ini"), tr("This week", "Minggu ini"), tr("This month", "Bulan ini")), ui.safePeriodIndex, actions.onSafePeriod)
                Hairline()
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(tr("Savings set aside", "Tabungan yang disisihkan"), DompetinType.button, c.label)
                        Txt(ui.reserve, DompetinType.caption13, c.labelSecondary)
                    }
                    PillButton(tr("Change", "Ubah"), ButtonKind.Secondary, actions.onReserve)
                }
            }

            SectionTitle(tr("Bills", "Tagihan"))
            Card {
                if (ui.bills.isEmpty()) Txt(tr("No bills yet. Add rent, electricity or subscriptions so you see what's really left to spend.", "Belum ada tagihan. Tambahkan kos, listrik, atau langganan supaya kelihatan sisa uang yang bisa dipakai."), DompetinType.body, c.labelSecondary)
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
                            PillButton(tr("Mark paid", "Sudah dibayar"), ButtonKind.Primary, { actions.onPayBill(b) })
                            PillButton(tr("Remove", "Hapus"), ButtonKind.Subtle, { actions.onRemoveBill(b) })
                        }
                    }
                }
                PillButton(tr("Add bill", "Tambah tagihan"), ButtonKind.Secondary, actions.onAddBill, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        if (ui != null && actions != null) {
            if (ui.bookmarks.isNotEmpty()) {
                SectionTitle(tr("Bookmarks", "Tersimpan"))
                Card {
                    Txt(tr("Entries you use again. Pick one when you add a new entry.", "Catatan yang sering kamu pakai. Pilih saat menambah catatan baru."), DompetinType.caption, c.labelSecondary)
                    ui.bookmarks.forEachIndexed { i, b ->
                        if (i > 0) Hairline()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(b.label, DompetinType.button, c.label, Modifier.weight(1f).padding(end = 10.dp), maxLines = 1)
                            PillButton(tr("Remove", "Hapus"), ButtonKind.Subtle, { actions.onRemoveBookmark(b) })
                        }
                    }
                }
            }
            SectionTitle(tr("Backup", "Cadangan"))
            Card {
                Txt(ui.lastBackup, DompetinType.button, if (ui.backupFailed) c.errorText else c.label)
                Txt(
                    tr("Backups go to a folder you choose, for example in Downloads or Google Drive. Receipt photos go into dompetin-photos inside it; keep the two together. Keep the folder somewhere safe: uninstalling Dompetin deletes its data.", "Cadangan disimpan di folder pilihanmu, misalnya di Download atau Google Drive. Foto struk masuk ke dompetin-photos di dalamnya; jangan dipisah. Simpan folder ini di tempat aman: menghapus aplikasi Dompetin ikut menghapus datanya."),
                    DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                if (ui.photosMissing != null) Txt(ui.photosMissing, DompetinType.caption13, c.reviewText, modifier = Modifier.padding(bottom = 10.dp))
                SettingRow(tr("Backup folder", "Folder cadangan"), ui.backupFolder ?: tr("Not chosen yet", "Belum dipilih"), if (ui.backupFolder == null) tr("Choose", "Pilih") else tr("Change", "Ubah"), actions.onChooseFolder)
                Hairline()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Txt(tr("Back up every day", "Cadangkan tiap hari"), DompetinType.button, c.label)
                        Txt(tr("When you leave the app, if anything changed. Keeps the last 7.", "Saat kamu keluar dari aplikasi, kalau ada perubahan. Menyimpan 7 terakhir."), DompetinType.caption13, c.labelSecondary)
                    }
                    DompetinSwitch(ui.autoBackup, actions.onAutoBackup, tr("Back up every day", "Cadangkan tiap hari"))
                }
                Hairline()
                SettingRow(
                    tr("Password", "Kata sandi"),
                    if (ui.backupPassword) tr("On. Saved on this phone; you need it to open backups.", "Aktif. Tersimpan di HP ini; dibutuhkan untuk membuka cadangan.") else tr("Off. Anyone with the file can read it.", "Mati. Siapa pun yang punya filenya bisa membacanya."),
                    if (ui.backupPassword) tr("Change", "Ubah") else tr("Set", "Buat"),
                    actions.onPassword,
                )
                PillButton(tr("Back up now", "Cadangkan sekarang"), ButtonKind.Primary, actions.onBackup, Modifier.fillMaxWidth().padding(top = 10.dp))
                PillButton(tr("Restore from a backup", "Pulihkan dari cadangan"), ButtonKind.Secondary, actions.onRestore, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp))
                Hairline()
                Txt(tr("Export entries as CSV", "Ekspor catatan ke CSV"), DompetinType.button, c.label, modifier = Modifier.padding(top = 12.dp))
                Txt(tr("A spreadsheet of your entries. It isn't encrypted, so anyone with the file can read it.", "Tabel berisi semua catatanmu. Tidak dienkripsi, jadi siapa pun yang punya filenya bisa membacanya."), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                PillButton(tr("Export CSV", "Ekspor CSV"), ButtonKind.Secondary, actions.onExportCsv, Modifier.fillMaxWidth())
            }
        }
        SectionTitle(tr("Appearance", "Tampilan"))
        Card {
            Txt(tr("Theme", "Tema"), DompetinType.button, c.label)
            Txt(tr("System follows your phone's light or dark setting.", "Sistem mengikuti pengaturan terang atau gelap di HP kamu."), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            SegmentedControl(listOf(tr("System", "Sistem"), tr("Light", "Terang"), tr("Dark", "Gelap")), theme.ordinal, { onTheme(ThemeChoice.entries[it]) })
        }
        if (widget != null) WidgetSection(widget)
        SectionTitle(tr("Privacy", "Privasi"))
        Card {
            Txt(tr("Stored only on this phone", "Hanya tersimpan di HP ini"), DompetinType.button, c.label)
            Txt(tr("Dompetin has no account, no cloud sync and no internet permission. Receipts are read on your phone and never uploaded.", "Dompetin tidak punya akun, tidak sinkron ke cloud, dan tidak punya izin internet. Struk dibaca di HP kamu dan tidak pernah diunggah."), DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        SectionTitle(tr("About", "Tentang"))
        Card { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Txt(tr("Version", "Versi"), DompetinType.body, c.label); Txt(versionName, DompetinType.body, c.labelSecondary) } }
    }
}

@Composable
private fun WidgetSection(widget: WidgetSettings) {
    val c = DompetinTheme.colors
    var opacity by remember(widget.look.opacity) { mutableIntStateOf(widget.look.opacity) }
    SectionTitle(tr("Home screen widget", "Widget layar utama"))
    Card {
        SampleWallpaper(Modifier.fillMaxWidth()) { widget.preview(widget.look.copy(opacity = opacity)) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(tr("Background", "Latar belakang"), DompetinType.button, c.label)
            Txt("$opacity%", DompetinType.button, c.labelSecondary)
        }
        DompetinSlider(opacity, { opacity = it }, { widget.onLook(widget.look.copy(opacity = it)) }, tr("Widget background", "Latar belakang widget"))
        Row(Modifier.fillMaxWidth().offset(y = (-5).dp).padding(bottom = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(tr("See-through", "Tembus pandang"), DompetinType.caption13, c.labelSecondary)
            Txt(tr("Solid", "Penuh"), DompetinType.caption13, c.labelSecondary)
        }
        Hairline()
        Txt(tr("Text colour", "Warna teks"), DompetinType.button, c.label, modifier = Modifier.padding(top = 12.dp))
        Txt(tr("Light text gets a dark background. Auto follows your phone's light or dark mode.", "Teks terang memakai latar gelap. Otomatis mengikuti mode terang atau gelap di HP kamu."), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        SegmentedControl(listOf(tr("Auto", "Otomatis"), tr("Dark", "Gelap"), tr("Light", "Terang")), widget.look.text.ordinal, { widget.onLook(WidgetLook(opacity, WidgetText.entries[it])) }, Modifier.padding(bottom = 8.dp))
        Hairline()
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Txt(tr("Show amounts", "Tampilkan jumlah uang"), DompetinType.button, c.label)
                Txt(tr("Anyone who sees your Home screen can read them. Off, the widget has only the buttons.", "Siapa pun yang melihat layar utamamu bisa membacanya. Kalau dimatikan, widget hanya berisi tombol."), DompetinType.caption13, c.labelSecondary)
            }
            DompetinSwitch(widget.money, widget.onMoney, tr("Show amounts on the widget", "Tampilkan jumlah uang di widget"))
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, button: String, onClick: () -> Unit) {
    val c = DompetinTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Txt(title, DompetinType.button, c.label)
            Txt(value, DompetinType.caption13, c.labelSecondary, maxLines = 4)
        }
        PillButton(button, ButtonKind.Secondary, onClick)
    }
}
