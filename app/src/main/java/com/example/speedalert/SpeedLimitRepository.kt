package com.example.speedalert

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** 以 OpenStreetMap Overpass API 查詢目前位置道路的 maxspeed。 */
class SpeedLimitRepository(private val official: OfficialLimits) {
    data class Result(val limit: Int?, val estimated: Boolean, val official: Boolean = false)

    private var lastLat = 0.0
    private var lastLon = 0.0
    private var cached: Result? = null

    fun query(lat: Double, lon: Double): Result? {
        official.nearest(lat, lon)?.let { return Result(it, false, true) }
        // 移動未達約 ~40 公尺就沿用快取，減少請求
        cached?.let {
            if (abs(lat - lastLat) < 0.0004 && abs(lon - lastLon) < 0.0004) return it
        }
        val q = "[out:json][timeout:8];way(around:25,$lat,$lon)[highway];out tags;"
        return try {
            val conn = URL("https://overpass-api.de/api/interpreter?data=" +
                URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
            conn.connectTimeout = 6000; conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "SpeedAlertApp/0.1")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val els = JSONObject(body).getJSONArray("elements")
            var fallback: Int? = null
            var result: Result? = null
            for (i in 0 until els.length()) {
                val tags = els.getJSONObject(i).optJSONObject("tags") ?: continue
                val ms = parse(tags.optString("maxspeed"))
                if (ms != null) { result = Result(ms, false); break }
                if (fallback == null) fallback = defaultFor(tags.optString("highway"))
            }
            (result ?: Result(fallback, true)).also {
                cached = it; lastLat = lat; lastLon = lon
            }
        } catch (e: Exception) { cached }
    }

    private fun parse(s: String): Int? {
        if (s.isBlank()) return null
        val n = Regex("\\d+").find(s)?.value?.toIntOrNull() ?: return null
        return if (s.contains("mph")) (n * 1.609).toInt() else n
    }

    // OSM 無標註時的預設值，參考台灣《道路交通安全規則》第93條：
    // 國道 100（本 App 取保守值）、快速公路 80~90、市區一般道路 50、住宅巷道 30。
    // 僅為估計，實際以路牌為準。
    private fun defaultFor(h: String): Int? = when (h) {
        "motorway" -> 100
        "motorway_link" -> 60
        "trunk" -> 80
        "primary" -> 60
        "secondary" -> 50
        "tertiary", "unclassified" -> 50
        "residential" -> 40
        "living_street", "service" -> 30
        else -> null
    }
}
