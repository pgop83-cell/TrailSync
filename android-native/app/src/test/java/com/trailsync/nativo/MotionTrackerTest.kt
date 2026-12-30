package com.trailsync.nativo

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moto simulada con sus fuerzas y giros reales, vista por un móvil montado en distintas posturas. */
class MotionTrackerTest {
    private val g = 9.80665

    /** Ejes de la moto (avance, izquierda, arriba) escritos en los ejes del móvil. */
    private class Mount(val f: DoubleArray, val l: DoubleArray, val u: DoubleArray)

    private fun cross(a: DoubleArray, b: DoubleArray) =
        doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    private fun unit(a: DoubleArray) = sqrt(a.sumOf { it * it }).let { n -> DoubleArray(3) { i -> a[i] / n } }

    /** [u]: arriba de la moto en el móvil; [f]: avance aproximado. */
    private fun mount(u: DoubleArray, f: DoubleArray): Mount {
        val up = unit(u); val left = unit(cross(up, f))
        return Mount(cross(left, up), left, up)
    }

    private val portrait = mount(doubleArrayOf(0.0, 0.87, 0.5), doubleArrayOf(0.0, 0.5, -0.87))
    private val landscape = mount(doubleArrayOf(0.87, 0.0, 0.5), doubleArrayOf(0.5, 0.0, -0.87))
    private val flat = mount(doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 1.0, 0.0))
    /** Tumbado y girado 90°: la postura de partida es falsa y hay que aprenderla. */
    private val sideways = mount(doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0))

    private inner class Ride(var m: Mount, val gyro: Boolean = true) {
        val tracker = MotionTracker()
        val rnd = Random(7)
        var t = 0.0
        var speed = 0.0
        var lean = 0.0
        val dt = 0.02
        private var step = 0

        /** [leanAt] en radianes, derecha positiva; [force]: fuerza vertical en g cuando no es la normal. */
        fun go(seconds: Double, accel: Double = 0.0, slope: Double = 0.0, force: Double? = null, vibration: Double = 1.0, leanAt: (Double) -> Double = { 0.0 }) {
            val n = (seconds / dt).toInt()
            for (i in 0 until n) {
                val next = leanAt((i + 1) * dt)
                val roll = (next - lean) / dt
                lean = next
                t += dt; step++
                speed = (speed + accel * dt).coerceAtLeast(0.0)
                val yaw = if (speed > 1) g * tan(lean) / speed else 0.0
                val ns = (t * 1e9).toLong() + 1_000_000_000L
                val au = force?.times(g) ?: (g / cos(lean) * cos(slope))
                val af = if (force == null) accel + g * sin(slope) else 0.0
                fun noise(s: Double) = rnd.nextGaussian() * s
                // Vertical del mundo en ejes de la moto: subir una cuesta la echa hacia delante
                val wu = -yaw * cos(lean) * cos(slope); val wl = -yaw * sin(lean); val wf = roll - yaw * sin(slope)
                fun out(f: Double, l: Double, u: Double, s: Double) = FloatArray(3) { k -> (f * m.f[k] + l * m.l[k] + u * m.u[k] + noise(s)).toFloat() }
                out(af, 0.0, au, vibration).let { tracker.accel(it[0], it[1], it[2], ns) }
                if (gyro) out(wf, wl, wu, 0.05).let { tracker.gyro(it[0], it[1], it[2], ns + 1000) }
                if (step % 50 == 0) tracker.speed(speed, ns)
            }
        }

        fun warmUp() {
            go(3.0)
            repeat(3) { go(6.0, accel = 2.5); go(5.0); go(5.0, accel = -2.5) }
            go(4.0, accel = 0.0)
            tracker.take()
        }
    }

    private fun deg(d: Double) = Math.toRadians(d)

    @Test
    fun leanInAnyMount() {
        for ((name, m) in listOf("vertical" to portrait, "horizontal" to landscape, "plano" to flat, "girado" to sideways)) {
            val r = Ride(m)
            r.warmUp()
            // Curva a derechas: entra en 1 s, 4 s a 35° y sale
            r.go(1.0) { deg(35.0) * it }
            r.go(4.0) { deg(35.0) }
            val right = r.tracker.take()
            assertEquals(name, 35.0, right.leanDeg!!, 4.0)
            assertEquals(name, 35.0, right.leanMaxDeg!!, 6.0)
            assertTrue(name, right.yawDegS!! > 5)
            r.go(1.0) { deg(35.0) * (1 - it) }
            r.go(2.0)
            assertEquals(name, 0.0, r.tracker.take().leanDeg!!, 3.0)
            r.go(0.8) { deg(-25.0) * it / 0.8 }
            r.go(3.0) { deg(-25.0) }
            val left = r.tracker.take()
            assertEquals(name, -25.0, left.leanDeg!!, 4.0)
            assertTrue(name, left.yawDegS!! < -5)
        }
    }

    /** Enlazadas rápidas: un cambio de lado por segundo. */
    @Test
    fun quickChanges() {
        val r = Ride(portrait)
        r.warmUp()
        var worst = 0.0
        repeat(40) {
            val from = r.t
            r.go(0.24) { s -> deg(30.0) * sin(Math.PI * (from + s)) }
            worst = maxOf(worst, abs(Math.toDegrees(r.lean) - r.tracker.take().leanDeg!!))
        }
        assertTrue("error $worst", worst < 7)
    }

    /** En cuesta, el eje vertical del móvil no se confunde con la inclinación. */
    @Test
    fun leanOnSlope() {
        val r = Ride(portrait)
        r.warmUp()
        r.go(40.0, slope = deg(10.0))
        r.go(1.0, slope = deg(10.0)) { deg(30.0) * it }
        r.go(4.0, slope = deg(10.0)) { deg(30.0) }
        assertEquals(30.0, r.tracker.take().leanDeg!!, 6.0)
    }

    /** Un frenazo de medio segundo, más corto que un punto, también cuesta arriba. */
    @Test
    fun shortBraking() {
        for (slope in listOf(0.0, 8.0)) for (m in listOf(portrait, sideways)) {
            val r = Ride(m)
            r.warmUp()
            r.go(5.0, accel = 2.0, slope = deg(slope)); r.go(20.0, slope = deg(slope))
            r.tracker.take()
            r.go(0.7, accel = -7.0, slope = deg(slope)); r.go(0.3, slope = deg(slope))
            val s = r.tracker.take()
            assertEquals("cuesta $slope", -6.5, s.accMin!!, 1.3)
            assertTrue("cuesta $slope: ${s.accMax}", s.accMax!! < 1.5)
        }
    }

    @Test
    fun jumps() {
        val r = Ride(portrait)
        r.warmUp()
        r.go(0.6, force = 0.0)
        r.go(0.1, force = 3.0)
        r.go(2.0)
        val s = r.tracker.take()
        assertEquals(1, s.jumps.size)
        assertEquals(0.6, s.jumps[0].airS, 0.08)
        assertTrue(s.jumps[0].impactG > 2.3)
        assertTrue(s.gMax!! > 2.3)
        assertEquals(0, r.tracker.take().jumps.size)
        // Un bache no es un salto, ni la vibración fuerte de una pista rota
        r.go(0.1, force = 0.0); r.go(0.1, force = 2.0); r.go(20.0, vibration = 5.0)
        assertEquals(0, r.tracker.take().jumps.size)
    }

    @Test
    fun droppedPhoneWhileStoppedIsNotAJump() {
        val r = Ride(portrait)
        r.go(5.0)
        r.go(0.5, force = 0.0); r.go(0.1, force = 5.0); r.go(1.0)
        val s = r.tracker.take()
        assertEquals(0, s.jumps.size)
        assertNull(s.leanDeg)
    }

    @Test
    fun withoutGyroscopeThereIsNoLean() {
        val r = Ride(portrait, gyro = false)
        r.warmUp(); r.go(5.0)
        val s = r.tracker.take()
        assertNull(s.leanDeg); assertNull(s.leanMaxDeg); assertNull(s.yawDegS)
        assertTrue(s.gMax != null && s.roughG != null)
    }

    /** Cambiar el móvil de postura a media ruta obliga a aprender de nuevo, y lo hace solo. */
    @Test
    fun learnsAgainAfterMovingThePhone() {
        val r = Ride(portrait)
        r.warmUp()
        r.m = landscape
        r.go(4.0, accel = 2.5); r.go(12.0)
        r.go(1.0) { deg(30.0) * it }
        r.go(4.0) { deg(30.0) }
        assertEquals(30.0, r.tracker.take().leanDeg!!, 5.0)
    }
}
