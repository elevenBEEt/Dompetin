package app.dompetin.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateListOf
import app.dompetin.ui.AppActions
import app.dompetin.ui.DompetinShell

/** Debug-only host so the UI can be tried on a phone. Edits are in-memory; totals stay fixture values. */
class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val inbox = mutableStateListOf(*DemoData.inbox.toTypedArray())
        val actions = AppActions(
            onAccept = { item -> inbox.remove(item) },
            onUndoAccept = { item -> if (item !in inbox) inbox.add(DemoData.inbox.indexOf(item).coerceIn(0, inbox.size), item) },
            onQuickAdd = {}, onScan = {}, onUpload = {}, onPartialPay = {}, onMarkRepaid = {},
        )
        setContent { DompetinShell(DemoData.appUi(inbox.toList()), actions, versionName = "demo", notice = "Demo data – nothing here is saved") }
    }
}
