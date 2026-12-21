package com.qiao.jirizi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val Ink = Color(0xFF333333)
private val Gray = Color(0xFF999999)
private val Paper = THEMES[0]

sealed class Screen {
    object Home : Screen()
    data class Detail(val id: Long) : Screen()
    data class Edit(val id: Long?) : Screen()
}

class MainActivity : ComponentActivity() {
    /** 从小部件 / 通知点进来时要打开的事件 */
    private val openId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        readIntent(intent)
        Reminders.schedule(this)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(primary = Color(BLUE), secondary = Color(ORANGE))
            ) { App(openId) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        DaysWidget.updateAll(this)
    }

    private fun readIntent(i: Intent?) {
        val id = i?.getLongExtra(DaysWidget.EXTRA_EVENT_ID, -1L) ?: -1L
        if (id != -1L) openId.value = id
    }
}

@Composable
fun App(openId: MutableState<Long?>) {
    val ctx = LocalContext.current
    val events = remember { mutableStateListOf<Event>().apply { addAll(Store.load(ctx)) } }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var book by remember { mutableStateOf("全部") }

    fun persist() = Store.save(ctx, events.toList())

    LaunchedEffect(openId.value) {
        val id = openId.value
        if (id != null) {
            events.clear(); events.addAll(Store.load(ctx))
            if (events.any { it.id == id }) screen = Screen.Detail(id)
            openId.value = null
        }
    }

    when (val s = screen) {
        is Screen.Home -> HomeScreen(
            events = events, book = book, onBook = { book = it },
            onOpen = { screen = Screen.Detail(it.id) },
            onAdd = { screen = Screen.Edit(null) }
        )
        is Screen.Detail -> {
            val e = events.firstOrNull { it.id == s.id }
            if (e == null) {
                LaunchedEffect(Unit) { screen = Screen.Home }
            } else {
                BackHandler { screen = Screen.Home }
                DetailScreen(
                    e,
                    onBack = { screen = Screen.Home },
                    onEdit = { screen = Screen.Edit(e.id) },
                    onDelete = { BgImage.delete(e.bg); events.removeAll { it.id == e.id }; persist(); screen = Screen.Home },
                    onPin = {
                        val pin = !e.pinned
                        for (i in events.indices) {
                            val x = events[i]
                            events[i] = x.copy(pinned = if (x.id == e.id) pin else false)
                        }
                        persist()
                    }
                )
            }
        }
        is Screen.Edit -> {
            val back: () -> Unit = { screen = if (s.id == null) Screen.Home else Screen.Detail(s.id) }
            BackHandler { back() }
            EditScreen(
                initial = s.id?.let { id -> events.firstOrNull { it.id == id } },
                books = (listOf("生活", "纪念日", "工作", "学习") + events.map { it.book }).distinct(),
                onCancel = back,
                onSave = { ev ->
                    if (ev.pinned) for (i in events.indices) events[i] = events[i].copy(pinned = false)
                    val idx = events.indexOfFirst { it.id == ev.id }
                    if (idx >= 0) events[idx] = ev else events.add(ev)
                    persist()
                    screen = Screen.Detail(ev.id)
                }
            )
        }
    }
}

// ------------------------------------------------------------------ 首页

@Composable
fun HomeScreen(
    events: List<Event>, book: String, onBook: (String) -> Unit,
    onOpen: (Event) -> Unit, onAdd: () -> Unit
) {
    val today = LocalDate.now()
    val books = listOf("全部") + events.map { it.book }.distinct()
    val shown = if (book == "全部") events else events.filter { it.book == book }
    val top = shown.topEvent(today)
    val rest = shown.sortedForDisplay(today).filter { it.id != top?.id }

    Box(Modifier.fillMaxSize().themed(Paper)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { TodayHeader(today, events.size) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(books) { b -> BookChip(b, b == book) { onBook(b) } }
                }
            }
            if (top == null) {
                item {
                    Text(
                        "拾光——把重要的日子，一一拾起\n点右下角 + 记下第一个",
                        color = Gray, modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
                        textAlign = TextAlign.Center, lineHeight = 22.sp
                    )
                }
            } else {
                item {
                    Backdrop(
                        top,
                        Modifier.fillMaxWidth().padding(top = 4.dp)
                            .shadow(8.dp, RoundedCornerShape(22.dp))
                            .clip(RoundedCornerShape(22.dp))
                    ) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 26.dp), contentAlignment = Alignment.Center) {
                            BigCard(top, 0, Modifier.fillMaxWidth()) { onOpen(top) }
                        }
                    }
                }
                if (rest.isNotEmpty()) item {
                    Text("全部日子", color = Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                }
            }
            items(rest, key = { it.id }) { e -> EventRow(e) { onOpen(e) } }
        }
        FloatingActionButton(
            onClick = onAdd, containerColor = Color(ORANGE), contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(24.dp)
        ) { Icon(Icons.Filled.Add, contentDescription = "添加") }
    }
}

@Composable
private fun TodayHeader(today: LocalDate, count: Int) {
    val week = today.cn().substringAfter(' ')
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text("${today.monthValue}月${today.dayOfMonth}日", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("$week · 农历${today.lunarText()}", fontSize = 13.sp, color = Gray)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
            Text("拾光", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(BLUE))
            Text("把重要的日子，一一拾起", fontSize = 11.sp, color = Gray)
        }
    }
}

@Composable
private fun BookChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else Ink,
        fontSize = 14.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color(BLUE) else Color.White)
            .border(1.dp, if (selected) Color(BLUE) else Color(0x22000000), RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

// ------------------------------------------------------------------ 卡片

@Composable
fun BigCard(e: Event, mode: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val today = LocalDate.now()
    val color = Color(if (e.isFuture(today)) BLUE else ORANGE)
    val segs = e.segments(mode, today)
    val glass = e.bg != null
    Column(
        modifier
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(if (glass) Color(0xD9FFFFFF) else Color.White)
            .clickable { onClick() }
    ) {
        Text(
            e.headline(today), color = Color.White, fontSize = 19.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(color).padding(vertical = 12.dp, horizontal = 10.dp)
        )
        // 数字大、单位小；字符多了就整体缩小，永远一行
        val chars = segs.sumOf { it.first.length } + (if (segs.size == 1 && mode == 0) 0 else segs.sumOf { it.second.length })
        val big = when {
            chars <= 4 -> 80; chars <= 6 -> 62; chars <= 8 -> 50; chars <= 10 -> 42; else -> 34
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 26.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom
        ) {
            segs.forEach { (n, u) ->
                Text(n, color = Ink, fontSize = big.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false, lineHeight = (big + 4).sp)
                if (!(segs.size == 1 && mode == 0)) {
                    Text(u, color = Ink, fontSize = (big * 0.36f).sp, maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(start = 2.dp, end = 4.dp, bottom = (big * 0.16f).dp))
                }
            }
        }
        val label = if (e.isFuture(today)) "目标日" else "起始日"
        val t = e.target(today)
        val extra = when {
            e.lunar && e.repeat == Repeat.YEARLY -> " · 农历${t.lunarText()}"
            e.repeat != Repeat.NONE -> " · ${e.repeat.label}"
            else -> ""
        }
        Text(
            "$label: ${t.cn()}$extra", color = Gray, fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(if (glass) Color(0x14000000) else Color(0xFFF4F4F4)).padding(vertical = 10.dp)
        )
    }
}

/** 主题背景或相册图片（加一层淡淡的遮罩让卡片更突出） */
@Composable
fun Backdrop(e: Event, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val img by rememberBg(e.bg)
    val t = themeOf(e.theme)
    Box(if (img == null) modifier.themed(t) else modifier.background(Color(0xFF222222))) {
        img?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Color(0x26000000)))
        }
        content()
    }
}

@Composable
fun EventRow(e: Event, onClick: () -> Unit) {
    val today = LocalDate.now()
    val fut = e.isFuture(today)
    val main = Color(if (fut) BLUE else ORANGE)
    val dark = Color(if (fut) BLUE_DARK else ORANGE_DARK)
    val t = themeOf(e.theme)
    Row(
        Modifier.fillMaxWidth().height(56.dp)
            .shadow(3.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.fillMaxHeight().width(6.dp).themed(t))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(e.headline(today), color = Ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val ms = e.nextMilestone(today)
            Text(
                (if (ms != null) "${ms.label}还有 ${ChronoUnit.DAYS.between(today, ms.date)} 天" else e.target(today).cn()) +
                    (if (e.remind >= 0) " · 🔔" else ""),
                color = Gray, fontSize = 11.sp, maxLines = 1
            )
        }
        Box(Modifier.fillMaxHeight().width(84.dp).background(main), contentAlignment = Alignment.Center) {
            Text(kotlin.math.abs(e.days(today)).toString(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxHeight().width(40.dp).background(dark), contentAlignment = Alignment.Center) {
            Text("天", color = Color.White, fontSize = 15.sp)
        }
    }
}

// ------------------------------------------------------------------ 详情

@Composable
fun DetailScreen(e: Event, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onPin: () -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val t = themeOf(e.theme)
    val dark = t.dark || e.bg != null
    val fg = if (dark) Color.White else Ink
    val sub = if (dark) Color(0xDDFFFFFF) else Color(0xFF777777)
    val today = LocalDate.now()

    Backdrop(e, Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回", tint = fg) }
                Text(e.book, color = fg, fontSize = 17.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(onClick = onEdit) { Text("编辑", color = fg) }
            }
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(40.dp))
                BigCard(e, mode, Modifier.fillMaxWidth()) { mode = (mode + 1) % 4 }
                Spacer(Modifier.height(12.dp))
                Text("轻触卡片切换 · " + listOf("天数", "周数", "月数", "年数")[mode], color = sub, fontSize = 13.sp)
                val extra = when {
                    e.repeat == Repeat.YEARLY && !e.date.isAfter(today) -> {
                        val y = java.time.Period.between(e.date, e.target(today)).years
                        "从 ${e.date.cn()} 起的第 ${ChronoUnit.DAYS.between(e.date, today) + 1} 天\n下次是 $y 周年"
                    }
                    !e.isFuture(today) -> "今天是第 ${ChronoUnit.DAYS.between(e.target(today), today) + 1} 天"
                    else -> ""
                }
                if (extra.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(extra, color = fg, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp)
                }
                e.nextMilestone(today)?.let { ms ->
                    val left = ChronoUnit.DAYS.between(today, ms.date)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (left == 0L) "🎉 今天是 ${ms.label}！" else "下一个：${ms.label} · 还有 $left 天\n${ms.date.cn()}",
                        color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 22.sp,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x22000000)).padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                if (e.remind >= 0) {
                    Spacer(Modifier.height(6.dp))
                    Text("🔔 " + REMIND_OPTIONS.first { it.first == e.remind }.second + " 09:00 提醒", color = sub, fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 28.dp)) {
                    Button(
                        onClick = onPin, shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(ORANGE))
                    ) { Text(if (e.pinned) "取消置顶" else "置顶到首页") }
                    Button(
                        onClick = { confirm = true }, shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x33000000), contentColor = fg)
                    ) { Text("删除") }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("删除这个日子？") },
            text = { Text("「${e.title}」删除后不能恢复。") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("删除", color = Color.Red) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } }
        )
    }
}

// ------------------------------------------------------------------ 编辑

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(initial: Event?, books: List<String>, onCancel: () -> Unit, onSave: (Event) -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now()) }
    var repeat by remember { mutableStateOf(initial?.repeat ?: Repeat.NONE) }
    var lunar by remember { mutableStateOf(initial?.lunar ?: false) }
    var book by remember { mutableStateOf(initial?.book ?: "生活") }
    var pinned by remember { mutableStateOf(initial?.pinned ?: false) }
    var remind by remember { mutableIntStateOf(initial?.remind ?: -1) }
    var theme by remember { mutableIntStateOf(initial?.theme ?: 0) }
    var bg by remember { mutableStateOf(initial?.bg) }
    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { BgImage.save(ctx, uri) }
            if (path != null) bg = path
        }
    }
    var showPicker by remember { mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun save() {
        if (remind >= 0 && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        onSave(
            Event(
                id = initial?.id ?: System.currentTimeMillis(),
                title = title.trim(), date = date, repeat = repeat,
                book = book.trim().ifEmpty { "生活" }, pinned = pinned,
                lunar = lunar && repeat == Repeat.YEARLY, remind = remind, theme = theme, bg = bg
            )
        )
    }

    Scaffold(
        containerColor = Color(0xFFF5F6F8),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (initial == null) "新建日子" else "编辑日子") },
                navigationIcon = { IconButton(onClick = onCancel) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = { TextButton(enabled = title.isNotBlank(), onClick = { save() }) { Text("保存") } },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color(0xFFF5F6F8))
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("名称，比如：考研、妈妈生日、在一起") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Section("日期") {
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("${date.cn()}  ·  农历${date.lunarText()}", fontSize = 15.sp)
                }
            }
            Section("重复") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Repeat.values().forEach { r ->
                        FilterChip(selected = repeat == r, onClick = { repeat = r }, label = { Text(r.label) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("按农历每年重复", fontSize = 15.sp)
                        Text("适合农历生日、春节这类日子", fontSize = 12.sp, color = Gray)
                    }
                    Switch(checked = lunar && repeat == Repeat.YEARLY, onCheckedChange = {
                        lunar = it; if (it) repeat = Repeat.YEARLY
                    })
                }
            }
            Section("提醒（09:00 推送；纪念日会提醒下一个周年 / 100 天这类里程碑）") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    REMIND_OPTIONS.forEach { (v, label) ->
                        FilterChip(selected = remind == v, onClick = { remind = v }, label = { Text(label) })
                    }
                }
            }
            Section("卡片背景") {
                val preview by rememberBg(bg)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFEEEEEE))
                            .clickable {
                                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val p = preview
                        if (p != null) Image(p, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                        else Text("＋", fontSize = 28.sp, color = Gray)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (bg == null) "从相册选一张图当背景" else "已用相册图片", fontSize = 15.sp)
                        Text("没选图片时用下面的主题", fontSize = 12.sp, color = Gray)
                    }
                    if (bg != null) TextButton(onClick = { bg = null }) { Text("移除") }
                }
            }
            Section("卡片主题") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    THEMES.forEachIndexed { i, t ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .themed(t)
                                    .border(
                                        if (theme == i) 3.dp else 1.dp,
                                        if (theme == i) Color(BLUE) else Color(0x22000000),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { theme = i }
                            )
                            Text(t.name, fontSize = 12.sp, color = if (theme == i) Color(BLUE) else Gray)
                        }
                    }
                }
            }
            Section("倒数本") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    books.forEach { b ->
                        FilterChip(selected = book == b, onClick = { book = b }, label = { Text(b) })
                    }
                }
                OutlinedTextField(
                    value = book, onValueChange = { book = it }, singleLine = true,
                    label = { Text("或者输入新的分类") }, modifier = Modifier.fillMaxWidth()
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("置顶到首页大卡片", modifier = Modifier.weight(1f), fontSize = 15.sp)
                Switch(checked = pinned, onCheckedChange = { pinned = it })
            }
        }
    }

    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86_400_000L,
            yearRange = 1901..2099
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = LocalDate.ofEpochDay(it / 86_400_000L) }
                    showPicker = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("取消") } }
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = Gray, fontSize = 13.sp)
        content()
    }
}
