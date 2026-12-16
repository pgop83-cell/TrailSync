package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewSettingsTest {

    @Test
    fun defaultBandsMatchPreviousSpeedZoom() {
        val b = ViewSettings.DEFAULT_BANDS
        assertEquals(16.5, ViewSettings.bandZoom(b, 20.0), 0.0)
        assertEquals(15.5, ViewSettings.bandZoom(b, 40.0), 0.0)
        assertEquals(14.5, ViewSettings.bandZoom(b, 80.0), 0.0)
        assertEquals(13.5, ViewSettings.bandZoom(b, 130.0), 0.0)
    }

    @Test
    fun stoppedOrWithoutDynamicZoomUsesViewZoom() {
        val v = ViewCfg(45.0, 17.0)
        val b = ViewSettings.DEFAULT_BANDS
        assertEquals(17.0, ViewSettings.targetZoom(v, b, 0.0, dynamic = true), 0.0)
        assertEquals(17.0, ViewSettings.targetZoom(v, b, 80.0, dynamic = false), 0.0)
        assertEquals(14.5, ViewSettings.targetZoom(v, b, 80.0, dynamic = true), 0.0)
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val b = listOf(SpeedBand(30, 17.0), SpeedBand(70, 15.0), SpeedBand(ViewSettings.OPEN, 13.0))
        assertEquals(b, ViewSettings.decodeBands(ViewSettings.encodeBands(b)))
    }

    @Test
    fun decodeRepairsBadInput() {
        assertEquals(ViewSettings.DEFAULT_BANDS, ViewSettings.decodeBands(""))
        assertEquals(ViewSettings.DEFAULT_BANDS, ViewSettings.decodeBands("basura"))
        val fixed = ViewSettings.decodeBands("60:30;20:16;20:15;999:5")
        assertEquals(listOf(SpeedBand(20, 16.0), SpeedBand(60, ViewSettings.MAX_ZOOM), SpeedBand(ViewSettings.OPEN, ViewSettings.MIN_ZOOM)), fixed)
    }

    @Test
    fun addBandSplitsLastAndKeepsOpenEnd() {
        val b = ViewSettings.addBand(ViewSettings.DEFAULT_BANDS)
        assertEquals(5, b.size)
        assertEquals(110, b[3].upToKmh)
        assertEquals(ViewSettings.OPEN, b.last().upToKmh)
        var many = ViewSettings.DEFAULT_BANDS
        repeat(10) { many = ViewSettings.addBand(many) }
        assertTrue(many.size <= ViewSettings.MAX_BANDS)
    }

    @Test
    fun limitRangeKeepsBandsOrdered() {
        val b = ViewSettings.DEFAULT_BANDS
        assertEquals(30..85, ViewSettings.limitRange(b, 1))
        assertEquals(60..250, ViewSettings.limitRange(b, 2))
    }
}
