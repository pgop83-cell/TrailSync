package com.trailsync.nativo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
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
    val source: String = "MITECO",
    val track: Boolean = false,
    val law: String? = null,
)

/** Tramo seguido con el mismo nivel, entre [fromM] y [toM] metros de la ruta. [others]: otros motivos que también se dan. */
data class LegalSegment(val fromM: Double, val toM: Double, val verdict: LegalVerdict, val others: List<String> = emptyList()) {
    val lengthM get() = toM - fromM
    val level get() = verdict.level
}

/** Vía pecuaria oficial: nombre y línea (lat, lon). [halfWidthM]: la mitad de su anchura legal, porque la línea es solo el eje. */
data class LegalLine(val name: String, val points: List<Pair<Double, Double>>, val halfWidthM: Double = 10.0)

/** Superficie del mapa legal: comunidad [region], terreno [bits] (ver [LegalRules]) y anillos [lat, lon, lat, lon…]. */
class LegalArea(val region: Int, val bits: Int, val name: String, val rings: List<DoubleArray>) {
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

/** Lo que dice el mapa legal alrededor de una ruta. [tiles]: teselas de zoom [z]. [day]: «MM-dd», para las normas de temporada. */
class LegalData(val z: Int, val tiles: Map<Long, LegalTile>, val rules: LegalRules, val day: String) {
    val lines = tiles.values.flatMap { it.lines }
    val lineIndex by lazy { LineIndex(lines.map { it.points }) }

    private fun tileAt(lat: Double, lon: Double) = tiles[LegalMap.key(OfflineMaps.tileX(lon, z), OfflineMaps.tileY(lat, z))]
    fun zoneAt(lat: Double, lon: Double): LegalArea? = tileAt(lat, lon)?.zones?.firstOrNull { it.contains(lat, lon) }
    /** Montes y espacios con nombre en ese punto, primero lo más protegido. */
    fun namesAt(lat: Double, lon: Double): List<LegalArea> =
        tileAt(lat, lon)?.names.orEmpty().filter { it.contains(lat, lon) }.sortedBy { NAME_ORDER.indexOf(it.bits) }

    fun plus(o: LegalData) = LegalData(z, tiles + o.tiles, rules, day)

    private companion object { val NAME_ORDER = listOf(LegalRules.PROTECTED, LegalRules.PUBLIC, LegalRules.NATURA) }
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

/** Por qué tipo de vía va la ruta. Lo da el cálculo de rutas; en un GPX no se sabe. */
enum class WayKind { ROAD, TRACK, PATH }

/**
 * Revisión legal de una ruta: cruza el trazado con el mapa legal guardado en el móvil (capas del MITECO y
 * norma de cada comunidad) y busca alternativas.
 */
object Legal {
    private const val STEP_M = 20.0
    /** Error del trazado oficial y del mapa que se da por bueno, y franja en la que ya solo se avisa de que está cerca. */
    private const val MAP_ERROR_M = 15.0
    private const val NEAR_M = 35.0
    private const val MAX_BARRIERS = 120
    private const val ROUNDS = 3
    private val ROADS = setOf(
        "motorway", "trunk", "primary", "secondary", "tertiary", "motorway_link", "trunk_link", "primary_link",
        "secondary_link", "tertiary_link", "residential", "living_street", "unclassified", "road",
    )
    private val PATHS = setOf("path", "footway", "bridleway", "cycleway", "pedestrian", "steps")
    private val PAVED = setOf("asphalt", "paved", "concrete", "concrete:lanes", "concrete:plates", "paving_stones", "sett", "chipseal")
    private val UNPAVED = setOf("unpaved", "gravel", "fine_gravel", "compacted", "dirt", "earth", "ground", "grass", "sand", "mud", "pebblestone", "rock")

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

    private fun tags(way: String?): Map<String, String> =
        way?.split(' ')?.mapNotNull { t -> t.indexOf('=').takeIf { it > 0 }?.let { t.substring(0, it) to t.substring(it + 1) } }?.toMap().orEmpty()

    /** Carretera, pista o sendero. Nulo si no se sabe. */
    fun kindOf(way: String?): WayKind? {
        val t = tags(way); val hw = t["highway"] ?: return null; val surface = t["surface"]
        return when {
            hw in PATHS -> WayKind.PATH
            hw in ROADS -> if (hw == "unclassified" && surface in UNPAVED) WayKind.TRACK else WayKind.ROAD
            hw == "service" && surface in PAVED -> WayKind.ROAD
            else -> WayKind.TRACK
        }
    }

    /** Qué se puede hacer en un punto. [pecuaria]: vía pecuaria por la que va; [near]: la que tiene muy cerca. [zone] nula: fuera del mapa. */
    fun verdict(way: String?, pecuaria: String?, near: String?, zone: LegalArea?, names: List<LegalArea>, rules: LegalRules, day: String): LegalVerdict {
        val kind = kindOf(way); val t = tags(way)
        val base = LegalVerdict(LegalLevel.OK, "", typeName(t["highway"].orEmpty()), t["tracktype"]?.removePrefix("grade")?.let { "Grado $it" }, track = kind != WayKind.ROAD)
        fun by(r: LegalRule, layer: String?) = base.copy(level = r.level, reason = r.reason, layer = layer, law = r.law.ifEmpty { null })
        if (kind == WayKind.ROAD) return base.copy(reason = "Carretera o calle abierta al tráfico.", source = "Cálculo de la ruta")
        if (zone == null) return by(rules.outside, null)
        val asphalt = if (kind == null) " Si es una carretera, sí se puede circular." else ""
        if (pecuaria != null) return by(rules.drove, pecuaria).let { it.copy(reason = it.reason + asphalt) }
        val rule = rules.forTrack(zone.region, zone.bits, day)
        val main = when {
            zone.bits and LegalRules.PROTECTED != 0 -> names.firstOrNull { it.bits == LegalRules.PROTECTED }
            zone.bits and LegalRules.PUBLIC != 0 -> names.firstOrNull { it.bits == LegalRules.PUBLIC }
            else -> names.firstOrNull { it.bits == LegalRules.NATURA }
        }?.name ?: "Terreno forestal".takeIf { zone.bits and LegalRules.FOREST != 0 }
        if (kind == WayKind.PATH) return by(rules.path, main)
        if (rule != null && rule.level == LegalLevel.FORBIDDEN) {
            // Sin saber si es pista o carretera (GPX) no se puede dar por prohibido
            return by(rule, main).let { if (kind == null) it.copy(level = LegalLevel.CHECK, reason = it.reason + asphalt) else it }
        }
        if (near != null) return base.copy(level = LegalLevel.CHECK, reason = "Va muy cerca de una vía pecuaria y el trazado oficial no es exacto. Mira si hay mojones o señales.", layer = near, law = rules.drove.law)
        if (rule != null) return by(rule, main)
        return base.copy(reason = "Fuera del monte y de los espacios protegidos. Respeta las señales y las fincas privadas.")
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
        val verdicts = (0 until n).map { i ->
            val m = (i + 0.5) * step
            val p = route.pointAt(m)
            val a = route.pointAt(m - 8); val b = route.pointAt(m + 8)
            val heading = GeoExt.bearingDeg(a.lat, a.lon, b.lat, b.lon)
            val way = points[route.indexAt(m)].way
            val (inside, near) = pickPecuaria(p.lat, p.lon, heading, data)
            verdict(way, inside, near, data.zoneAt(p.lat, p.lon), data.namesAt(p.lat, p.lon), data.rules, data.day)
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

    /** Vía pecuaria por la que va la ruta y, si no, la que tiene muy cerca. */
    fun pickPecuaria(lat: Double, lon: Double, heading: Double, data: LegalData): Pair<String?, String?> {
        val hits = data.lineIndex.near(lat, lon, 37.5 + MAP_ERROR_M + NEAR_M, heading).map { data.lines[it.line] to it.distM }
        val inside = hits.firstOrNull { (l, d) -> d <= l.halfWidthM + MAP_ERROR_M }?.first?.name
        return inside to if (inside != null) null else hits.firstOrNull { (l, d) -> d <= l.halfWidthM + MAP_ERROR_M + NEAR_M }?.first?.name
    }

    private fun f(v: Double, d: Int = 5) = String.format(Locale.ROOT, "%.${d}f", v)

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
    suspend fun alternatives(route: NavRoute, seg: LegalSegment, profile: RouteProfile, blocked: List<String>, data: LegalData, map: LegalMap): Pair<List<LegalAlt>, LegalData> {
        val barrier = (blocked + barriers(route, seg.fromM, seg.toM)).filter { it.isNotEmpty() }.joinToString("|")
        val a = route.pointAt((seg.fromM - 30).coerceAtLeast(0.0)); val b = route.pointAt((seg.toM + 30).coerceAtMost(route.lengthM))
        val other = if (profile.brouter == "trekking") RouteProfile.TRAIL_EASY else RouteProfile.TRAIL_MEDIUM
        val found = ArrayList<LegalAlt>()
        // De una en una: el servidor público de BRouter rechaza varias peticiones a la vez
        var all = data
        suspend fun look(prof: RouteProfile, idx: Int, lines: String) {
            val r = withContext(Dispatchers.IO) { routeRetry(a, b, prof, idx, lines) } ?: return
            val alt = trim(route, seg, r.points) ?: return
            if (found.any { same(it, alt) }) return
            all = all.plus(withContext(Dispatchers.IO) { map.around(listOf(alt.points), data.rules, data.day) })
            found += alt.copy(segments = withContext(Dispatchers.Default) { classifyRoute(alt.points, all) })
        }
        for ((prof, idx) in listOf(profile to 0, other to 0, profile to 1, other to 1)) {
            if (found.size >= 3) break
            look(prof, idx, barrier)
        }
        // Si todas pisan otra zona prohibida, el mapa legal la cierra también y se busca otra vez
        if (found.isNotEmpty() && found.none { it.metres(LegalLevel.FORBIDDEN) == 0.0 }) {
            val best = found.minBy { it.metres(LegalLevel.FORBIDDEN) }
            look(profile, 0, limit(listOf(barrier) + forbiddenBarriers(best.points, best.segments)))
        }
        val checked = found
            .filter { it.metres(LegalLevel.FORBIDDEN) < seg.lengthM * 0.5 }
            .sortedBy { it.metres(LegalLevel.FORBIDDEN) * 10 + it.metres(LegalLevel.UNKNOWN) + it.metres(LegalLevel.CHECK) * 0.3 + it.extraM }
            .take(3)
        return checked to all
    }

    private fun forbiddenBarriers(points: List<TrackPoint>, segments: List<LegalSegment>): List<String> {
        val route = NavRoute(points)
        return segments.filter { it.level == LegalLevel.FORBIDDEN }.map { barriers(route, it.fromM, it.toM) }
    }

    /** Las rayas viajan en la dirección de la consulta: como mucho [MAX_BARRIERS], quitando de todas por igual. */
    fun limit(barriers: List<String>): String {
        val all = barriers.flatMap { it.split('|') }.filter { it.isNotEmpty() }.distinct()
        val step = (all.size + MAX_BARRIERS - 1) / MAX_BARRIERS
        return if (step <= 1) all.joinToString("|") else all.filterIndexed { i, _ -> i % step == 0 }.joinToString("|")
    }

    /**
     * Recalcula hasta la meta sin pisar zonas prohibidas: calcula, mira la ruta en el mapa legal, cierra lo prohibido
     * y vuelve a calcular, hasta [ROUNDS] veces. [fetch] pide una ruta con esas rayas cerradas. Devuelve la que menos
     * metros prohibidos tiene sin dar un rodeo desmedido; falla solo si no hay ni la primera.
     */
    fun legalRoute(blocked: List<String>, map: (List<TrackPoint>) -> LegalData, fetch: (String) -> RouteResult): RouteResult {
        val first = fetch(limit(blocked))
        fun review(r: RouteResult) = classifyRoute(r.points, map(r.points)).let { it to it.filter { s -> s.level == LegalLevel.FORBIDDEN }.sumOf { s -> s.lengthM } }
        var best = first; var (segs, bad) = review(first)
        var closed = blocked; var last = first
        repeat(ROUNDS) {
            if (bad == 0.0) return best
            closed = closed + forbiddenBarriers(last.points, segs)
            val r = runCatching { fetch(limit(closed)) }.getOrNull() ?: return best
            if (r.lengthM > first.lengthM * 2 + 3_000) return best
            val (s, b) = review(r)
            if (b < bad) { best = r; bad = b }
            segs = s; last = r
        }
        return best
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
