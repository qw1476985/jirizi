package com.qiao.jirizi

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 备份：所有日子 + 用到的图片（base64）写进一个 JSON 文件；导入时按 id 合并，已有的不覆盖 */
object Backup {
    private const val FORMAT = "shiguang-backup"

    fun export(ctx: Context, uri: Uri, events: List<Event>): Int {
        val arr = JSONArray()
        events.forEach { e ->
            val o = Store.toJson(e)
            e.bg?.let { p -> readB64(p)?.let { o.put("bgData", it) } }
            e.cardImg?.let { p -> readB64(p)?.let { o.put("cardImgData", it) } }
            arr.put(o)
        }
        val root = JSONObject().apply {
            put("format", FORMAT); put("version", 1)
            put("exportedAt", System.currentTimeMillis()); put("events", arr)
        }
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(root.toString().toByteArray()) }
            ?: error("无法写入文件")
        return events.size
    }

    /** 返回导入后的完整列表和新增条数 */
    fun restore(ctx: Context, uri: Uri, current: List<Event>): Pair<List<Event>, Int> {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("无法读取文件")
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "这不是拾光的备份文件" }
        val arr = root.getJSONArray("events")
        val have = current.map { it.id }.toMutableSet()
        val out = current.toMutableList()
        var added = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            var e = runCatching { Store.fromJson(o) }.getOrNull() ?: continue
            if (e.id in have) continue
            e = e.copy(
                pinned = false,
                bg = o.optString("bgData").takeIf { it.isNotEmpty() }?.let { writeB64(ctx, it) },
                cardImg = o.optString("cardImgData").takeIf { it.isNotEmpty() }?.let { writeB64(ctx, it) },
            )
            out += e; have += e.id; added++
        }
        return out to added
    }

    private fun readB64(path: String): String? = runCatching {
        Base64.encodeToString(File(path).readBytes(), Base64.NO_WRAP)
    }.getOrNull()

    private fun writeB64(ctx: Context, data: String): String? = runCatching {
        val dir = File(ctx.filesDir, "bg").apply { mkdirs() }
        val f = File(dir, "bg_${System.nanoTime()}.jpg")
        f.writeBytes(Base64.decode(data, Base64.DEFAULT))
        f.absolutePath
    }.getOrNull()
}
