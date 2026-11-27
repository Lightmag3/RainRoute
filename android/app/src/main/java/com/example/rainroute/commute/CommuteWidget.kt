package com.example.rainroute.commute

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.rainroute.MainActivity
import com.example.rainroute.R

class CommuteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context)
        Commutes.refresh(context)
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == REFRESH) Commutes.refresh(context) else super.onReceive(context, intent)
    }
    companion object {
        private const val REFRESH = "com.example.rainroute.REFRESH_COMMUTE"
        internal fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        internal fun installed(c: Context) = AppWidgetManager.getInstance(c)
            .getAppWidgetIds(ComponentName(c, CommuteWidget::class.java)).isNotEmpty()

        internal fun render(c: Context) {
            val manager = AppWidgetManager.getInstance(c)
            val ids = manager.getAppWidgetIds(ComponentName(c, CommuteWidget::class.java))
            if (ids.isEmpty()) return
            val refresh = PendingIntent.getBroadcast(c, 0, Intent(c, CommuteWidget::class.java).setAction(REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val views = RemoteViews(c.packageName, R.layout.commute_widget).apply {
                setTextViewText(R.id.commute_status, Commutes.status(c))
                setOnClickPendingIntent(R.id.commute_status, if (Commutes.token(c) == null) openApp(c) else refresh)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
