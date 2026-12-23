package com.trailsync.nativo

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream
import org.json.JSONObject

/** Lector de archivos .pmtiles (versión 3): devuelve la tesela pedida sin cargar el archivo entero. */
class PmTiles(file: File) : Closeable {
    private val f = RandomAccessFile(file, "r")
    private val rootOff: Long; private val rootLen: Int; private val leafOff: Long; private val dataOff: Long
    private val dirGzip: Boolean; private val tileGzip: Boolean
    val maxZoom: Int
    private class Entry(val id: Long, val off: Long, val len: Int, val run: Int)
    private val root: List<Entry>
    private val leaves = object : LinkedHashMap<Long, List<Entry>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, List<Entry>>) = size > 16
    }

    init {
        val h = read(0, 127)
        require(String(h, 0, 7) == "PMTiles" && h[7].toInt() == 3) { "No es un mapa .pmtiles válido" }
        fun u64(i: Int): Long { var v = 0L; for (k in 7 downTo 0) v = (v shl 8) or (h[i + k].toLong() and 0xff); return v }
        rootOff = u64(8); rootLen = u64(16).toInt(); leafOff = u64(40); dataOff = u64(56)
        dirGzip = h[97].toInt() == 2; tileGzip = h[98].toInt() == 2
        maxZoom = h[101].toInt()
        root = directory(read(rootOff, rootLen))
    }

    @Synchronized
    private fun read(off: Long, len: Int): ByteArray = ByteArray(len).also { f.seek(off); f.readFully(it) }

    private fun directory(raw: ByteArray): List<Entry> {
        val p = Pbf(if (dirGzip) gunzip(raw) else raw)
        val n = p.varint().toInt()
        val ids = LongArray(n); var last = 0L
        for (i in 0 until n) { last += p.varint(); ids[i] = last }
        val run = IntArray(n) { p.varint().toInt() }
        val len = IntArray(n) { p.varint().toInt() }
        val off = LongArray(n)
        for (i in 0 until n) { val v = p.varint(); off[i] = if (v == 0L && i > 0) off[i - 1] + len[i - 1] else v - 1 }
        return List(n) { Entry(ids[it], off[it], len[it], run[it]) }
    }

    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val id = tileId(z, x, y)
        var dir = root
        repeat(4) {
            var lo = 0; var hi = dir.size - 1
            while (lo <= hi) { val m = (lo + hi) / 2; if (dir[m].id <= id) lo = m + 1 else hi = m - 1 }
            val e = dir.getOrNull(hi) ?: return null
            if (e.run > 0) return if (id < e.id + e.run) read(dataOff + e.off, e.len).let { b -> if (tileGzip) gunzip(b) else b } else null
            dir = synchronized(leaves) { leaves.getOrPut(e.off) { directory(read(leafOff + e.off, e.len)) } }
        }
        return null
    }

    override fun close() = f.close()

    companion object {
        private fun gunzip(b: ByteArray) = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }

        /** Número de la tesela en la curva de Hilbert, como la ordena el formato. */
        fun tileId(z: Int, x: Int, y: Int): Long {
            var acc = 0L
            for (t in 0 until z) acc += 1L shl (2 * t)
            var tx = x; var ty = y; var d = 0L
            var s = (1 shl z) / 2
            while (s > 0) {
                val rx = if (tx and s > 0) 1 else 0; val ry = if (ty and s > 0) 1 else 0
                d += s.toLong() * s * ((3 * rx) xor ry)
                if (ry == 0) {
                    if (rx == 1) { tx = s - 1 - tx; ty = s - 1 - ty }
                    val t = tx; tx = ty; ty = t
                }
                s /= 2
            }
            return acc + d
        }
    }
}

/** Lo justo de Protocol Buffers para leer directorios y teselas vectoriales. */
class Pbf(private val b: ByteArray, private var pos: Int = 0, private val end: Int = b.size) {
    val more get() = pos < end
    fun varint(): Long {
        var r = 0L; var s = 0
        while (true) { val c = b[pos++].toInt(); r = r or ((c and 0x7f).toLong() shl s); if (c and 0x80 == 0) return r; s += 7 }
    }
    fun sub(): Pbf { val n = varint().toInt(); return Pbf(b, pos, pos + n).also { pos += n } }
    fun text(): String { val n = varint().toInt(); return String(b, pos, n, Charsets.UTF_8).also { pos += n } }
    fun float(): Float { val i = bits(4).toInt(); return java.lang.Float.intBitsToFloat(i) }
    fun double(): Double = java.lang.Double.longBitsToDouble(bits(8))
    private fun bits(n: Int): Long { var v = 0L; for (k in n - 1 downTo 0) v = (v shl 8) or (b[pos + k].toLong() and 0xff); pos += n; return v }
    fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> pos += 8; 2 -> { val n = varint().toInt(); pos += n }; 5 -> pos += 4; else -> error("dato $wire") } }
}

/** Una tesela del mapa legal ya leída, con las coordenadas en grados. */
class LegalTile(val zones: List<LegalArea>, val names: List<LegalArea>, val lines: List<LegalLine>) {
    companion object {
        fun parse(raw: ByteArray, z: Int, x: Int, y: Int): LegalTile {
            val zones = ArrayList<LegalArea>(); val names = ArrayList<LegalArea>(); val lines = ArrayList<LegalLine>()
            val p = Pbf(raw)
            while (p.more) { val t = p.varint().toInt(); if (t shr 3 == 3) layer(p.sub(), z, x, y, zones, names, lines) else p.skip(t and 7) }
            return LegalTile(zones, names, lines)
        }

        private fun layer(p: Pbf, z: Int, x: Int, y: Int, zones: MutableList<LegalArea>, names: MutableList<LegalArea>, lines: MutableList<LegalLine>) {
            var name = ""; var extent = 4096
            val keys = ArrayList<String>(); val values = ArrayList<Any?>(); val feats = ArrayList<Pbf>()
            while (p.more) {
                val t = p.varint().toInt()
                when (t shr 3) {
                    1 -> name = p.text()
                    2 -> feats += p.sub()
                    3 -> keys += p.text()
                    4 -> values += value(p.sub())
                    5 -> extent = p.varint().toInt()
                    else -> p.skip(t and 7)
                }
            }
            val n = (1 shl z).toDouble()
            fun lon(px: Int) = (x + px / extent.toDouble()) / n * 360 - 180
            fun lat(py: Int) = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * (y + py / extent.toDouble()) / n))))
            for (f in feats) {
                val props = HashMap<String, Any?>(); var parts: List<DoubleArray> = emptyList()
                while (f.more) {
                    val t = f.varint().toInt()
                    when (t shr 3) {
                        2 -> { val s = f.sub(); while (s.more) { val k = s.varint().toInt(); val v = s.varint().toInt(); props[keys[k]] = values[v] } }
                        4 -> parts = geometry(f.sub(), ::lat, ::lon)
                        else -> f.skip(t and 7)
                    }
                }
                fun num(k: String) = (props[k] as? Number)?.toDouble() ?: 0.0
                when (name) {
                    "zona" -> zones += LegalArea(num("r").toInt(), num("b").toInt(), "", parts)
                    "nombre" -> names += LegalArea(0, num("b").toInt(), props["n"] as? String ?: "", parts)
                    "pecuaria" -> parts.filter { it.size >= 4 }.forEach { g ->
                        lines += LegalLine(props["n"] as? String ?: "Vía pecuaria", (g.indices step 2).map { g[it] to g[it + 1] }, num("h").coerceAtLeast(10.0))
                    }
                }
            }
        }

        private fun value(p: Pbf): Any? {
            var v: Any? = null
            while (p.more) {
                val t = p.varint().toInt()
                v = when (t shr 3) {
                    1 -> p.text()
                    2 -> p.float()
                    3 -> p.double()
                    4, 5 -> p.varint()
                    6 -> p.varint().let { (it ushr 1) xor -(it and 1) }
                    7 -> p.varint() != 0L
                    else -> { p.skip(t and 7); v }
                }
            }
            return v
        }

        private fun geometry(p: Pbf, lat: (Int) -> Double, lon: (Int) -> Double): List<DoubleArray> {
            val out = ArrayList<DoubleArray>(); var cur = ArrayList<Double>(); var cx = 0; var cy = 0
            fun zig() = p.varint().toInt().let { (it ushr 1) xor -(it and 1) }
            while (p.more) {
                val c = p.varint().toInt()
                when (c and 7) {
                    1 -> repeat(c shr 3) {
                        if (cur.size >= 4) out += cur.toDoubleArray()
                        cx += zig(); cy += zig(); cur = arrayListOf(lat(cy), lon(cx))
                    }
                    2 -> repeat(c shr 3) { cx += zig(); cy += zig(); cur += lat(cy); cur += lon(cx) }
                    7 -> {}
                }
            }
            if (cur.size >= 4) out += cur.toDoubleArray()
            return out
        }
    }
}

/** Una norma: qué color le toca, por qué y qué ley lo dice. */
data class LegalRule(val level: LegalLevel, val reason: String, val law: String)

/** Las normas de cada comunidad (normas.json). Se actualizan sin cambiar la app. */
class LegalRules(json: String) {
    private class Region(val name: String, val forest: LegalRule, val public: LegalRule, val protected: LegalRule, val season: Triple<String, String, LegalRule>?)

    private val root = JSONObject(json)
    val version = root.getInt("version")
    val date: String = root.optString("fecha")
    val drove = rule(root.getJSONObject("pecuaria"))
    val path = rule(root.getJSONObject("sendero"))
    val outside = rule(root.getJSONObject("fuera"))
    private val natura = rule(root.getJSONObject("natura"))
    private val regions: Map<Int, Region> = root.getJSONObject("regiones").let { o ->
        o.keys().asSequence().associate { k ->
            val r = o.getJSONObject(k)
            k.toInt() to Region(r.getString("nombre"), rule(r.getJSONObject("monte")), rule(r.getJSONObject("publico")), rule(r.getJSONObject("protegido")),
                r.optJSONObject("temporada")?.let { Triple(it.getString("desde"), it.getString("hasta"), rule(it)) })
        }
    }

    private fun rule(o: JSONObject) = LegalRule(
        when (val n = o.getString("nivel")) { "rojo" -> LegalLevel.FORBIDDEN; "naranja" -> LegalLevel.CHECK; "verde" -> LegalLevel.OK; "gris" -> LegalLevel.UNKNOWN; else -> error("nivel $n") },
        o.getString("motivo"), o.optString("norma"),
    )

    fun regionName(r: Int) = regions[r]?.name

    /** Norma para una pista de la comunidad [r] en terreno [bits]: la más estricta. Nula: ninguna capa la limita. [day]: «MM-dd». */
    fun forTrack(r: Int, bits: Int, day: String): LegalRule? {
        val g = regions[r] ?: return outside
        val season = g.season?.takeIf { (from, to, _) -> bits and (FOREST or PUBLIC) != 0 && day >= from && day <= to }?.third
        return listOfNotNull(
            season,
            g.protected.takeIf { bits and PROTECTED != 0 },
            g.public.takeIf { bits and PUBLIC != 0 },
            g.forest.takeIf { bits and FOREST != 0 && bits and PUBLIC == 0 },
            natura.takeIf { bits and NATURA != 0 },
        ).maxByOrNull { it.level.ordinal }
    }

    /** Comunidad y terreno de cada color del mapa: (r, b) -> nivel. */
    fun levels(day: String): Map<Pair<Int, Int>, LegalLevel> =
        regions.keys.flatMap { r -> (1..15).map { b -> (r to b) to (forTrack(r, b, day)?.level ?: LegalLevel.OK) } }.toMap()

    companion object {
        const val FOREST = 1; const val PUBLIC = 2; const val PROTECTED = 4; const val NATURA = 8
        fun today(): String = java.text.SimpleDateFormat("MM-dd", java.util.Locale.ROOT).format(java.util.Date())
    }
}

/** El mapa legal guardado en el móvil. */
class LegalMap(file: File) : Closeable {
    private val pm = PmTiles(file)
    private val z = pm.maxZoom
    private val cache = object : LinkedHashMap<Long, LegalTile?>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, LegalTile?>) = size > 60
    }

    @Synchronized
    private fun tile(x: Int, y: Int): LegalTile? =
        cache.getOrPut(key(x, y)) { pm.tile(z, x, y)?.let { LegalTile.parse(it, z, x, y) } }

    /** Todo lo que hay alrededor de las rutas de [paths]. */
    fun around(paths: List<List<TrackPoint>>, rules: LegalRules, day: String = LegalRules.today()): LegalData {
        val tiles = HashMap<Long, LegalTile>(); val seen = HashSet<Long>()
        for (path in paths) for (i in path.indices) {
            val b = path[i]; val a = path.getOrElse(i - 1) { b }
            val n = (Geo.distanceM(a, b) / 500).toInt() + 1
            for (k in 1..n) {
                val lat = a.lat + (b.lat - a.lat) * k / n; val lon = a.lon + (b.lon - a.lon) * k / n
                for (dy in MARGIN) for (dx in MARGIN) {
                    val x = OfflineMaps.tileX(lon + dx, z); val y = OfflineMaps.tileY(lat + dy, z)
                    if (seen.add(key(x, y))) tile(x, y)?.let { tiles[key(x, y)] = it }
                }
            }
        }
        return LegalData(z, tiles, rules, day)
    }

    override fun close() = pm.close()

    companion object {
        private val MARGIN = listOf(-0.0012, 0.0012)
        fun key(x: Int, y: Int) = (x.toLong() shl 32) or y.toLong()
    }
}
