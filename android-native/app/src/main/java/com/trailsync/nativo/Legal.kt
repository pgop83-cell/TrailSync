package com.trailsync.nativo

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Situación de un tramo de la ruta para circular con moto. */
enum class LegalLevel(val label: String, val color: String) {
    OK("Permitido", "#15803D"),
    CHECK("Por comprobar", "#E08A00"),
    UNKNOWN("Sin datos", "#6B7080"),
    FORBIDDEN("Prohibido", "#C81E1E"),
}

/** Veredicto de un punto de la ruta, con lo que enseña la ficha del tramo. */
data class LegalVerdict(
    val level: LegalLevel,
    val reason: String,
    val wayType: String? = null,
    val grade: String? = null,
    val layer: String? = null,
    val source: String = "OpenStreetMap",
    val track: Boolean = false,
)

/** Tramo seguido con el mismo nivel, entre [fromM] y [toM] metros de la ruta. [others]: otros motivos que también se dan. */
data class LegalSegment(val fromM: Double, val toM: Double, val verdict: LegalVerdict, val others: List<String> = emptyList()) {
    val lengthM get() = toM - fromM
    val level get() = verdict.level
}

/** Vía pecuaria oficial: nombre y línea (lat, lon). [halfWidthM]: la mitad de su anchura legal, porque la línea es solo el eje. */
data class LegalLine(val name: String, val points: List<Pair<Double, Double>>, val halfWidthM: Double = 10.0)

/** Superficie oficial (monte público, espacio protegido, Red Natura): anillos [lat, lon, lat, lon…]. */
class LegalArea(val layer: String, val name: String, val rings: List<DoubleArray>) {
    private val boxes = rings.map { r ->
        val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (i in r.indices step 2) {
            b[0] = minOf(b[0], r[i]); b[1] = minOf(b[1], r[i + 1]); b[2] = maxOf(b[2], r[i]); b[3] = maxOf(b[3], r[i + 1])
        }
        b
    }

    /** Par-impar entre todos los anillos: vale para huecos y para superficies en varios trozos. */
    fun contains(lat: Double, lon: Double): Boolean {
        var inside = false
        rings.forEachIndexed { k, r ->
            val b = boxes[k]
            if (lat < b[0] || lat > b[2] || lon < b[1] || lon > b[3]) return@forEachIndexed
            var j = r.size - 2
            for (i in r.indices step 2) {
                if ((r[i] > lat) != (r[j] > lat) && lon < (r[j + 1] - r[i + 1]) * (lat - r[i]) / (r[j] - r[i]) + r[i + 1]) inside = !inside
                j = i
            }
        }
        return inside
    }
}

/** Todo lo descargado alrededor de una ruta. [missing]: capas oficiales que no han respondido. */
class LegalData(val ways: List<OsmWay>, val lines: List<LegalLine>, val areas: List<LegalArea>, val missing: Set<String> = emptySet()) {
    val wayIndex by lazy { LineIndex(ways.map { it.geometry }) }
    val lineIndex by lazy { LineIndex(lines.map { it.points }) }

    fun plus(o: LegalData) = LegalData(ways + o.ways, lines + o.lines, areas + o.areas, missing + o.missing)
}

/** Rejilla de segmentos para encontrar deprisa las líneas cercanas a un punto. */
class LineIndex(private val lines: List<List<Pair<Double, Double>>>) {
    data class Hit(val line: Int, val distM: Double, val bearing: Double)

    private val cells = HashMap<Long, MutableList<IntArray>>()
    private fun cell(v: Double) = floor(v / CELL).toLong()
    private fun key(y: Long, x: Long) = y * 1_000_003L + x

    init {
        lines.forEachIndexed { l, pts ->
            for (i in 0 until pts.size - 1) {
                val (a1, o1) = pts[i]; val (a2, o2) = pts[i + 1]
                val ref = intArrayOf(l, i)
                for (y in cell(minOf(a1, a2))..cell(maxOf(a1, a2))) for (x in cell(minOf(o1, o2))..cell(maxOf(o1, o2)))
                    cells.getOrPut(key(y, x)) { ArrayList() } += ref
            }
        }
    }

    /** Por cada línea a menos de [radiusM], su segmento más cercano. Con [heading], solo los que van en esa dirección. */
    fun near(lat: Double, lon: Double, radiusM: Double, heading: Double? = null): List<Hit> {
        val dLat = radiusM / 111_195.0
        val dLon = dLat / cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        val best = HashMap<Int, Hit>()
        for (y in cell(lat - dLat)..cell(lat + dLat)) for (x in cell(lon - dLon)..cell(lon + dLon)) {
            cells[key(y, x)]?.forEach { (l, i) ->
                val (a1, o1) = lines[l][i]; val (a2, o2) = lines[l][i + 1]
                val d = Zones.pointToSegmentM(lat, lon, a1, o1, a2, o2)
                if (d <= radiusM && d < (best[l]?.distM ?: Double.MAX_VALUE)) {
                    val b = GeoExt.bearingDeg(a1, o1, a2, o2)
                    if (heading == null || Legal.lineAngle(heading, b) <= MAX_ANGLE) best[l] = Hit(l, d, b)
                }
            }
        }
        return best.values.sortedBy { it.distM }
    }

    private companion object {
        const val CELL = 0.002
        const val MAX_ANGLE = 40.0
    }
}

/** Alternativa a un tramo: sale de la ruta en [exitM] y vuelve en [rejoinM]. */
data class LegalAlt(val points: List<TrackPoint>, val exitM: Double, val rejoinM: Double, val lengthM: Double, val segments: List<LegalSegment> = emptyList()) {
    val extraM get() = lengthM - (rejoinM - exitM)
    fun metres(level: LegalLevel) = segments.filter { it.level == level }.sumOf { it.lengthM }
}

/**
 * Revisión legal de una ruta: cruza el trazado con los caminos de OpenStreetMap y con las capas oficiales
 * del MITECO (vías pecuarias, montes públicos, espacios protegidos y Red Natura 2000), y busca alternativas.
 */
object Legal {
    const val PECUARIAS = "Vías pecuarias"
    const val MONTES = "Montes públicos"
    const val ENP = "Espacios protegidos"
    const val NATURA = "Red Natura 2000"
    const val LEY_PECUARIAS = "Vía pecuaria: cerrada a vehículos a motor salvo autorización excepcional (Ley 3/1995, art. 16)."

    private const val WFS = "https://iepnb.gob.es/geoserver"
    private const val STEP_M = 20.0
    private const val WAY_RADIUS_M = 25.0
    /** Error del trazado oficial y del mapa que se da por bueno, y franja en la que ya solo se avisa de que está cerca. */
    private const val MAP_ERROR_M = 15.0
    private const val NEAR_M = 35.0
    private const val OSM = "OpenStreetMap"
    private val OVERPASS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )
    private val ROADS = setOf(
        "motorway", "trunk", "primary", "secondary", "tertiary", "motorway_link", "trunk_link", "primary_link",
        "secondary_link", "tertiary_link", "residential", "living_street",
    )
    private val PAVED = setOf("asphalt", "paved", "concrete", "concrete:lanes", "concrete:plates", "paving_stones", "sett", "chipseal")

    // ---------- Reglas ----------

    /** Ángulo entre dos líneas sin contar el sentido (0 = paralelas, 90 = se cruzan). */
    fun lineAngle(a: Double, b: Double): Double = (abs(a - b) % 180.0).let { minOf(it, 180.0 - it) }

    private fun typeName(hw: String) = when (hw) {
        "track" -> "Pista o camino"
        "path" -> "Sendero"
        "footway", "pedestrian", "steps" -> "Vía peatonal"
        "bridleway" -> "Camino de caballos"
        "cycleway" -> "Vía ciclista"
        "service" -> "Vía de servicio"
        "unclassified" -> "Carretera local"
        "residential", "living_street" -> "Calle"
        "" -> null
        else -> "Carretera"
    }

    /** Lo que dice OpenStreetMap de una vía. Manda la etiqueta más concreta: motorcycle, motor_vehicle, vehicle, access. */
    fun classifyWay(tags: Map<String, String>): LegalVerdict {
        fun t(k: String) = (tags[k] ?: "").lowercase(Locale.ROOT).substringBefore(';').trim()
        val hw = t("highway")
        val paved = t("surface") in PAVED
        val name = tags["name"]?.let { " ($it)" } ?: ""
        val access = listOf("motorcycle", "motor_vehicle", "vehicle", "access").map { t(it) }.firstOrNull { it.isNotEmpty() && it != "unknown" }
        val base = LegalVerdict(LegalLevel.OK, "", typeName(hw), tags["tracktype"]?.removePrefix("grade")?.let { "Grado $it" }, track = hw == "track" || hw == "path")
        fun v(level: LegalLevel, reason: String) = base.copy(level = level, reason = reason)
        when (access) {
            "no" -> return v(LegalLevel.FORBIDDEN, "Cerrado a vehículos a motor$name.")
            "private" -> return v(LegalLevel.FORBIDDEN, "Camino privado$name.")
            "forestry", "agricultural" -> return v(LegalLevel.FORBIDDEN, "Solo para uso agrícola o forestal$name.")
            "customers", "delivery", "destination", "permit" -> return v(LegalLevel.CHECK, "Paso limitado: solo para acceder a la zona o con permiso$name.")
            "yes", "permissive", "designated" -> return v(LegalLevel.OK, "Abierto a vehículos$name.")
        }
        return when (hw) {
            "path", "footway", "bridleway", "cycleway", "pedestrian", "steps" ->
                if (paved && (hw == "path" || hw == "footway")) v(LegalLevel.CHECK, "Asfaltado, pero figura como vía sin motor$name.")
                else v(LegalLevel.FORBIDDEN, "${base.wayType}: no es una vía para vehículos a motor$name.")
            "track" -> v(LegalLevel.OK, "Pista sin prohibiciones registradas$name.")
            else -> v(LegalLevel.OK, "${base.wayType ?: "Vía"} abierta al tráfico$name.")
        }
    }

    private fun isRoad(tags: Map<String, String>): Boolean {
        val hw = tags["highway"] ?: return false
        return hw in ROADS || ((hw == "unclassified" || hw == "service") && tags["surface"] in PAVED)
    }

    /** Une lo que dice la vía con las capas oficiales. [way] nulo: no hay camino en el mapa bajo la ruta. */
    fun combine(way: OsmWay?, pecuaria: String?, areas: List<Pair<String, String>>, missing: Set<String>, nearPecuaria: String? = null): LegalVerdict {
        val v = way?.let { classifyWay(it.tags) }
        if (v?.level == LegalLevel.FORBIDDEN && pecuaria == null) return v.copy(layer = areas.firstOrNull()?.second)
        val road = way != null && isRoad(way.tags)
        if (pecuaria != null && !road) {
            val open = way != null && listOf("motorcycle", "motor_vehicle").any { way.tags[it] in setOf("yes", "designated", "permissive") }
            val b = v ?: LegalVerdict(LegalLevel.UNKNOWN, "")
            return if (open || way?.tags?.get("highway") == "unclassified")
                b.copy(level = LegalLevel.CHECK, reason = "Coincide con una vía pecuaria, pero figura abierto al tráfico.", layer = pecuaria, source = "MITECO y $OSM")
            else b.copy(level = LegalLevel.FORBIDDEN, reason = LEY_PECUARIAS, layer = pecuaria, source = if (way == null) "MITECO" else "MITECO y $OSM")
        }
        if (v == null) return LegalVerdict(LegalLevel.UNKNOWN, "No hay ningún camino en el mapa por aquí. Puede ser campo a través.", layer = areas.firstOrNull()?.second)
        if (road || v.level != LegalLevel.OK) return v
        if (nearPecuaria != null) return v.copy(level = LegalLevel.CHECK, reason = "Va muy cerca de una vía pecuaria y el trazado oficial no es exacto. Mira si hay mojones o señales.", layer = nearPecuaria, source = "MITECO y $OSM")
        areas.firstOrNull()?.let { (layer, name) ->
            val why = if (layer == MONTES) "Está dentro de un monte público" else "Está dentro de un espacio protegido"
            return v.copy(level = LegalLevel.CHECK, reason = "$why. Si se puede circular depende de sus normas y de la comunidad autónoma.", layer = name, source = "MITECO y $OSM")
        }
        if (missing.isNotEmpty()) return v.copy(level = LegalLevel.UNKNOWN, reason = "Falta comprobar: ${missing.joinToString(", ").lowercase(Locale.ROOT)}.")
        return v
    }

    // ---------- Clasificar la ruta ----------

    /** Divide la ruta en tramos seguidos del mismo nivel. No usa la red. */
    fun classifyRoute(points: List<TrackPoint>, data: LegalData): List<LegalSegment> {
        if (points.size < 2) return emptyList()
        val route = NavRoute(points)
        val total = route.lengthM
        if (total <= 0) return emptyList()
        val n = Math.ceil(total / STEP_M).toInt().coerceAtLeast(1)
        val step = total / n
        var areas: List<Pair<String, String>> = emptyList()
        val verdicts = (0 until n).map { i ->
            val m = (i + 0.5) * step
            val p = route.pointAt(m)
            val a = route.pointAt(m - 8); val b = route.pointAt(m + 8)
            val heading = GeoExt.bearingDeg(a.lat, a.lon, b.lat, b.lon)
            if (i % 3 == 0) areas = data.areas.filter { it.contains(p.lat, p.lon) }.map { it.layer to it.name }
            val (inside, near) = pickPecuaria(p.lat, p.lon, heading, data)
            combine(pickWay(p.lat, p.lon, heading, data), inside, areas, data.missing, near)
        }
        // Tramos seguidos del mismo nivel
        class Run(var from: Int, var to: Int, var level: LegalLevel)
        val runs = ArrayList<Run>()
        verdicts.forEachIndexed { i, v ->
            val last = runs.lastOrNull()
            if (last != null && last.level == v.level) last.to = i + 1 else runs += Run(i, i + 1, v.level)
        }
        // Trozos sueltos muy cortos (cruces, imprecisiones del GPS): se unen al tramo que los rodea
        fun absorb(maxM: Double, only: (Run) -> Boolean) {
            var k = 1
            while (k < runs.size - 1) {
                val r = runs[k]
                if (only(r) && (r.to - r.from) * step < maxM && runs[k - 1].level == runs[k + 1].level) {
                    runs[k - 1].to = runs[k + 1].to
                    runs.removeAt(k); runs.removeAt(k)
                } else k++
            }
        }
        absorb(30.0) { it.level == LegalLevel.FORBIDDEN }
        absorb(45.0) { it.level != LegalLevel.FORBIDDEN }
        // Al acabar una vía pecuaria quedan unos metros «cerca de ella»: no merecen tramo propio
        var k = 1
        while (k < runs.size - 1) {
            val r = runs[k]; val prev = runs[k - 1]; val next = runs[k + 1]
            if (r.level == LegalLevel.CHECK && (r.to - r.from) * step < 60) {
                if (prev.level == LegalLevel.FORBIDDEN && next.level == LegalLevel.OK) { next.from = r.from; runs.removeAt(k); continue }
                if (next.level == LegalLevel.FORBIDDEN && prev.level == LegalLevel.OK) { prev.to = r.to; runs.removeAt(k); continue }
            }
            k++
        }
        return runs.map { r ->
            val inRun = verdicts.subList(r.from, r.to).filter { it.level == r.level }
            val groups = inRun.groupingBy { it.reason to it.layer }.eachCount().entries.sortedByDescending { it.value }
            val main = inRun.first { (it.reason to it.layer) == groups[0].key }
            LegalSegment(r.from * step, r.to * step, main, groups.drop(1).map { it.key.first }.distinct().filter { it != main.reason }.take(3))
        }
    }

    /** La vía por la que va la ruta: la más cercana que lleve su dirección. Si hay varias pegadas y no está claro
     *  cuál es (GPS), la más permisiva; así una acera junto a la carretera no la marca como prohibida. */
    private fun pickWay(lat: Double, lon: Double, heading: Double, data: LegalData): OsmWay? {
        val near = data.wayIndex.near(lat, lon, WAY_RADIUS_M, heading).ifEmpty { data.wayIndex.near(lat, lon, 10.0) }
        if (near.isEmpty()) return null
        val tolerance = if (near[0].distM < 2.0) 1.5 else 8.0
        return near.filter { it.distM <= near[0].distM + tolerance }
            .minByOrNull { classifyWay(data.ways[it.line].tags).level.ordinal * 1000 + it.distM }?.let { data.ways[it.line] }
    }

    /** Vía pecuaria por la que va la ruta y, si no, la que tiene muy cerca. */
    private fun pickPecuaria(lat: Double, lon: Double, heading: Double, data: LegalData): Pair<String?, String?> {
        val hits = data.lineIndex.near(lat, lon, 37.5 + MAP_ERROR_M + NEAR_M, heading).map { data.lines[it.line] to it.distM }
        val inside = hits.firstOrNull { (l, d) -> d <= l.halfWidthM + MAP_ERROR_M }?.first?.name
        return inside to if (inside != null) null else hits.firstOrNull { (l, d) -> d <= l.halfWidthM + MAP_ERROR_M + NEAR_M }?.first?.name
    }

    /** Mitad de la anchura máxima de cada tipo (Ley 3/1995, art. 4: cañada 75 m, cordel 37,5 m, vereda 20 m). */
    private fun halfWidth(type: String): Double = when {
        type.contains("cañada", ignoreCase = true) -> 37.5
        type.contains("cordel", ignoreCase = true) -> 18.75
        else -> 10.0
    }

    // ---------- Descarga ----------

    /** Quita puntos que no cambian el trazado en más de [tolM] metros (Douglas-Peucker). */
    fun simplify(pts: List<TrackPoint>, tolM: Double): List<TrackPoint> {
        if (pts.size < 3) return pts
        val keep = BooleanArray(pts.size); keep[0] = true; keep[pts.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>(); stack.addLast(0 to pts.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var far = -1; var max = tolM
            for (i in a + 1 until b) {
                val d = Zones.pointToSegmentM(pts[i].lat, pts[i].lon, pts[a].lat, pts[a].lon, pts[b].lat, pts[b].lon)
                if (d > max) { max = d; far = i }
            }
            if (far > 0) { keep[far] = true; stack.addLast(a to far); stack.addLast(far to b) }
        }
        return pts.filterIndexed { i, _ -> keep[i] }
    }

    /** Trozos de la ruta de hasta [maxM] metros y [maxPts] puntos, compartiendo el punto de unión. */
    fun chunks(pts: List<TrackPoint>, maxM: Double, maxPts: Int): List<List<TrackPoint>> {
        val out = ArrayList<List<TrackPoint>>()
        var cur = ArrayList<TrackPoint>(); var len = 0.0
        for (p in pts) {
            cur.lastOrNull()?.let { len += Geo.distanceM(it, p) }
            cur += p
            if (cur.size >= 2 && (len >= maxM || cur.size >= maxPts)) { out += cur; cur = arrayListOf(p); len = 0.0 }
        }
        if (cur.size >= 2) out += cur
        return out
    }

    private fun f(v: Double, d: Int = 5) = String.format(Locale.ROOT, "%.${d}f", v)

    fun overpassQuery(chunk: List<TrackPoint>): String =
        "[out:json][timeout:40];way(around:40," + chunk.joinToString(",") { f(it.lat) + "," + f(it.lon) } + ")[\"highway\"];out tags geom;"

    // El servidor del MITECO lee las coordenadas de los filtros como «lat lon»; al revés no da error, devuelve vacío.
    fun lineFilter(paths: List<List<TrackPoint>>): String =
        paths.joinToString(" OR ") { p -> "INTERSECTS(geom,LINESTRING(" + p.joinToString(",") { f(it.lat) + " " + f(it.lon) } + "))" }

    fun boxFilter(paths: List<List<TrackPoint>>): String = paths.flatMap { chunks(it, 5_000.0, 400) }.joinToString(" OR ") { c ->
        val s = f(c.minOf { it.lat } - 0.001); val n = f(c.maxOf { it.lat } + 0.001)
        val w = f(c.minOf { it.lon } - 0.0013); val e = f(c.maxOf { it.lon } + 0.0013)
        "INTERSECTS(geom,POLYGON(($s $w,$s $e,$n $e,$n $w,$s $w)))"
    }

    /** Descarga caminos y capas alrededor de [paths]. Falla si no hay caminos; si falta una capa oficial, la anota. */
    suspend fun fetch(paths: List<List<TrackPoint>>, onProgress: (Int) -> Unit = {}): LegalData = coroutineScope {
        val simple = paths.map { simplify(it, 12.0) }.filter { it.size >= 2 }
        val parts = simple.flatMap { chunks(it, 25_000.0, 220) }
        val layers = async(Dispatchers.IO) {
            // El trazado sin apenas simplificar no cabe en la petición: para saber qué superficies cruza basta con 30 m
            val rough = paths.map { simplify(it, 30.0) }.filter { it.size >= 2 }
            val byLine = lineFilter(rough)
            listOf(
                async { layer(PECUARIAS, "vias_pecuarias", "vias_pecuarias:rgvp_2024", "geom,nb_via,nb_tipo_vp", boxFilter(simple)) },
                async { layer(MONTES, "propiedad_montes", "propiedad_montes:propiedad_montes_2025", "geom,monte,ds_titular1,nombre_afeccion", byLine) },
                async { layer(ENP, "ENP", "ENP:enp", "geom,nombre,designacion", byLine) },
                async { layer(NATURA, "RN2000", "RN2000:rn2000_2024", "geom,nombre", byLine) },
            ).map { it.await() }
        }
        val ways = withContext(Dispatchers.IO) {
            parts.flatMapIndexed { i, c ->
                onProgress(i * 80 / parts.size)
                overpass(c)
            }.distinct()
        }
        onProgress(80)
        val done = layers.await()
        onProgress(95)
        LegalData(
            ways,
            done.filter { it.layer == PECUARIAS }.flatMap { it.lines },
            // Primero lo más protegido: es lo que se cita en la ficha
            listOf(ENP, MONTES, NATURA).flatMap { l -> done.filter { it.layer == l }.flatMap { it.areas } },
            done.filter { !it.ok }.map { it.layer }.toSet(),
        )
    }

    private var overpassFirst = 0

    private suspend fun overpass(chunk: List<TrackPoint>): List<OsmWay> {
        val body = "data=" + URLEncoder.encode(overpassQuery(chunk), "UTF-8")
        var last: Throwable? = null
        for (k in OVERPASS.indices) {
            val i = (overpassFirst + k) % OVERPASS.size
            try {
                val json = post(OVERPASS[i], body, 45_000) { it.readBytes().toString(Charsets.UTF_8) }
                // Overpass responde 200 aunque se quede a medias: lo dice en «remark»
                if (json.contains("\"remark\"") && json.contains("error", ignoreCase = true)) error("respuesta incompleta")
                overpassFirst = i
                return Zones.parseElements(json).first
            } catch (e: Exception) {
                last = e
                AppLog.log("legal", "Overpass ${URL(OVERPASS[i]).host}: ${e.message}")
            }
        }
        throw IllegalStateException("No responde el servidor de caminos", last)
    }

    private class LayerResult(val layer: String, val ok: Boolean, val lines: List<LegalLine> = emptyList(), val areas: List<LegalArea> = emptyList())

    private suspend fun layer(layer: String, workspace: String, type: String, props: String, filter: String): LayerResult {
        val body = listOf(
            "service" to "WFS", "version" to "2.0.0", "request" to "GetFeature", "typeNames" to type, "outputFormat" to "application/json",
            "srsName" to "EPSG:4326", "count" to "3000", "propertyName" to props, "cql_filter" to filter,
        ).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        for (attempt in 1..2) {
            try {
                val r = post("$WFS/$workspace/wfs", body, 60_000) { parseLayer(layer, it) }
                AppLog.log("legal", "$layer: ${r.lines.size + r.areas.size} elementos")
                return r
            } catch (e: Exception) {
                AppLog.log("legal", "$layer (intento $attempt): ${e.message}")
                if (attempt == 1) delay(1_500)
            }
        }
        return LayerResult(layer, false)
    }

    fun parseLines(json: String): List<LegalLine> = parseLayer(PECUARIAS, json.byteInputStream()).lines
    fun parseAreas(layer: String, json: String): List<LegalArea> = parseLayer(layer, json.byteInputStream()).areas

    /** Lee el GeoJSON según llega (algunos espacios pesan varios MB) y descarta los puntos que no aportan detalle. */
    private fun parseLayer(layer: String, input: InputStream): LayerResult {
        val lines = ArrayList<LegalLine>(); val areas = ArrayList<LegalArea>()
        var sawFeatures = false
        val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() != "features") { r.skipValue(); continue }
            sawFeatures = true
            r.beginArray()
            while (r.hasNext()) {
                val rings = ArrayList<DoubleArray>(); val props = HashMap<String, String>()
                r.beginObject()
                while (r.hasNext()) when (r.nextName()) {
                    "geometry" -> if (r.peek() == JsonToken.NULL) r.nextNull() else {
                        r.beginObject()
                        while (r.hasNext()) if (r.nextName() == "coordinates") { r.beginArray(); readCoords(r, rings); r.endArray() } else r.skipValue()
                        r.endObject()
                    }
                    "properties" -> if (r.peek() == JsonToken.NULL) r.nextNull() else {
                        r.beginObject()
                        while (r.hasNext()) {
                            val k = r.nextName()
                            if (r.peek() == JsonToken.STRING || r.peek() == JsonToken.NUMBER) props[k] = r.nextString().trim() else r.skipValue()
                        }
                        r.endObject()
                    }
                    else -> r.skipValue()
                }
                r.endObject()
                fun p(k: String) = props[k]?.takeIf { it.isNotBlank() }
                when (layer) {
                    PECUARIAS -> rings.filter { it.size >= 4 }.forEach { g ->
                        lines += LegalLine(p("nb_via") ?: p("nb_tipo_vp") ?: "Vía pecuaria", (g.indices step 2).map { g[it] to g[it + 1] }, halfWidth(p("nb_tipo_vp") ?: p("nb_via") ?: ""))
                    }
                    MONTES -> {
                        val mup = props["nombre_afeccion"].orEmpty().contains("Utilidad P", ignoreCase = true)
                        if (mup || props["ds_titular1"].orEmpty().contains("blicos", ignoreCase = true))
                            areas += LegalArea(layer, (if (mup) "Monte de Utilidad Pública" else "Monte público") + (p("monte")?.let { ": $it" } ?: ""), rings)
                    }
                    ENP -> areas += LegalArea(layer, listOfNotNull(p("designacion"), p("nombre")).joinToString(": ").ifEmpty { "Espacio protegido" }, rings)
                    else -> areas += LegalArea(layer, "Red Natura 2000" + (p("nombre")?.let { ": $it" } ?: ""), rings)
                }
            }
            r.endArray()
        }
        r.endObject()
        if (!sawFeatures) error("respuesta sin datos")
        return LayerResult(layer, true, lines, areas)
    }

    /** Recorre las listas anidadas de coordenadas (la de fuera ya abierta); cada lista de puntos acaba en [out] como [lat, lon, lat, lon…]. */
    private fun readCoords(r: JsonReader, out: MutableList<DoubleArray>) {
        var pts: ArrayList<Double>? = null
        var lat = 0.0; var lon = 0.0; var skipped = false
        while (r.hasNext()) {
            r.beginArray()
            if (r.peek() == JsonToken.NUMBER) {
                lon = r.nextDouble(); lat = r.nextDouble()
                while (r.hasNext()) r.skipValue()
                val b = pts ?: ArrayList<Double>().also { pts = it }
                skipped = b.isNotEmpty() && abs(lat - b[b.size - 2]) < 0.00008 && abs(lon - b[b.size - 1]) < 0.0001
                if (!skipped) { b += lat; b += lon }
            } else readCoords(r, out)
            r.endArray()
        }
        pts?.let { if (skipped) { it += lat; it += lon }; out += it.toDoubleArray() }
    }

    private fun <T> post(url: String, body: String, timeoutMs: Int, read: (InputStream) -> T): T {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("User-Agent", "TrailSync-Android")
        }
        try {
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val raw = c.inputStream
            return (if (c.contentEncoding.equals("gzip", ignoreCase = true)) GZIPInputStream(raw) else raw).buffered().use(read)
        } finally { c.disconnect() }
    }

    // ---------- Alternativas ----------

    /**
     * Rayas cortas que cruzan el camino cada 60 m: BRouter no puede pasar por ninguna, así que el tramo queda
     * bloqueado entero, pero los caminos que solo lo cruzan siguen abiertos.
     */
    fun barriers(route: NavRoute, fromM: Double, toM: Double): String {
        val len = toM - fromM
        val gap = maxOf(60.0, len / 60)
        val out = ArrayList<String>()
        var m = fromM + minOf(20.0, len / 2)
        while (m <= toM - minOf(10.0, len / 2)) {
            val a = route.pointAt(m - 5); val b = route.pointAt(m + 5); val c = route.pointAt(m)
            val h = GeoExt.bearingDeg(a.lat, a.lon, b.lat, b.lon)
            val l = GeoExt.destination(c.lat, c.lon, 12.0, h - 90); val r = GeoExt.destination(c.lat, c.lon, 12.0, h + 90)
            out += f(l.second, 6) + "," + f(l.first, 6) + "," + f(r.second, 6) + "," + f(r.first, 6)
            m += gap
        }
        return out.joinToString("|")
    }

    /**
     * Recorta lo que devuelve BRouter: si para salir da la vuelta por la propia ruta, la alternativa empieza donde
     * de verdad se separa de ella, y acaba donde la vuelve a tocar después del tramo.
     */
    fun trim(route: NavRoute, seg: LegalSegment, path: List<TrackPoint>): LegalAlt? {
        if (path.size < 2) return null
        val p = NavRoute(path)
        val window = 10_000.0
        val pre = marks(route, (seg.fromM - window).coerceAtLeast(0.0), seg.fromM)
        val post = marks(route, seg.toM, (seg.toM + window).coerceAtMost(route.lengthM))
        fun nearest(ms: List<Pair<Double, TrackPoint>>, pt: TrackPoint) =
            ms.minByOrNull { Geo.distanceM(it.second, pt) }?.takeIf { Geo.distanceM(it.second, pt) < 14 }
        val n = Math.ceil(p.lengthM / 10).toInt().coerceAtLeast(1)
        val at = (0..n).map { it * p.lengthM / n }
        var endI = -1; var rejoin = 0.0
        for (i in at.indices) nearest(post, p.pointAt(at[i]))?.let { if (endI < 0) { endI = i; rejoin = it.first } }
        if (endI < 0) return null
        // Si sigue por la ruta después de tocarla, se vuelve en el primer contacto; el resto ya es la ruta
        var startI = 0; var exit = seg.fromM
        for (i in 0 until endI) nearest(pre, p.pointAt(at[i]))?.let { startI = i; exit = it.first }
        val from = at[startI]; val to = at[endI]
        if (to - from < 5) return null
        val pts = listOf(p.pointAt(from)) + path.filterIndexed { i, _ -> p.cumM[i] > from && p.cumM[i] < to } + p.pointAt(to)
        return LegalAlt(pts, exit, rejoin, Geo.lengthM(pts))
    }

    private fun marks(route: NavRoute, a: Double, b: Double): List<Pair<Double, TrackPoint>> {
        val n = Math.ceil((b - a) / 10).toInt().coerceAtLeast(1)
        return (0..n).map { val m = a + (b - a) * it / n; m to route.pointAt(m) }
    }

    /** Hasta tres formas de esquivar [seg], de menos a más metros prohibidos y de rodeo, ya revisadas. */
    suspend fun alternatives(route: NavRoute, seg: LegalSegment, profile: RouteProfile, blocked: List<String>, data: LegalData): Pair<List<LegalAlt>, LegalData> {
        val barrier = (blocked + barriers(route, seg.fromM, seg.toM)).filter { it.isNotEmpty() }.joinToString("|")
        val a = route.pointAt((seg.fromM - 30).coerceAtLeast(0.0)); val b = route.pointAt((seg.toM + 30).coerceAtMost(route.lengthM))
        val other = if (profile.brouter == "trekking") RouteProfile.TRAIL_EASY else RouteProfile.TRAIL_MEDIUM
        val found = ArrayList<LegalAlt>()
        // De una en una: el servidor público de BRouter rechaza varias peticiones a la vez
        for ((prof, idx) in listOf(profile to 0, other to 0, profile to 1, other to 1)) {
            if (found.size >= 3) break
            val r = withContext(Dispatchers.IO) { routeRetry(a, b, prof, idx, barrier) } ?: continue
            val alt = trim(route, seg, r.points) ?: continue
            if (found.none { same(it, alt) }) found += alt
        }
        if (found.isEmpty()) return emptyList<LegalAlt>() to data
        val all = data.plus(fetch(found.map { it.points }))
        val checked = withContext(Dispatchers.Default) { found.map { it.copy(segments = classifyRoute(it.points, all)) } }
            .filter { it.metres(LegalLevel.FORBIDDEN) < seg.lengthM * 0.5 }
            .sortedBy { it.metres(LegalLevel.FORBIDDEN) * 10 + it.metres(LegalLevel.UNKNOWN) + it.metres(LegalLevel.CHECK) * 0.3 + it.extraM }
        return checked to all
    }

    private suspend fun routeRetry(a: TrackPoint, b: TrackPoint, prof: RouteProfile, idx: Int, barrier: String): RouteResult? {
        for (attempt in 1..2) {
            try {
                return Brouter.route(listOf(a.lat to a.lon, b.lat to b.lon), prof, idx, polylines = barrier).takeIf { it.points.size >= 2 && it.lengthM > 0 }
            } catch (e: Exception) {
                AppLog.log("legal", "alternativa ${prof.brouter}/$idx: ${e.message}")
                val busy = e.message.orEmpty().let { it.contains("watchdog") || it.contains("html", ignoreCase = true) || it.contains("403") }
                if (!busy || attempt == 2) return null
                delay(2_000)
            }
        }
        return null
    }

    private fun same(x: LegalAlt, y: LegalAlt): Boolean {
        if (abs(x.lengthM - y.lengthM) > maxOf(60.0, x.lengthM * 0.03)) return false
        val a = NavRoute(x.points); val b = NavRoute(y.points)
        return listOf(0.25, 0.5, 0.75).all { t -> Geo.distanceM(a.pointAt(a.lengthM * t), b.pointAt(b.lengthM * t)) < 80 }
    }

    /** La ruta con la alternativa puesta en lugar del tramo. */
    fun splice(route: NavRoute, alt: LegalAlt): List<TrackPoint> {
        val before = route.points.filterIndexed { i, _ -> route.cumM[i] < alt.exitM - 0.5 }
        val after = route.points.filterIndexed { i, _ -> route.cumM[i] > alt.rejoinM + 0.5 }
        return before + alt.points + after
    }
}
