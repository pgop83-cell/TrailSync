package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapsTest {
    @Test
    fun tileMath() {
        assertEquals(0, OfflineMaps.tileX(-180.0, 0))
        assertEquals(1, OfflineMaps.tileX(0.0, 1))
        // Madrid a zoom 14 (calculado con la fórmula de OSM)
        assertEquals(8023, OfflineMaps.tileX(-3.7038, 14))
        assertEquals(6177, OfflineMaps.tileY(40.4168, 14))
    }

    @Test
    fun boxCount() {
        assertEquals(1L, OfflineMaps.countBoxTiles(40.41, -3.71, 40.42, -3.70, 0, 0))
        assertTrue(OfflineMaps.countBoxTiles(40.0, -4.0, 41.0, -3.0, 4, 14) > 3000)
    }

    @Test
    fun routeOf100kmFits() {
        val pts = (0..1000).map { TrackPoint(40.0 + it * 0.0009, -3.0) } // ~100 km hacia el norte
        val z = OfflineMaps.routeMaxZoom(pts)
        assertEquals(14, z)
        assertTrue(OfflineMaps.countLineTiles(pts, 6, 14) < OfflineMaps.MAX_TILES)
    }
}
