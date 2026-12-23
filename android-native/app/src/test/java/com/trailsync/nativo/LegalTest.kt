package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalTest {
    private val rules = LegalRules(java.io.File("src/main/assets/normas.json").readText())
    private val track = "highway=track tracktype=grade3"

    /** Un cuadrado grande de la comunidad [r] con el terreno [b], en todas las teselas de la zona de pruebas. */
    private fun data(r: Int, b: Int, lines: List<LegalLine> = emptyList(), names: List<LegalArea> = emptyList(), day: String = "12-23"): LegalData {
        val sq = doubleArrayOf(39.0, -4.0, 41.0, -4.0, 41.0, -2.0, 39.0, -2.0, 39.0, -4.0)
        val t = LegalTile(listOf(LegalArea(r, b, "", listOf(sq))), names, lines)
        val y = OfflineMaps.tileY(40.0, 12)
        val tiles = (OfflineMaps.tileX(-3.1, 12)..OfflineMaps.tileX(-2.8, 12)).associate { LegalMap.key(it, y) to t } 
        return LegalData(12, tiles, rules, day)
    }

    /** Ruta recta hacia el este en 40° N: 0,01° de longitud son unos 852 m. */
    private fun east(lon0: Double, lon1: Double, lat: Double = 40.0, n: Int = 50, way: String? = track) =
        (0..n).map { TrackPoint(lat, lon0 + (lon1 - lon0) * it / n, way = way) }

    private fun levels(way: String?, r: Int, b: Int, day: String = "12-23") = Legal.classifyRoute(east(-3.0, -2.99, way = way), data(r, b, day = day)).map { it.level }.distinct()

    /** Con la ruta aceptada no hay cartel; sí si queda algo por decidir o falta el mapa. */
    @Test
    fun chipOnlyWhilePending() {
        val r = LegalReview("Ruta", emptyList(), emptyList(), gpxOnly = false)
        assertEquals(false, r.showsChip)
        assertTrue(r.copy(applied = false).showsChip && r.copy(needsMap = true).showsChip && r.copy(gpxOnly = true).showsChip)
    }

    @Test
    fun wayKinds() {
        assertEquals(WayKind.ROAD, Legal.kindOf("reversedirection=yes highway=secondary surface=asphalt"))
        assertEquals(WayKind.ROAD, Legal.kindOf("highway=unclassified"))
        assertEquals(WayKind.TRACK, Legal.kindOf("highway=unclassified surface=gravel"))
        assertEquals(WayKind.TRACK, Legal.kindOf(track))
        assertEquals(WayKind.PATH, Legal.kindOf("highway=path"))
        assertEquals(null, Legal.kindOf(null))
    }

    @Test
    fun regionalRules() {
        val forest = LegalRules.FOREST; val public = forest or LegalRules.PUBLIC
        assertEquals(listOf(LegalLevel.OK), levels(track, 42, 0))
        assertEquals(listOf(LegalLevel.CHECK), levels(track, 42, forest))
        assertEquals(listOf(LegalLevel.FORBIDDEN), levels(track, 42, public))
        assertEquals(listOf(LegalLevel.OK), levels("highway=tertiary", 42, public))
        assertEquals(listOf(LegalLevel.FORBIDDEN), levels(track, 11, forest))
        assertEquals(listOf(LegalLevel.OK), levels(track, 41, forest))
        assertEquals(listOf(LegalLevel.CHECK), levels(track, 41, forest or LegalRules.PROTECTED))
        assertEquals(listOf(LegalLevel.FORBIDDEN), levels("highway=path", 41, forest))
        // En un GPX no se sabe si es carretera: no se da por prohibido
        assertEquals(listOf(LegalLevel.CHECK), levels(null, 11, forest))
        // Andalucía: cerrado en temporada de incendios
        assertEquals(listOf(LegalLevel.CHECK), levels(track, 61, forest, "05-31"))
        assertEquals(listOf(LegalLevel.FORBIDDEN), levels(track, 61, forest, "06-01"))
        assertEquals(listOf(LegalLevel.FORBIDDEN), levels(track, 61, forest, "10-15"))
        assertEquals(listOf(LegalLevel.UNKNOWN), Legal.classifyRoute(east(-1.0, -0.99), data(42, 1)).map { it.level })
        // Todas las comunidades del mapa tienen norma
        for (r in listOf(11, 12, 13, 21, 22, 23, 24, 30, 41, 42, 43, 51, 52, 53, 61, 62, 63, 64, 70)) assertTrue(rules.regionName(r) != null && rules.forTrack(r, 1, "01-01")!!.law.isNotEmpty())
    }

    /** Aviso al grabar: la norma sale del mapa legal y la vía solo dice si es carretera, pista o sendero. */
    @Test
    fun alertWhileRecording() {
        val drove = listOf(LegalLine("Cañada", listOf(40.0 to -3.0, 40.0 to -2.9), 37.5))
        fun way(hw: String) = listOf(OsmWay(mapOf("highway" to hw, "motor_vehicle" to "no"), listOf(40.0 to -3.0, 40.0 to -2.9)))
        fun level(ways: List<OsmWay>, d: LegalData) = Zones.legalVerdict(40.0, -2.95, 90.0, ways, d).level
        assertEquals(ZoneLevel.RED, level(way("track"), data(41, 0, drove)))
        assertEquals(ZoneLevel.GREEN, level(way("tertiary"), data(41, 0, drove)))
        assertEquals(ZoneLevel.GREEN, level(way("track"), data(41, 0)))
        assertEquals(ZoneLevel.GREEN, level(way("track") + way("tertiary"), data(11, 1)))
        // Sin cobertura no se sabe la vía: avisa de la vía pecuaria, pero no de cada monte
        assertEquals(ZoneLevel.AMBER, level(emptyList(), data(41, 0, drove)))
        assertEquals(ZoneLevel.GREEN, level(emptyList(), data(11, 1)))
    }

    /** El recálculo cierra lo que el mapa da por prohibido y vuelve a pedir la ruta. */
    @Test
    fun rerouteAvoidsForbidden() {
        val drove = data(41, 0, listOf(LegalLine("Cañada", listOf(40.0 to -3.0, 40.0 to -2.9), 37.5)))
        val asked = ArrayList<String>()
        val bad = RouteResult(east(-3.0, -2.99), 852.0, 0.0, 0.0)
        val good = RouteResult(east(-3.0, -2.99, lat = 40.01), 900.0, 0.0, 0.0)
        val r = Legal.legalRoute(emptyList(), { drove }) { lines -> asked += lines; if (lines.isEmpty()) bad else good }
        assertEquals(900.0, r.lengthM, 0.1)
        assertEquals(2, asked.size)
        assertTrue(asked[1].isNotEmpty())
        // Sin salida legal razonable se queda con la primera
        assertEquals(852.0, Legal.legalRoute(emptyList(), { drove }) { lines -> if (lines.isEmpty()) bad else error("sin ruta") }.lengthM, 0.1)
        assertEquals(852.0, Legal.legalRoute(emptyList(), { drove }) { lines -> if (lines.isEmpty()) bad else good.copy(lengthM = 9_000.0) }.lengthM, 0.1)
        assertTrue(Legal.limit((1..500).map { "$it,1,2,3" }).split('|').size <= 120)
    }

    @Test
    fun splitsRouteAndIgnoresCrossings() {
        // Coincide con la ruta en el tercio central; la otra solo la cruza
        val lines = listOf(LegalLine("Cañada", listOf(40.00005 to -2.99, 40.00005 to -2.98)), LegalLine("Cordel", listOf(39.99 to -2.975, 40.01 to -2.975)))
        val segs = Legal.classifyRoute(east(-3.0, -2.97), data(42, 0, lines))
        assertEquals(listOf(LegalLevel.OK, LegalLevel.FORBIDDEN, LegalLevel.OK), segs.map { it.level })
        assertEquals("Cañada", segs[1].verdict.layer)
        assertEquals(852.0, segs[1].lengthM, 70.0)
        assertEquals(segs.last().toM, Geo.lengthM(east(-3.0, -2.97)), 0.5)
        assertEquals(listOf(LegalLevel.OK), Legal.classifyRoute(east(-3.0, -2.97, way = "highway=secondary"), data(42, 0, lines)).map { it.level })
    }

    @Test
    fun widthOfOfficialDroveRoads() {
        // El eje oficial pasa a unos 44 m del camino: dentro de una cañada, cerca de una vereda, fuera si está a 100 m
        fun lv(half: Double, dLat: Double) = Legal.classifyRoute(east(-3.0, -2.99), data(42, 0, listOf(LegalLine("X", listOf(40.0 + dLat to -3.0, 40.0 + dLat to -2.99), half)))).map { it.level }
        assertEquals(listOf(LegalLevel.FORBIDDEN), lv(37.5, 0.0004))
        assertEquals(listOf(LegalLevel.CHECK), lv(10.0, 0.0004))
        assertEquals(listOf(LegalLevel.OK), lv(37.5, 0.0009))
    }

    @Test
    fun wayTagsComeFromBrouter() {
        val r = Brouter.parse("""{"features":[{"geometry":{"type":"LineString","coordinates":[[-2.1,40.2],[-2.101,40.201],[-2.102,40.202],[-2.103,40.203]]},
            "properties":{"messages":[["Longitude","Latitude","WayTags"],["-2101000","40201000","highway=track"],["-2103000","40203000","highway=secondary"]]}}]}""")
        assertEquals(listOf("highway=track", "highway=track", "highway=secondary", "highway=secondary"), r.points.map { it.way })
    }

    @Test
    fun hilbertTileIds() {
        assertEquals(listOf(0L, 1L, 2L, 3L, 4L), listOf(PmTiles.tileId(0, 0, 0), PmTiles.tileId(1, 0, 0), PmTiles.tileId(1, 0, 1), PmTiles.tileId(1, 1, 1), PmTiles.tileId(1, 1, 0)))
        assertEquals(19078479L, PmTiles.tileId(12, 3423, 1763))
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
}
