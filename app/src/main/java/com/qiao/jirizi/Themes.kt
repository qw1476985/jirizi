package com.qiao.jirizi

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

enum class Decor { GRID, WOOD, HEARTS, STARS, CLOUDS, NONE }

data class CardTheme(val name: String, val colors: List<Color>, val decor: Decor, val dark: Boolean = false) {
    val brush: Brush get() = Brush.verticalGradient(colors)
}

val THEMES = listOf(
    CardTheme("方格纸", listOf(Color(0xFFF8F9FB), Color(0xFFF1F3F6)), Decor.GRID),
    CardTheme("木纹", listOf(Color(0xFFEBCB9B), Color(0xFFC99A62)), Decor.WOOD),
    CardTheme("心动", listOf(Color(0xFFFFE6EE), Color(0xFFFFBFD2)), Decor.HEARTS),
    CardTheme("星空", listOf(Color(0xFF0E1A3A), Color(0xFF2C3D70)), Decor.STARS, dark = true),
    CardTheme("天空", listOf(Color(0xFF8EC9F5), Color(0xFFE6F4FF)), Decor.CLOUDS),
    CardTheme("薄荷", listOf(Color(0xFFDDF6EA), Color(0xFFB4E5CF)), Decor.NONE),
)

fun themeOf(i: Int) = THEMES.getOrElse(i) { THEMES[0] }

/** 主题背景 + 装饰（格子、木纹、爱心、星星、云朵） */
fun Modifier.themed(t: CardTheme): Modifier = this.drawBehind {
    drawRect(t.brush)
    when (t.decor) {
        Decor.GRID -> grid()
        Decor.WOOD -> wood()
        Decor.HEARTS -> hearts()
        Decor.STARS -> stars()
        Decor.CLOUDS -> clouds()
        Decor.NONE -> {}
    }
}

private fun DrawScope.grid() {
    val step = 22f
    val c = Color(0x11000000)
    var x = 0f
    while (x < size.width) { drawLine(c, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
    var y = 0f
    while (y < size.height) { drawLine(c, Offset(0f, y), Offset(size.width, y), 1f); y += step }
}

private fun DrawScope.wood() {
    val r = Random(7)
    var y = 0f
    while (y < size.height) {
        val c = Color(0x22000000 + (r.nextInt(0x10) shl 24))
        drawLine(c, Offset(0f, y), Offset(size.width, y + r.nextFloat() * 6f), 1.5f + r.nextFloat() * 2f)
        y += 9f + r.nextFloat() * 14f
    }
}

private fun DrawScope.heart(cx: Float, cy: Float, s: Float, c: Color) {
    val p = Path().apply {
        moveTo(cx, cy + s * 0.35f)
        cubicTo(cx - s, cy - s * 0.35f, cx - s * 0.45f, cy - s, cx, cy - s * 0.45f)
        cubicTo(cx + s * 0.45f, cy - s, cx + s, cy - s * 0.35f, cx, cy + s * 0.35f)
        close()
    }
    drawPath(p, c)
}

private fun DrawScope.hearts() {
    val r = Random(3)
    repeat(26) {
        heart(r.nextFloat() * size.width, r.nextFloat() * size.height, 14f + r.nextFloat() * 26f, Color(0x55FFFFFF))
    }
}

private fun DrawScope.stars() {
    val r = Random(11)
    repeat(120) {
        val a = 0.3f + r.nextFloat() * 0.7f
        drawCircle(Color.White.copy(alpha = a), radius = 0.8f + r.nextFloat() * 2.2f,
            center = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height))
    }
}

private fun DrawScope.clouds() {
    val r = Random(5)
    repeat(7) {
        val cx = r.nextFloat() * size.width
        val cy = r.nextFloat() * size.height
        val s = 40f + r.nextFloat() * 70f
        val c = Color(0x88FFFFFF)
        drawCircle(c, s, Offset(cx, cy))
        drawCircle(c, s * 0.75f, Offset(cx - s * 0.9f, cy + s * 0.2f))
        drawCircle(c, s * 0.8f, Offset(cx + s * 0.95f, cy + s * 0.15f))
    }
}
