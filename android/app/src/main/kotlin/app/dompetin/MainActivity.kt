package app.dompetin

import app.dompetin.designsystem.tr
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import app.dompetin.designsystem.DarkColors
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.LightColors
import app.dompetin.ui.AppActions
import app.dompetin.ui.DompetinShell
import app.dompetin.ui.SharedNotice
import app.dompetin.ui.ThemeChoice
import app.dompetin.ui.WidgetSettings
import app.dompetin.widget.QuickAddWidget
import app.dompetin.widget.WidgetPreview
import java.io.IOException

/** The real app: every number on screen comes from the Rust engine over the Room ledger. */
class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<SharedNotice?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DompetinApp
        val phone = resources.configuration.locales[0]
        app.look.applyLanguage(phone)
        val controller = app.controller
        val dark = when (app.look.theme) {
            ThemeChoice.System -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            ThemeChoice.Light -> false
            ThemeChoice.Dark -> true
        }
        openFromLaunchScreen(dark, (if (dark) DarkColors else LightColors).canvas.toArgb())
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        // Scan / Upload come from the receipt queue (actions.receipts); the demo-only callbacks stay null.
        val actions = AppActions(
            onAccept = {}, onUndoAccept = {}, onScan = null, onUpload = null,
            onPartialPay = {}, onMarkRepaid = {}, ledger = controller, receipts = controller,
        )
        if (savedInstanceState == null) handleShare(intent)
        var language by mutableStateOf(app.look.language)
        var widgetMoney by mutableStateOf(app.look.widgetMoney)
        var widgetLook by mutableStateOf(app.look.widgetLook)
        setContent {
            val ui by controller.state.collectAsState()
            val current = ui
            if (current == null) {
                DompetinTheme(isSystemInDarkTheme()) { Box(Modifier.fillMaxSize().background(DompetinTheme.colors.canvas)) }
            } else {
                DompetinShell(
                    current, actions, versionName = version, shared = shared,
                    initialTheme = app.look.theme, onTheme = { app.look.theme = it },
                    widget = WidgetSettings(
                        widgetMoney, { widgetMoney = it; app.look.widgetMoney = it; QuickAddWidget.updateAll(this) },
                        widgetLook, { widgetLook = it; app.look.widgetLook = it; QuickAddWidget.updateAll(this) },
                    ) { WidgetPreview(current, widgetMoney, it) },
                    language = language,
                    onLanguage = {
                        language = it
                        app.look.language = it
                        app.look.applyLanguage(phone)
                        QuickAddWidget.updateAll(this)
                        controller.refreshAsync() // names, dates and sentences the controller prepared
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    /**
     * Images shared from another app (screenshots of e-wallet or shop receipts) go to the receipt Inbox. The bytes are
     * copied right away while the temporary read grant lasts; only images, at most 10 per share.
     */
    private fun handleShare(intent: Intent?) {
        val uris = takeSharedImages(intent)?.take(MAX_SHARED) ?: return
        if (uris.isEmpty()) { shared = SharedNotice((shared?.seq ?: 0) + 1, tr("Only images can be added as receipts.", "Hanya gambar yang bisa ditambahkan sebagai struk."), false); return }
        val controller = (application as DompetinApp).controller
        var left = uris.size
        var failed: String? = null
        uris.forEach { uri ->
            controller.importReceipt({ (contentResolver.openInputStream(uri) ?: throw IOException("no stream")).use { it.readBytes() } }, { err ->
                if (err != null) failed = err
                if (--left == 0) {
                    val ok = failed == null
                    val text = failed ?: if (uris.size == 1) tr("Receipt added. Reading it now…", "Struk ditambahkan. Sedang dibaca…") else tr("${uris.size} receipts added. Reading them now…", "${uris.size} struk ditambahkan. Sedang dibaca…")
                    shared = SharedNotice((shared?.seq ?: 0) + 1, text, ok || uris.size > 1)
                }
            })
        }
    }

    @Suppress("DEPRECATION")
    override fun onStart() {
        super.onStart()
        // Some phones don't let a widget start the app: opening Dompetin always brings it up to date.
        if ((application as DompetinApp).controller.state.value != null) QuickAddWidget.updateAll(this)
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

    private companion object { const val MAX_SHARED = 10 }
}

/** The images in a share into Dompetin, or null when [intent] isn't one. A share is taken once, also after rotation. */
internal fun takeSharedImages(intent: Intent?): List<Uri>? {
    if (intent == null || (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE)) return null
    val action = intent.action // read first: it says whether there is one picture or a list
    intent.action = null
    return sharedUris(intent, action)
}

private fun sharedUris(intent: Intent, action: String?): List<Uri> {
    if (intent.type?.startsWith("image/") != true) return emptyList()
    return when (action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM),
        )
        else -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
    }.filter { it.scheme == "content" }
}
