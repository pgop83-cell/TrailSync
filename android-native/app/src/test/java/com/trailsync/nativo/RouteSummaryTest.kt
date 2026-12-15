package com.trailsync.nativo

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteSummaryTest {
    @Test
    fun climbsAndSlopes() {
        // 2 km llanos, 1 km subiendo 100 m (10 %), 1 km bajando 50 m
        val s = mutableListOf<ProfileSample>()
        for (i in 0..20) s += ProfileSample(i * 0.1, 500.0)
        for (i in 1..10) s += ProfileSample(2.0 + i * 0.1, 500.0 + i * 10)
        for (i in 1..10) s += ProfileSample(3.0 + i * 0.1, 600.0 - i * 5)
        val st = RouteSummary.compute(s, 4.0, false)
        assertEquals(100.0, st.ascentM, 0.01)
        assertEquals(50.0, st.descentM, 0.01)
        assertEquals(10.0, st.maxUphillPct, 0.01)
        assertEquals(1, st.climbs.size)
        assertEquals(100.0, st.climbs[0].meters, 0.01)
        assertEquals(0, st.descents.size) // 5 % no cuenta como bajada fuerte
        assertEquals(600.0, st.maxEle!!, 0.0)
    }
}

class PoiTest {
    @Test
    fun allowedSubclasses() {
        val (list, other) = PoiCategory.allowed(setOf(PoiCategory.FUEL, PoiCategory.WATER))
        assertEquals(listOf("fuel", "drinking_water"), list)
        assertEquals(false, other)
        assertEquals(true, PoiCategory.allowed(setOf(PoiCategory.OTHER)).second)
    }
}
