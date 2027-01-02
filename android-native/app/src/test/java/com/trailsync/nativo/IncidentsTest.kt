package com.trailsync.nativo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncidentsTest {
    private val t0 = 1_800_000_000_000L
    private val wp = GroupWaypoint("i1", "⚠️ Incidencia", "Nora", 43.0, -3.0, t0, incident = true)
    private fun lat(m: Double) = 43.0 - m / 111_195 // a tantos metros al sur

    @Test
    fun tellsOnArrivalAndAgainWhenNear() {
        val w = IncidentWatch()
        var a = w.arrives(wp, 1200.0, t0)
        assertEquals("Nora avisa: incidencia a 1,2 kilómetros", IncidentWatch.spoken(a!!))
        var t = t0; var said = 0; var nearAt = 0.0
        var d = 1200.0
        while (d >= 12) {
            t += 1000; d -= 12
            val (b, s) = w.step(listOf(wp), a, lat(d), -3.0, t); a = b
            if (s) { said++; nearAt = d; assertTrue(IncidentWatch.spoken(b!!), IncidentWatch.spoken(b).startsWith("Atención, incidencia a 500 metros")) }
            if (d in 510.0..800.0) assertNull("lo lejano se quita solo", a)
        }
        assertEquals(1, said); assertTrue(nearAt in 480.0..500.0); assertTrue(a!!.near)
        // Al pasar de largo se quita y no se repite
        for (k in 1..30) { t += 1000; val (b, s) = w.step(listOf(wp), a, lat(-12.0 * k), -3.0, t); a = b; assertFalse(s) }
        assertNull(a)
    }

    @Test
    fun staysQuietWhenItShould() {
        // Detrás y alejándose, o parado cerca con el GPS bailando
        val w = IncidentWatch(); w.arrives(wp, 800.0, t0)
        for (k in 1..40) assertFalse(w.step(listOf(wp), null, lat(800.0 + 10 * k), -3.0, t0 + k * 1000).second)
        val q = IncidentWatch(); q.arrives(wp, 300.0, t0)
        for (k in 1..40) assertFalse(q.step(listOf(wp), null, lat(300.0 + (k % 3) * 3), -3.0, t0 + k * 1000).second)
        // Quien entra tarde no oye lo viejo de lejos, pero sí al acercarse. A las seis horas ya no cuenta
        val late = IncidentWatch(); assertNull(late.arrives(wp, 9000.0, t0 + 1800_000)); assertNotNull(IncidentWatch().arrives(wp, 2000.0, t0 + 1800_000))
        assertTrue((90 downTo 1).any { late.step(listOf(wp), null, lat(it * 10.0), -3.0, t0 + 1900_000).second })
        val old = IncidentWatch(); assertFalse((90 downTo 1).any { old.step(listOf(wp), null, lat(it * 10.0), -3.0, t0 + 7 * 3600_000L).second })
    }

    @Test
    fun arrivesByMessageOrWithThePosition() {
        val now = System.currentTimeMillis()
        val inc = { id: String, ts: Long -> """{"id":"$id","label":"⚠️ Tramo cortado","author":"Leo","lat":40.2,"lon":-3.6,"ts":$ts,"incident":true}""" }
        GroupManager.handle(JSONObject("""{"peerId":"peer_leo","nick":"Leo","kind":"WAYPOINT","ts":$now,"waypoint":${inc("a1", now)}}"""))
        assertEquals("Leo avisa: tramo cortado", IncidentWatch.spoken(GroupManager.state.value.incidentAlert!!))
        GroupManager.dismissIncident()
        // Sin cobertura no llegó: viene con la posición siguiente, una sola vez, y la repetida no molesta
        val pos = JSONObject("""{"peerId":"peer_leo","nick":"Leo","kind":"POS","lat":40.3,"lon":-3.6,"ts":$now,"incidents":[${inc("a1", now)},${inc("a2", now)},${inc("a3", now - 7 * 3600_000L)}]}""")
        GroupManager.handle(pos); assertEquals("a2", GroupManager.state.value.incidentAlert?.wp?.id)
        GroupManager.dismissIncident(); GroupManager.handle(pos); assertNull(GroupManager.state.value.incidentAlert)
        assertEquals(listOf("a1", "a2"), GroupManager.state.value.waypoints.filter { it.author == "Leo" }.map { it.id })
    }
}
