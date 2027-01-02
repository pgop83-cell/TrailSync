package com.trailsync.nativo

import java.util.zip.GZIPInputStream
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RidesTest {
    @Test
    fun serverComesFromTheMapsAddressAndOnlyHttps() {
        assertEquals("https://mapas.ejemplo.net:8443", MapServer.ridesFrom("https://mapas.ejemplo.net"))
        assertEquals("https://mapas.ejemplo.net:8443", MapServer.ridesFrom("https://mapas.ejemplo.net:443/x"))
        assertEquals("", MapServer.ridesFrom("http://192.168.1.5:8088"))
        assertEquals("", MapServer.ridesFrom(""))
    }

    @Test
    fun sameNameIsTheSamePerson() {
        val l = Rides.parseRiders("""[{"id":"a1","name":"Ana"},{"id":"","name":"x"},{"id":"b2","name":" Beto "}]""")
        assertEquals(2, l.size)
        assertEquals("a1", Rides.match("ana ", l)?.id)
        assertEquals("b2", Rides.match("BETO", l)?.id)
        assertNull(Rides.match("Carla", l))
    }

    @Test
    fun queryIsEncodedAndGpxSurvivesGzip() {
        assertEquals("?quien=Jos%C3%A9+%26+co&montado=1", Rides.query("quien" to "José & co", "montado" to "1"))
        assertEquals("<gpx>ñ</gpx>", GZIPInputStream(Rides.gzip("<gpx>ñ</gpx>").inputStream()).readBytes().toString(Charsets.UTF_8))
    }

    @Test
    fun medalsInWords() {
        assertEquals("Medallas: 2 de oro, 1 de bronce. Está en PlanRutero.", Rides.medals(JSONArray("[2,0,1]")))
        assertEquals("Ábrela en PlanRutero para ver los tramos.", Rides.medals(null))
    }

    @Test
    fun recordedGpxSaysWhichRideItIs() {
        val pts = listOf(TrackPoint(43.0, -3.0, 10.0, 1_000L, 5f), TrackPoint(43.001, -3.0, 11.0, 2_000L, 5f))
        val x = Gpx.write("Vuelta", pts, ride = Gpx.RideTag("ab-1", mounted = true, share = false))
        assert("""<moto:recording version="1" calibration="auto" id="ab-1" app="trailsync" mounted="1" share="0"/>""" in x)
        assertEquals(2, Gpx.parse(x).segments.sumOf { it.size })
        assert(""" id=""" !in Gpx.write("Vuelta", pts))
    }

    @Test
    fun onlyAnUnattendedRecordingThatNeverMovedStops() {
        val t = TrackState(recording = true, startedAt = 0L)
        val h = 61 * 60_000L
        assert(TrackRepository.isIdle(auto = true, visible = false, t, 40.0, h))
        assert(!TrackRepository.isIdle(auto = true, visible = true, t, 40.0, h))
        assert(!TrackRepository.isIdle(auto = true, visible = false, t, 400.0, h))
        assert(!TrackRepository.isIdle(auto = false, visible = false, t, 40.0, h))
        assert(!TrackRepository.isIdle(auto = true, visible = false, t, 40.0, 59 * 60_000L))
    }
}
