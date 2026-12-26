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
    /** 提醒：-1 不提醒，0 当天，n 提前 n 天 */
    val remind: Int = -1,
    /** 提醒时刻：当天分钟数，默认 09:00 = 540 */
    val remindMinute: Int = 540,
    /** 卡片主题，见 Themes */
    val theme: Int = 0,
    /** 从相册选的背景图（App 私有目录里的文件路径），为空用主题 */
    val bg: String? = null,
    /** 日历卡片样式，见 CardStyle.kt */
    val style: Int = 0,
    /** 卡片抬头颜色：0 自动（未来蓝 / 过去橙），其余见 ACCENTS */
    val accent: Int = 0,
    /** 照片卡样式用的卡面图片 */
    val cardImg: String? = null,
)

val REMIND_OPTIONS = listOf(-1 to "不提醒", 0 to "当天", 1 to "提前1天", 3 to "提前3天", 7 to "提前7天")

val LUNAR_MONTHS = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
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
                val s = Lunar.toSolar(Lunar.Date(y, l.month, minOf(l.day, days), leap = l.leap && Lunar.leapMonth(y) == l.month)) ?: continue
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

/** 一段数字 + 单位，例如 ("2","个月") */
typealias Seg = Pair<String, String>

/** mode: 0 天, 1 周, 2 月, 3 年；返回分段，跳过为 0 的部分 */
fun Event.segments(mode: Int, today: LocalDate = LocalDate.now()): List<Seg> {
    val n = kotlin.math.abs(days(today))
    if (mode == 0 || n == 0L) return listOf(n.toString() to "天")
    val t = target(today)
    val (a, b) = if (t.isBefore(today)) t to today else today to t
    val p = Period.between(a, b)
    val out = mutableListOf<Seg>()
    when (mode) {
        1 -> { if (n / 7 > 0) out += (n / 7).toString() to "周"; if (n % 7 > 0) out += (n % 7).toString() to "天" }
        2 -> {
            val m = p.years * 12L + p.months
            if (m > 0) out += m.toString() to "个月"
            if (p.days > 0) out += p.days.toString() to "天"
        }
        else -> {
            if (p.years > 0) out += p.years.toString() to "年"
            if (p.months > 0) out += p.months.toString() to "个月"
            if (p.days > 0) out += p.days.toString() to "天"
        }
    }
    return out.ifEmpty { listOf(n.toString() to "天") }
}

fun Event.formatted(mode: Int, today: LocalDate = LocalDate.now()): Pair<String, String> {
    val seg = segments(mode, today)
    return if (seg.size == 1) seg[0] else seg.joinToString("") { it.first + it.second } to ""
}

/** 纪念日里程碑：过去的、不重复的日子 → 下一个 N 周年 或 100/200/520/1000… 天 */
data class Milestone(val label: String, val date: LocalDate)

private val SPECIAL_DAYS = listOf(100L, 200L, 300L, 365L, 500L, 520L, 666L, 888L, 999L, 1000L, 1314L) +
    (2..50).map { it * 1000L }

fun Event.nextMilestone(today: LocalDate = LocalDate.now()): Milestone? {
    if (repeat != Repeat.NONE || date.isAfter(today)) return null
    // 第 N 天：起始日当天算第 1 天
    val dayN = ChronoUnit.DAYS.between(date, today) + 1
    val special = SPECIAL_DAYS.firstOrNull { it >= dayN }?.let { Milestone("第 $it 天", date.plusDays(it - 1)) }
    var y = 1L
    while (date.plusYears(y).isBefore(today)) y++
    val anniv = Milestone("$y 周年", date.plusYears(y))
    return listOfNotNull(special, anniv).minByOrNull { it.date }
}

object Store {
    private const val PREF = "jirizi"
    private const val KEY = "events"
    private const val KEY_VERSION = "events_version"
    private const val KEY_CORRUPT = "events_corrupt_backup"
    const val DATA_VERSION = 2

    fun toJson(e: Event): JSONObject = JSONObject().apply {
        put("id", e.id); put("title", e.title); put("date", e.date.toEpochDay())
        put("repeat", e.repeat.name); put("book", e.book); put("pinned", e.pinned)
        put("lunar", e.lunar); put("remind", e.remind); put("remindMinute", e.remindMinute); put("theme", e.theme); put("bg", e.bg ?: "")
        put("style", e.style); put("accent", e.accent); put("cardImg", e.cardImg ?: "")
    }

    fun fromJson(o: JSONObject): Event = Event(
        id = o.getLong("id"),
        title = o.getString("title"),
        date = LocalDate.ofEpochDay(o.getLong("date")),
        repeat = runCatching { Repeat.valueOf(o.optString("repeat", "NONE")) }.getOrDefault(Repeat.NONE),
        book = o.optString("book", "生活"),
        pinned = o.optBoolean("pinned", false),
        lunar = o.optBoolean("lunar", false),
        remind = o.optInt("remind", -1),
        remindMinute = o.optInt("remindMinute", 540).coerceIn(0, 1439),
        theme = o.optInt("theme", 0),
        bg = o.optString("bg", "").ifEmpty { null },
        style = o.optInt("style", 0),
        accent = o.optInt("accent", 0),
        cardImg = o.optString("cardImg", "").ifEmpty { null },
    )

    fun load(ctx: Context): MutableList<Event> {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY, null) ?: return defaults().also { save(ctx, it) }
        val arr = runCatching { JSONArray(raw) }.getOrElse {
            // 数据损坏不崩：把原文留底，返回空列表让用户能重新导入备份
            sp.edit().putString(KEY_CORRUPT, raw).apply()
            return mutableListOf()
        }
        val out = mutableListOf<Event>()
        for (i in 0 until arr.length()) runCatching { out += fromJson(arr.getJSONObject(i)) }
        return out
    }

    fun save(ctx: Context, list: List<Event>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).putInt(KEY_VERSION, DATA_VERSION).apply()
        DaysWidget.updateAll(ctx)
        Reminders.schedule(ctx)
    }

    private fun defaults(today: LocalDate = LocalDate.now()): MutableList<Event> {
        val now = System.currentTimeMillis()
        val newYear = LocalDate.of(today.year, 1, 1).let { if (it.isBefore(today)) it.plusYears(1) else it }
        val spring = (today.year..today.year + 1)
            .mapNotNull { Lunar.toSolar(Lunar.Date(it, 1, 1)) }
            .firstOrNull { !it.isBefore(today) } ?: newYear
        return mutableListOf(
            Event(now, "元旦", newYear, Repeat.YEARLY, "生活", pinned = true),
            Event(now + 1, "春节", spring, Repeat.YEARLY, "生活", lunar = true, theme = 2),
            Event(now + 2, "开始用拾光", today, Repeat.NONE, "纪念日"),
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
