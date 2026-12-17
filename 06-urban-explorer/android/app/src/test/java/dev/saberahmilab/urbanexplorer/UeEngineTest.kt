package dev.saberahmilab.urbanexplorer

import dev.saberahmilab.urbanexplorer.domain.PoiCategory
import dev.saberahmilab.urbanexplorer.domain.PoiItem
import dev.saberahmilab.urbanexplorer.domain.UeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class UeEngineTest {
    private lateinit var engine: UeEngine

    @Before
    fun setUp() {
        engine = UeEngine()
    }

    private fun park(id: String, lat: Double, lon: Double) =
        PoiItem(id, "Park $id", PoiCategory.PARK, lat, lon, "2024-01", "CC BY 4.0")

    @Test
    fun noSelectionWithoutPosition() {
        engine.setPois(listOf(park("p1", 35.0, 139.0)))
        assertNull(engine.selected)
    }

    @Test
    fun selectsNearestAfterPositionUpdate() {
        engine.setPois(listOf(
            park("close", 35.0, 139.0),
            park("far", 35.1, 139.1),
        ))
        engine.updatePosition(35.0, 139.0, 10.0)
        assertEquals("close", engine.selected?.poi?.id)
    }

    @Test
    fun haversineKnownDistance() {
        // 新宿 → 渋谷 (約3.5km)
        val d = engine.haversineM(35.6896, 139.7006, 35.6580, 139.7016)
        assertTrue("距離 ${d}m が 3000-4000m の範囲外", d in 3000.0..4000.0)
    }

    @Test
    fun haversineSamePoint() {
        val d = engine.haversineM(35.0, 139.0, 35.0, 139.0)
        assertTrue("同一点の距離は0", abs(d) < 0.01)
    }

    @Test
    fun categoryFilterExcludesOtherCategories() {
        engine.setPois(listOf(
            park("p1", 35.0, 139.0),
            PoiItem("w1", "WiFi spot", PoiCategory.WIFI, 35.0001, 139.0001, "2024-01", "CC BY 4.0"),
        ))
        engine.setCategories(setOf(PoiCategory.WIFI))
        engine.updatePosition(35.0, 139.0, 10.0)
        assertEquals("w1", engine.selected?.poi?.id)
    }

    @Test
    fun categoryFilterAllExcluded() {
        engine.setPois(listOf(park("p1", 35.0, 139.0)))
        engine.setCategories(setOf(PoiCategory.WIFI))
        engine.updatePosition(35.0, 139.0, 10.0)
        assertNull(engine.selected)
    }

    @Test
    fun selectionPayloadHasDistanceType() {
        val payload = engine.selectionPayload("p1", 123.4, 10.0)
        assertEquals("straight", payload["distanceType"].toString().trim('"'))
    }

    @Test
    fun loadDemoSetsPositionAndPois() {
        engine.loadDemo()
        assertTrue(engine.pois.isNotEmpty())
        assertTrue(engine.hasPosition)
        assertNotNull(engine.selected)
    }

    @Test
    fun selectionDistanceMatchesHaversine() {
        val poi = park("p1", 35.1, 139.1)
        engine.setPois(listOf(poi))
        engine.updatePosition(35.0, 139.0, 5.0)
        val sel = engine.selected!!
        val expected = engine.haversineM(35.0, 139.0, 35.1, 139.1)
        assertTrue(abs(sel.distanceM - expected) < 0.01)
    }
}
