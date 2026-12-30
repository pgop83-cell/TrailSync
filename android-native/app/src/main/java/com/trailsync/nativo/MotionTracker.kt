package com.trailsync.nativo

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt

/** Un salto: segundos en el aire y golpe al caer, en g. */
data class Jump(val airS: Double, val impactG: Double)

/** Lo que han medido los sensores desde el punto anterior. Lo que no se ha podido medir va a null. */
data class MotionSample(
    /** Inclinación de la moto en grados: derecha positiva, izquierda negativa. */
    val leanDeg: Double? = null,
    /** La mayor inclinación desde el punto anterior, con su signo. */
    val leanMaxDeg: Double? = null,
    /** Giro medio en grados por segundo, derecha positivo. */
    val yawDegS: Double? = null,
    val gMax: Double? = null,
    /** Mayor frenada (negativa) y mayor aceleración desde el punto anterior, en m/s², sin contar la cuesta. */
    val accMin: Double? = null,
    val accMax: Double? = null,
    /** Vibración (RMS) en g. */
    val roughG: Double? = null,
    val jumps: List<Jump> = emptyList(),
)

/**
 * Saca la inclinación, el giro, las vibraciones y los saltos del acelerómetro y el giroscopio del móvil,
 * fijo a la moto en cualquier postura. No hay que calibrar nada:
 *  - En marcha, el peso aparente va siempre hacia las ruedas, también tumbado en una curva. Su media da
 *    el eje vertical de la moto visto desde el móvil.
 *  - El eje de avance se supone de espaldas a la pantalla y se corrige con las frenadas y acelerones.
 *  - En una curva sostenida, sen(inclinación) = velocidad · giro / g. Eso da la referencia sin deriva, y
 *    el giroscopio, los cambios rápidos.
 */
class MotionTracker {
    private class V(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var z: Double = 0.0) {
        fun dot(o: V) = x * o.x + y * o.y + z * o.z
        val norm get() = sqrt(dot(this))
        fun set(a: Double, b: Double, c: Double) { x = a; y = b; z = c }
        fun add(o: V, k: Double) { x += o.x * k; y += o.y * k; z += o.z * k }
        fun follow(ax: Double, ay: Double, az: Double, k: Double) { x += (ax - x) * k; y += (ay - y) * k; z += (az - z) * k }
    }

    // Ejes de la moto vistos desde el móvil
    private val up = V()
    private val forward = V()
    private val evidence = V()
    private var movingS = 0.0

    private val fast = V()
    private val slow = V()
    private var slowMag = G
    private var misfitS = 0.0
    private var accelAt = 0L
    private var gyroAt = 0L

    private var speed: Double? = null
    private var speedAt = 0L
    private val sumAcc = V()
    private var sumAccS = 0.0

    /** Empuje a lo largo de la moto, y la parte que no es acelerar sino cuesta (se ve al compararlo con la velocidad). */
    private var along = 0.0
    private var slopePart = 0.0
    private var slopeS = 0.0
    private var accMin: Double? = null
    private var accMax: Double? = null

    private var lean = 0.0
    private var leanMax: Double? = null
    private var yawSum = 0.0
    private var yawS = 0.0
    private var gMax = 0.0
    private var roughSum = 0.0
    private var roughS = 0.0
    private var jumps = mutableListOf<Jump>()

    private var airFrom = 0L
    private var landedAt = 0L
    private var airS = 0.0
    private var impact = 0.0

    private val leanValid get() = gyroAt != 0L && movingS >= WARM_UP_S && (speed ?: 0.0) >= MIN_LEAN_SPEED

    /** Velocidad en m/s (null si no se conoce). [t] en nanosegundos, con el mismo reloj que los sensores. */
    @Synchronized
    fun speed(ms: Double?, t: Long) {
        val before = speed
        val dt = (t - speedAt) / 1e9
        if (ms != null && before != null && dt in 0.3..3.0 && sumAccS > 0.2 && movingS > 0) {
            // Si al acelerar el móvil nota un empujón hacia un lado, ese lado es el de avance
            val dv = (ms - before) / dt
            if (abs(dv) < 12) evidence.add(sumAcc, dv * dt / sumAccS)
            updateForward()
            if (abs(dv) < 12 && movingS >= WARM_UP_S) {
                slopeS += dt
                slopePart += (sumAcc.dot(forward) / sumAccS - dv - slopePart) * (dt / slopeS.coerceAtMost(SLOPE_TAU_S)).coerceAtMost(1.0)
            }
        }
        sumAcc.set(0.0, 0.0, 0.0); sumAccS = 0.0
        speed = ms
        speedAt = t
    }

    @Synchronized
    fun accel(x: Float, y: Float, z: Float, t: Long) {
        val ax = x.toDouble(); val ay = y.toDouble(); val az = z.toDouble()
        val mag = sqrt(ax * ax + ay * ay + az * az)
        val dt = (t - accelAt) / 1e9
        val first = accelAt == 0L || dt > 0.5
        if (!first && dt <= 0) return
        accelAt = t
        if (first) {
            fast.set(ax, ay, az); slow.set(ax, ay, az); slowMag = mag
            airFrom = 0L; landedAt = 0L
            return
        }
        fast.follow(ax, ay, az, gain(dt, 0.03))
        slow.follow(ax, ay, az, gain(dt, 2.0))
        slowMag += (mag - slowMag) * gain(dt, 1.0)
        gMax = maxOf(gMax, mag / G)
        roughSum += (mag - slowMag) * (mag - slowMag) * dt
        roughS += dt
        sumAcc.x += ax * dt; sumAcc.y += ay * dt; sumAcc.z += az * dt; sumAccS += dt
        jump(mag, t)
        along += (ax * forward.x + ay * forward.y + az * forward.z - along) * gain(dt, 0.25)
        // En el aire y en el golpe de la caída no se mide ni frenada ni aceleración
        if (slopeS >= SLOPE_TAU_S && airFrom == 0L && landedAt == 0L && (speed ?: 0.0) > 0.5) {
            val a = along - slopePart
            accMin = minOf(accMin ?: a, a); accMax = maxOf(accMax ?: a, a)
        }
        if ((speed ?: 0.0) > 4.0 && mag in 0.5 * G..2.0 * G) axes(ax, ay, az, dt)
    }

    @Synchronized
    fun gyro(x: Float, y: Float, z: Float, t: Long) {
        val dt = (t - gyroAt) / 1e9
        val first = gyroAt == 0L || dt > 0.5
        if (!first && dt <= 0) return
        gyroAt = t
        if (first || movingS <= 0) return
        val w = V(x.toDouble(), y.toDouble(), z.toDouble())
        val yawRight = -w.dot(up)
        val v = speed ?: 0.0
        val steady = asin((v * yawRight / G).coerceIn(-MAX_SIN, MAX_SIN))
        lean = (lean + w.dot(forward) * dt).coerceIn(-1.3, 1.3)
        lean += (steady - lean) * gain(dt, 0.7)
        yawSum += yawRight / cos(lean).coerceAtLeast(0.35) * dt
        yawS += dt
        if (leanValid && abs(lean) > abs(leanMax ?: 0.0)) leanMax = lean
    }

    /** Resumen desde la última vez que se llamó. */
    @Synchronized
    fun take(): MotionSample {
        val now = lean.takeIf { leanValid }
        val out = MotionSample(
            leanDeg = now?.let(Math::toDegrees),
            leanMaxDeg = (leanMax ?: now)?.let(Math::toDegrees),
            yawDegS = if (yawS > 0.2 && movingS >= WARM_UP_S) Math.toDegrees(yawSum / yawS) else null,
            gMax = gMax.takeIf { roughS > 0 },
            accMin = accMin, accMax = accMax,
            roughG = if (roughS > 0) sqrt(roughSum / roughS) / G else null,
            jumps = jumps,
        )
        accMin = null; accMax = null
        leanMax = null; yawSum = 0.0; yawS = 0.0; gMax = 0.0; roughSum = 0.0; roughS = 0.0
        jumps = mutableListOf()
        return out
    }

    private fun axes(ax: Double, ay: Double, az: Double, dt: Double) {
        if (movingS <= 0) up.set(slow.x, slow.y, slow.z) else {
            // Mucho rato lejos de la media: han movido el móvil en el soporte y hay que volver a aprender
            val c = slow.dot(up) / (slow.norm * up.norm).coerceAtLeast(1e-6)
            misfitS = if (acos(c.coerceIn(-1.0, 1.0)) > 0.6) misfitS + dt else 0.0
            if (misfitS > 4) {
                misfitS = 0.0; movingS = 0.0; lean = 0.0; leanMax = null
                evidence.set(0.0, 0.0, 0.0)
                slopeS = 0.0; slopePart = 0.0
                up.set(slow.x, slow.y, slow.z)
            }
            // La media se hace con el vector unitario, así que up tiene norma 1
            val n = sqrt(ax * ax + ay * ay + az * az)
            up.follow(ax / n, ay / n, az / n, dt / (movingS + dt).coerceIn(1.0, UP_TAU_S))
        }
        val n = up.norm.coerceAtLeast(1e-6)
        up.set(up.x / n, up.y / n, up.z / n)
        movingS += dt
        updateForward()
    }

    private fun updateForward() {
        // De partida: hacia donde mira la trasera del móvil o, si va casi plano, hacia su parte de arriba
        val f = if (abs(up.z) < 0.94) V(0.0, 0.0, -1.0) else V(0.0, 1.0, 0.0)
        f.add(up, -f.dot(up))
        val e = V(evidence.x, evidence.y, evidence.z)
        e.add(up, -e.dot(up))
        val n = f.norm.coerceAtLeast(1e-6)
        f.set(f.x / n * PRIOR + e.x, f.y / n * PRIOR + e.y, f.z / n * PRIOR + e.z)
        val m = f.norm
        if (m > 1e-6) forward.set(f.x / m, f.y / m, f.z / m)
    }

    /** En el aire el acelerómetro marca casi cero; al caer, un golpe. */
    private fun jump(mag: Double, t: Long) {
        val m = fast.norm / G
        if (landedAt != 0L) {
            impact = maxOf(impact, mag / G)
            if (t - landedAt > 300_000_000L) { jumps += Jump(airS, impact); landedAt = 0L }
            return
        }
        if (airFrom == 0L) {
            if (m < 0.4 && (speed ?: 0.0) > 3.0) airFrom = t
        } else if (m > 0.7) {
            airS = (t - airFrom) / 1e9
            airFrom = 0L
            if (airS in MIN_AIR_S..3.0) { landedAt = t; impact = mag / G }
        }
    }

    private fun gain(dt: Double, tau: Double) = 1 - exp(-dt / tau)

    private companion object {
        const val G = 9.80665
        const val WARM_UP_S = 3.0
        const val UP_TAU_S = 30.0
        const val SLOPE_TAU_S = 6.0
        const val MIN_LEAN_SPEED = 1.5
        const val MIN_AIR_S = 0.2
        /** Tope de la referencia: unos 65°. */
        const val MAX_SIN = 0.906
        /** Peso de la postura supuesta frente a lo aprendido en frenadas y acelerones, en (m/s²)²·s. */
        const val PRIOR = 10.0
    }
}
