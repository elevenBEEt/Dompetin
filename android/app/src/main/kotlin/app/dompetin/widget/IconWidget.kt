package app.dompetin.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import app.dompetin.R

/** Looks and works like the app's icon, but drawn by us: some phone themes redraw app icons as outlines, never widgets. */
class IconWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_icon)
        views.setOnClickPendingIntent(R.id.widget_icon, QuickAddWidget.openApp(context))
        manager.updateAppWidget(ids, views)
    }
}
