package com.example.speedalert

/**
 * 依 OSM 道路名稱/路線編號套用官方速限表：
 * - 臺北市市區道路行車速限別於法定速限（30/50 公里）之道路及路段
 * - 國道各主要路段速限（因 OSM 無里程資訊，只能取各路線的代表值）
 */
object RoadRules {
    // 臺北市大致範圍（含部分新北邊界，名稱比對為主）
    private fun inTaipei(lat: Double, lon: Double) =
        lat in 24.96..25.21 && lon in 121.45..121.67

    private val taipeiNamed: List<Pair<List<String>, Int>> = listOf(
        listOf("新生高架", "建國高架", "新生南路高架", "環河快速") to 70,
        listOf("市民大道高架", "市民高架", "洲美快速", "環東大道") to 80,
        listOf("基隆路高架", "水源快速", "信義快速", "承德路五段", "承德路六段", "承德路七段") to 60,
        listOf("大度路") to 70,
        listOf("南深路") to 30,
        listOf(
            "仰德大道", "格致路", "陽明路一段", "湖山路一段", "竹子湖路", "行義路", "泉源路",
            "新民路", "稻香路", "公館路", "指南路二段", "萬壽路", "萬美街", "萬樂街", "萬寧街",
            "萬利街", "臥龍街", "和平東路四段", "碧山路", "舊莊街二段"
        ) to 40,
    )

    /** 臺北市官方表列路段；無則 null。 */
    fun taipeiListed(tags: Map<String, String>, lat: Double, lon: Double): Int? {
        if (!inTaipei(lat, lon)) return null
        val name = tags["name"] ?: return null
        if (name.contains("市民大道")) {
            return when {
                name.contains("高架") || tags["bridge"] == "yes" -> 80
                name.contains("七段") || name.contains("八段") -> 50
                else -> 40
            }
        }
        for ((keys, v) in taipeiNamed) if (keys.any { name.contains(it) }) return v
        return null
    }

    /** 臺北市法定速限 50（僅限一般市區道路類型）。 */
    fun taipeiLegal(tags: Map<String, String>, lat: Double, lon: Double): Int? =
        if (inTaipei(lat, lon) && tags["highway"] in setOf("primary", "secondary", "tertiary", "unclassified")) 50 else null

    private val routeDefault = mapOf(
        "1" to 100, "2" to 100, "2甲" to 80, "3" to 100, "3甲" to 80,
        "4" to 100, "5" to 90, "6" to 100, "8" to 100, "10" to 100
    )
    private val aliases = mapOf("中山高速公路" to "1", "福爾摩沙高速公路" to "3", "蔣渭水高速公路" to "5")
    private val re = Regex("國道\\s*(\\d+甲?)\\s*號")

    /** 國道路線代表速限；無則 null。 */
    fun nationalDefault(tags: Map<String, String>): Int? {
        if (tags["highway"] != "motorway" && tags["highway"] != "trunk") return null
        val text = listOf("name", "ref", "name:zh").mapNotNull { tags[it] }.joinToString(" ")
        val route = re.find(text)?.groupValues?.get(1)
            ?: aliases.entries.firstOrNull { text.contains(it.key) }?.value
            ?: return null
        return routeDefault[route]
    }
}
