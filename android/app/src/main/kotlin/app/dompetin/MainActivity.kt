package app.dompetin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dompetin.bridge.Money
import app.dompetin.database.SettingEntity

/**
 * Milestone 1 foundation shell: proves Compose, the Rust engine and Room are wired end to end.
 * It is replaced by the real navigation and screens in milestone 2.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DompetinApp
        setContent {
            val engineLine by produceState("engine: loading…") {
                value = runCatching {
                    val sum = app.engine.add(Money.idr(850_000), Money.idr(150_000))
                    "engine ${app.engine.version()} · 850000 + 150000 = ${sum.minor} ${sum.currencyCode}"
                }.getOrElse { "engine error: ${it::class.simpleName}" }
            }
            val dbLine by produceState("database: opening…") {
                value = runCatching {
                    val settings = app.database.settings()
                    settings.put(SettingEntity("schema_version", "1"))
                    "database: ok (schema_version=${settings.get("schema_version")})"
                }.getOrElse { "database error: ${it::class.simpleName}" }
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
                BasicText("Dompetin")
                BasicText("Foundation build — not the finished UI")
                BasicText(engineLine)
                BasicText(dbLine)
            }
        }
    }
}
