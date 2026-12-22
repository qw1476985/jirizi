package com.qiao.jirizi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** 农历的年月日，例如 “2000年三月十八”、“2023年闰二月初一” */
fun Lunar.Date.text(withYear: Boolean = true): String =
    (if (withYear) "${year}年" else "") + (if (leap) "闰" else "") + LUNAR_MONTHS[month - 1] + "月" + lunarDayName(day)

/**
 * 选日期：上面切换 公历 / 农历。
 * onConfirm(公历日期, 是否按农历选的, 是否每年按农历重复)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarDateDialog(
    initial: LocalDate,
    initialLunar: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, Boolean, Boolean) -> Unit,
) {
    var lunarTab by remember { mutableStateOf(initialLunar) }
    val solarState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toEpochDay() * 86_400_000L,
        yearRange = 1901..2099
    )
    val start = Lunar.fromSolar(initial) ?: Lunar.Date(2000, 1, 1)
    var ly by remember { mutableIntStateOf(start.year) }
    var lm by remember { mutableIntStateOf(start.month) }
    var lleap by remember { mutableStateOf(start.leap) }
    var ld by remember { mutableIntStateOf(start.day) }
    var yearly by remember { mutableStateOf(true) }

    // 换了年 / 月以后，把月和日收拢到存在的范围
    val leapOfYear = Lunar.leapMonth(ly)
    if (lleap && leapOfYear != lm) lleap = false
    val maxDay = Lunar.daysIn(ly, lm, lleap).coerceAtLeast(29)
    if (ld > maxDay) ld = maxDay
    val lunarSolar = Lunar.toSolar(Lunar.Date(ly, lm, ld, lleap))

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                if (lunarTab) {
                    lunarSolar?.let { onConfirm(it, true, yearly) }
                } else {
                    solarState.selectedDateMillis?.let { onConfirm(LocalDate.ofEpochDay(it / 86_400_000L), false, false) }
                }
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    ) {
        Column {
            // 公历 / 农历 切换
            Row(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).clip(RoundedCornerShape(50)).background(Color(0xFFEFF1F5)).padding(3.dp)
            ) {
                listOf(false to "公历", true to "农历").forEach { (isLunar, label) ->
                    val sel = lunarTab == isLunar
                    Text(
                        label, fontSize = 15.sp, textAlign = TextAlign.Center,
                        color = if (sel) Color.White else Color(0xFF555555),
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (sel) Color(BLUE) else Color.Transparent)
                            .clickable {
                                if (isLunar && !lunarTab) {
                                    // 把公历里选的日子带过来
                                    solarState.selectedDateMillis?.let { ms ->
                                        Lunar.fromSolar(LocalDate.ofEpochDay(ms / 86_400_000L))?.let {
                                            ly = it.year; lm = it.month; lleap = it.leap; ld = it.day
                                        }
                                    }
                                } else if (!isLunar && lunarTab) {
                                    lunarSolar?.let { solarState.selectedDateMillis = it.toEpochDay() * 86_400_000L }
                                }
                                lunarTab = isLunar
                            }
                            .padding(vertical = 8.dp)
                    )
                }
            }
            if (!lunarTab) {
                DatePicker(state = solarState, title = null, headline = null, showModeToggle = false)
            } else {
                val years = (1901..2099).toList()
                val months = buildList {
                    for (m in 1..12) { add(m to false); if (leapOfYear == m) add(m to true) }
                }
                val days = (1..Lunar.daysIn(ly, lm, lleap)).toList()
                Text(
                    "农历 " + Lunar.Date(ly, lm, ld, lleap).text(),
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF333333),
                    modifier = Modifier.padding(start = 24.dp, top = 18.dp)
                )
                Text(
                    lunarSolar?.let { "公历 ${it.cn()}" } ?: "这一天不存在",
                    fontSize = 13.sp, color = Color(0xFF888888), modifier = Modifier.padding(start = 24.dp, top = 2.dp)
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Wheel(years, years.indexOf(ly), { "${it}年" }, Modifier.weight(1.2f)) { ly = years[it] }
                    Wheel(months, months.indexOf(lm to lleap).coerceAtLeast(0),
                        { (m, leap) -> (if (leap) "闰" else "") + LUNAR_MONTHS[m - 1] + "月" }, Modifier.weight(1f)) {
                        lm = months[it].first; lleap = months[it].second
                    }
                    Wheel(days, (ld - 1).coerceIn(0, days.lastIndex), { lunarDayName(it) }, Modifier.weight(1f)) { ld = days[it] }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { yearly = !yearly }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = yearly, onCheckedChange = { yearly = it })
                    Column {
                        Text("每年按农历重复", fontSize = 15.sp)
                        Text("农历生日选这个，每年自动算到对应的公历日子", fontSize = 12.sp, color = Color(0xFF888888))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** 一列可滚动的选项，选中的高亮 */
@Composable
private fun <T> Wheel(items: List<T>, selected: Int, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 2).coerceAtLeast(0))
    LaunchedEffect(items.size) {
        if (selected in items.indices) state.scrollToItem((selected - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier.height(220.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF5F6F8)), state = state) {
        itemsIndexed(items) { i, it ->
            val sel = i == selected
            Text(
                label(it), textAlign = TextAlign.Center, fontSize = if (sel) 17.sp else 15.sp,
                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                color = if (sel) Color.White else Color(0xFF444444),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) Color(BLUE) else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 9.dp)
            )
        }
    }
}
