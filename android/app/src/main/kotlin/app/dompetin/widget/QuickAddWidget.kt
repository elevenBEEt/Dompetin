package app.dompetin.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.dompetin.DompetinApp
import app.dompetin.MainActivity
import app.dompetin.R
import app.dompetin.designsystem.tr
import app.dompetin.ui.EntryKind
import app.dompetin.ui.AccountRowUi
import app.dompetin.ui.HomeUi
import app.dompetin.ui.QuickOpen
import app.dompetin.ui.label
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Home screen widget (ADR 0014): six buttons that each open Dompetin on one form and, unless hidden in Settings, the main
 * amounts of Home. The amounts are the ones Home prepared; nothing is worked out here.
 */
class QuickAddWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) {
            (context.applicationContext as DompetinApp).look.applyLanguage(context.resources.configuration.locales[0])
            AppWidgetManager.getInstance(context)?.let { onUpdate(context, it, placed(context, it)) }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext as DompetinApp
        if (!app.look.widgetMoney) return ids.forEach { update(context, manager, it) }
        // Placed, phone restarted, or the regular update (a new day changes the amounts): read the ledger first.
        val pending: PendingResult? = goAsync()
        reading = MainScope().launch {
            try {
                withTimeoutOrNull(LOAD_MS) { app.controller.refreshAsync().join() }
            } finally {
                ids.forEach { update(context, manager, it) }
                pending?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val app = context.applicationContext as DompetinApp
        // Resizing sends many of these. Only when Dompetin was not running do the amounts have to be read first.
        if (app.look.widgetMoney && app.controller.state.value == null) onUpdate(context, manager, intArrayOf(id)) else update(context, manager, id)
    }

    private data class Button(val opens: QuickOpen, val tile: Int, val text: Int, val word: String, val spoken: String)

    /** What the widget may show: Home's amounts and the accounts, both already worked out and written. */
    internal data class Shown(val home: HomeUi, val wallets: List<AccountRowUi>)

    companion object {
        private const val ACTION = "app.dompetin.action.OPEN_"
        /** Two rows of buttons need this much height (dp); a flatter widget gets one row. */
        private const val TWO_ROWS = 145
        /** The amounts and one row of buttons; the "Spent today" line needs a little more. */
        private const val MONEY = 133
        private const val MONEY_TODAY = 150
        /** Everything but the wallets, then each wallet. */
        private const val AROUND_WALLETS = 172
        private const val WALLET = 30
        /** Narrower than this, the seven bars would squeeze the amount. */
        private const val WEEK_WIDE = 290
        /** Android gives a widget update about 10 seconds. */
        private const val LOAD_MS = 8_000L

        /** The read that is under way, for tests. */
        internal var reading: Job? = null

        /** What an intent from the widget asks for; null for any other intent. */
        fun opens(action: String?): QuickOpen? = QuickOpen.entries.firstOrNull { ACTION + it.name == action }

        /** Redraws every placed widget, in the app's language. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return // a device without Home screen widgets
            placed(context, manager).forEach { update(context, manager, it) }
        }

        private fun placed(context: Context, manager: AppWidgetManager) = manager.getAppWidgetIds(ComponentName(context, QuickAddWidget::class.java))

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val app = context.applicationContext as DompetinApp
            val shown = if (app.look.widgetMoney) app.controller.state.value?.takeIf { !it.home.needsSetup }?.let { Shown(it.home, it.settings?.accounts.orEmpty()) } else null
            // Held upright the phone gives the smallest width and largest height; on its side the other way round.
            val size = manager.getAppWidgetOptions(id)
            fun views(wide: String, high: String) = views(context, size.getInt(wide, 0), size.getInt(high, 0), shown)
            manager.updateAppWidget(id, RemoteViews(
                views(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
                views(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
            ))
        }

        /** How many wallet lines fit; 0 when only a few of many would. */
        private fun walletLines(high: Int, wallets: Int) = ((high - AROUND_WALLETS) / WALLET).coerceIn(0, WALLETS.size).let { if (it >= minOf(3, wallets)) minOf(it, wallets) else 0 }

        /** [high] in dp; 0 when the phone doesn't say. */
        internal fun layoutFor(high: Int, wallets: Int?) = when {
            wallets == null -> if (high == 0 || high >= TWO_ROWS) R.layout.widget_grid else R.layout.widget_row
            high in 1 until MONEY -> R.layout.widget_row
            walletLines(high, wallets) > 0 -> R.layout.widget_money_tall
            else -> R.layout.widget_money
        }

        private val DAYS = listOf(
            R.id.widget_day0 to R.id.widget_day0_name, R.id.widget_day1 to R.id.widget_day1_name, R.id.widget_day2 to R.id.widget_day2_name, R.id.widget_day3 to R.id.widget_day3_name,
            R.id.widget_day4 to R.id.widget_day4_name, R.id.widget_day5 to R.id.widget_day5_name, R.id.widget_day6 to R.id.widget_day6_name,
        )
        private val WALLETS = listOf(
            Triple(R.id.widget_wallet0, R.id.widget_wallet0_name, R.id.widget_wallet0_amount), Triple(R.id.widget_wallet1, R.id.widget_wallet1_name, R.id.widget_wallet1_amount),
            Triple(R.id.widget_wallet2, R.id.widget_wallet2_name, R.id.widget_wallet2_amount), Triple(R.id.widget_wallet3, R.id.widget_wallet3_name, R.id.widget_wallet3_amount),
            Triple(R.id.widget_wallet4, R.id.widget_wallet4_name, R.id.widget_wallet4_amount),
        )

        private fun buttons() = listOf(
            Button(QuickOpen.Scan, R.id.widget_scan, R.id.widget_scan_label, tr("Scan", "Pindai"), tr("Scan a receipt", "Pindai struk")),
            Button(QuickOpen.Expense, R.id.widget_expense, R.id.widget_expense_label, label(EntryKind.Expense), tr("Add an expense", "Tambah pengeluaran")),
            Button(QuickOpen.Income, R.id.widget_income, R.id.widget_income_label, label(EntryKind.Income), tr("Add income", "Tambah pemasukan")),
            Button(QuickOpen.Loan, R.id.widget_loan, R.id.widget_loan_label, label(EntryKind.Lent), tr("Add a loan", "Tambah utang")),
            Button(QuickOpen.Transfer, R.id.widget_transfer, R.id.widget_transfer_label, label(EntryKind.Transfer), tr("Add a transfer", "Tambah transfer")),
            Button(QuickOpen.Bill, R.id.widget_bill, R.id.widget_bill_label, tr("Bill", "Tagihan"), tr("Add a bill", "Tambah tagihan")),
        )

        internal fun views(context: Context, wide: Int, high: Int, shown: Shown?): RemoteViews {
            val layout = layoutFor(high, shown?.wallets?.size)
            return RemoteViews(context.packageName, layout).apply {
                if (shown != null && layout != R.layout.widget_row) money(context, shown.home, wide, high)
                if (shown != null && layout == R.layout.widget_money_tall) wallets(shown.wallets, walletLines(high, shown.wallets.size))
                buttons(context)
            }
        }

        private fun RemoteViews.money(context: Context, home: HomeUi, wide: Int, high: Int) {
            setTextViewText(R.id.widget_safe_title, if (home.short) tr("Short by", "Kurang") else tr("You can spend", "Bisa dipakai"))
            setTextViewText(R.id.widget_safe, home.safeToSpend)
            setTextViewText(R.id.widget_today, home.todayLine)
            val roomy = high == 0 || high >= MONEY_TODAY
            setViewVisibility(R.id.widget_today, if (roomy) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_week, if (roomy && home.week.size == DAYS.size && (wide == 0 || wide >= WEEK_WIDE)) View.VISIBLE else View.GONE)
            home.week.zip(DAYS).forEach { (day, ids) ->
                // Even a small amount is a bit taller than the dot of an empty day.
                setProgressBar(ids.first, 1000, if (day.share == 0f) 0 else (day.share * 1000).toInt().coerceAtLeast(240), false)
                setTextViewText(ids.second, day.letter)
            }
            setContentDescription(R.id.widget_week, tr("Spent in the last 7 days: ", "Pengeluaran 7 hari terakhir: ") + home.week.joinToString { it.spoken })
            val app = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setOnClickPendingIntent(R.id.widget_money, PendingIntent.getActivity(context, 0, app, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }

        /** All wallets, or as many as fit and how many more there are. */
        private fun RemoteViews.wallets(all: List<AccountRowUi>, lines: Int) {
            val named = if (all.size > lines) lines - 1 else lines
            WALLETS.forEachIndexed { i, (line, name, amount) ->
                setViewVisibility(line, if (i < lines) View.VISIBLE else View.GONE)
                if (i >= lines) return@forEachIndexed
                val left = all.size - named
                setTextViewText(name, if (i < named) all[i].name else tr("$left more accounts", "$left rekening lagi"))
                setTextViewText(amount, if (i < named) all[i].balance else "")
            }
        }

        private fun RemoteViews.buttons(context: Context) {
            buttons().forEach { b ->
                setTextViewText(b.text, b.word)
                setContentDescription(b.tile, b.spoken)
                val open = Intent(context, MainActivity::class.java).setAction(ACTION + b.opens.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setOnClickPendingIntent(b.tile, PendingIntent.getActivity(context, b.opens.ordinal, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }
    }
}
