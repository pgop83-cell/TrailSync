package com.trailsync.nativo

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Un punto de track: coordenadas, altitud (m), hora (ms) y velocidad (m/s) si se conocen. */
data class TrackPoint(
    val lat: Double,
    val lon: Double,
    val ele: Double? = null,
    val time: Long? = null,
    val speed: Float? = null,
    /** Tipo de vía por el que se llega a este punto, tal como lo da el cálculo de rutas («highway=track tracktype=grade3»). */
    val way: String? = null,
    /** Rumbo del GPS en grados (0 = norte) y sensores de la moto, solo en lo grabado. */
    val course: Float? = null,
    /** Precisión horizontal del GPS en metros. */
    val accuracy: Float? = null,
    val moto: MotoData? = null,
)

/** Telemetría de un punto grabado: sensores del móvil y, con lector OBD2, datos de la moto. */
data class MotoData(val motion: MotionSample, val rpm: Double? = null, val throttle: Double? = null, val gear: Int? = null)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Distancia en metros entre dos puntos (fórmula del haversine). */
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun distanceM(a: TrackPoint, b: TrackPoint) = distanceM(a.lat, a.lon, b.lat, b.lon)

    fun lengthM(points: List<TrackPoint>): Double {
        var total = 0.0
        for (i in 1 until points.size) total += distanceM(points[i - 1], points[i])
        return total
    }

    /**
     * Desnivel positivo acumulado en metros. Se ignoran oscilaciones menores que [thresholdM]
     * para que el ruido del GPS no infle la subida.
     */
    fun elevationGainM(points: List<TrackPoint>, thresholdM: Double = 3.0): Double {
        var gain = 0.0
        var ref: Double? = null
        for (p in points) {
            val e = p.ele ?: continue
            val r = ref
            if (r == null) {
                ref = e
            } else if (e - r >= thresholdM) {
                gain += e - r
                ref = e
            } else if (r - e >= thresholdM) {
                ref = e
            }
        }
        return gain
    }

    fun formatDistance(m: Double): String =
        if (m < 1000) "${m.toInt()} m" else String.format(java.util.Locale.ROOT, "%.1f km", m / 1000).replace('.', ',')

    fun formatDuration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
    }
}

/** Utilidades de rumbo y desplazamiento, compartidas por la navegación y las rutas circulares. */
object GeoExt {
    private const val R = 6_371_000.0

    /** Rumbo inicial en grados (0 = norte, sentido horario) de a hacia b. */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0
    }

    /** Punto a [distM] metros de (lat, lon) con rumbo [bearingDeg]. */
    fun destination(lat: Double, lon: Double, distM: Double, bearingDeg: Double): Pair<Double, Double> {
        val d = distM / R
        val b = Math.toRadians(bearingDeg)
        val p1 = Math.toRadians(lat)
        val l1 = Math.toRadians(lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(b))
        val l2 = l1 + kotlin.math.atan2(sin(b) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return Math.toDegrees(p2) to ((Math.toDegrees(l2) + 540.0) % 360.0 - 180.0)
    }

    /** Diferencia de rumbo normalizada a (-180, 180]: positivo = giro a la derecha. */
    fun turnAngle(inDeg: Double, outDeg: Double): Double {
        var d = (outDeg - inDeg) % 360.0
        if (d > 180) d -= 360
        if (d <= -180) d += 360
        return d
    }
}
