package com.qiao.jirizi

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 提醒：每个事件在 (目标日 - 提前天数) 的设定时刻推送一次；只定最近的一个闹钟，响了再定下一个 */
object Reminders {
    private const val CHANNEL = "remind"
    private const val PREF = "reminders"

    /** 提醒针对的日子：未来的日子本身；已过去的纪念日则是下一个周年 / 里程碑 */
    private fun goal(e: Event, today: LocalDate): Pair<LocalDate, String> {
        val m = e.nextMilestone(today)
        return if (m != null) m.date to m.label else e.target(today) to ""
    }

    private fun fireDate(e: Event, today: LocalDate): LocalDate? {
        if (e.remind < 0) return null
        val d = goal(e, today).first.minusDays(e.remind.toLong())
        return if (d.isBefore(today)) null else d
    }

    private fun key(e: Event, today: LocalDate) = "${e.id}@${goal(e, today).first}"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, ReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(ctx: Context) {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val fired = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getStringSet("fired", emptySet())!!
        var next: Long? = null
        for (e in Store.load(ctx)) {
            val d = fireDate(e, today) ?: continue
            if (key(e, today) in fired) continue
            val at = LocalTime.of(e.remindMinute / 60, e.remindMinute % 60)
            var t = d.atTime(at).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (t < now) t = now + 5_000 // 今天设定时刻已过但还没提醒过：马上补发
            if (next == null || t < next) next = t
        }
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (next == null) am.cancel(pending(ctx))
        else setAlarm(am, next, pending(ctx))
    }

    /** 能用精确闹钟就用精确的（vivo 后台杀得狠，非精确容易拖到中午）；没权限回退非精确 */
    fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun canExact(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 31 ||
            ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** 闹钟响了：把今天该提醒的都发出去 */
    fun fire(ctx: Context) {
        val today = LocalDate.now()
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val fired = sp.getStringSet("fired", emptySet())!!.toMutableSet()
        ensureChannel(ctx)
        for (e in Store.load(ctx)) {
            val d = fireDate(e, today) ?: continue
            if (d.isAfter(today)) continue
            val k = key(e, today)
            if (k in fired) continue
            notify(ctx, e, today)
            fired += k
        }
        // 只保留最近的记录，防止无限增长
        sp.edit().putStringSet("fired", fired.toList().takeLast(200).toSet()).apply()
        schedule(ctx)
    }

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "日子提醒", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    private fun notify(ctx: Context, e: Event, today: LocalDate) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val (d, label) = goal(e, today)
        val n = ChronoUnit.DAYS.between(today, d)
        val what = if (label.isEmpty()) "" else "$label "
        val text = if (n == 0L) "今天就是${what.trim().ifEmpty { "这一天" }}！" else "${what}还有 $n 天（${d.cn()}）"
        val open = PendingIntent.getActivity(
            ctx, e.id.toInt(),
            Intent(ctx, MainActivity::class.java)
                .putExtra(DaysWidget.EXTRA_EVENT_ID, e.id)
                .setData(Uri.parse("jirizi://remind/${e.id}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(e.title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(e.id.toInt(), notif)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.fire(context)
}
