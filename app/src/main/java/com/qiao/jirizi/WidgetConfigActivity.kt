package com.qiao.jirizi

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 小部件拖到桌面时弹出：选这个小部件显示哪个日子 */
class WidgetConfigActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val events = Store.load(this).sortedForDisplay()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(BLUE))) {
                ConfigScreen(events) { choose(it) }
            }
        }
    }

    private fun choose(e: Event?) {
        if (e != null) WidgetPrefs.set(this, widgetId, e.id) else WidgetPrefs.remove(this, widgetId)
        DaysWidget.render(this, AppWidgetManager.getInstance(this), widgetId)
        DaysWidget.scheduleMidnight(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigScreen(events: List<Event>, onPick: (Event?) -> Unit) {
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("这个小部件显示哪个日子？") }) }) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OutlinedButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("跟随首页置顶的日子")
                }
            }
            if (events.isEmpty()) item {
                Text(
                    "还没有日子，先打开 App 添加一个吧", color = Color.Gray,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 40.dp)
                )
            }
            items(events, key = { it.id }) { e -> EventRow(e) { onPick(e) } }
        }
    }
}
