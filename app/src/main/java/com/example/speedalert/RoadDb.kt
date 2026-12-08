package com.example.speedalert

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 讀取 tools/build_roaddata.py 產生的瓦片式道路檔 (roads.bin)。
 * 只在需要時讀取並解壓附近瓦片，不必把整個檔案載入記憶體。不依賴 Android API，可在 JVM 單元測試。
 */
class RoadDb(file: File) : AutoCloseable {
    class Way(
        val limit: Int, val cls: Int, val flags: Int,
        val name: String, val ref: String, val lat: IntArray, val lon: IntArray
    )

    companion object {
        const val TILE = 0.05
        const val SCALE = 100000.0
        val CLASSES = listOf(
            "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link",
            "secondary", "secondary_link", "tertiary", "tertiary_link", "unclassified",
            "residential", "living_street"
        )
        fun tileKey(lat: Double, lon: Double): Int =
            floor(lat / TILE).toInt() * 100000 + floor(lon / TILE).toInt()
    }

    private val raf = RandomAccessFile(file, "r")
    private val dir = HashMap<Int, IntArray>()
    /** 圖資日期，格式 yyyymmdd。 */
    val date: Int

    private val cache = object : LinkedHashMap<Int, List<Way>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, List<Way>>) = size > 16
    }

    init {
        try {
            val head = ByteArray(12)
            raf.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "SPD2") throw IOException("圖資格式不符")
            val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            date = bb.getInt(4)
            val n = bb.getInt(8)
            if (n < 0 || n > 1_000_000) throw IOException("圖資格式不符")
            val d = ByteArray(n * 12)
            raf.readFully(d)
            val db = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until n) dir[db.getInt(i * 12)] = intArrayOf(db.getInt(i * 12 + 4), db.getInt(i * 12 + 8))
        } catch (e: Exception) {
            raf.close(); throw e
        }
    }

    @Synchronized
    private fun tile(key: Int): List<Way> {
        cache[key]?.let { return it }
        val e = dir[key] ?: return emptyList()
        val comp = ByteArray(e[1])
        raf.seek(e[0].toLong()); raf.readFully(comp)
        val inf = Inflater(); inf.setInput(comp)
        val out = ByteArrayOutputStream(comp.size * 4)
        val buf = ByteArray(16384)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inf.end()
        return parse(out.toByteArray()).also { cache[key] = it }
    }

    private class Reader(val b: ByteArray) {
        var p = 0
        fun u8() = b[p++].toInt() and 0xFF
        fun varint(): Long {
            var r = 0L; var s = 0
            while (true) {
                val x = u8()
                r = r or ((x and 0x7F).toLong() shl s)
                if (x and 0x80 == 0) return r
                s += 7
            }
        }
        fun zz(): Int { val v = varint(); return ((v ushr 1) xor -(v and 1L)).toInt() }
    }

    private fun parse(b: ByteArray): List<Way> {
        val r = Reader(b)
        val strings = ArrayList<String>()
        repeat(r.varint().toInt()) {
            val len = r.varint().toInt()
            strings.add(String(b, r.p, len, Charsets.UTF_8)); r.p += len
        }
        val ways = ArrayList<Way>()
        repeat(r.varint().toInt()) {
            val limit = r.u8(); val cls = r.u8(); val flags = r.u8()
            val ni = r.varint().toInt(); val ri = r.varint().toInt()
            val n = r.varint().toInt()
            val la = IntArray(n); val lo = IntArray(n)
            var pa = 0; var po = 0
            for (i in 0 until n) { pa += r.zz(); po += r.zz(); la[i] = pa; lo[i] = po }
            ways.add(Way(limit, cls, flags,
                if (ni > 0) strings[ni - 1] else "", if (ri > 0) strings[ri - 1] else "", la, lo))
        }
        return ways
    }

    private fun distToWay(w: Way, lat: Double, lon: Double): Double {
        val k = 111_320.0
        val kx = k * cos(Math.toRadians(lat))
        var best = Double.MAX_VALUE
        for (i in 0 until w.lat.size - 1) {
            val ax = (w.lon[i] / SCALE - lon) * kx; val ay = (w.lat[i] / SCALE - lat) * k
            val bx = (w.lon[i + 1] / SCALE - lon) * kx; val by = (w.lat[i + 1] / SCALE - lat) * k
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / len2))
            best = min(best, hypot(ax + t * dx, ay + t * dy))
        }
        return best
    }

    /**
     * 回傳附近道路的標籤（由近到遠）。只保留距離在 [radiusM] 內，
     * 且不比最近一條遠超過 [marginM] 的道路，避免誤採相交的橫向道路。
     */
    @Synchronized
    fun query(lat: Double, lon: Double, radiusM: Double = 25.0, marginM: Double = 8.0): List<Map<String, String>> {
        val keys = HashSet<Int>()
        for (dy in listOf(-0.002, 0.002)) for (dx in listOf(-0.002, 0.002)) keys.add(tileKey(lat + dy, lon + dx))
        keys.add(tileKey(lat, lon))
        val found = ArrayList<Pair<Double, Way>>()
        for (k in keys) for (w in tile(k)) {
            val d = distToWay(w, lat, lon)
            if (d <= radiusM) found.add(d to w)
        }
        if (found.isEmpty()) return emptyList()
        found.sortBy { it.first }
        val nearest = found[0].first
        return found.filter { it.first <= nearest + marginM }.map { (_, w) ->
            val t = HashMap<String, String>()
            t["highway"] = CLASSES.getOrElse(w.cls) { "" }
            if (w.name.isNotEmpty()) t["name"] = w.name
            if (w.ref.isNotEmpty()) t["ref"] = w.ref
            if (w.limit > 0) t["maxspeed"] = w.limit.toString()
            if (w.flags and 1 != 0) t["bridge"] = "yes"
            t
        }
    }

    override fun close() { raf.close() }
}
