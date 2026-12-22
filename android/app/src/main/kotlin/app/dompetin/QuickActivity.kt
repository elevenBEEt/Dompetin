package app.dompetin

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.dompetin.ui.AppActions
import app.dompetin.ui.DompetinShell
import app.dompetin.ui.OpenRequest
import app.dompetin.widget.QuickAddWidget

/**
 * A widget button's form, floating over the phone's Home screen (ADR 0014). Same forms, same saving as in the app; when the
 * form closes, so does this, and the Home screen is back. It has a task of its own, so the app behind it is never brought up.
 */
class QuickActivity : ComponentActivity() {
    private var open by mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DompetinApp
        app.look.applyLanguage(resources.configuration.locales[0])
        val controller = app.controller
        val actions = AppActions(
            onAccept = {}, onUndoAccept = {}, onScan = null, onUpload = null,
            onPartialPay = {}, onMarkRepaid = {}, ledger = controller, receipts = controller,
        )
        if (savedInstanceState == null) handle(intent)
        setContent {
            val ui by controller.state.collectAsState()
            ui?.let { DompetinShell(it, actions, versionName = "", initialTheme = app.look.theme, open = open, onOverlayDone = ::finish) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val what = QuickAddWidget.opens(intent?.action) ?: return finish()
        open = OpenRequest((open?.seq ?: 0) + 1, what)
    }

    override fun onResume() {
        super.onResume()
        (application as DompetinApp).controller.refreshAsync() // the day may have changed since the app last ran
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing) (application as DompetinApp).controller.autoBackupIfDue()
    }
}
