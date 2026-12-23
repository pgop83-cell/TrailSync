package com.trailsync.nativo

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.cos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

enum class ZoneLevel { GREEN, AMBER, RED }

data class ZoneVerdict(val level: ZoneLevel, val reason: String)

/** Una vía o polígono de OpenStreetMap: etiquetas y geometría (lat, lon). */
data class OsmWay(val tags: Map<String, String>, val geometry: List<Pair<Double, Double>>)

/**
 * Aviso de zonas prohibidas o protegidas mientras se graba, con las mismas reglas que la PWA:
 * acceso a motor prohibido, senderos no motorizados, vías pecuarias, espacios protegidos y pistas.
 */
object Zones {
    private val ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )
    private val PAVED = setOf("asphalt", "paved", "concrete", "concrete:lanes", "concrete:plates", "paving_stones", "sett")
    private val YES = setOf("yes", "permissive", "designated")
    private val NON_MOTOR = setOf("footway", "path", "bridleway", "cycleway", "pedestrian", "steps")

    fun classify(tags: Map<String, String>?, protectedName: String?): ZoneVerdict {
        if (tags == null) {
            return if (protectedName != null) ZoneVerdict(ZoneLevel.AMBER, "Espacio protegido ($protectedName) · verificar regulación")
            else ZoneVerdict(ZoneLevel.GREEN, "Vía sin restricciones registradas")
        }
        fun t(k: String) = (tags[k] ?: "").lowercase(Locale.ROOT)
        val hw = t("highway"); val surface = t("surface"); val mv = t("motor_vehicle"); val mc = t("motorcycle")
        val veh = t("vehicle"); val acc = t("access"); val desig = t("designation"); val nameLower = t("name")
        val name = tags["name"]
        val isPaved = surface in PAVED
        val motoYes = mc in YES || mv in YES || veh in YES

        if (!motoYes && (mv in setOf("no", "private", "forestry", "agricultural", "customers", "delivery") ||
                mc in setOf("no", "private") || veh in setOf("no", "private") || acc in setOf("no", "private"))
        ) {
            val detail = when { mv.isNotEmpty() -> "motor_vehicle=$mv"; mc.isNotEmpty() -> "motorcycle=$mc"; else -> "access=$acc" }
            return ZoneVerdict(ZoneLevel.RED, "Acceso motor restringido (${name ?: hw.ifEmpty { "vía" }}) · $detail")
        }
        if (hw in NON_MOTOR) {
            return if (motoYes || isPaved) ZoneVerdict(ZoneLevel.GREEN, "Vía asfaltada / habilitada (${name ?: hw}${if (surface.isNotEmpty()) " · $surface" else ""})")
            else ZoneVerdict(ZoneLevel.RED, "Sendero / vía no motorizada ($hw${name?.let { ": $it" } ?: ""})")
        }
        if (!motoYes && (desig.contains("cañada") || desig.contains("cordel") || desig.contains("vereda") || desig.contains("colada") ||
                nameLower.contains("cañada real") || nameLower.contains("vía pecuaria"))
        ) {
            return ZoneVerdict(ZoneLevel.RED, "Vía pecuaria (${name ?: tags["designation"]}) · circulación a motor restringida")
        }
        if (protectedName != null) return ZoneVerdict(ZoneLevel.AMBER, "Dentro de espacio protegido ($protectedName) · ${name ?: hw.ifEmpty { "tramo" }}")
        if (hw == "track" && !isPaved && !motoYes) {
            val grade = tags["tracktype"]?.let { " ($it)" } ?: ""
            return ZoneVerdict(ZoneLevel.AMBER, "Pista forestal/agrícola$grade${name?.let { ": $it" } ?: ""} · comprobar ancho y normativa autonómica")
        }
        return ZoneVerdict(ZoneLevel.GREEN, "Carretera / camino abierto (${name ?: hw.ifEmpty { "vía pública" }})")
    }

    fun pointToSegmentM(lat: Double, lon: Double, aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val k = cos(Math.toRadians(lat))
        val ax = (aLon - lon) * k; val ay = aLat - lat
        val bx = (bLon - lon) * k; val by = bLat - lat
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val tt = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
        val px = ax + tt * dx; val py = ay + tt * dy
        return Math.sqrt(px * px + py * py) * 111_195.0
    }

    fun pointInPolygon(lat: Double, lon: Double, poly: List<Pair<Double, Double>>): Boolean {
        var inside = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val (yi, xi) = poly[i]; val (yj, xj) = poly[j]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Veredicto para un punto: entre las vías a menos de [maxRadiusM], gana la más permisiva y luego la más cercana. */
    fun verdictFor(lat: Double, lon: Double, highways: List<OsmWay>, protectedName: String?, maxRadiusM: Double = 35.0): ZoneVerdict {
        val candidates = highways.mapNotNull { w ->
            var min = Double.MAX_VALUE
            for (k in 0 until w.geometry.size - 1) {
                val (a1, o1) = w.geometry[k]; val (a2, o2) = w.geometry[k + 1]
                min = minOf(min, pointToSegmentM(lat, lon, a1, o1, a2, o2))
            }
            if (min <= maxRadiusM) Triple(w, min, classify(w.tags, protectedName)) else null
        }
        if (candidates.isEmpty()) return classify(null, protectedName)
        return candidates.sortedWith(compareBy({ it.third.level.ordinal }, { it.second })).first().third
    }

    fun parseElements(json: String): Pair<List<OsmWay>, List<OsmWay>> {
        val arr = JSONObject(json).optJSONArray("elements") ?: return emptyList<OsmWay>() to emptyList()
        val highways = mutableListOf<OsmWay>()
        val protectedAreas = mutableListOf<OsmWay>()
        for (i in 0 until arr.length()) {
            val el = arr.getJSONObject(i)
            if (el.optString("type") != "way") continue
            val tagsObj = el.optJSONObject("tags") ?: continue
            val tags = tagsObj.keys().asSequence().associateWith { tagsObj.optString(it) }
            val g = el.optJSONArray("geometry") ?: continue
            val geom = (0 until g.length()).map { g.getJSONObject(it).let { p -> p.optDouble("lat") to p.optDouble("lon") } }
            val way = OsmWay(tags, geom)
            if (tags.containsKey("highway") && geom.size >= 2) highways += way
            if ((tags["boundary"] == "protected_area" || tags["leisure"] == "nature_reserve") && geom.size >= 4) protectedAreas += way
        }
        return highways to protectedAreas
    }

    /** Consulta Overpass alrededor del punto (~350 m) y devuelve el veredicto, o null sin respuesta. */
    suspend fun check(lat: Double, lon: Double): ZoneVerdict? {
        val s = String.format(Locale.ROOT, "%.5f", lat - 0.0032); val n = String.format(Locale.ROOT, "%.5f", lat + 0.0032)
        val w = String.format(Locale.ROOT, "%.5f", lon - 0.0042); val e = String.format(Locale.ROOT, "%.5f", lon + 0.0042)
        val q = "[out:json][timeout:6];(way[\"highway\"]($s,$w,$n,$e);way[\"boundary\"=\"protected_area\"]($s,$w,$n,$e);" +
            "way[\"leisure\"=\"nature_reserve\"]($s,$w,$n,$e););out tags geom;"
        val body = withTimeoutOrNull(6_000) { fastest(q) } ?: return null
        val (highways, protectedAreas) = runCatching { parseElements(body) }.getOrNull() ?: return null
        val protectedName = protectedAreas.firstOrNull { pointInPolygon(lat, lon, it.geometry) }?.let { it.tags["name"] ?: "Espacio Natural Protegido" }
        return verdictFor(lat, lon, highways, protectedName)
    }

    /**
     * Lo mismo con el mapa legal guardado en el móvil. La red solo se usa para saber si se va por carretera, pista o
     * sendero; sin ella se avisa de las vías pecuarias y de los espacios protegidos, no de cada monte.
     */
    suspend fun checkLegal(lat: Double, lon: Double, heading: Double?, map: LegalMap, rules: LegalRules): ZoneVerdict {
        val s = String.format(Locale.ROOT, "%.5f", lat - 0.0008); val n = String.format(Locale.ROOT, "%.5f", lat + 0.0008)
        val w = String.format(Locale.ROOT, "%.5f", lon - 0.0011); val e = String.format(Locale.ROOT, "%.5f", lon + 0.0011)
        val body = withTimeoutOrNull(6_000) { fastest("[out:json][timeout:6];way[\"highway\"]($s,$w,$n,$e);out tags geom;") }
        val highways = body?.let { runCatching { parseElements(it).first }.getOrNull() }.orEmpty()
        return withContext(Dispatchers.IO) { legalVerdict(lat, lon, heading, highways, map.around(listOf(listOf(TrackPoint(lat, lon))), rules)) }
    }

    /** Entre las vías a menos de 35 m gana la más permisiva y luego la más cercana. */
    fun legalVerdict(lat: Double, lon: Double, heading: Double?, highways: List<OsmWay>, data: LegalData): ZoneVerdict {
        val ways = highways.mapNotNull { w ->
            val d = w.geometry.zipWithNext { (a1, o1), (a2, o2) -> pointToSegmentM(lat, lon, a1, o1, a2, o2) }.minOrNull() ?: return@mapNotNull null
            if (d <= 35) w.tags.filterKeys { it == "highway" || it == "surface" || it == "tracktype" }.entries.joinToString(" ") { "${it.key}=${it.value}" } to d else null
        }.sortedBy { it.second }.map { it.first }
        val (inside, near) = if (heading != null) Legal.pickPecuaria(lat, lon, heading, data) else null to null
        val zone = data.zoneAt(lat, lon); val names = data.namesAt(lat, lon)
        val v = ways.ifEmpty { listOf(null) }.map { Legal.verdict(it, inside, near, zone, names, data.rules, data.day) }.minBy { it.level.ordinal }
        val quiet = ways.isEmpty() && inside == null && names.none { it.bits == LegalRules.PROTECTED }
        val level = when {
            v.level == LegalLevel.OK || v.level == LegalLevel.UNKNOWN || quiet -> ZoneLevel.GREEN
            v.level == LegalLevel.FORBIDDEN && ways.isNotEmpty() -> ZoneLevel.RED
            else -> ZoneLevel.AMBER
        }
        return ZoneVerdict(level, listOfNotNull(v.layer, v.reason).joinToString(". "))
    }

    private suspend fun fastest(query: String): String? = coroutineScope {
        val jobs = ENDPOINTS.map { url -> async(kotlinx.coroutines.Dispatchers.IO) { runCatching { post(url, query) }.getOrNull() } }
        var result: String? = null
        val pending = jobs.toMutableList()
        while (pending.isNotEmpty() && result == null) {
            val (job, value) = select { pending.forEach { j -> j.onAwait { j to it } } }
            pending.remove(job)
            result = value
        }
        jobs.forEach { it.cancel() }
        result
    }

    private fun post(url: String, query: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 5_000; readTimeout = 6_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "TrailSync-Android")
        }
        try {
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }
}
