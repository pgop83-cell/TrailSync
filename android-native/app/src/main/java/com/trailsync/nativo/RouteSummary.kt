package com.trailsync.nativo

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import org.json.JSONObject

data class ProfileSample(val km: Double, val ele: Double)

data class Climb(val startKm: Double, val endKm: Double, val meters: Double, val maxPct: Double)

data class RouteStats(
    val distanceKm: Double,
    val ascentM: Double,
    val descentM: Double,
    val minEle: Double?,
    val maxEle: Double?,
    val maxUphillPct: Double,
    val maxDownhillPct: Double,
    val climbs: List<Climb>,
    val descents: List<Climb>,
    val samples: List<ProfileSample>,
    val estimatedElevation: Boolean,
)

/** Resumen de una ruta: perfil de altura, desnivel, pendientes y subidas fuertes (mismos criterios que la PWA). */
object RouteSummary {

    /** Muestrea la ruta en como mucho [max] puntos con su distancia acumulada. */
    fun sample(points: List<TrackPoint>, max: Int = 100): List<Pair<TrackPoint, Double>> {
        if (points.isEmpty()) return emptyList()
        val step = maxOf(1, points.size / max)
        val out = ArrayList<Pair<TrackPoint, Double>>()
        var cum = 0.0
        for (i in points.indices) {
            if (i > 0) cum += Geo.distanceM(points[i - 1], points[i])
            if (i % step == 0 || i == points.size - 1) out += points[i] to cum / 1000.0
        }
        return out
    }

    /** Perfil de altura de un track que ya trae altitudes (sin pedirlas a internet). */
    fun profileOf(points: List<TrackPoint>): List<ProfileSample> =
        sample(points).filter { it.first.ele != null }.map { ProfileSample(it.second, it.first.ele!!) }

    fun compute(samples: List<ProfileSample>, distanceKm: Double, estimated: Boolean): RouteStats {
        var ascent = 0.0; var descent = 0.0; var maxUp = 0.0; var maxDown = 0.0
        val climbs = mutableListOf<Climb>(); val descents = mutableListOf<Climb>()
        var climb: Climb? = null; var desc: Climb? = null
        fun keep(c: Climb) = c.meters >= 15 || (c.endKm - c.startKm) >= 0.25
        for (i in 1 until samples.size) {
            val prev = samples[i - 1]; val cur = samples[i]
            val dEle = cur.ele - prev.ele
            val distM = maxOf(15.0, (cur.km - prev.km) * 1000)
            if (abs(dEle) >= 3) { if (dEle > 0) ascent += dEle else descent -= dEle }
            if (distM < 35) continue
            val pct = dEle / distM * 100
            if (pct > maxUp && pct <= 45) maxUp = pct
            if (pct < maxDown && pct >= -45) maxDown = pct
            val c0 = climb
            if (pct in 7.0..45.0) {
                climb = if (c0 == null) Climb(prev.km, cur.km, maxOf(0.0, dEle), pct)
                else c0.copy(endKm = cur.km, meters = c0.meters + maxOf(0.0, dEle), maxPct = maxOf(c0.maxPct, pct))
            } else if (c0 != null) { if (keep(c0)) climbs += c0; climb = null }
            val d0 = desc
            if (pct in -45.0..-7.0) {
                desc = if (d0 == null) Climb(prev.km, cur.km, maxOf(0.0, -dEle), -pct)
                else d0.copy(endKm = cur.km, meters = d0.meters + maxOf(0.0, -dEle), maxPct = maxOf(d0.maxPct, -pct))
            } else if (d0 != null) { if (keep(d0)) descents += d0; desc = null }
        }
        climb?.let { if (keep(it)) climbs += it }
        desc?.let { if (keep(it)) descents += it }
        return RouteStats(
            distanceKm, ascent, descent, samples.minOfOrNull { it.ele }, samples.maxOfOrNull { it.ele },
            maxUp, maxDown, climbs, descents, samples, estimated,
        )
    }

    /** Calcula el resumen; si la ruta no trae altitudes, las pide a Open-Meteo. Bloquea (red). */
    fun build(points: List<TrackPoint>): RouteStats {
        val sampled = sample(points)
        val distanceKm = Geo.lengthM(points) / 1000
        val withEle = sampled.count { it.first.ele != null }
        val samples: List<ProfileSample> = if (withEle >= sampled.size * 0.8) {
            sampled.filter { it.first.ele != null }.map { ProfileSample(it.second, it.first.ele!!) }
        } else {
            val eles = runCatching { fetchElevation(sampled.map { it.first }) }.getOrNull()
            if (eles == null) return compute(emptyList(), distanceKm, true)
            sampled.mapIndexed { i, s -> ProfileSample(s.second, eles[i]) }
        }
        return compute(samples, distanceKm, withEle < sampled.size * 0.8)
    }

    private fun fetchElevation(points: List<TrackPoint>): List<Double> {
        val lats = points.joinToString(",") { String.format(Locale.ROOT, "%.5f", it.lat) }
        val lons = points.joinToString(",") { String.format(Locale.ROOT, "%.5f", it.lon) }
        val c = (URL("https://api.open-meteo.com/v1/elevation?latitude=$lats&longitude=$lons").openConnection() as HttpURLConnection)
            .apply { connectTimeout = 10_000; readTimeout = 20_000 }
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val arr = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }).getJSONArray("elevation")
            require(arr.length() == points.size)
            return (0 until arr.length()).map { arr.optDouble(it, 0.0) }
        } finally { c.disconnect() }
    }

    /** Tiempo estimado en horas con la velocidad media de cada tipo de ruta y el desnivel. */
    fun estimatedHours(stats: RouteStats, profile: RouteProfile): Double {
        val kmh = when (profile) {
            RouteProfile.ROAD_FAST -> 75.0
            RouteProfile.ROAD_FUN -> 60.0
            RouteProfile.ROAD_CURVY -> 50.0
            RouteProfile.TRAIL_EASY -> 35.0
            RouteProfile.TRAIL_MEDIUM -> 25.0
            RouteProfile.TRAIL_HARD -> 15.0
        }
        return stats.distanceKm / kmh + stats.ascentM / 1000.0 * 0.25
    }
}
