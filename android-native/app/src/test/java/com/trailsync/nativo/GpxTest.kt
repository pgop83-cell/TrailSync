package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxTest {

    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="TrailSync" xmlns="http://www.topografix.com/GPX/1/1">
          <metadata><name>Sierra &amp; pistas</name></metadata>
          <wpt lat="40.5" lon="-3.9"><name>Fuente</name></wpt>
          <trk><name>Ignorado</name><trkseg>
            <trkpt lat="40.0" lon="-3.0"><ele>600</ele><time>2026-05-01T08:00:00Z</time></trkpt>
            <trkpt lat="40.01" lon="-3.0"><ele>610</ele><time>2026-05-01T08:01:00.500Z</time></trkpt>
            <trkpt lat="999" lon="-3.0"></trkpt>
          </trkseg></trk>
          <rte><rtept lat="41.0" lon="-4.0"/><rtept lat="41.1" lon="-4.1"/></rte>
        </gpx>
    """.trimIndent()

    @Test
    fun parsesTracksRoutesAndWaypoints() {
        val g = Gpx.parse(sample)
        assertEquals("Sierra & pistas", g.name)
        assertEquals(2, g.segments.size)
        assertEquals(2, g.segments[0].size) // el punto con latitud 999 se descarta
        assertEquals(600.0, g.segments[0][0].ele!!, 0.0)
        assertEquals(1777622400000L, g.segments[0][0].time)
        assertEquals(1777622460500L, g.segments[0][1].time)
        assertEquals(1, g.waypoints.size)
        assertEquals("Fuente", g.waypoints[0].name)
    }

    @Test
    fun parsesGpxWithoutNamespace() {
        val g = Gpx.parse("<gpx><trk><trkseg><trkpt lat=\"1\" lon=\"2\"/><trkpt lat=\"1.1\" lon=\"2\"/></trkseg></trk></gpx>")
        assertEquals(2, g.allPoints.size)
        assertNull(g.name)
    }

    @Test
    fun roundTrip() {
        val pts = listOf(
            TrackPoint(40.1234567, -3.7654321, 650.5, 1777622400000L),
            TrackPoint(40.1244567, -3.7654321, 655.0, 1777622405000L),
        )
        val g = Gpx.parse(Gpx.write("Mi <ruta>", pts))
        assertEquals("Mi <ruta>", g.name)
        assertEquals(pts.map { it.copy(speed = null) }, g.allPoints)
    }

    @Test
    fun writesTelemetry() {
        val m = MotionSample(-23.46, -31.0, -18.2, 1.843, -6.24, 1.5, 0.21, listOf(Jump(0.62, 2.44)))
        val pts = listOf(
            TrackPoint(40.0, -3.0, 650.0, 1777622400250L, 13.42f, course = 359.97f, accuracy = 4.2f, moto = MotoData(m, 4812.5, 35.3, 3)),
            TrackPoint(40.001, -3.0, 651.0, 1777622401000L, moto = MotoData(MotionSample(leanDeg = -0.01))),
            TrackPoint(40.002, -3.0),
        )
        val xml = Gpx.write("Ruta", pts)
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(xml.byteInputStream())
        fun all(ns: String, name: String) = doc.getElementsByTagNameNS(ns, name).let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } }
        assertEquals("13.42", all(Gpx.NS_GARMIN, "speed").single().textContent)
        assertEquals("0.0", all(Gpx.NS_GARMIN, "course").single().textContent)
        assertEquals(listOf("-23.5", "0.0"), all(Gpx.NS_MOTO, "lean").map { it.textContent })
        assertEquals(listOf("-31.0"), all(Gpx.NS_MOTO, "leanMax").map { it.textContent })
        assertEquals("1.84", all(Gpx.NS_MOTO, "gMax").single().textContent)
        assertEquals("-6.2", all(Gpx.NS_MOTO, "accMin").single().textContent)
        assertEquals("4.2", all(Gpx.NS_MOTO, "hAcc").single().textContent)
        assertEquals("1", all(Gpx.NS_MOTO, "recording").single().getAttribute("version"))
        assertEquals("0.62", all(Gpx.NS_MOTO, "jump").single().getAttribute("air"))
        assertEquals("2.4", all(Gpx.NS_MOTO, "jump").single().getAttribute("impact"))
        assertEquals("3", all(Gpx.NS_MOTO, "gear").single().textContent)
        assertEquals("35", all(Gpx.NS_MOTO, "throttle").single().textContent)
        assertTrue(xml.contains("2026-05-01T08:00:00.250Z") && xml.contains("2026-05-01T08:00:01Z"))
        // La app lo vuelve a abrir como una ruta normal
        assertEquals(pts.map { TrackPoint(it.lat, it.lon, it.ele, it.time) }, Gpx.parse(xml).allPoints)
        // Una ruta calculada, sin nada medido, sale igual que siempre
        assertTrue(!Gpx.write("Ruta", listOf(TrackPoint(40.0, -3.0, 1.0, 0L))).contains("moto"))
    }

    @Test
    fun rejectsDoctype() {
        val evil = "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><gpx><wpt lat=\"1\" lon=\"1\"><name>&x;</name></wpt></gpx>"
        val r = runCatching { Gpx.parse(evil) }
        assertTrue(r.isFailure || r.getOrNull()?.waypoints?.firstOrNull()?.name.isNullOrEmpty())
    }

    @Test
    fun geoDistanceAndGain() {
        val d = Geo.distanceM(40.0, -3.0, 40.01, -3.0)
        assertEquals(1112.0, d, 2.0)
        val pts = listOf(100.0, 101.0, 105.0, 104.0, 110.0, 90.0, 95.0).map { TrackPoint(0.0, 0.0, it) }
        assertEquals(15.0, Geo.elevationGainM(pts), 0.001)
        assertEquals("1,1 km", Geo.formatDistance(1112.0))
        assertEquals("1:01:05", Geo.formatDuration(3_665_000))
    }

    @Test
    fun writesIncidentMarksAsWaypoints() {
        val pts = listOf(TrackPoint(40.0, -3.0, 650.0, 1777622400000L, 9f), TrackPoint(40.001, -3.0, 651.0, 1777622410000L, 9f))
        val x = Gpx.write("Con avisos", pts, marks = listOf(Mark(40.0005, -3.0, 1777622405900L), Mark(40.0009, -3.0, 1777622409000L, "cortado")))
        assertTrue(x.contains("<wpt lat=\"40.0005000\" lon=\"-3.0000000\"><time>2026-05-01T08:00:05Z</time><name>Incidencia</name><type>incidencia</type></wpt>"))
        assertTrue(x.contains("<type>incidencia</type><extensions><moto:incident kind=\"cortado\"/></extensions></wpt>"))
        assertTrue("en GPX los puntos van antes del recorrido", x.lastIndexOf("</wpt>") < x.indexOf("<trk>"))
        val g = Gpx.parse(x)
        assertEquals(2, g.waypoints.size)
        assertEquals(2, g.allPoints.size)
        assertTrue(!Gpx.write("Sin avisos", pts).contains("<wpt"))
    }

    @Test
    fun marksOnlyWithGoodGpsAndOnce() {
        val now = 1777622400000L
        val rec = TrackState(recording = true)
        val p = TrackPoint(40.0, -3.0, time = now - 2000, accuracy = 6f)
        assertEquals(TrackRepository.Marked.YES, TrackRepository.canMark(rec, p, now))
        assertEquals(TrackRepository.Marked.NOT_RECORDING, TrackRepository.canMark(TrackState(), p, now))
        assertEquals(TrackRepository.Marked.NO_GPS, TrackRepository.canMark(rec, null, now))
        assertEquals(TrackRepository.Marked.NO_GPS, TrackRepository.canMark(rec, p.copy(accuracy = 60f), now))
        assertEquals(TrackRepository.Marked.NO_GPS, TrackRepository.canMark(rec, p.copy(time = now - 60_000), now))
        val once = rec.copy(marks = listOf(Mark(40.0, -3.0, now - 1000)))
        assertEquals(TrackRepository.Marked.REPEATED, TrackRepository.canMark(once, p, now))
        assertEquals(TrackRepository.Marked.YES, TrackRepository.canMark(once, p, now + 10_000))
    }
}
