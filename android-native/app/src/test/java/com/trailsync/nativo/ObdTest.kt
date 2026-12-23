package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ObdTest {
    private fun pid(id: Int) = ObdPids[id]!!

    /** Lector con respuestas fijas; lo que no está contesta «NO DATA». */
    private class Fake(val replies: Map<String, String?>) : ObdLink {
        val sent = mutableListOf<String>()
        override fun send(command: String) { sent += command }
        override fun readReply(timeoutMs: Long): String? {
            val c = sent.last()
            return if (c in replies) replies[c] else if (c.startsWith("AT")) "OK" else "NO DATA"
        }
        override fun close() {}
    }

    @Test fun valoresBasicos() {
        assertEquals(4800.0, ObdParser.value("410C4B00\r\r", pid(ObdPids.RPM))!!, 0.0)
        assertEquals(42.0, ObdParser.value("41 0D 2A", pid(ObdPids.SPEED))!!, 0.0)
        assertEquals(88.0, ObdParser.value("410580", pid(ObdPids.COOLANT))!!, 0.0)
        assertEquals("88 °C", pid(ObdPids.COOLANT).format(88.0))
        assertEquals(14.2, ObdParser.voltage("14.2V")!!, 0.0)
    }

    @Test fun respuestasNoValidas() {
        for (r in listOf("NO DATA", "UNABLE TO CONNECT", "SEARCHING...\rUNABLE TO CONNECT", "?", "", "STOPPED", "410C1A", "410D2A", "7F0112"))
            assertNull(r, ObdParser.value(r, pid(ObdPids.RPM)))
        assertNull(ObdParser.voltage("?"))
    }

    @Test fun marchaSoloSiLaMotoLaDa() {
        assertEquals(3.0, ObdParser.value("41A401300000", pid(ObdPids.GEAR))!!, 0.0)
        assertEquals("N", pid(ObdPids.GEAR).format(0.0))
        assertNull(ObdParser.value("41A402300BB8", pid(ObdPids.GEAR))) // solo da la relación, no la marcha
    }

    @Test fun admitidosDeVariasCentralitas() {
        assertEquals(setOf(1, 0x0C, 0x0D, 0x20), ObdParser.supported("SEARCHING...\r410080100001\r410000080000\r", 0))
        assertEquals(setOf(0x2F), ObdParser.supported("412000020000", 0x20))
    }

    @Test fun codigosDeError() {
        assertEquals(listOf("P0113", "P0562"), ObdParser.codes("430201130562", 3, can = true))
        assertEquals(listOf("P0113"), ObdParser.codes("43011300000000", 3, can = false))
        assertEquals(emptyList<String>(), ObdParser.codes("4300", 3, can = true))
        assertEquals(listOf("U0100", "C0035", "B1234"), ObdParser.codes("4303C10040359234", 3, can = true))
        // Cuatro códigos no caben en una trama CAN: el lector los parte en líneas numeradas y rellena el final
        assertEquals(listOf("P0113", "P0118", "P0123", "P0335"), ObdParser.codes("00A\r0:430401130118\r1:01230335AAAAAA\r", 3, can = true))
        assertEquals("Sensor de temperatura del aire de admisión: señal alta", ObdCodes.describe("P0113"))
        assertTrue(ObdCodes.describe("P1234").contains("marca"))
    }

    @Test fun sesionConLaMotoSimulada() {
        var now = 0L
        val s = ObdSession(ObdSimLink { now })
        s.openAdapter(); s.openVehicle()
        assertTrue(s.isCan)
        assertTrue(s.supported.containsAll(listOf(ObdPids.RPM, ObdPids.SPEED, ObdPids.COOLANT, 0x2F, 0x46)))
        assertFalse(ObdPids.GEAR in s.supported)
        assertEquals(1400.0, s.read(pid(ObdPids.RPM))!!, 1.0)
        now = 6000
        assertEquals(9300.0, s.read(pid(ObdPids.RPM))!!, 1.0)
        for (p in ObdPids.selectable(s.supported)) assertTrue(p.label, s.read(p) != null)
        assertEquals(listOf(ObdCode("P0113", false), ObdCode("P0562", true)), s.faults().codes)
        assertEquals(true, s.faults().milOn)
        assertTrue(s.clearFaults())
        assertEquals(ObdFaults(false, emptyList()), s.faults())
    }

    @Test fun contactoQuitado() {
        val s = ObdSession(Fake(mapOf("ATZ" to "ELM327 v1.5", "0100" to "SEARCHING...\rUNABLE TO CONNECT")))
        s.openAdapter()
        try { s.openVehicle(); fail() } catch (_: ObdNoVehicle) {}
    }

    @Test fun protocoloAntiguo() {
        val s = ObdSession(Fake(mapOf("ATZ" to "ATZ\r\rELM327 v2.1", "0100" to "BUS INIT: ...OK\r4100BE1FA813", "ATDPN" to "A5", "03" to "43011300000000", "0101" to "410181000000")))
        s.openAdapter(); s.openVehicle()
        assertFalse(s.isCan)
        assertEquals(listOf("P0113"), s.faults().codes.map { it.code })
    }

    @Test fun sinRespuestaNoSeDiceQueNoHayErrores() {
        val s = ObdSession(Fake(mapOf("03" to "CAN ERROR")))
        try { s.faults(); fail() } catch (_: ObdNoVehicle) {}
    }

    @Test fun noEsUnLector() {
        val s = ObdSession(Fake(mapOf("ATZ" to "hola", "ATI" to "?")))
        try { s.openAdapter(); fail() } catch (_: ObdLinkLost) {}
    }

    @Test fun lectorMudo() {
        val s = ObdSession(Fake(listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0").associateWith { null }))
        try { s.openAdapter(); fail() } catch (_: ObdLinkLost) {}
    }
}
