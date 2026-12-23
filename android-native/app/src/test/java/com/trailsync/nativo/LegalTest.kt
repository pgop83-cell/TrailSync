package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalTest {
    private fun way(vararg t: Pair<String, String>, geom: List<Pair<Double, Double>> = emptyList()) = OsmWay(mapOf(*t), geom)
    private fun level(vararg t: Pair<String, String>) = Legal.classifyWay(mapOf(*t)).level

    /** Ruta recta hacia el este en 40° N: 0,01° de longitud son unos 852 m. */
    private fun east(lon0: Double, lon1: Double, lat: Double = 40.0, n: Int = 50) =
        (0..n).map { TrackPoint(lat, lon0 + (lon1 - lon0) * it / n) }

    @Test
    fun mostSpecificTagWins() {
        assertEquals(LegalLevel.OK, level("highway" to "track", "access" to "no", "motor_vehicle" to "yes"))
        assertEquals(LegalLevel.FORBIDDEN, level("highway" to "track", "motor_vehicle" to "yes", "motorcycle" to "no"))
        assertEquals(LegalLevel.FORBIDDEN, level("highway" to "track", "access" to "private"))
        assertEquals(LegalLevel.CHECK, level("highway" to "track", "motor_vehicle" to "destination"))
        assertEquals(LegalLevel.OK, level("highway" to "track", "tracktype" to "grade3"))
        assertEquals(LegalLevel.FORBIDDEN, level("highway" to "path"))
        assertEquals(LegalLevel.FORBIDDEN, level("highway" to "cycleway", "surface" to "asphalt"))
        assertEquals("Grado 4", Legal.classifyWay(mapOf("highway" to "track", "tracktype" to "grade4")).grade)
    }

    @Test
    fun officialLayers() {
        val track = way("highway" to "track"); val road = way("highway" to "tertiary")
        val park = listOf(Legal.ENP to "Parque Natural: Serranía")
        assertEquals(LegalLevel.FORBIDDEN, Legal.combine(track, "Cañada Real", emptyList(), emptySet()).level)
        assertEquals(LegalLevel.OK, Legal.combine(road, "Cañada Real", park, emptySet()).level)
        assertEquals(LegalLevel.CHECK, Legal.combine(way("highway" to "track", "motorcycle" to "yes"), "Cañada Real", emptyList(), emptySet()).level)
        assertEquals(LegalLevel.CHECK, Legal.combine(track, null, park, emptySet()).level)
        assertEquals(LegalLevel.OK, Legal.combine(track, null, emptyList(), emptySet()).level)
        // Si una capa oficial no responde, no se da por permitido
        assertEquals(LegalLevel.UNKNOWN, Legal.combine(track, null, emptyList(), setOf(Legal.PECUARIAS)).level)
        assertEquals(LegalLevel.UNKNOWN, Legal.combine(null, null, emptyList(), emptySet()).level)
    }

    @Test
    fun splitsRouteAndIgnoresCrossings() {
        val data = LegalData(
            ways = listOf(way("highway" to "track", geom = listOf(40.0 to -3.0, 40.0 to -2.97)), way("highway" to "path", geom = listOf(39.99 to -2.995, 40.01 to -2.995))),
            // Coincide con la ruta en el tercio central; la otra solo la cruza
            lines = listOf(LegalLine("Cañada", listOf(40.00005 to -2.99, 40.00005 to -2.98)), LegalLine("Cordel", listOf(39.99 to -2.975, 40.01 to -2.975))),
            areas = emptyList(),
        )
        val segs = Legal.classifyRoute(east(-3.0, -2.97), data)
        assertEquals(listOf(LegalLevel.OK, LegalLevel.FORBIDDEN, LegalLevel.OK), segs.map { it.level })
        assertEquals("Cañada", segs[1].verdict.layer)
        assertEquals(852.0, segs[1].lengthM, 70.0)
        assertEquals(segs.last().toM, Geo.lengthM(east(-3.0, -2.97)), 0.5)
    }

    @Test
    fun widthOfOfficialDroveRoads() {
        val track = listOf(way("highway" to "track", geom = listOf(40.0 to -3.0, 40.0 to -2.99)))
        // El eje oficial pasa a unos 44 m del camino: dentro de una cañada, cerca de una vereda, fuera si está a 100 m
        fun lv(half: Double, dLat: Double) = Legal.classifyRoute(east(-3.0, -2.99), LegalData(track, listOf(LegalLine("X", listOf(40.0 + dLat to -3.0, 40.0 + dLat to -2.99), half)), emptyList())).map { it.level }
        assertEquals(listOf(LegalLevel.FORBIDDEN), lv(37.5, 0.0004))
        assertEquals(listOf(LegalLevel.CHECK), lv(10.0, 0.0004))
        assertEquals(listOf(LegalLevel.OK), lv(37.5, 0.0009))
        assertEquals(37.5, Legal.parseLines("""{"features":[{"geometry":{"type":"LineString","coordinates":[[-2.1,40.2],[-2.2,40.3]]},"properties":{"nb_via":"X","nb_tipo_vp":"Cañada"}}]}""")[0].halfWidthM, 0.0)
    }

    @Test
    fun pavementNextToRoad() {
        val data = LegalData(listOf(
            way("highway" to "footway", geom = listOf(40.00004 to -3.0, 40.00004 to -2.99)),
            way("highway" to "tertiary", geom = listOf(39.99996 to -3.0, 39.99996 to -2.99)),
        ), emptyList(), emptyList())
        assertTrue(Legal.classifyRoute(east(-3.0, -2.99), data).all { it.level == LegalLevel.OK })
    }

    @Test
    fun parsesOfficialGeoJson() {
        val json = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"MultiPolygon","coordinates":
            [[[[0,0],[10,0],[10,10],[0,10],[0,0]],[[4,4],[6,4],[6,6],[4,6],[4,4]]],[[[20,0],[21,0],[21,1],[20,0]]]]},
            "properties":{"monte":"EL PINAR","ds_titular1":"Montes Públicos","nombre_afeccion":"Montes catalogados de Utilidad Pública (M.U.P)"}},
            {"type":"Feature","geometry":{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,0]]]},"properties":{"monte":"X","ds_titular1":"Montes Privados","nombre_afeccion":null}}]}"""
        val a = Legal.parseAreas(Legal.MONTES, json)
        assertEquals(1, a.size)
        assertEquals(3, a[0].rings.size)
        assertEquals("Monte de Utilidad Pública: EL PINAR", a[0].name)
        assertTrue(a[0].contains(2.0, 2.0)); assertFalse(a[0].contains(5.0, 5.0)); assertTrue(a[0].contains(0.2, 20.8)); assertFalse(a[0].contains(2.0, 15.0))
        val l = Legal.parseLines("""{"features":[{"geometry":{"type":"MultiLineString","coordinates":[[[-2.1,40.2],[-2.2,40.3]]]},"properties":{"nb_via":"COLADA"}}]}""")
        assertEquals(40.2 to -2.1, l[0].points[0])
    }

    @Test
    fun detourIsTrimmedAndSpliced() {
        val route = NavRoute(east(-3.0, -2.97, n = 150))
        val seg = LegalSegment(900.0, 1700.0, LegalVerdict(LegalLevel.FORBIDDEN, "x"))
        // BRouter: retrocede 300 m por la ruta, rodea por el norte, vuelve y sigue un poco por la ruta
        fun lonAt(m: Double) = route.pointAt(m).lon
        val path = listOf(870.0, 700.0, 600.0).map { TrackPoint(40.0, lonAt(it)) } +
            listOf(TrackPoint(40.004, lonAt(600.0)), TrackPoint(40.004, lonAt(1900.0))) + listOf(1900.0, 2000.0).map { TrackPoint(40.0, lonAt(it)) }
        val alt = Legal.trim(route, seg, path)!!
        assertEquals(600.0, alt.exitM, 25.0)
        assertEquals(1900.0, alt.rejoinM, 25.0)
        assertEquals(890.0, alt.extraM, 60.0)
        val spliced = Legal.splice(route, alt)
        assertEquals(route.lengthM + alt.extraM, Geo.lengthM(spliced), 30.0)
        assertTrue(spliced.any { it.lat > 40.0039 })
        assertTrue(Legal.barriers(route, seg.fromM, seg.toM).split("|").size in 12..15)
    }

    @Test
    fun requestsUseLatLon() {
        val p = listOf(TrackPoint(40.3, -1.95), TrackPoint(40.35, -1.85))
        assertEquals("INTERSECTS(geom,LINESTRING(40.30000 -1.95000,40.35000 -1.85000))", Legal.lineFilter(listOf(p)))
        assertTrue(Legal.overpassQuery(p).contains("around:40,40.30000,-1.95000,40.35000,-1.85000"))
        assertEquals(2, Legal.simplify(east(-3.0, -2.9), 10.0).size)
        assertEquals(5, Legal.chunks(east(-3.0, -2.9), 2_000.0, 400).size)
    }
}
