package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrouterErrorTest {
    @Test
    fun busyServerIsRetriedAndExplained() {
        val m = "operation killed by thread-priority-watchdog after 0 seconds"
        assertTrue(Brouter.RouteError(400, m).busy)
        assertTrue("saturado" in Brouter.friendly(m))
        assertTrue(Brouter.RouteError(503, "HTTP 503").busy)
    }

    @Test
    fun otherServerOnlyWhenItCanHelp() {
        assertTrue(Brouter.RouteError(400, "datafile E5_N45.rd5 not found").tryOther)
        assertTrue(Brouter.RouteError(404, "HTTP 404").tryOther)
        val island = Brouter.RouteError(400, "target island detected for section 0")
        assertFalse(island.tryOther); assertFalse(island.busy)
        assertEquals("otro", Brouter.friendly("otro"))
    }
}
