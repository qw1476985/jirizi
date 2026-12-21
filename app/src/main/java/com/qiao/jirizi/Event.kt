package com.qiao.jirizi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

enum class Repeat(val label: String) {
    NONE("不重复"), WEEKLY("每周"), MONTHLY("每月"), YEARLY("每年")
}

data class Event(
    val id: Long,
    val title: String,
    val date: LocalDate,
    val repeat: Repeat = Repeat.NONE,
    val book: String = "生活",
    val pinned: Boolean = false,
    /** 按农历每年重复（仅 YEARLY 时生效） */
    val lunar: Boolean = false,
    /** 提醒：-1 不提醒，0 当天，n 提前 n 天（09:00） */
    val remind: Int = -1,
    /** 卡片主题，见 Themes */
    val theme: Int = 0,
)

val REMIND_OPTIONS = listOf(-1 to "不提醒", 0 to "当天", 1 to "提前1天", 3 to "提前3天", 7 to "提前7天")

private val LUNAR_MONTHS = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
private val LUNAR_TENS = arrayOf("初", "十", "廿", "三")
private val LUNAR_ONES = arrayOf("十", "一", "二", "三", "四", "五", "六", "七", "八", "九")

fun lunarDayName(d: Int): String = when (d) {
    10 -> "初十"; 20 -> "二十"; 30 -> "三十"
    else -> LUNAR_TENS[d / 10] + LUNAR_ONES[d % 10]
}

/** 例如 “冬月十二”、“闰四月初一” */
fun LocalDate.lunarText(): String {
    val l = Lunar.fromSolar(this) ?: return ""
    return (if (l.leap) "闰" else "") + LUNAR_MONTHS[l.month - 1] + "月" + lunarDayName(l.day)
}

const val BLUE = 0xFF4A86D8
const val BLUE_DARK = 0xFF3A6FBD
const val ORANGE = 0xFFE8893A
const val ORANGE_DARK = 0xFFD0742A

private val WEEK = arrayOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

fun LocalDate.cn(): String = "$year-$monthValue-$dayOfMonth ${WEEK[dayOfWeek.value - 1]}"

/** 下一次要到的日期（重复事件会自动滚到下一次） */
fun Event.target(today: LocalDate = LocalDate.now()): LocalDate {
    if (repeat == Repeat.NONE || !date.isBefore(today)) return date
    if (repeat == Repeat.YEARLY && lunar) {
        val l = Lunar.fromSolar(date)
        if (l != null) {
            for (y in (today.year - 1)..(today.year + 2)) {
                val days = Lunar.monthDays(y, l.month)
                if (days == 0) continue
                val s = Lunar.toSolar(Lunar.Date(y, l.month, minOf(l.day, days))) ?: continue
                if (!s.isBefore(today)) return s
            }
        }
    }
    var k = 0L
    var d = date
    while (d.isBefore(today)) {
        k++
        d = when (repeat) {
            Repeat.WEEKLY -> date.plusWeeks(k)
            Repeat.MONTHLY -> date.plusMonths(k)
            Repeat.YEARLY -> date.plusYears(k)
            Repeat.NONE -> today
        }
        if (k > 100000) break
    }
    return d
}

/** 正数 = 未来还有几天，负数 = 已经过去几天 */
fun Event.days(today: LocalDate = LocalDate.now()): Long =
    ChronoUnit.DAYS.between(today, target(today))

fun Event.isFuture(today: LocalDate = LocalDate.now()) = days(today) >= 0

fun Event.headline(today: LocalDate = LocalDate.now()): String {
    val d = days(today)
    return when {
        d == 0L -> "${title}就是今天"
        d > 0 -> "${title}还有"
        else -> "${title}已经"
    }
}

/** mode: 0 天, 1 周, 2 月, 3 年 */
fun Event.formatted(mode: Int, today: LocalDate = LocalDate.now()): Pair<String, String> {
    val d = days(today)
    val n = kotlin.math.abs(d)
    if (mode == 0 || n == 0L) return n.toString() to "天"
    val t = target(today)
    val (a, b) = if (t.isBefore(today)) t to today else today to t
    val p = Period.between(a, b)
    return when (mode) {
        1 -> {
            val w = n / 7; val r = n % 7
            if (r == 0L) "$w" to "周" else "${w}周${r}" to "天"
        }
        2 -> {
            val m = p.years * 12L + p.months
            if (p.days == 0) "$m" to "个月" else "${m}个月${p.days}" to "天"
        }
        else -> {
            val sb = StringBuilder()
            if (p.years > 0) sb.append("${p.years}年")
            if (p.months > 0) sb.append("${p.months}个月")
            if (p.days > 0 || sb.isEmpty()) sb.append("${p.days}") else return sb.toString() to ""
            sb.toString() to "天"
        }
    }
}

object Store {
    private const val PREF = "jirizi"
    private const val KEY = "events"

    fun load(ctx: Context): MutableList<Event> {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY, null) ?: return defaults().also { save(ctx, it) }
        val arr = JSONArray(raw)
        val out = mutableListOf<Event>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Event(
                id = o.getLong("id"),
                title = o.getString("title"),
                date = LocalDate.ofEpochDay(o.getLong("date")),
                repeat = runCatching { Repeat.valueOf(o.optString("repeat", "NONE")) }.getOrDefault(Repeat.NONE),
                book = o.optString("book", "生活"),
                pinned = o.optBoolean("pinned", false),
                lunar = o.optBoolean("lunar", false),
                remind = o.optInt("remind", -1),
                theme = o.optInt("theme", 0),
            )
        }
        return out
    }

    fun save(ctx: Context, list: List<Event>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("title", it.title); put("date", it.date.toEpochDay())
                put("repeat", it.repeat.name); put("book", it.book); put("pinned", it.pinned)
                put("lunar", it.lunar); put("remind", it.remind); put("theme", it.theme)
            })
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        DaysWidget.updateAll(ctx)
        Reminders.schedule(ctx)
    }

    private fun defaults(): MutableList<Event> {
        val now = System.currentTimeMillis()
        return mutableListOf(
            Event(now, "元旦", LocalDate.of(2027, 1, 1), Repeat.YEARLY, "生活", pinned = true),
            Event(now + 1, "春节", LocalDate.of(2027, 2, 6), Repeat.YEARLY, "生活", lunar = true, theme = 2),
            Event(now + 2, "开始用记日子", LocalDate.now(), Repeat.NONE, "纪念日"),
        )
    }
}

fun List<Event>.sortedForDisplay(today: LocalDate = LocalDate.now()): List<Event> {
    val future = filter { it.isFuture(today) }.sortedBy { it.days(today) }
    val past = filter { !it.isFuture(today) }.sortedBy { -it.days(today) }
    return future + past
}

fun List<Event>.topEvent(today: LocalDate = LocalDate.now()): Event? =
    firstOrNull { it.pinned } ?: sortedForDisplay(today).firstOrNull()
