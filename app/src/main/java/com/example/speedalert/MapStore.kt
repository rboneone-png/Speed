package com.example.speedalert

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** 管理本地道路圖資檔：下載、驗證、載入。 */
object MapStore {
    const val URL = "https://github.com/rboneone-png/Speed/releases/download/mapdata/roads.bin"
    @Volatile private var db: RoadDb? = null

    fun file(ctx: Context) = File(ctx.filesDir, "roads.bin")

    @Synchronized
    fun get(ctx: Context): RoadDb? {
        db?.let { return it }
        val f = file(ctx)
        if (!f.exists()) return null
        return try { RoadDb(f).also { db = it } } catch (e: Exception) { null }
    }

    @Synchronized
    private fun reset() { db?.close(); db = null }

    fun info(ctx: Context): String {
        val d = get(ctx) ?: return "尚未下載圖資（目前使用連網查詢）"
        val s = d.date.toString()
        val mb = file(ctx).length() / 1024.0 / 1024.0
        return "圖資版本 %s-%s-%s（%.1f MB）".format(s.substring(0, 4), s.substring(4, 6), s.substring(6, 8), mb)
    }

    /** 同步下載，需在背景執行緒呼叫。失敗時丟出例外，舊圖資保持不變。 */
    fun download(ctx: Context, onProgress: (Int) -> Unit) {
        val part = File(ctx.filesDir, "roads.bin.part")
        val conn = URL(URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 30000
        try {
            if (conn.responseCode != 200) throw java.io.IOException("伺服器回應 ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(65536)
                    var done = 0L; var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != last) { last = pct; onProgress(pct) }
                        }
                    }
                }
            }
            RoadDb(part).close() // 驗證格式
            synchronized(this) {
                reset()
                val dst = file(ctx)
                dst.delete()
                if (!part.renameTo(dst)) throw java.io.IOException("無法儲存圖資")
            }
        } catch (e: Exception) {
            part.delete(); throw e
        } finally {
            conn.disconnect()
        }
    }
}
