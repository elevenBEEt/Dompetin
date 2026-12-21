package app.dompetin

import android.app.Application
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.data.AppController
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import kotlinx.coroutines.MainScope

/** Process-wide singletons. Plain manual wiring until a DI framework is justified (ADR required). */
class DompetinApp : Application() {
    val engine: DompetinEngine by lazy { NativeDompetinEngine() }
    val database: DompetinDatabase by lazy { DompetinDatabase.build(this) }
    val repository: LedgerRepository by lazy { LedgerRepository(database, engine) }

    /** Lives as long as the process, so screen state survives rotation; the ledger itself is in Room. */
    val controller: AppController by lazy { AppController(repository, engine, MainScope()).also { it.start() } }
}
