package com.trailsync.nativo

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import org.json.JSONObject

/** Los 6 perfiles de la PWA, con el perfil de BRouter que usa cada uno. */
enum class RouteProfile(val label: String, val brouter: String, val color: String) {
    ROAD_FAST("Carretera · Rápida", "car-fast", "#0284C7"),
    ROAD_FUN("Carretera · Divertida", "moped", "#0EA5E9"),
    ROAD_CURVY("Carretera · Con más curvas", "moped", "#6366F1"),
    TRAIL_EASY("Off-Road · Trail fácil", "gravel", "#22C55E"),
    TRAIL_MEDIUM("Off-Road · Trail medio", "trekking", "#F97316"),
    TRAIL_HARD("Off-Road · Trail difícil", "mtb", "#DC2626"),
}

data class RouteResult(val points: List<TrackPoint>, val lengthM: Double, val ascendM: Double, val timeS: Double)

object Brouter {
    private const val BASE = "https://brouter.de/brouter"

    /** Ruta que pasa por [stops] (lat, lon) en orden. Bloquea: llamar fuera del hilo principal.
     *  [nogos]: zonas prohibidas (lat, lon, radio en metros), p. ej. un camino cortado.
     *  [polylines]: líneas que la ruta no puede cruzar («lon,lat,lon,lat|…»), p. ej. un tramo ilegal. */
    fun route(stops: List<Pair<Double, Double>>, profile: RouteProfile, alternative: Int = 0, nogos: List<Triple<Double, Double, Double>> = emptyList(), polylines: String = ""): RouteResult {
        require(stops.size >= 2) { "Hacen falta al menos dos puntos" }
        val lonlats = stops.joinToString("|") { (lat, lon) -> String.format(Locale.ROOT, "%.6f,%.6f", lon, lat) }
        val nogo = if (nogos.isEmpty()) "" else "&nogos=" + nogos.joinToString("|") { (lat, lon, r) -> String.format(Locale.ROOT, "%.6f,%.6f,%d", lon, lat, r.toInt()) }
        val lines = if (polylines.isEmpty()) "" else "&polylines=$polylines"
        val query = "lonlats=$lonlats&profile=${profile.brouter}&alternativeidx=$alternative&format=geojson$nogo$lines"
        val label = "${profile.brouter} ${stops.size} puntos"
        // Primero el servidor propio; si está apagado o no tiene los datos de la zona, el público
        if (MapServer.configured && MapServer.hasKey && System.currentTimeMillis() > ownDownUntil) {
            try {
                return parse(get("${MapServer.baseUrl}/rutas?$query", MapServer.headers(), "propio $label", 6_000))
            } catch (e: RouteError) {
                if (!e.tryOther) throw IllegalStateException(friendly(e.message.orEmpty()))
                if (e.code != 400) ownDownUntil = System.currentTimeMillis() + OWN_RETRY_MS
            } catch (e: java.io.IOException) {
                AppLog.log("brouter", "servidor propio sin respuesta: ${e.javaClass.simpleName}")
                ownDownUntil = System.currentTimeMillis() + OWN_RETRY_MS
            }
        }
        for (wait in RETRY_MS) {
            try {
                return parse(get("$BASE?$query", emptyMap(), "público $label", 15_000))
            } catch (e: RouteError) {
                if (!e.busy || wait == 0L) throw IllegalStateException(friendly(e.message.orEmpty()))
                Thread.sleep(wait)
            }
        }
        error("sin respuesta")
    }

    /** Fallo del servidor de rutas. [busy]: está saturado, vale la pena repetir. [tryOther]: otro servidor puede poder. */
    class RouteError(val code: Int, message: String) : Exception(message) {
        val busy = "watchdog" in message || code in listOf(403, 429, 502, 503, 504)
        val tryOther = code != 400 || busy || "datafile" in message || "mismatch" in message
    }

    /** El motivo, en palabras que se entiendan. */
    fun friendly(m: String) = when {
        "watchdog" in m || "HTTP 403" in m || "HTTP 429" in m || "HTTP 50" in m -> "el servidor de rutas está saturado. Prueba otra vez en un minuto"
        "not mapped" in m || "island" in m -> "no hay camino hasta alguno de los puntos. Muévelo un poco"
        else -> m
    }

    private val RETRY_MS = listOf(2_000L, 4_000L, 7_000L, 0L)
    private const val OWN_RETRY_MS = 5 * 60_000L
    @Volatile private var ownDownUntil = 0L

    private fun get(address: String, headers: Map<String, String>, label: String, connectMs: Int): String {
        val conn = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectMs
            readTimeout = 90_000
            setRequestProperty("User-Agent", "TrailSync-Android")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            AppLog.log("brouter", "$label -> HTTP $code")
            if (code !in 200..299) throw RouteError(code, body.lineSequence().firstOrNull()?.take(160)?.takeIf { it.isNotBlank() && '<' !in it } ?: "HTTP $code")
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun parse(geojson: String): RouteResult {
        val feat = JSONObject(geojson).getJSONArray("features").getJSONObject(0)
        val coords = feat.getJSONObject("geometry").getJSONArray("coordinates")
        // Cada fila dice por qué tipo de vía se va hasta el punto en el que acaba
        val rows = feat.optJSONObject("properties")?.optJSONArray("messages")
        val head = rows?.optJSONArray(0)?.let { h -> (0 until h.length()).associateBy { h.getString(it) } }
        val cLon = head?.get("Longitude"); val cLat = head?.get("Latitude"); val cTags = head?.get("WayTags")
        var row = 1
        val pts = ArrayList<TrackPoint>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.getJSONArray(i)
            val r = if (cLon != null && cLat != null && cTags != null) rows.optJSONArray(row) else null
            pts += TrackPoint(c.getDouble(1), c.getDouble(0), if (c.length() > 2) c.optDouble(2).takeIf { !it.isNaN() } else null, way = r?.optString(cTags!!))
            if (r != null && i > 0 && row < rows!!.length() - 1 &&
                abs(r.getString(cLon!!).toLong() - Math.round(c.getDouble(0) * 1e6)) <= 1 && abs(r.getString(cLat!!).toLong() - Math.round(c.getDouble(1) * 1e6)) <= 1) row++
        }
        val props = feat.optJSONObject("properties")
        fun num(k: String) = props?.optString(k)?.toDoubleOrNull()
        return RouteResult(
            points = pts,
            lengthM = num("track-length") ?: Geo.lengthM(pts),
            ascendM = num("filtered ascend") ?: Geo.elevationGainM(pts),
            timeS = num("total-time") ?: 0.0,
        )
    }

    /** Puntos de paso de una ruta circular: circunferencia que pasa por la salida. */
    fun loopWaypoints(lat: Double, lon: Double, radiusM: Double, dirDeg: Double, n: Int): List<Pair<Double, Double>> {
        val center = GeoExt.destination(lat, lon, radiusM, dirDeg)
        val pts = mutableListOf(lat to lon)
        for (k in 1..n) pts += GeoExt.destination(center.first, center.second, radiusM, dirDeg + 180 + k * 360.0 / (n + 1))
        pts += lat to lon
        return pts
    }

    /**
     * Ruta circular de unos [targetKm] km: prueba radios y direcciones hasta quedar a ±15 %,
     * como hace la PWA. [onTry] recibe el número de intento.
     */
    fun loop(lat: Double, lon: Double, targetKm: Int, profile: RouteProfile, startDir: Double, onTry: (Int) -> Unit = {}): RouteResult? {
        val n = if (targetKm > 100) 4 else 3
        var r = targetKm * 1000.0 / (2 * PI * 1.35)
        var dir = startDir
        var best: RouteResult? = null
        var bestErr = Double.MAX_VALUE
        for (attempt in 1..6) {
            onTry(attempt)
            val cand = try { route(loopWaypoints(lat, lon, r, dir, n), profile) } catch (_: Exception) { null }
            if (cand == null || cand.lengthM <= 0) { dir = (dir + 90) % 360; continue }
            val km = cand.lengthM / 1000
            val err = abs(km - targetKm) / targetKm
            if (err < bestErr) { best = cand; bestErr = err }
            if (err <= 0.15) break
            r = maxOf(2000.0, r * (targetKm / km).coerceIn(0.5, 2.0))
        }
        return best
    }
}
