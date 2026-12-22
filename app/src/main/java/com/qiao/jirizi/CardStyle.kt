package com.qiao.jirizi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** 日历卡片的样式 */
val CARD_STYLES = listOf("经典", "毛玻璃", "深色", "撕页日历", "照片卡", "极简")
const val STYLE_CLASSIC = 0
const val STYLE_GLASS = 1
const val STYLE_DARK = 2
const val STYLE_PAPER = 3
const val STYLE_PHOTO = 4
const val STYLE_MINIMAL = 5

/** 卡片抬头颜色；第 0 个 = 自动（未来蓝、过去橙） */
val ACCENTS: List<Pair<String, Long>> = listOf(
    "自动" to 0L,
    "樱粉" to 0xFFE0607EL,
    "薄荷" to 0xFF3FAF80L,
    "薰衣草" to 0xFF8A6FD6L,
    "中国红" to 0xFFD94A3AL,
    "琥珀" to 0xFFD9A040L,
    "墨黑" to 0xFF33363DL,
)

fun Event.headerColor(today: LocalDate = LocalDate.now()): Color {
    val c = ACCENTS.getOrNull(accent)?.second ?: 0L
    return if (c == 0L) Color(if (isFuture(today)) BLUE else ORANGE) else Color(c)
}

/** 一张卡片各部分的颜色；onDark = 卡片下面的背景是深色（星空主题或相册图） */
data class CardLook(
    val face: Color,
    val ink: Color,
    val footerBg: Color,
    val footerInk: Color,
    val header: Color,
    val shadow: Boolean = true,
    val serif: Boolean = false,
    val border: Color? = null,
)

fun Event.look(onDark: Boolean, today: LocalDate = LocalDate.now()): CardLook {
    val h = headerColor(today)
    return when (style) {
        STYLE_GLASS -> if (onDark)
            CardLook(Color(0x38FFFFFF), Color.White, Color(0x26000000), Color(0xDDFFFFFF), h.copy(alpha = 0.85f), shadow = false, border = Color(0x66FFFFFF))
        else
            CardLook(Color(0xB3FFFFFF), Color(0xFF333333), Color(0x14000000), Color(0xFF777777), h.copy(alpha = 0.9f), shadow = false, border = Color(0xCCFFFFFF))
        STYLE_DARK -> CardLook(Color(0xFF23262D), Color.White, Color(0xFF1A1C21), Color(0xFFA8ABB3), h)
        STYLE_PAPER -> CardLook(Color(0xFFFFFAF0), Color(0xFF3B2F27), Color(0xFFFFFAF0), Color(0xFF9A8B7E), h, serif = true)
        STYLE_PHOTO -> CardLook(if (cardImg == null) h else Color(0xFF555555), Color.White, Color(0x66000000), Color(0xEEFFFFFF), h.copy(alpha = 0.88f))
        STYLE_MINIMAL -> if (onDark)
            CardLook(Color.Transparent, Color.White, Color.Transparent, Color(0xDDFFFFFF), Color.Transparent, shadow = false)
        else
            CardLook(Color.Transparent, Color(0xFF333333), Color.Transparent, Color(0xFF777777), Color.Transparent, shadow = false)
        else -> CardLook(if (bg != null) Color(0xF2FFFFFF) else Color.White, Color(0xFF333333), Color(0xFFF4F4F4), Color(0xFF999999), h)
    }
}

/** 页面背景是不是深色（决定卡片外文字和毛玻璃/极简样式的颜色） */
fun Event.backdropDark(): Boolean = bg != null || themeOf(theme).dark

/** 数字的字号：字符越多越小，保证一行放下 */
fun numberSize(segs: List<Seg>, mode: Int): Int {
    val chars = segs.sumOf { it.first.length } + (if (segs.size == 1 && mode == 0) 0 else segs.sumOf { it.second.length })
    return when { chars <= 4 -> 80; chars <= 6 -> 62; chars <= 8 -> 50; chars <= 10 -> 42; else -> 34 }
}

fun Event.footerText(today: LocalDate = LocalDate.now()): String {
    val label = if (isFuture(today)) "目标日" else "起始日"
    val t = target(today)
    val extra = when {
        lunar && repeat == Repeat.YEARLY -> " · 农历${t.lunarText()}"
        repeat != Repeat.NONE -> " · ${repeat.label}"
        else -> ""
    }
    return "$label: ${t.cn()}$extra"
}

@Composable
fun BigCard(e: Event, mode: Int, modifier: Modifier = Modifier, onDark: Boolean = e.backdropDark(), onClick: () -> Unit) {
    val today = LocalDate.now()
    val lk = e.look(onDark, today)
    val segs = e.segments(mode, today)
    val big = numberSize(segs, mode)
    val shape = RoundedCornerShape(if (e.style == STYLE_PAPER) 10.dp else 16.dp)
    val photo by rememberBg(if (e.style == STYLE_PHOTO) e.cardImg else null)
    val minimal = e.style == STYLE_MINIMAL
    val family = if (lk.serif) FontFamily.Serif else FontFamily.Default
    val numShadow = if (e.style == STYLE_PHOTO || (minimal && onDark)) Shadow(Color(0x66000000), Offset(0f, 3f), 8f) else null

    var m = modifier
    if (lk.shadow) m = m.shadow(10.dp, shape)
    m = m.clip(shape)
    if (lk.border != null) m = m.border(1.dp, lk.border, shape)
    m = m.background(lk.face)

    Box(m.clickable { onClick() }) {
        val p = photo
        if (p != null) {
            Image(p, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x77000000)))))
        }
        Column {
            if (minimal) {
                Text(
                    e.headline(today), color = lk.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            } else {
                Box(Modifier.fillMaxWidth().background(lk.header)) {
                    if (e.style == STYLE_PAPER) {
                        // 撕页日历顶上的两个装订孔
                        Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            repeat(2) { Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0x55000000))) }
                        }
                    }
                    Text(
                        e.headline(today), color = Color.White, fontSize = 19.sp, fontFamily = family,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 10.dp)
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (minimal) 10.dp else 26.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom
            ) {
                segs.forEach { (n, u) ->
                    Text(
                        n, color = lk.ink, maxLines = 1, softWrap = false,
                        style = TextStyle(
                            fontSize = (if (minimal) big + 16 else big).sp, fontWeight = FontWeight.Black,
                            fontFamily = family, lineHeight = (big + 20).sp, shadow = numShadow
                        )
                    )
                    if (!(segs.size == 1 && mode == 0)) {
                        Text(u, color = lk.ink, fontSize = (big * 0.36f).sp, maxLines = 1, softWrap = false, fontFamily = family,
                            modifier = Modifier.padding(start = 2.dp, end = 4.dp, bottom = (big * 0.16f).dp))
                    }
                }
            }
            if (e.style == STYLE_PAPER) {
                // 撕页的虚线
                Text(
                    "- - - - - - - - - - - - - - - - - - - - - - - - -", color = Color(0x33000000), fontSize = 10.sp,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                e.footerText(today), color = lk.footerInk, fontSize = 12.sp, fontFamily = family,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().background(lk.footerBg).padding(vertical = 10.dp, horizontal = 6.dp)
            )
        }
    }
}
