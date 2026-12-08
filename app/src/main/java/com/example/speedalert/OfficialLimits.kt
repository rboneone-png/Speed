package com.example.speedalert

import android.content.Context
import kotlin.math.cos
import kotlin.math.hypot

/** 公路總局省道速限牌面資料（assets/provincial_limits.csv：緯度,經度,限速）。 */
class OfficialLimits(ctx: Context) {
    private class Sign(val lat: Double, val lon: Double, val limit: Int)
    private val grid = HashMap<Long, MutableList<Sign>>()

    private fun key(la: Int, lo: Int) = la.toLong() * 100000 + lo
    // 網格約 0.01 度（≈1 公里）
    private fun cell(v: Double) = Math.floor(v * 100).toInt()

    init {
        ctx.assets.open("provincial_limits.csv").bufferedReader().useLines { lines ->
            lines.forEach { l ->
                val p = l.split(",")
                if (p.size == 3) {
                    val s = Sign(p[0].toDouble(), p[1].toDouble(), p[2].toInt())
                    grid.getOrPut(key(cell(s.lat), cell(s.lon))) { mutableListOf() }.add(s)
                }
            }
        }
    }

    /** 回傳 [maxMeters] 內最近牌面的限速，沒有則 null。 */
    fun nearest(lat: Double, lon: Double, maxMeters: Double = 120.0): Int? {
        val cy = cell(lat); val cx = cell(lon)
        var best: Sign? = null; var bd = maxMeters
        for (dy in -1..1) for (dx in -1..1) {
            grid[key(cy + dy, cx + dx)]?.forEach { s ->
                val dn = (s.lat - lat) * 111_000
                val de = (s.lon - lon) * 111_000 * cos(Math.toRadians(lat))
                val d = hypot(dn, de)
                if (d < bd) { bd = d; best = s }
            }
        }
        return best?.limit
    }
}
