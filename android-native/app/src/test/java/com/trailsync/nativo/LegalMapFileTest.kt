package com.trailsync.nativo

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Comprueba el mapa legal de verdad antes de publicarlo: LEGAL_MAPA=ruta.pmtiles ./gradlew testDebugUnitTest */
class LegalMapFileTest {
    private val rules = LegalRules(File("src/main/assets/normas.json").readText())

    @Test
    fun cuenca() {
        val f = System.getenv("LEGAL_MAPA")?.let { File(it) }
        assumeTrue(f != null && f.exists())
        LegalMap(f!!).use { map ->
            // Pista que va por la Cañada Real de Rodrigo Ardaz
            val path = listOf(40.20949 to -2.11432, 40.206674 to -2.116486, 40.203 to -2.1182, 40.19713 to -2.11791).map { TrackPoint(it.first, it.second, way = "highway=track") }
            val t0 = System.nanoTime()
            val data = map.around(listOf(path), rules, "12-23")
            println("LEGAL teselas ${data.tiles.size}, lineas ${data.lines.size}, ${(System.nanoTime() - t0) / 1_000_000} ms")
            for (p in path) println("LEGAL ${p.lat},${p.lon} zona ${data.zoneAt(p.lat, p.lon)?.let { "${it.region}/${it.bits}" }} ${data.namesAt(p.lat, p.lon).map { it.name }}")
            Legal.classifyRoute(path, data).forEach { println("LEGAL ${it.fromM.toInt()}-${it.toM.toInt()} ${it.level} ${it.verdict.layer} | ${it.verdict.reason} | ${it.verdict.law}") }
            assertEquals(42, data.zoneAt(40.20949, -2.11432)?.region)
            assertTrue(data.lines.any { "RODRIGO" in it.name })
        }
    }
}
