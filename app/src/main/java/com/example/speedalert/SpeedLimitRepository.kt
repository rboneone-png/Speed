package com.example.speedalert

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/**
 * 限速查詢優先順序：
 * 省道牌面 > 臺北市表列路段 > OSM maxspeed > 國道路線代表值 > 臺北市法定 50 > 道路類型估計
 */
class SpeedLimitRepository(
    private val official: OfficialLimits,
    private val dbProvider: () -> RoadDb? = { null }
) {
    data class Result(val limit: Int?, val source: String)

    private var lastLat = 0.0
    private var lastLon = 0.0
    private var cached: Result? = null

    fun query(lat: Double, lon: Double): Result? {
        official.nearest(lat, lon)?.let { return Result(it, "公路總局省道速限") }
        // 有本地圖資時優先離線查詢；失敗才退回連網
        val db = try { dbProvider() } catch (e: Exception) { null }
        if (db != null) {
            try { return decide(db.query(lat, lon), lat, lon) } catch (e: Exception) { /* 退回連網 */ }
        }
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
            val ways = (0 until els.length()).mapNotNull { i ->
                els.getJSONObject(i).optJSONObject("tags")?.let { t ->
                    t.keys().asSequence().associateWith { k -> t.optString(k) }
                }
            }
            decide(ways, lat, lon).also { cached = it; lastLat = lat; lastLon = lon }
        } catch (e: Exception) { cached }
    }

    private fun decide(ways: List<Map<String, String>>, lat: Double, lon: Double): Result {
        for (t in ways) RoadRules.taipeiListed(t, lat, lon)?.let { return Result(it, "臺北市速限表") }
        for (t in ways) parse(t["maxspeed"] ?: "")?.let { return Result(it, "OpenStreetMap") }
        for (t in ways) RoadRules.nationalDefault(t)?.let { return Result(it, "國道路線代表值，依現場標誌") }
        for (t in ways) RoadRules.taipeiLegal(t, lat, lon)?.let { return Result(it, "臺北市法定速限") }
        for (t in ways) defaultFor(t["highway"] ?: "")?.let { return Result(it, "依道路類型估計") }
        return Result(null, "查無限速資料")
    }

    private fun parse(s: String): Int? {
        if (s.isBlank()) return null
        val n = Regex("\\d+").find(s)?.value?.toIntOrNull() ?: return null
        return if (s.contains("mph")) (n * 1.609).toInt() else n
    }

    // 參考《道路交通安全規則》第93條的粗略估計，實際以路牌為準。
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
