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
)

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
