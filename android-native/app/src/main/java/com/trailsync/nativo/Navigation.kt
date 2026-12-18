package com.trailsync.nativo

import kotlin.math.abs
import kotlin.math.cos

enum class TurnKind { SLIGHT_LEFT, LEFT, SHARP_LEFT, UTURN, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, ARRIVE }

data class Turn(val index: Int, val atM: Double, val kind: TurnKind) {
    val text: String get() = when (kind) {
        TurnKind.SLIGHT_LEFT -> "gira ligeramente a la izquierda"
        TurnKind.LEFT -> "gira a la izquierda"
        TurnKind.SHARP_LEFT -> "gira fuerte a la izquierda"
        TurnKind.UTURN -> "da la vuelta"
        TurnKind.SLIGHT_RIGHT -> "gira ligeramente a la derecha"
        TurnKind.RIGHT -> "gira a la derecha"
        TurnKind.SHARP_RIGHT -> "gira fuerte a la derecha"
        TurnKind.ARRIVE -> "llegas al destino"
    }
    val arrow: String get() = when (kind) {
        TurnKind.SLIGHT_LEFT -> "↖"
        TurnKind.LEFT -> "←"
        TurnKind.SHARP_LEFT -> "↙"
        TurnKind.UTURN -> "↶"
        TurnKind.SLIGHT_RIGHT -> "↗"
        TurnKind.RIGHT -> "→"
        TurnKind.SHARP_RIGHT -> "↘"
        TurnKind.ARRIVE -> "🏁"
    }
}

/** Posición del usuario proyectada sobre la ruta. */
data class RouteProgress(val segment: Int, val alongM: Double, val offRouteM: Double)

/**
 * Ruta preparada para navegar: distancias acumuladas, giros detectados por geometría
 * y proyección de la posición sobre la línea.
 */
class NavRoute(val points: List<TrackPoint>) {
    val cumM: DoubleArray = DoubleArray(points.size).also { arr ->
        for (i in 1 until points.size) arr[i] = arr[i - 1] + Geo.distanceM(points[i - 1], points[i])
    }
    val lengthM: Double get() = cumM.lastOrNull() ?: 0.0
    val turns: List<Turn> = detectTurns()

    /** Índice del punto de la ruta a [m] metros del inicio. */
    private fun indexAt(m: Double): Int {
        var lo = 0
        var hi = points.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cumM[mid] < m) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun bearing(a: Int, b: Int) = GeoExt.bearingDeg(points[a].lat, points[a].lon, points[b].lat, points[b].lon)

    private fun detectTurns(): List<Turn> {
        val out = mutableListOf<Turn>()
        if (points.size < 3) return listOf(Turn(points.size - 1, lengthM, TurnKind.ARRIVE))
        var lastTurnM = -1e9
        for (i in 1 until points.size - 1) {
            val here = cumM[i]
            if (here - lastTurnM < MIN_TURN_SPACING_M) continue
            val before = indexAt(here - LOOK_M).coerceAtMost(i - 1)
            val after = indexAt(here + LOOK_M).coerceAtLeast(i + 1)
            if (Geo.distanceM(points[before], points[i]) < 5 || Geo.distanceM(points[i], points[after]) < 5) continue
            val angle = GeoExt.turnAngle(bearing(before, i), bearing(i, after))
            val kind = classify(angle) ?: continue
            // Se toma el vértice con el giro más marcado de los próximos metros
            var bestI = i
            var bestA = abs(angle)
            var j = i + 1
            while (j < points.size - 1 && cumM[j] - here < LOOK_M) {
                val bj = indexAt(cumM[j] - LOOK_M).coerceAtMost(j - 1)
                val aj = indexAt(cumM[j] + LOOK_M).coerceAtLeast(j + 1)
                val a = abs(GeoExt.turnAngle(bearing(bj, j), bearing(j, aj)))
                if (a > bestA) { bestA = a; bestI = j }
                j++
            }
            val finalKind = classify(if (angle < 0) -bestA else bestA) ?: kind
            out += Turn(bestI, cumM[bestI], finalKind)
            lastTurnM = cumM[bestI]
        }
        out += Turn(points.size - 1, lengthM, TurnKind.ARRIVE)
        return out
    }

    /** Proyecta (lat, lon) sobre la ruta, buscando cerca de [hintSegment] si se da. */
    fun project(lat: Double, lon: Double, hintSegment: Int? = null): RouteProgress {
        val range = if (hintSegment == null) 0 until points.size - 1
        else (hintSegment - 30).coerceAtLeast(0) until (hintSegment + 200).coerceAtMost(points.size - 1)
        var best = RouteProgress(0, 0.0, Double.MAX_VALUE)
        val cosLat = cos(Math.toRadians(lat))
        for (i in range) {
            val a = points[i]
            val b = points[i + 1]
            // Proyección plana local (suficiente para tramos cortos)
            val ax = (a.lon - lon) * cosLat; val ay = a.lat - lat
            val bx = (b.lon - lon) * cosLat; val by = b.lat - lat
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val distM = Math.sqrt(px * px + py * py) * 111_195.0
            if (distM < best.offRouteM) {
                best = RouteProgress(i, cumM[i] + t * (cumM[i + 1] - cumM[i]), distM)
            }
        }
        if (hintSegment != null && best.offRouteM > 150) return project(lat, lon, null)
        return best
    }

    /** Punto de la ruta a [m] metros del inicio (interpolado). */
    fun pointAt(m: Double): TrackPoint {
        if (points.size < 2) return points.first()
        val mm = m.coerceIn(0.0, lengthM)
        val i = indexAt(mm).coerceIn(1, points.size - 1)
        val seg = cumM[i] - cumM[i - 1]
        val t = if (seg <= 0) 0.0 else ((mm - cumM[i - 1]) / seg).coerceIn(0.0, 1.0)
        val a = points[i - 1]; val b = points[i]
        return TrackPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, null)
    }

    /** Puntos de la ruta desde [m] metros hasta el final. */
    fun pointsFrom(m: Double): List<TrackPoint> = listOf(pointAt(m)) + points.drop(indexAt(m.coerceIn(0.0, lengthM)))

    fun nextTurn(alongM: Double): Turn? = turns.firstOrNull { it.atM > alongM + 5 }

    companion object {
        private const val LOOK_M = 25.0
        private const val MIN_TURN_SPACING_M = 40.0

        fun classify(angle: Double): TurnKind? {
            val a = abs(angle)
            val right = angle > 0
            return when {
                a < 30 -> null
                a < 60 -> if (right) TurnKind.SLIGHT_RIGHT else TurnKind.SLIGHT_LEFT
                a < 120 -> if (right) TurnKind.RIGHT else TurnKind.LEFT
                a < 165 -> if (right) TurnKind.SHARP_RIGHT else TurnKind.SHARP_LEFT
                else -> TurnKind.UTURN
            }
        }

        fun spokenDistance(m: Double): String = when {
            m < 30 -> "Ahora"
            m < 1000 -> "En ${((m / 50).toInt().coerceAtLeast(1)) * 50} metros"
            else -> "En " + String.format(java.util.Locale.ROOT, "%.1f", m / 1000).replace('.', ',') + " kilómetros"
        }
    }
}
