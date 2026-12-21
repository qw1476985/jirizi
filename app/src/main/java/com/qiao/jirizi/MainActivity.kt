package com.qiao.jirizi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val Bg = Color(0xFFF5F6F8)
private val Ink = Color(0xFF333333)
private val Gray = Color(0xFF999999)

sealed class Screen {
    object Home : Screen()
    data class Detail(val id: Long) : Screen()
    data class Edit(val id: Long?) : Screen()
}

class MainActivity : ComponentActivity() {
    /** 从小部件点进来时要打开的事件 */
    private val openId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(primary = Color(BLUE), secondary = Color(ORANGE))
            ) { App(openId) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(i: android.content.Intent?) {
        val id = i?.getLongExtra(DaysWidget.EXTRA_EVENT_ID, -1L) ?: -1L
        if (id != -1L) openId.value = id
    }

    override fun onResume() {
        super.onResume()
        DaysWidget.updateAll(this)
    }
}

@Composable
fun App(openId: MutableState<Long?>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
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
            if (e == null) { screen = Screen.Home } else {
                BackHandler { screen = Screen.Home }
                DetailScreen(
                    e,
                    onBack = { screen = Screen.Home },
                    onEdit = { screen = Screen.Edit(e.id) },
                    onDelete = { events.removeAll { it.id == e.id }; persist(); screen = Screen.Home },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    events: List<Event>, book: String, onBook: (String) -> Unit,
    onOpen: (Event) -> Unit, onAdd: () -> Unit
) {
    val today = LocalDate.now()
    val books = listOf("全部") + events.map { it.book }.distinct()
    val shown = (if (book == "全部") events else events.filter { it.book == book })
    val top = shown.topEvent(today)
    val rest = shown.sortedForDisplay(today).filter { it.id != top?.id }
    var mode by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("记日子 · ${today.cn()}", fontSize = 17.sp) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Bg)
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, containerColor = Color(ORANGE), contentColor = Color.White) {
                Icon(Icons.Filled.Add, contentDescription = "添加")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(books) { b ->
                        FilterChip(selected = b == book, onClick = { onBook(b) }, label = { Text(b) })
                    }
                }
            }
            if (top == null) {
                item {
                    Text(
                        "这里还空着，点右下角 + 记下第一个重要的日子",
                        color = Gray, modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        BigCard(top, mode, Modifier.fillMaxWidth(0.82f)) { onOpen(top) }
                    }
                }
                item {
                    Text(
                        "轻触大卡片看详情 · 进详情后轻触数字切换 天/周/月/年",
                        color = Gray, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
            items(rest, key = { it.id }) { e -> EventRow(e) { onOpen(e) } }
        }
    }
}

@Composable
fun BigCard(e: Event, mode: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val today = LocalDate.now()
    val color = Color(if (e.isFuture(today)) BLUE else ORANGE)
    val (num, unit) = e.formatted(mode, today)
    Column(
        modifier
            .shadow(6.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .clickable { onClick() }
    ) {
        Text(
            e.headline(today), color = Color.White, fontSize = 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(color).padding(vertical = 12.dp, horizontal = 10.dp)
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 30.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom
        ) {
            Text(num, color = Ink, fontSize = if (num.length > 6) 44.sp else 76.sp, fontWeight = FontWeight.Bold)
            if (unit.isNotEmpty() && !(mode == 0 && unit == "天")) {
                Text(unit, color = Ink, fontSize = 26.sp, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
            }
        }
        val label = if (e.isFuture(today)) "目标日" else "起始日"
        val repeatTxt = if (e.repeat == Repeat.NONE) "" else " · ${e.repeat.label}"
        Text(
            "$label: ${e.target(today).cn()}$repeatTxt", color = Gray, fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(Color(0xFFF3F3F3)).padding(vertical = 10.dp)
        )
    }
}

@Composable
fun EventRow(e: Event, onClick: () -> Unit) {
    val today = LocalDate.now()
    val fut = e.isFuture(today)
    val main = Color(if (fut) BLUE else ORANGE)
    val dark = Color(if (fut) BLUE_DARK else ORANGE_DARK)
    Row(
        Modifier.fillMaxWidth().height(52.dp)
            .shadow(2.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            e.headline(today), color = Ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
        )
        Box(Modifier.fillMaxHeight().width(86.dp).background(main), contentAlignment = Alignment.Center) {
            Text(kotlin.math.abs(e.days(today)).toString(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxHeight().width(42.dp).background(dark), contentAlignment = Alignment.Center) {
            Text("天", color = Color.White, fontSize = 15.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(e: Event, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onPin: () -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(e.book) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = { TextButton(onClick = onEdit) { Text("编辑") } },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Bg)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            BigCard(e, mode, Modifier.fillMaxWidth()) { mode = (mode + 1) % 4 }
            Spacer(Modifier.height(10.dp))
            Text("轻触卡片切换：" + listOf("天数", "周数", "月数", "年数")[mode], color = Gray, fontSize = 13.sp)
            val today = LocalDate.now()
            val extra = when {
                e.repeat == Repeat.YEARLY && !e.date.isAfter(today) -> {
                    val y = java.time.Period.between(e.date, e.target(today)).years
                    "从 ${e.date.cn()} 起，第 ${java.time.temporal.ChronoUnit.DAYS.between(e.date, today) + 1} 天 · 下次是 $y 周年"
                }
                !e.isFuture(today) -> "今天是第 ${java.time.temporal.ChronoUnit.DAYS.between(e.target(today), today) + 1} 天"
                else -> ""
            }
            if (extra.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(extra, color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onPin,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(ORANGE))
                ) { Text(if (e.pinned) "取消置顶" else "置顶到首页") }
                OutlinedButton(onClick = { confirm = true }) { Text("删除") }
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

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditScreen(initial: Event?, books: List<String>, onCancel: () -> Unit, onSave: (Event) -> Unit) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now()) }
    var repeat by remember { mutableStateOf(initial?.repeat ?: Repeat.NONE) }
    var book by remember { mutableStateOf(initial?.book ?: "生活") }
    var pinned by remember { mutableStateOf(initial?.pinned ?: false) }
    var showPicker by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (initial == null) "新建日子" else "编辑日子") },
                navigationIcon = { IconButton(onClick = onCancel) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = {
                    TextButton(
                        enabled = title.isNotBlank(),
                        onClick = {
                            onSave(
                                Event(
                                    id = initial?.id ?: System.currentTimeMillis(),
                                    title = title.trim(), date = date, repeat = repeat,
                                    book = book.trim().ifEmpty { "生活" }, pinned = pinned
                                )
                            )
                        }
                    ) { Text("保存") }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Bg)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("事件名称，比如：考研、妈妈生日、在一起") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Column {
                Text("日期", color = Gray, fontSize = 13.sp)
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(date.cn(), fontSize = 16.sp)
                }
            }
            Column {
                Text("重复", color = Gray, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Repeat.values().forEach { r ->
                        FilterChip(selected = repeat == r, onClick = { repeat = r }, label = { Text(r.label) })
                    }
                }
            }
            Column {
                Text("倒数本", color = Gray, fontSize = 13.sp)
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
                Text("置顶到首页大卡片", modifier = Modifier.weight(1f), fontSize = 16.sp)
                Switch(checked = pinned, onCheckedChange = { pinned = it })
            }
        }
    }

    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86_400_000L,
            yearRange = 1900..2100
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
