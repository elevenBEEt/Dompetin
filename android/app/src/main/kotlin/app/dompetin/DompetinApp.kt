package app.dompetin

import android.app.Application
import app.dompetin.bridge.DompetinEngine
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.database.DompetinDatabase

/** Process-wide singletons. Plain manual wiring until a DI framework is justified (ADR required). */
class DompetinApp : Application() {
    val engine: DompetinEngine by lazy { NativeDompetinEngine() }
    val database: DompetinDatabase by lazy { DompetinDatabase.build(this) }
}
