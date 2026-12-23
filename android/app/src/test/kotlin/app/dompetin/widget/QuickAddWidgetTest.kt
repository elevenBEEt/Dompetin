package app.dompetin.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ActivityScenario
import app.dompetin.DompetinApp
import app.dompetin.MainActivity
import app.dompetin.QuickActivity
import app.dompetin.R
import app.dompetin.demo.DemoData
import app.dompetin.designsystem.AppLanguage
import app.dompetin.designsystem.DarkColors
import app.dompetin.designsystem.Language
import app.dompetin.designsystem.LightColors
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.EntryDraft
import app.dompetin.ui.EntryKind
import app.dompetin.ui.AccountRowUi
import app.dompetin.ui.DaySpendUi
import app.dompetin.ui.LanguageChoice
import app.dompetin.ui.QuickOpen
import app.dompetin.ui.WidgetLook
import app.dompetin.ui.WidgetText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File

/** The placed widget, its taps, and the real activity those taps open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class QuickAddWidgetTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication() as DompetinApp
    private val manager = AppWidgetManager.getInstance(app)

    @After fun tearDown() { AppLanguage.current = Language.English }

    private val tiles = mapOf(
        QuickOpen.Scan to R.id.widget_scan, QuickOpen.Expense to R.id.widget_expense, QuickOpen.Income to R.id.widget_income,
        QuickOpen.Loan to R.id.widget_loan, QuickOpen.Transfer to R.id.widget_transfer, QuickOpen.Bill to R.id.widget_bill,
    )
    private val labels = listOf(R.id.widget_scan_label, R.id.widget_expense_label, R.id.widget_income_label, R.id.widget_loan_label, R.id.widget_transfer_label, R.id.widget_bill_label)

    private fun place(widget: Class<out QuickAddWidget> = QuickAddWidget::class.java): Int = shadowOf(manager).createWidget(widget, R.layout.widget_start).also { settle() }
    /** Lets the ledger be read and everything that waits for it be drawn. */
    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        QuickAddWidget.reading?.let { job -> until { job.isCompleted } }
        val job = app.controller.refreshAsync()
        until { job.isCompleted }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun until(done: () -> Boolean) { repeat(1000) { if (!done()) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) } }; assertTrue(done()) }
    private fun text(root: View, id: Int) = root.findViewById<TextView>(id)?.text?.toString()
    private fun act(block: ((String?) -> Unit) -> Unit) {
        var done = false; var err: String? = null
        block { err = it; done = true }
        until { done }; assertNull(err); shadowOf(Looper.getMainLooper()).idle()
    }
    private fun resize(id: Int, wide: Int, high: Int, widget: QuickAddWidget = QuickAddWidget()) {
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wide); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wide)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, high); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, high)
        })
        widget.onAppWidgetOptionsChanged(app, manager, id, manager.getAppWidgetOptions(id)); settle()
    }
    private fun words(root: View) = labels.map { root.findViewById<TextView>(it).text.toString() }

    /** What a tap on a button sends, taken from the widget itself. */
    private fun tap(what: QuickOpen): Intent {
        shadowOf(manager).getViewFor(place()).findViewById<View>(tiles.getValue(what)).performClick()
        return Intent(shadowOf(app).nextStartedActivity).also { assertNull(shadowOf(app).nextStartedActivity) }
    }

    @Test fun everyButtonAsksForItsOwnForm() {
        QuickOpen.entries.forEach { what ->
            val sent = tap(what)
            assertEquals(QuickActivity::class.java.name, sent.component!!.className)
            assertEquals(what, QuickAddWidget.opens(sent.action))
        }
        assertNull(QuickAddWidget.opens(Intent.ACTION_MAIN))
        assertNull(QuickAddWidget.opens(null))
    }

    @Test fun aFlatWidgetHasOneRowWithTheSameButtons() {
        val id = place(ButtonsWidget::class.java)
        fun rows(high: Int): Int {
            resize(id, 340, high, ButtonsWidget())
            val root = shadowOf(manager).getViewFor(id)
            tiles.values.forEach { assertTrue(root.findViewById<View>(it).hasOnClickListeners()) }
            return tiles.values.map { root.findViewById<View>(it).parent }.toSet().size
        }
        assertEquals(1, rows(80))
        assertEquals(2, rows(190))
    }

    @Test fun theButtonsOnlyWidgetNeverShowsAmounts() {
        addCash()
        val id = place(ButtonsWidget::class.java)
        for (high in listOf(80, 190, 360)) { resize(id, 340, high, ButtonsWidget()); assertNull(text(shadowOf(manager).getViewFor(id), R.id.widget_safe)) }
        act { app.controller.setReserve("5000", it) } // Home changes, every widget is redrawn
        assertNull(text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
    }

    /** The report from the phone: a tall widget with nothing but six buttons and no word about why. */
    @Test fun withoutAnAccountItSaysWhatToDo() {
        for (kind in listOf(QuickAddWidget::class.java, AccountsWidget::class.java)) {
            val id = place(kind)
            resize(id, 348, 363)
            fun view() = shadowOf(manager).getViewFor(id)
            assertEquals("Add your first account", text(view(), R.id.widget_start_title))
            tiles.values.forEach { assertTrue(view().findViewById<View>(it).hasOnClickListeners()) }
            view().findViewById<View>(R.id.widget_start).performClick()
            assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        }
        val both = listOf(place(), place(AccountsWidget::class.java)).onEach { resize(it, 348, 363) }
        addCash()
        both.forEach { assertEquals("Rp 100.000", text(shadowOf(manager).getViewFor(it), R.id.widget_safe)) }
    }

    @Test fun coloursAreTheAppsOwn() {
        fun check(night: Boolean) {
            val c = if (night) DarkColors else LightColors
            val conf = Configuration(app.resources.configuration).apply { uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO }
            val ctx = app.createConfigurationContext(conf)
            mapOf(
                R.color.widget_surface to c.surface, R.color.widget_label to c.label, R.color.widget_label_secondary to c.labelSecondary, R.color.widget_neutral_tint to c.secondary,
                R.color.widget_safe to c.safeText, R.color.widget_safe_tint to c.safeTint, R.color.widget_owed to c.owedText,
                R.color.widget_owed_tint to c.owedTint, R.color.widget_review to c.reviewText, R.color.widget_review_tint to c.reviewTint,
            ).forEach { (id, token) ->
                // Tints are mixed with the card beforehand, so the round buttons stay solid on a see-through widget.
                val want = token.compositeOver(c.surface).toArgb(); val got = ctx.getColor(id)
                val name = app.resources.getResourceEntryName(id)
                fun near(a: Int, b: Int) = listOf(24, 16, 8, 0).all { kotlin.math.abs((a shr it and 255) - (b shr it and 255)) <= 1 }
                assertTrue("$name night=$night: want ${Integer.toHexString(want)}, got ${Integer.toHexString(got)}", near(want, got))
                // The fixed set used for a chosen text colour is the same one.
                val fixed = app.resources.getIdentifier(name.replace("widget_", if (night) "widget_night_" else "widget_day_"), "color", app.packageName)
                assertEquals(name, got, app.getColor(fixed))
            }
            // The bars of past days have their own grey: visible on the card, and clearly quieter than today's.
            fun lum(id: Int) = androidx.core.graphics.ColorUtils.calculateLuminance(androidx.core.graphics.ColorUtils.compositeColors(ctx.getColor(id), ctx.getColor(R.color.widget_surface)))
            fun contrast(a: Int, b: Int) = (maxOf(lum(a), lum(b)) + .05) / (minOf(lum(a), lum(b)) + .05)
            assertTrue("bars too faint, night=$night", contrast(R.color.widget_bar, R.color.widget_surface) > 1.8)
            assertTrue("today doesn't stand out, night=$night", contrast(R.color.widget_bar, R.color.widget_label) > 3)
        }
        check(false); check(true)
    }

    private fun ViewGroup.everything(): List<View> = (0 until childCount).map { getChildAt(it) }.filter { it.visibility == View.VISIBLE }.flatMap { v -> listOf(v) + ((v as? ViewGroup)?.everything() ?: emptyList()) }

    /** Draws the widget at a size and checks that nothing is cut, squeezed or on top of something else. */
    private fun draw(file: String, wide: Int, high: Int, night: Boolean = false, scale: Float = 1f, shown: QuickAddWidget.Content = QuickAddWidget.Content.Buttons, look: WidgetLook = WidgetLook(), wall: Canvas.() -> Unit = { drawColor(0xFF8296AB.toInt()) }): View {
        val conf = Configuration(app.resources.configuration).apply { fontScale = scale; uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO }
        val ctx: Context = app.createConfigurationContext(conf)
        val d = ctx.resources.displayMetrics.density
        val parent = FrameLayout(ctx)
        // Through a parcel, the way it reaches the launcher.
        val sent = android.os.Parcel.obtain().run { QuickAddWidget.views(app, wide, high, shown, look).writeToParcel(this, 0); setDataPosition(0); android.widget.RemoteViews.CREATOR.createFromParcel(this).also { recycle() } }
        val root = sent.apply(ctx, parent) as ViewGroup
        parent.addView(root, ViewGroup.LayoutParams(-1, -1))
        repeat(2) { // shrinking to fit takes effect on the pass after the first measure
            parent.measure(View.MeasureSpec.makeMeasureSpec((wide * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((high * d).toInt(), View.MeasureSpec.EXACTLY))
            parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
        }
        root.everything().forEach { v ->
            val box = v.parent as ViewGroup
            val name = "$file: ${(v as? TextView)?.text ?: if (v.id > 0) app.resources.getResourceEntryName(v.id) else v.javaClass.simpleName}"
            assertTrue("$name sticks out", v.left >= box.paddingLeft && v.right <= box.width - box.paddingRight && v.top >= box.paddingTop && v.bottom <= box.height - box.paddingBottom)
            if (v is TextView && v.text.isNotEmpty()) {
                assertEquals(name, 1, v.layout.lineCount)
                assertTrue("$name is wider than its place", v.layout.getLineWidth(0) <= v.width - v.paddingStart - v.paddingEnd)
                assertTrue("$name is higher than its place", v.layout.height <= v.height)
                // Only a name the user typed may end in dots.
                if (!app.resources.getResourceEntryName(v.id).matches(Regex("widget_wallet._name"))) assertEquals(name, 0, v.layout.getEllipsisCount(0))
            }
        }
        root.everything().filterIsInstance<LinearLayout>().also { assertTrue(it.size > 1) }.forEach { l ->
            val parts = (0 until l.childCount).map { l.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
            parts.zipWithNext().forEach { (a, b) -> assertTrue("$file: parts overlap", if (l.orientation == LinearLayout.VERTICAL) a.bottom <= b.top else a.right <= b.left) }
        }
        tiles.values.forEach { assertTrue("$file: button too small", root.findViewById<View>(it).let { v -> v.height >= 48 * d && v.width >= 38 * d }) }
        val picture = Bitmap.createBitmap(parent.width, parent.height, Bitmap.Config.ARGB_8888)
        parent.draw(Canvas(picture).apply { wall() }) // a wallpaper behind the rounded corners
        File("build/outputs/roborazzi").apply { mkdirs() }.resolve("real-widget-$file.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return root
    }

    @Test fun buttonsFitAtEverySize() = both { l ->
        draw("grid-$l", 340, 190)
        draw("grid-dark-$l", 340, 190, night = true)
        draw("row-$l", 340, 90)
        for (wide in listOf(250, 300, 412)) for (high in listOf(60, 100, 159, 160, 220, 400)) draw("sizes", wide, high, scale = 1.5f)
        val start = QuickAddWidget.Content.Start(if (l == Language.English) "Add your first account" else "Tambah rekening pertamamu")
        draw("start-$l", 348, 190, shown = start)
        for (wide in listOf(250, 412)) for (high in listOf(133, 190, 400)) draw("sizes", wide, high, scale = 1.5f, shown = start)
    }

    private fun both(block: (Language) -> Unit) = Language.entries.forEach { AppLanguage.current = it; block(it) }
    private fun wallets(n: Int) = listOf("BCA" to "Rp 1.240.000", "Cash" to "Rp 85.000", "GoPay" to "Rp 62.500", "Tabungan Bersama Anak Kos" to "Rp 9.999.999.999.999", "OVO" to "Rp 0", "Dana" to "Rp 1", "Jago" to "Rp 2")
        .take(n).map { (name, money) -> AccountRowUi(name, name, "", money, true) }

    @Test fun amountsFitAtEverySize() = both { l ->
        val t = l == Language.English
        val week = listOf(.45f, .3f, .65f, 1f, 0f, .02f, .36f).zip(if (t) "WTFSSMT".toList() else "RKJSMSS".toList()) { share, day -> DaySpendUi("$day", share, "") }
        val home = DemoData.home.copy(safeToSpend = "Rp 937.500", todayLine = if (t) "Spent today Rp 35.000" else "Keluar hari ini Rp 35.000", week = week, short = false)
        val usual = QuickAddWidget.Content.Money(home, wallets(3))
        draw("money-$l", 340, 190, shown = usual)
        draw("money-dark-$l", 340, 190, night = true, shown = usual)
        draw("tall-$l", 340, 290, shown = usual)
        draw("tall-dark-$l", 340, 290, night = true, shown = usual)
        val long = home.copy(safeToSpend = "Rp 9.999.999.999.999", todayLine = if (t) "Spent today Rp 9.999.999.999.999" else "Keluar hari ini Rp 9.999.999.999.999")
        for (wide in listOf(250, 289, 290, 340, 412)) for (high in listOf(60, 120, 132, 133, 149, 150, 201, 202, 261, 262, 322, 420)) for (n in listOf(1, 2, 3, 7)) {
            draw("sizes", wide, high, scale = 1.5f, shown = QuickAddWidget.Content.Money(long, wallets(n)))
        }
        draw("small-$l", 250, 133, scale = 1.5f, shown = QuickAddWidget.Content.Money(long, wallets(2)))
        draw("many-$l", 300, 300, scale = 1.3f, shown = QuickAddWidget.Content.Money(long, wallets(7)))
    }

    private val money get() = QuickAddWidget.Content.Money(DemoData.home.copy(safeToSpend = "Rp 937.500", todayLine = "Spent today Rp 35.000", short = false,
        week = listOf(.45f, .3f, .65f, 1f, 0f, .02f, .36f).zip("WTFSSMT".toList()) { share, day -> DaySpendUi("$day", share, "") }), wallets(3))

    /** For looking at: every text colour over a dark, a bright and a busy wallpaper. */
    @Test fun looksOverWallpapers() {
        val walls: Map<String, Canvas.() -> Unit> = mapOf(
            "dark" to { drawColor(0xFF0B1720.toInt()) }, "bright" to { drawColor(0xFFF3E7D3.toInt()) },
            "busy" to {
                drawColor(0xFF3E6B4F.toInt())
                val r = java.util.Random(7)
                repeat(160) { drawCircle(r.nextFloat() * width, r.nextFloat() * height, 20f + r.nextFloat() * 90, android.graphics.Paint().apply { color = intArrayOf(0xFFE9C46A.toInt(), 0xFF264653.toInt(), 0xFFF4F1DE.toInt(), 0xFF2A9D8F.toInt(), 0xFF1B2A30.toInt())[r.nextInt(5)] }) }
            },
        )
        for ((name, wall) in walls) for (text in listOf(WidgetText.Dark, WidgetText.Light)) for (o in listOf(0, 30, 60, 100)) draw("look-$name-$text-$o", 340, 290, shown = money, look = WidgetLook(o, text), wall = wall)
    }

    @Test fun aLongerDayHasALongerBarAndAnEmptyDayADot() {
        val week = listOf(0f, .02f, .5f, 1f, 0f, 0f, .75f).map { DaySpendUi("M", it, "") }
        val root = draw("bars", 340, 190, shown = QuickAddWidget.Content.Money(DemoData.home.copy(week = week, todayLine = "x"), wallets(1)))
        val d = root.resources.displayMetrics.density
        // Counted on the picture itself: coloured pixels in the middle of each bar.
        val tall = listOf(R.id.widget_day0, R.id.widget_day1, R.id.widget_day2, R.id.widget_day3, R.id.widget_day4, R.id.widget_day5, R.id.widget_day6).map { id ->
            val bar = root.findViewById<View>(id)
            val picture = Bitmap.createBitmap(bar.width, bar.height, Bitmap.Config.ARGB_8888).also { bar.draw(Canvas(it)) }
            (0 until bar.height).count { android.graphics.Color.alpha(picture.getPixel(bar.width / 2, it)) > 36 } / d
        }
        listOf(8f, 12f, 25f, 50f, 8f, 8f, 37.5f).zip(tall).forEachIndexed { i, (want, got) -> assertEquals("day $i of $tall", want, got, 1f) }
    }

    @Test fun walletsAreListedUntilTheRoomIsFull() {
        fun names(high: Int, n: Int): List<String> {
            val root = draw("sizes", 340, high, shown = QuickAddWidget.Content.Money(DemoData.home, wallets(n)))
            return listOf(R.id.widget_wallet0_name, R.id.widget_wallet1_name, R.id.widget_wallet2_name, R.id.widget_wallet3_name, R.id.widget_wallet4_name).mapNotNull { root.findViewById<View>(it) }
                .filter { (it.parent as View).visibility == View.VISIBLE }.map { (it as TextView).text.toString() }
        }
        assertEquals(emptyList<String>(), names(190, 3))
        assertEquals(listOf("BCA", "Cash", "GoPay"), names(290, 3))
        assertEquals(listOf("BCA", "Cash", "5 more accounts"), names(290, 7))
        assertEquals(listOf("BCA", "Cash", "GoPay", "Tabungan Bersama Anak Kos", "3 more accounts"), names(400, 7))
    }

    @Test fun showsWhatHomeShowsAndFollowsEveryChange() {
        val id = place()
        resize(id, 340, 290)
        fun view() = shadowOf(manager).getViewFor(id)
        fun shown() = listOf(R.id.widget_safe, R.id.widget_today, R.id.widget_wallet0_name, R.id.widget_wallet0_amount).map { text(view(), it) }
        fun bars() = listOf(R.id.widget_day5, R.id.widget_day6).map { view().findViewById<ProgressBar>(it).progress }
        assertEquals("no account yet", listOf(null, null, null, null), shown())
        addCash()
        assertEquals(listOf("Rp 100.000", "Nothing spent today", "Cash", "Rp 100.000"), shown())
        assertEquals(listOf(160, 160), bars())
        act { app.controller.save(EntryDraft(EntryKind.Expense, "35000", "Lunch", "cat-food", app.controller.state.value!!.form!!.defaultAccountId), it) }
        assertEquals(listOf("Rp 65.000", "Spent today Rp 35.000", "Cash", "Rp 65.000"), shown())
        assertEquals(listOf(160, 1000), bars())
        assertTrue(view().findViewById<View>(R.id.widget_week).contentDescription.endsWith("Yesterday Rp 0, Today Rp 35.000"))
        act { app.controller.setReserve("80000", it) }
        assertEquals(listOf("Rp 15.000", "Spent today Rp 35.000", "Cash", "Rp 65.000"), shown())
        assertEquals("Short by", text(view(), R.id.widget_safe_title))
        view().findViewById<View>(R.id.widget_money).performClick()
        assertNull("the amounts open Home, not a form", QuickAddWidget.opens(shadowOf(app).nextStartedActivity.action))
    }

    @Test fun amountsCanBeHiddenInSettings() {
        addCash()
        val id = place()
        assertEquals("Rp 100.000", text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("You can spend")
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
            waitText("Home screen widget")
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Show amounts on the widget")).performSemanticsAction(SemanticsActions.OnClick) // the bar at the bottom may cover it
            compose.waitForIdle()
        }
        assertNull(text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
        assertEquals("Expense", words(shadowOf(manager).getViewFor(id))[1])
        QuickAddWidget().onUpdate(app, manager, intArrayOf(id)); settle()
        assertNull("still hidden after the regular update", text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
    }

    private fun fill(id: Int) = shadowOf(manager).getViewFor(id).findViewById<android.widget.ImageView>(R.id.widget_fill).imageAlpha
    private fun colour(id: Int, word: Int) = shadowOf(manager).getViewFor(id).findViewById<TextView>(word).currentTextColor
    private fun slider() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Widget background"))

    @Test fun theBackgroundAndTextColourAreChosenInSettings() {
        addCash()
        val all = listOf(place(), place(AccountsWidget::class.java), place(ButtonsWidget::class.java))
        all.forEach { assertEquals(255, fill(it)) }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("You can spend")
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
            waitText("Home screen widget")
            compose.onNodeWithText("Version").performScrollTo() // clear of the bar at the bottom
            slider().performTouchInput { down(centerRight - androidx.compose.ui.geometry.Offset(4f, 0f)); moveTo(center); moveTo(centerLeft + androidx.compose.ui.geometry.Offset(width * .3f, 0f)) }
            compose.waitForIdle()
            assertTrue("the number follows the finger", !shows("100%"))
            all.forEach { assertEquals("the Home screen waits until the finger is up", 255, fill(it)) }
            slider().performTouchInput { up() }
            compose.waitForIdle()
            val chosen = app.look.widgetLook.opacity
            assertTrue("$chosen", chosen in 24..32); assertTrue(shows("$chosen%"))
            all.forEach { assertEquals(chosen * 255 / 100, fill(it)) }
            compose.onAllNodesWithText("Light")[1].performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
            assertEquals(WidgetLook(chosen, WidgetText.Light), app.look.widgetLook)
            all.forEach { assertEquals(app.getColor(R.color.widget_night_label), colour(it, R.id.widget_scan_label)) }
            assertEquals("grey words get the main colour", app.getColor(R.color.widget_night_label), colour(all[0], R.id.widget_safe_title))
        }
        QuickAddWidget().onUpdate(app, manager, intArrayOf(all[0])); settle()
        assertEquals("kept after the regular update", app.look.widgetLook.opacity * 255 / 100, fill(all[0]))
        app.look.widgetLook = WidgetLook(100, WidgetText.Light); QuickAddWidget.updateAll(app)
        assertEquals("grey again on a solid background", app.getColor(R.color.widget_night_label_secondary), colour(all[0], R.id.widget_safe_title))
    }

    @Test fun thePreviewIsTheWidgetAndOpensNothing() {
        addCash()
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            waitText("You can spend")
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
            waitText("Home screen widget")
            val preview = compose.onNode(androidx.compose.ui.test.hasContentDescription("Preview of the widget"))
            compose.onNodeWithText("Version").performScrollTo()
            fun View.find(): Still? = this as? Still ?: (this as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { g.getChildAt(it).find() } }
            fun still(): Still { var v: Still? = null; s.onActivity { v = it.window.decorView.find() }; return v!! }
            assertEquals("Rp 100.000", text(still(), R.id.widget_safe))
            preview.performTouchInput { listOf(.1f, .3f, .5f, .7f, .9f).forEach { x -> listOf(.2f, .8f).forEach { y -> click(androidx.compose.ui.geometry.Offset(width * x, height * y)) } } }
            compose.waitForIdle(); shadowOf(Looper.getMainLooper()).idle()
            assertNull("a tap on the preview opened something", shadowOf(app).nextStartedActivity)
            compose.onNodeWithText("Version").performScrollTo() // clear of the bar at the bottom
            slider().performTouchInput { down(centerRight - androidx.compose.ui.geometry.Offset(4f, 0f)); moveTo(center) }
            compose.waitForIdle()
            assertTrue("the preview follows the finger", still().findViewById<android.widget.ImageView>(R.id.widget_fill).imageAlpha in 100..160)
            slider().performTouchInput { up() }
        }
    }

    /** Only what is behind the words fades: measured on the picture. */
    @Test fun onlyTheBackgroundFades() {
        val wall = 0xFF204060.toInt()
        for ((text, surface) in listOf(WidgetText.Dark to R.color.widget_day_surface, WidgetText.Light to R.color.widget_night_surface)) for (o in listOf(0, 50, 100)) {
            val root = draw("fade", 340, 290, shown = money, look = WidgetLook(o, text), wall = { drawColor(wall) })
            val p = android.graphics.BitmapFactory.decodeFile("build/outputs/roborazzi/real-widget-fade.png")
            val d = root.resources.displayMetrics.density
            fun near(a: Int, b: Int) = listOf(16, 8, 0).all { kotlin.math.abs((a shr it and 255) - (b shr it and 255)) <= 3 }
            fun mix(top: Int, under: Int) = androidx.core.graphics.ColorUtils.blendARGB(under, top, (o * 255 / 100) / 255f)
            val card = mix(app.getColor(surface), wall)
            assertTrue("background at $o $text", near(card, p.getPixel(p.width / 2, (100 * d).toInt())))
            val box = root.findViewById<View>(R.id.widget_wallets).let { v -> android.graphics.Rect(0, 0, v.width, v.height).also { (root as ViewGroup).offsetDescendantRectToMyCoords(v, it) } }
            val tint = if (text == WidgetText.Dark) R.color.widget_day_neutral_tint else R.color.widget_night_neutral_tint
            assertTrue("box at $o $text", near(mix(app.getColor(tint), card), p.getPixel(box.centerX(), box.top + (6 * d).toInt())))
            val button = root.findViewById<View>(R.id.widget_expense).let { v -> android.graphics.Rect(0, 0, v.width, v.height).also { (root as ViewGroup).offsetDescendantRectToMyCoords(v, it) } }
            // Inside the round button, beside its arrow.
            val icon = (root.findViewById<ViewGroup>(R.id.widget_expense)).getChildAt(0)
            assertTrue("button at $o $text", near(app.getColor(tint), p.getPixel(button.left + icon.left + (7 * d).toInt(), button.top + icon.top + icon.height / 2)))
        }
    }

    @Test fun aDamagedOrMissingLookIsSolidAndAuto() {
        assertEquals(WidgetLook(100, WidgetText.Auto), app.look.widgetLook)
        app.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putInt("widgetOpacity", 900).putString("widgetText", "Pink").commit()
        assertEquals(WidgetLook(100, WidgetText.Auto), app.look.widgetLook)
    }

    /** Auto is decided by the Home screen, so it turns with the phone without an update. */
    @Test fun autoFollowsThePhoneAndAChosenColourDoesNot() {
        fun label(text: WidgetText, night: Boolean) = draw("auto", 340, 190, night, shown = money, look = WidgetLook(50, text)).let { root -> listOf(R.id.widget_safe, R.id.widget_safe_title).map { root.findViewById<TextView>(it).currentTextColor } }
        val dark = app.getColor(R.color.widget_day_label); val light = app.getColor(R.color.widget_night_label)
        assertEquals(listOf(dark, dark), label(WidgetText.Auto, false)); assertEquals(listOf(light, light), label(WidgetText.Auto, true))
        for (night in listOf(false, true)) { assertEquals(listOf(dark, dark), label(WidgetText.Dark, night)); assertEquals(listOf(light, light), label(WidgetText.Light, night)) }
    }

    @Test fun everyLayoutHasItsColours() {
        val shown = listOf(QuickAddWidget.Content.Buttons to 190, QuickAddWidget.Content.Buttons to 80, QuickAddWidget.Content.Start("Open") to 190, money to 190, money to 290)
        for ((content, high) in shown) for (text in listOf(WidgetText.Dark, WidgetText.Light)) {
            val root = draw("sizes", 340, high, shown = content, look = WidgetLook(40, text))
            assertEquals("$content $high $text", QuickAddWidget.layoutFor(high, content), listOf(R.layout.widget_grid, R.layout.widget_row, R.layout.widget_start, R.layout.widget_money, R.layout.widget_money_tall).single { QuickAddWidget.themed(it, text) == QuickAddWidget.views(app, 340, high, content, WidgetLook(40, text)).layoutId })
            assertEquals(app.getColor(if (text == WidgetText.Dark) R.color.widget_day_label else R.color.widget_night_label), root.findViewById<TextView>(R.id.widget_scan_label).currentTextColor)
            // The right body is inside the coloured shell.
            assertEquals(content is QuickAddWidget.Content.Money, root.findViewById<View>(R.id.widget_money) != null)
            assertEquals(content is QuickAddWidget.Content.Start, root.findViewById<View>(R.id.widget_start) != null)
            assertEquals(high == 290, root.findViewById<View>(R.id.widget_wallets) != null)
            assertEquals(if (high == 190 && content == QuickAddWidget.Content.Buttons) 2 else 1, tiles.values.map { root.findViewById<View>(it).parent }.toSet().size)
        }
    }

    @Test fun followsTheLanguageOfTheAppAndOfThePhone() {
        val id = place()
        assertEquals(listOf("Scan", "Expense", "Income", "Loan", "Transfer", "Bill"), words(shadowOf(manager).getViewFor(id)))
        val indonesian = listOf("Pindai", "Keluar", "Masuk", "Utang", "Transfer", "Tagihan")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("Add your first account")
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
            waitText("Language / Bahasa")
            compose.onNodeWithText("Indonesia").performClick()
            waitText("Pengaturan")
        }
        assertEquals(indonesian, words(shadowOf(manager).getViewFor(id)))

        app.look.language = LanguageChoice.Phone
        RuntimeEnvironment.setQualifiers("+en-rUS")
        app.sendBroadcast(Intent(Intent.ACTION_LOCALE_CHANGED)); shadowOf(Looper.getMainLooper()).idle(); settle()
        assertEquals("Expense", words(shadowOf(manager).getViewFor(id))[1])
        RuntimeEnvironment.setQualifiers("+in-rID")
        app.sendBroadcast(Intent(Intent.ACTION_LOCALE_CHANGED)); shadowOf(Looper.getMainLooper()).idle(); settle()
        assertEquals(indonesian, words(shadowOf(manager).getViewFor(id)))
    }

    private fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun waitText(t: String) = compose.waitUntil(20_000) { shows(t) }
    private fun addCash() = act { app.controller.addAccount("Cash", AccountKindUi.Cash, "100000", true, it) }
    private val BILL = "Until it's paid, a bill due this period is taken off what you can spend."
    private val only = mapOf(
        QuickOpen.Scan to "Add a receipt", QuickOpen.Expense to "What for", QuickOpen.Income to "Where from", QuickOpen.Loan to "Lent to",
        QuickOpen.Transfer to "To move money you need a second account. Add one in Settings.", QuickOpen.Bill to BILL,
    )

    @Test fun aTapOpensTheRightFormFromAColdStart() {
        addCash()
        QuickOpen.entries.forEach { what ->
            ActivityScenario.launch<QuickActivity>(tap(what)).use {
                waitText(only.getValue(what)); compose.waitForIdle()
                (only - what).forEach { (other, text) -> assertTrue("$what also shows $other", !shows(text)) }
            }
        }
    }

    @Test fun aTapWhileTheAppIsOpenChangesTheFormButKeepsAHalfTypedOne() {
        addCash()
        // Not ActivityScenario: it finds its activity by the first intent and never closes once a second one arrives.
        Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Expense)).setup().use { s ->
            waitText("What for")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("35000")
            waitText("35.000")
            fun again(what: QuickOpen) { s.newIntent(tap(what)); compose.waitForIdle() }
            again(QuickOpen.Expense)
            assertTrue("typed amount lost", shows("35.000"))
            again(QuickOpen.Income); waitText("Where from")
            compose.waitUntil(5_000) { !shows("What for") }
            assertTrue("amount carried over", !shows("35.000"))
            again(QuickOpen.Scan); waitText("Add a receipt")
            compose.waitUntil(5_000) { !shows("Where from") }
        }
    }

    /** The form as it floats: whatever is see-through here shows the Home screen. */
    private fun shoot(name: String) { compose.mainClock.advanceTimeBy(1000); compose.onRoot().captureRoboImage("build/outputs/roborazzi/real-over-home-$name.png") }

    /** Phones that don't let a widget start the app leave an old picture; opening Dompetin replaces it. */
    @Test fun openingTheAppBringsAnOldWidgetUpToDate() {
        addCash()
        val id = place(); resize(id, 340, 190); settle()
        manager.updateAppWidget(id, android.widget.RemoteViews(app.packageName, R.layout.widget_start))
        assertNull(text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            assertEquals("Rp 100.000", text(shadowOf(manager).getViewFor(id), R.id.widget_safe))
        }
    }

    @Test fun savingOrClosingGoesBackToTheHomeScreen() {
        addCash()
        val s = Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Expense)).setup()
        waitText("What for")
        assertTrue("the app itself is behind the form", !shows("Total balance"))
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("35000")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("Lunch")
        compose.waitUntil(20_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Save") and androidx.compose.ui.test.isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(!s.get().isFinishing)
        val see = s.get().obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent, android.R.attr.windowBackground))
        assertTrue("the Home screen can't be seen behind the form", see.getBoolean(0, false) && see.getColor(1, -1) == 0)
        see.recycle()
        shoot("expense")
        compose.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(20_000) { compose.waitForIdle(); s.get().isFinishing }
        assertEquals("Saved Lunch", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        settle()
        assertEquals("Rp 65.000", app.controller.state.value!!.home.safeToSpend)
        s.close()

        val c = Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Bill)).setup()
        waitText(BILL)
        compose.onNodeWithText("Cancel").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); c.get().isFinishing }
        c.close()
    }

    @Test fun aGalleryPictureIsReadAndCheckedWithoutTheApp() {
        addCash()
        val s = Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Scan)).setup()
        waitText("Add a receipt")
        shoot("scan")
        compose.onNodeWithText("Choose from gallery").performClick()
        compose.waitForIdle()
        val picker = shadowOf(s.get()).nextStartedActivityForResult
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        assertTrue("closed while the gallery was open", !s.get().isFinishing)
        val uri = android.net.Uri.parse("content://test/receipt")
        val png = java.io.ByteArrayOutputStream().also { out -> Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }.compress(Bitmap.CompressFormat.PNG, 100, out) }.toByteArray()
        shadowOf(app.contentResolver).registerInputStream(uri, png.inputStream())
        shadowOf(s.get()).receiveResult(picker.intent, android.app.Activity.RESULT_OK, Intent().setData(uri))
        // There is no text reader in this test, so the receipt ends as "couldn't read"; it is on screen, over the Home screen.
        compose.waitUntil(20_000) { shows("Couldn't read this receipt") || shows("Reading this receipt…") || shows("Check this receipt") }
        assertTrue(!s.get().isFinishing)
        shoot("receipt")
        assertEquals(1, app.controller.state.value!!.receipts!!.size)
        s.close()
    }

    @Test fun leavingTheGalleryWithoutAPictureCloses() {
        addCash()
        val s = Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Scan)).setup()
        waitText("Add a receipt")
        compose.onNodeWithText("Choose from gallery").performClick(); compose.waitForIdle()
        shadowOf(s.get()).receiveResult(shadowOf(s.get()).nextStartedActivityForResult.intent, android.app.Activity.RESULT_CANCELED, null)
        compose.waitUntil(5_000) { compose.waitForIdle(); s.get().isFinishing }
        s.close()
    }

    @Test fun rotatingKeepsTheFormAndWhatWasTyped() {
        addCash()
        val s = Robolectric.buildActivity(QuickActivity::class.java, tap(QuickOpen.Expense)).setup()
        waitText("What for")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("35000"); waitText("35.000")
        s.recreate(); compose.waitForIdle()
        waitText("35.000")
        assertTrue(!s.get().isFinishing)
        s.close()
    }

    @Test fun beforeTheFirstAccountAnEntryStartsWithTheAccount() {
        ActivityScenario.launch<QuickActivity>(tap(QuickOpen.Expense)).use {
            waitText("Cancel"); compose.waitForIdle()
            assertTrue(!shows("What for"))
        }
    }
}
