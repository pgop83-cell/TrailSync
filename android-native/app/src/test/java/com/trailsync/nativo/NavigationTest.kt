package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {

    /** Ruta en L: 500 m al norte y luego 500 m al este, con un punto cada ~10 m. */
    private fun lRoute(): List<TrackPoint> {
        val pts = mutableListOf<TrackPoint>()
        var lat = 40.0
        var lon = -3.0
        repeat(50) { pts += TrackPoint(lat, lon); val d = GeoExt.destination(lat, lon, 10.0, 0.0); lat = d.first; lon = d.second }
        repeat(51) { pts += TrackPoint(lat, lon); val d = GeoExt.destination(lat, lon, 10.0, 90.0); lat = d.first; lon = d.second }
        return pts
    }

    @Test
    fun detectsRightTurnAndArrival() {
        val r = NavRoute(lRoute())
        assertEquals(1000.0, r.lengthM, 15.0)
        assertEquals(2, r.turns.size)
        assertEquals(TurnKind.RIGHT, r.turns[0].kind)
        assertEquals(500.0, r.turns[0].atM, 15.0)
        assertEquals(TurnKind.ARRIVE, r.turns[1].kind)
    }

    @Test
    fun leftTurnWhenReversed() {
        val r = NavRoute(lRoute().reversed())
        assertEquals(TurnKind.LEFT, r.turns[0].kind)
    }

    @Test
    fun projectsPositionOnRoute() {
        val r = NavRoute(lRoute())
        // 20 m al este del tramo norte, a 200 m de la salida
        val onNorth = GeoExt.destination(40.0, -3.0, 200.0, 0.0)
        val off = GeoExt.destination(onNorth.first, onNorth.second, 20.0, 90.0)
        val p = r.project(off.first, off.second)
        assertEquals(200.0, p.alongM, 5.0)
        assertEquals(20.0, p.offRouteM, 2.0)
        val next = r.nextTurn(p.alongM)!!
        assertEquals(TurnKind.RIGHT, next.kind)
        assertEquals(300.0, next.atM - p.alongM, 15.0)
    }

    @Test
    fun straightRouteHasOnlyArrival() {
        val pts = (0..100).map { TrackPoint(40.0 + it * 0.0001, -3.0) }
        assertEquals(listOf(TurnKind.ARRIVE), NavRoute(pts).turns.map { it.kind })
    }

    @Test
    fun loopWaypointsStartAndEndAtOrigin() {
        val w = Brouter.loopWaypoints(40.0, -3.0, 5000.0, 45.0, 3)
        assertEquals(5, w.size)
        assertEquals(w.first(), w.last())
        // Todos los puntos intermedios están a menos de un diámetro de la salida
        w.drop(1).dropLast(1).forEach { assertTrue(Geo.distanceM(40.0, -3.0, it.first, it.second) <= 10_050) }
    }

    @Test
    fun parsesBrouterGeojson() {
        val json = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"track-length":"1234","filtered ascend":"56","total-time":"300"},
            "geometry":{"type":"LineString","coordinates":[[-3.0,40.0,650.0],[-3.001,40.001,655.5]]}}]}"""
        val r = Brouter.parse(json)
        assertEquals(2, r.points.size)
        assertEquals(40.001, r.points[1].lat, 1e-9)
        assertEquals(655.5, r.points[1].ele!!, 1e-9)
        assertEquals(1234.0, r.lengthM, 0.0)
        assertEquals(56.0, r.ascendM, 0.0)
    }

    @Test
    fun spokenDistances() {
        assertEquals("Ahora", NavRoute.spokenDistance(20.0))
        assertEquals("En 300 metros", NavRoute.spokenDistance(320.0))
        assertEquals("En 1,5 kilómetros", NavRoute.spokenDistance(1500.0))
    }
}
