package com.example.speedalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoadDbTest {
    private fun db(): RoadDb {
        val f = File.createTempFile("mini", ".bin")
        f.deleteOnExit()
        javaClass.getResourceAsStream("/mini.bin")!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        return RoadDb(f)
    }

    @Test fun readsHeaderDate() { assertEquals(20261208, db().date) }

    @Test fun findsNearestRoadWithTags() {
        val r = db().query(25.0400, 121.5005)
        assertEquals(1, r.size)
        assertEquals("primary", r[0]["highway"])
        assertEquals("市民大道三段", r[0]["name"])
        assertEquals("60", r[0]["maxspeed"])
    }

    @Test fun ignoresRoadsBeyondRadius() {
        // 小巷起點離此點約 111 公尺，不應被選到；距離主路 ~0 公尺
        val r = db().query(25.0400, 121.5005)
        assertTrue(r.none { it["name"] == "小巷" })
    }

    @Test fun returnsEmptyFarAway() { assertTrue(db().query(24.0, 121.0).isEmpty()) }

    @Test fun findsSideStreet() {
        val r = db().query(25.0430, 121.5005)
        assertEquals("小巷", r[0]["name"])
        assertEquals("residential", r[0]["highway"])
    }
}
