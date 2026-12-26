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
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun persist() = Store.save(ctx, events.toList())

    // 删除后可撤销：图片文件等提示条消失后再删
    fun deleteWithUndo(e: Event) {
        val idx = events.indexOfFirst { it.id == e.id }
        if (idx < 0) return
        events.removeAt(idx); persist()
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar("已删除「${e.title}」", actionLabel = "撤销", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) {
                events.add(minOf(idx, events.size), e); persist()
            } else {
                BgImage.delete(e.bg); BgImage.delete(e.cardImg)
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val msg = runCatching { withContext(Dispatchers.IO) { Backup.export(ctx, uri, events.toList()) } }
                .fold({ "已备份 $it 个日子" }, { "备份失败：${it.message}" })
            snack.showSnackbar(msg)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Backup.restore(ctx, uri, events.toList()) } }
            r.onSuccess { (list, added) ->
                events.clear(); events.addAll(list); persist()
                snack.showSnackbar(if (added == 0) "没有新的日子（已有的不会重复导入）" else "导入了 $added 个日子")
            }.onFailure { snack.showSnackbar("导入失败：${it.message}") }
        }
    }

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
            onAdd = { screen = Screen.Edit(null) },
            snack = snack,
            onExport = { exportLauncher.launch("拾光备份-${LocalDate.now()}.json") },
            onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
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
                    onDelete = { screen = Screen.Home; deleteWithUndo(e) },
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
                    events.firstOrNull { it.id == ev.id }?.let { old ->
                        if (old.bg != ev.bg) BgImage.delete(old.bg)
                        if (old.cardImg != ev.cardImg) BgImage.delete(old.cardImg)
                    }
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
    onOpen: (Event) -> Unit, onAdd: () -> Unit,
    snack: SnackbarHostState, onExport: () -> Unit, onImport: () -> Unit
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
            item { TodayHeader(today, onExport, onImport) }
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
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 90.dp))
    }
}

@Composable
private fun TodayHeader(today: LocalDate, onExport: () -> Unit, onImport: () -> Unit) {
    val week = today.cn().substringAfter(' ')
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text("${today.monthValue}月${today.dayOfMonth}日", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("$week · 农历${today.lunarText()}", fontSize = 13.sp, color = Gray)
        }
        Box {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { menu = true }.padding(4.dp)
            ) {
                Text("拾光 ⋯", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(BLUE))
                Text("把重要的日子，一一拾起", fontSize = 11.sp, color = Gray)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("备份到文件") }, onClick = { menu = false; onExport() })
                DropdownMenuItem(text = { Text("从备份恢复") }, onClick = { menu = false; onImport() })
                DropdownMenuItem(text = { Text("拾光 v1.5 · 数据只存在本机", color = Gray, fontSize = 12.sp) }, onClick = { menu = false })
            }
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
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 28.dp)) {
                    Button(
                        onClick = {
                            if (!sharing) {
                                sharing = true
                                scope.launch {
                                    runCatching { withContext(Dispatchers.IO) { ShareImage.makeFile(ctx, e, mode) } }
                                        .onSuccess { ShareImage.send(ctx, it, e.title) }
                                    sharing = false
                                }
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = e.headerColor().copy(alpha = 1f))
                    ) { Text(if (sharing) "生成中…" else "分享图片") }
                    Button(
                        onClick = onPin, shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(ORANGE))
                    ) { Text(if (e.pinned) "取消置顶" else "置顶") }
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
            text = { Text("删除「${e.title}」？删除后几秒内可以在首页撤销。") },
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
    var remindMinute by remember { mutableIntStateOf(initial?.remindMinute ?: 540) }
    var theme by remember { mutableIntStateOf(initial?.theme ?: 0) }
    var bg by remember { mutableStateOf(initial?.bg) }
    var style by remember { mutableIntStateOf(initial?.style ?: 0) }
    var accent by remember { mutableIntStateOf(initial?.accent ?: 0) }
    var cardImg by remember { mutableStateOf(initial?.cardImg) }
    val scope = rememberCoroutineScope()
    val pickCard = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { BgImage.save(ctx, uri) }
            if (path != null) { cardImg = path; style = STYLE_PHOTO }
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { BgImage.save(ctx, uri) }
            if (path != null) bg = path
        }
    }
    var showPicker by remember { mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun current() = Event(
        id = initial?.id ?: 0L,
        title = title.trim().ifEmpty { "示例" }, date = date, repeat = repeat,
        book = book.trim().ifEmpty { "生活" }, pinned = pinned,
        lunar = lunar && repeat == Repeat.YEARLY, remind = remind, remindMinute = remindMinute, theme = theme, bg = bg,
        style = style, accent = accent, cardImg = cardImg
    )

    fun save() {
        if (remind >= 0 && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        onSave(
            Event(
                id = initial?.id ?: System.currentTimeMillis(),
                title = title.trim(), date = date, repeat = repeat,
                book = book.trim().ifEmpty { "生活" }, pinned = pinned,
                lunar = lunar && repeat == Repeat.YEARLY, remind = remind, remindMinute = remindMinute, theme = theme, bg = bg,
                style = style, accent = accent, cardImg = if (style == STYLE_PHOTO) cardImg else null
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
      Column(Modifier.padding(pad).fillMaxSize()) {
        // 实时预览：改样式、颜色、背景马上能看到效果
        var showPreview by remember { mutableStateOf(true) }
        if (showPreview) {
            Backdrop(current(), Modifier.fillMaxWidth().height(250.dp)) {
                BigCard(
                    current(), 0,
                    Modifier.align(Alignment.Center).fillMaxWidth(0.74f)
                ) { }
            }
        }
        Text(
            if (showPreview) "收起预览 ▲" else "展开预览 ▼", color = Gray, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clickable { showPreview = !showPreview }.padding(vertical = 6.dp)
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("名称，比如：考研、妈妈生日、在一起") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Section("日期") {
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    val l = Lunar.fromSolar(date)
                    if (lunar && l != null) {
                        Text("农历 ${l.text()}  ·  公历 ${date.monthValue}月${date.dayOfMonth}日", fontSize = 15.sp)
                    } else {
                        Text("${date.cn()}  ·  农历${date.lunarText()}", fontSize = 15.sp)
                    }
                }
                Text("点上面选日期，可以切换公历 / 农历（过生日一般选农历）", fontSize = 12.sp, color = Gray)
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
            Section("提醒（纪念日会提醒下一个周年 / 100 天这类里程碑）") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    REMIND_OPTIONS.forEach { (v, label) ->
                        FilterChip(selected = remind == v, onClick = { remind = v }, label = { Text(label) })
                    }
                }
                if (remind >= 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(480 to "08:00", 540 to "09:00", 720 to "12:00", 1200 to "20:00").forEach { (v, label) ->
                            FilterChip(selected = remindMinute == v, onClick = { remindMinute = v }, label = { Text(label) })
                        }
                    }
                    if (!Reminders.canExact(ctx)) {
                        Text(
                            "未开启「闹钟和提醒」精确权限，提醒可能延迟。点这里去开启（vivo 还建议在设置里允许拾光自启动）",
                            fontSize = 12.sp, color = Color(0xFFD0742A),
                            modifier = Modifier.clickable {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                            .setData(android.net.Uri.parse("package:" + ctx.packageName))
                                    )
                                }
                            }
                        )
                    }
                }
            }
            Section("日历卡片样式") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CARD_STYLES.forEachIndexed { i, name ->
                        FilterChip(selected = style == i, onClick = { style = i }, label = { Text(name) })
                    }
                }
                if (style == STYLE_PHOTO) {
                    val cp by rememberBg(cardImg)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFEEEEEE))
                                .clickable { pickCard.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            contentAlignment = Alignment.Center
                        ) {
                            val p = cp
                            if (p != null) Image(p, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                            else Text("＋", fontSize = 24.sp, color = Gray)
                        }
                        Text(if (cardImg == null) "从相册选一张图铺满卡面" else "点图片可以换一张", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
            Section("卡片颜色") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ACCENTS.forEachIndexed { i, (name, c) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { accent = i }.padding(2.dp)) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape)
                                    .background(
                                        if (c == 0L) androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(BLUE), Color(ORANGE)))
                                        else androidx.compose.ui.graphics.SolidColor(Color(c))
                                    )
                                    .border(if (accent == i) 3.dp else 0.dp, if (accent == i) Color(0xFF222222) else Color.Transparent, CircleShape)
                            )
                            Text(name, fontSize = 11.sp, color = if (accent == i) Ink else Gray)
                        }
                    }
                }
            }
            Section("页面背景（卡片后面）") {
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
                        Text(if (bg == null) "从相册选一张图当页面背景" else "已用相册图片", fontSize = 15.sp)
                        Text("没选图片时用下面的主题", fontSize = 12.sp, color = Gray)
                    }
                    if (bg != null) TextButton(onClick = { bg = null }) { Text("移除") }
                }
            }
            Section("页面主题") {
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
    }

    if (showPicker) {
        CalendarDateDialog(
            initial = date,
            initialLunar = lunar,
            onDismiss = { showPicker = false },
            onConfirm = { d, byLunar, yearlyLunar ->
                date = d
                if (byLunar && yearlyLunar) { lunar = true; repeat = Repeat.YEARLY }
                else if (!byLunar) lunar = false
                else lunar = false
                showPicker = false
            }
        )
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
