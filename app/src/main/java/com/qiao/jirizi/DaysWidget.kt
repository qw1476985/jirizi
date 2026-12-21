package com.qiao.jirizi

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

/** 小部件 ID → 事件 ID 的绑定 */
object WidgetPrefs {
    private const val PREF = "widgets"
    fun get(ctx: Context, widgetId: Int): Long? {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val k = "w$widgetId"
        return if (sp.contains(k)) sp.getLong(k, 0L) else null
    }
    fun set(ctx: Context, widgetId: Int, eventId: Long) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putLong("w$widgetId", eventId).apply()
    fun remove(ctx: Context, widgetId: Int) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove("w$widgetId").apply()
}

class DaysWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_MIDNIGHT,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                updateAll(context)
                scheduleMidnight(context)
                Reminders.schedule(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
        scheduleMidnight(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        render(context, manager, id)
    }

    override fun onEnabled(context: Context) = scheduleMidnight(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(midnightIntent(context))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { WidgetPrefs.remove(context, it) }
    }

    companion object {
        const val ACTION_MIDNIGHT = "com.qiao.jirizi.MIDNIGHT"
        const val EXTRA_EVENT_ID = "event_id"

        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, DaysWidget::class.java))
            ids.forEach { render(ctx, m, it) }
        }

        private fun midnightIntent(ctx: Context): PendingIntent {
            val i = Intent(ctx, DaysWidget::class.java).setAction(ACTION_MIDNIGHT)
            return PendingIntent.getBroadcast(
                ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** 定下一个 00:01 的闹钟；每次触发后再定下一个，形成链条 */
        fun scheduleMidnight(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            if (m.getAppWidgetIds(ComponentName(ctx, DaysWidget::class.java)).isEmpty()) return
            val at = LocalDate.now().plusDays(1).atTime(0, 1)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            ctx.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC, at, midnightIntent(ctx))
        }

        fun render(ctx: Context, m: AppWidgetManager, id: Int) {
            val events = Store.load(ctx)
            val bound = WidgetPrefs.get(ctx, id)
            var e = bound?.let { b -> events.firstOrNull { it.id == b } }
            if (bound != null && e == null) WidgetPrefs.remove(ctx, id) // 事件被删了，清掉绑定
            if (e == null) e = events.topEvent()

            val minW = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val wide = minW >= 220
            val v = RemoteViews(ctx.packageName, if (wide) R.layout.widget_days_wide else R.layout.widget_days)

            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            if (e == null) {
                v.setTextViewText(R.id.w_title, "记日子")
                v.setTextViewText(R.id.w_num, "+")
                v.setTextViewText(R.id.w_unit, "")
                v.setTextViewText(R.id.w_date, "点我添加")
            } else {
                val (num, _) = e.formatted(0)
                v.setTextViewText(R.id.w_title, e.headline())
                v.setTextViewText(R.id.w_num, num)
                v.setTextViewText(R.id.w_unit, "天")
                val label = if (e.isFuture()) "目标日" else "起始日"
                v.setTextViewText(R.id.w_date, if (wide) "$label: ${e.target().cn()}" else e.target().cn())
                val color = if (e.isFuture()) BLUE.toInt() else ORANGE.toInt()
                v.setInt(R.id.w_title, "setBackgroundColor", color)
                intent.putExtra(EXTRA_EVENT_ID, e.id)
                intent.data = Uri.parse("jirizi://event/${e.id}?w=$id")
            }
            val pi = PendingIntent.getActivity(
                ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.widget_root, pi)
            m.updateAppWidget(id, v)
        }
    }
}
