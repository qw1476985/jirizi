package com.qiao.jirizi

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class DaysWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    companion object {
        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, DaysWidget::class.java))
            ids.forEach { render(ctx, m, it) }
        }

        private fun render(ctx: Context, m: AppWidgetManager, id: Int) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_days)
            val e = Store.load(ctx).topEvent()
            if (e == null) {
                v.setTextViewText(R.id.w_title, "记日子")
                v.setTextViewText(R.id.w_num, "+")
                v.setTextViewText(R.id.w_date, "点我添加")
            } else {
                val (num, unit) = e.formatted(0)
                v.setTextViewText(R.id.w_title, e.headline())
                v.setTextViewText(R.id.w_num, num)
                v.setTextViewText(R.id.w_date, e.target().cn())
                val color = if (e.isFuture()) BLUE.toInt() else ORANGE.toInt()
                v.setInt(R.id.w_title, "setBackgroundColor", color)
            }
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.widget_root, pi)
            m.updateAppWidget(id, v)
        }
    }
}
