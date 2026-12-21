package app.dompetin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.ui.AppActions
import app.dompetin.ui.DompetinShell

/** The real app: every number on screen comes from the Rust engine over the Room ledger. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DompetinApp
        val controller = app.controller
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        // Scan / Upload come from the receipt queue (actions.receipts); the demo-only callbacks stay null.
        val actions = AppActions(
            onAccept = {}, onUndoAccept = {}, onQuickAdd = {}, onScan = null, onUpload = null,
            onPartialPay = {}, onMarkRepaid = {}, ledger = controller, receipts = controller,
        )
        setContent {
            val ui by controller.state.collectAsState()
            val current = ui
            if (current == null) {
                DompetinTheme(isSystemInDarkTheme()) { Box(Modifier.fillMaxSize().background(DompetinTheme.colors.canvas)) }
            } else {
                DompetinShell(current, actions, versionName = version)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The day may have changed while in the background (Safe-to-Spend days left, "Today" labels).
        (application as DompetinApp).controller.refreshAsync()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app (not rotating): the daily automatic backup, if it is on and anything changed (ADR 0008).
        if (!isChangingConfigurations) (application as DompetinApp).controller.autoBackupIfDue()
    }
}
