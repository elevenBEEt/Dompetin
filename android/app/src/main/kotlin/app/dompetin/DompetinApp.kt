package app.dompetin

import android.app.Application
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.data.AndroidBackupPlace
import app.dompetin.data.AppController
import app.dompetin.data.AndroidReceiptFiles
import app.dompetin.data.MlKitReceiptOcr
import app.dompetin.database.ReceiptRepository
import app.dompetin.database.BackupStore
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.ui.LookPrefs
import app.dompetin.widget.QuickAddWidget
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/** Process-wide singletons. Plain manual wiring until a DI framework is justified (ADR required). */
class DompetinApp : Application() {
    val look: LookPrefs by lazy { LookPrefs(this) }
    val engine: DompetinEngine by lazy { NativeDompetinEngine() }
    val database: DompetinDatabase by lazy { DompetinDatabase.build(this) }
    val repository: LedgerRepository by lazy { LedgerRepository(database, engine) }

    /** Safety copies made before a restore stay in app-private storage (never exported, excluded from Android backup). */
    val backups: BackupStore by lazy { BackupStore(database, repository, File(filesDir, "backups")) }

    /** Receipt drafts: photos in app-private storage, text read on this phone (ML Kit, ADR 0009). */
    val receipts: ReceiptRepository by lazy { ReceiptRepository(database, repository) }

    override fun onCreate() {
        super.onCreate()
        look.applyLanguage(resources.configuration.locales[0])
    }

    /** Lives as long as the process, so screen state survives rotation; the ledger itself is in Room. */
    val controller: AppController by lazy { AppController(repository, engine, MainScope(), backups = backups, place = AndroidBackupPlace(this),
            receipts = receipts, receiptFiles = AndroidReceiptFiles(this), ocr = MlKitReceiptOcr()).also {
            it.start()
            // The widget shows what Home shows, as soon as it changes.
            MainScope().launch { it.state.map { s -> s?.let { u -> u.home to u.settings?.accounts } }.distinctUntilChanged().collect { shown -> if (shown != null) QuickAddWidget.updateAll(this@DompetinApp) } }
        } }
}
