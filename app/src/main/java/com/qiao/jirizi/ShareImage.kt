package com.qiao.jirizi

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/** 把日子画成一张 1080×1440 的分享图（用 android.graphics 直接画，和界面上的卡片同一套配色） */
object ShareImage {
    private const val W = 1080
    private const val H = 1440

    fun render(ctx: Context, e: Event, mode: Int, today: LocalDate = LocalDate.now()): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawBackdrop(c, e)

        val dark = e.backdropDark()
        val lk = e.look(dark, today)
        val minimal = e.style == STYLE_MINIMAL
        val serif = lk.serif
        val headerH = if (minimal) 110f else 150f
        val numH = 400f
        val footH = 110f
        val card = RectF(130f, 300f, W - 130f, 300f + headerH + numH + footH)
        val radius = if (e.style == STYLE_PAPER) 28f else 44f
        val clip = Path().apply { addRoundRect(card, radius, radius, Path.Direction.CW) }

        // 卡面 + 阴影
        if (lk.shadow) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = lk.face.toArgb().let { if (android.graphics.Color.alpha(it) < 200) 0x55FFFFFF else it }
                setShadowLayer(40f, 0f, 14f, 0x44000000)
            }
            c.drawRoundRect(card, radius, radius, sp)
        }
        c.save()
        c.clipPath(clip)
        c.drawRect(card, Paint().apply { color = lk.face.toArgb() })
        if (e.style == STYLE_PHOTO && e.cardImg != null) {
            BgImage.decode(e.cardImg, 1200)?.let { img ->
                drawCrop(c, img, card)
                c.drawRect(card, Paint().apply {
                    shader = LinearGradient(0f, card.top, 0f, card.bottom, 0x33000000, 0x77000000, Shader.TileMode.CLAMP)
                })
            }
        }

        // 抬头
        val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = if (serif) Typeface.SERIF else Typeface.DEFAULT
        }
        if (minimal) {
            head.color = lk.ink.toArgb(); head.textSize = 64f; head.typeface = Typeface.create(head.typeface, Typeface.BOLD)
        } else {
            c.drawRect(card.left, card.top, card.right, card.top + headerH, Paint().apply { color = lk.header.toArgb() })
            head.color = android.graphics.Color.WHITE; head.textSize = 60f
            if (e.style == STYLE_PAPER) {
                val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
                c.drawCircle(card.left + 80f, card.top + 24f, 13f, hole)
                c.drawCircle(card.right - 80f, card.top + 24f, 13f, hole)
            }
        }
        val title = TextUtils.ellipsize(e.headline(today), head, card.width() - 60f, TextUtils.TruncateAt.END).toString()
        c.drawText(title, card.centerX(), card.top + headerH / 2 + head.textSize * 0.36f, head)

        // 数字：数字大、单位小，整体放得下
        val segs = e.segments(mode, today)
        val showUnit = !(segs.size == 1 && mode == 0)
        val np = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lk.ink.toArgb()
            typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.DEFAULT, Typeface.BOLD)
            if (e.style == STYLE_PHOTO || (minimal && dark)) setShadowLayer(16f, 0f, 6f, 0x66000000)
        }
        val up = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lk.ink.toArgb(); typeface = if (serif) Typeface.SERIF else Typeface.DEFAULT
        }
        var size = if (minimal) 320f else 280f
        fun width(): Float {
            np.textSize = size; up.textSize = size * 0.36f
            return segs.sumOf { (n, u) -> (np.measureText(n) + if (showUnit) up.measureText(u) + size * 0.06f else 0f).toDouble() }.toFloat()
        }
        while (width() > card.width() - 80f && size > 60f) size -= 8f
        var x = card.centerX() - width() / 2
        val base = card.top + headerH + numH / 2 + size * 0.36f
        segs.forEach { (n, u) ->
            c.drawText(n, x, base, np); x += np.measureText(n)
            if (showUnit) { x += size * 0.02f; c.drawText(u, x, base, up); x += up.measureText(u) + size * 0.04f }
        }

        // 底栏
        val fTop = card.bottom - footH
        c.drawRect(card.left, fTop, card.right, card.bottom, Paint().apply { color = lk.footerBg.toArgb() })
        if (e.style == STYLE_PAPER) {
            val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000; strokeWidth = 3f }
            var dx = card.left + 20f
            while (dx < card.right - 20f) { c.drawLine(dx, fTop, dx + 14f, fTop, dash); dx += 28f }
        }
        val fp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lk.footerInk.toArgb(); textSize = 36f; textAlign = Paint.Align.CENTER
            typeface = if (serif) Typeface.SERIF else Typeface.DEFAULT
        }
        val foot = TextUtils.ellipsize(e.footerText(today), fp, card.width() - 40f, TextUtils.TruncateAt.END).toString()
        c.drawText(foot, card.centerX(), fTop + footH / 2 + 13f, fp)
        c.restore()
        if (lk.border != null) c.drawRoundRect(card, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f; color = lk.border.toArgb()
        })

        // 卡片下面：里程碑 / 第几天
        val outInk = if (dark) android.graphics.Color.WHITE else 0xFF444444.toInt()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = outInk; textSize = 46f; textAlign = Paint.Align.CENTER }
        val line = e.nextMilestone(today)?.let { ms ->
            val left = ChronoUnit.DAYS.between(today, ms.date)
            if (left == 0L) "今天是 ${ms.label}" else "距离 ${ms.label} 还有 $left 天"
        } ?: if (!e.isFuture(today)) "今天是第 ${ChronoUnit.DAYS.between(e.target(today), today) + 1} 天" else null
        if (line != null) c.drawText(line, W / 2f, card.bottom + 110f, tp)

        // 水印
        val wm = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = outInk; alpha = 150; textSize = 32f; textAlign = Paint.Align.CENTER
        }
        c.drawText("拾光 · 把重要的日子，一一拾起", W / 2f, H - 70f, wm)
        return bmp
    }

    private fun drawBackdrop(c: Canvas, e: Event) {
        val img = e.bg?.let { BgImage.decode(it, 1600) }
        if (img != null) {
            drawCrop(c, img, RectF(0f, 0f, W.toFloat(), H.toFloat()))
            c.drawColor(0x26000000)
            return
        }
        val t = themeOf(e.theme)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), t.colors.first().toArgb(), t.colors.last().toArgb(), Shader.TileMode.CLAMP)
        })
        val r = Random(11)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (t.decor) {
            Decor.STARS -> repeat(160) {
                p.color = android.graphics.Color.argb((80 + r.nextInt(175)), 255, 255, 255)
                c.drawCircle(r.nextFloat() * W, r.nextFloat() * H, 1.5f + r.nextFloat() * 4f, p)
            }
            Decor.GRID -> {
                p.color = 0x11000000; p.strokeWidth = 2f
                var x = 0f; while (x < W) { c.drawLine(x, 0f, x, H.toFloat(), p); x += 48f }
                var y = 0f; while (y < H) { c.drawLine(0f, y, W.toFloat(), y, p); y += 48f }
            }
            Decor.HEARTS, Decor.CLOUDS -> repeat(18) {
                p.color = 0x44FFFFFF
                c.drawCircle(r.nextFloat() * W, r.nextFloat() * H, 30f + r.nextFloat() * 70f, p)
            }
            else -> {}
        }
    }

    private fun drawCrop(c: Canvas, img: Bitmap, dst: RectF) {
        val s = maxOf(dst.width() / img.width, dst.height() / img.height)
        val w = (dst.width() / s).toInt(); val h = (dst.height() / s).toInt()
        val l = (img.width - w) / 2; val t = (img.height - h) / 2
        c.drawBitmap(img, Rect(l, t, l + w, t + h), dst, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** 生成图片文件（耗时，放后台线程） */
    fun makeFile(ctx: Context, e: Event, mode: Int): android.net.Uri {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "shiguang_${System.currentTimeMillis()}.png")
        f.outputStream().use { render(ctx, e, mode).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    /** 调起系统分享（可以发微信、QQ，或保存到相册） */
    fun send(ctx: Context, uri: android.net.Uri, title: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "分享「$title」"))
    }
}
