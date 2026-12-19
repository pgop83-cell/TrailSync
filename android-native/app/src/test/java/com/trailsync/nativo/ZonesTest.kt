package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZonesTest {
    @Test
    fun rules() {
        assertEquals(ZoneLevel.RED, Zones.classify(mapOf("highway" to "track", "motor_vehicle" to "no"), null).level)
        assertEquals(ZoneLevel.GREEN, Zones.classify(mapOf("highway" to "track", "motor_vehicle" to "no", "motorcycle" to "yes"), null).level)
        assertEquals(ZoneLevel.RED, Zones.classify(mapOf("highway" to "path"), null).level)
        assertEquals(ZoneLevel.GREEN, Zones.classify(mapOf("highway" to "cycleway", "surface" to "asphalt"), null).level)
        assertEquals(ZoneLevel.RED, Zones.classify(mapOf("highway" to "track", "name" to "Cañada Real Segoviana"), null).level)
        assertEquals(ZoneLevel.AMBER, Zones.classify(mapOf("highway" to "track", "tracktype" to "grade3"), null).level)
        assertEquals(ZoneLevel.AMBER, Zones.classify(mapOf("highway" to "secondary"), "Parque Natural").level)
        assertEquals(ZoneLevel.GREEN, Zones.classify(mapOf("highway" to "secondary"), null).level)
    }

    @Test
    fun picksMostPermissiveNearbyWay() {
        val road = OsmWay(mapOf("highway" to "tertiary"), listOf(40.0 to -3.0, 40.0 to -2.99))
        val path = OsmWay(mapOf("highway" to "path"), listOf(40.0001 to -3.0, 40.0001 to -2.99))
        assertEquals(ZoneLevel.GREEN, Zones.verdictFor(40.00005, -2.995, listOf(path, road), null).level)
        assertEquals(ZoneLevel.RED, Zones.verdictFor(40.00005, -2.995, listOf(path), null).level)
    }

    @Test
    fun polygonAndParsing() {
        val square = listOf(0.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0, 1.0 to 0.0, 0.0 to 0.0)
        assertTrue(Zones.pointInPolygon(0.5, 0.5, square))
        assertTrue(!Zones.pointInPolygon(1.5, 0.5, square))
        val json = """{"elements":[{"type":"way","tags":{"highway":"track"},"geometry":[{"lat":1,"lon":2},{"lat":1.1,"lon":2.1}]},
            {"type":"way","tags":{"boundary":"protected_area","name":"PN"},"geometry":[{"lat":0,"lon":0},{"lat":0,"lon":1},{"lat":1,"lon":1},{"lat":0,"lon":0}]}]}"""
        val (h, p) = Zones.parseElements(json)
        assertEquals(1, h.size)
        assertEquals("PN", p[0].tags["name"])
    }
}
