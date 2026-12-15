package com.trailsync.nativo

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.cos
import org.json.JSONObject
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineGeometryRegionDefinition
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

data class SavedZone(val region: OfflineRegion, val name: String, val sizeBytes: Long, val complete: Boolean)

/**
 * Mapas sin conexión:
 * - Zonas del mapa vectorial guardadas con MapLibre (alrededor de una ruta o la zona visible).
 *   Se limitan a [MAX_TILES] teselas por zona, el mismo límite que aplica la PWA a OpenFreeMap.
 * - Archivos .pmtiles (esquema OpenMapTiles) importados o descargados, como en la PWA.
 */
object OfflineMaps {
    const val MAX_TILES = 3000
    private const val ROUTE_MIN_Z = 6.0

    fun pmtilesDir(ctx: Context) = File(ctx.filesDir, "mapas").apply { mkdirs() }
    fun pmtilesFiles(ctx: Context): List<File> =
        pmtilesDir(ctx).listFiles { f -> f.name.endsWith(".pmtiles") }?.sortedBy { it.name } ?: emptyList()

    // ---------- Cálculo de teselas ----------

    fun tileX(lon: Double, z: Int) = floor((lon + 180.0) / 360.0 * (1 shl z)).toInt()
    fun tileY(lat: Double, z: Int): Int {
        val r = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        return floor((1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * (1 shl z)).toInt()
    }

    fun countBoxTiles(s: Double, w: Double, n: Double, e: Double, minZ: Int, maxZ: Int): Long {
        var total = 0L
        for (z in minZ..maxZ) {
            val dx = tileX(e, z) - tileX(w, z) + 1L
            val dy = tileY(s, z) - tileY(n, z) + 1L
            total += dx * dy
        }
        return total
    }

    /** Teselas que toca una línea (muestreada cada ~100 m), de [minZ] a [maxZ]. */
    fun countLineTiles(points: List<TrackPoint>, minZ: Int, maxZ: Int): Long {
        val dense = densify(points, 100.0)
        var total = 0L
        for (z in minZ..maxZ) {
            val set = HashSet<Long>()
            for (p in dense) set += (tileX(p.lon, z).toLong() shl 32) or tileY(p.lat, z).toLong()
            total += set.size
        }
        return total
    }

    private fun densify(points: List<TrackPoint>, stepM: Double): List<TrackPoint> {
        if (points.size < 2) return points
        val out = ArrayList<TrackPoint>()
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val d = Geo.distanceM(a, b)
            val n = (d / stepM).toInt().coerceAtLeast(1)
            for (k in 0 until n) {
                val t = k.toDouble() / n
                out += TrackPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
        }
        out += points.last()
        return out
    }

    /** Zoom máximo (≤ 14) con el que la ruta cabe en el límite de teselas, o null si ni a zoom 10 cabe. */
    fun routeMaxZoom(points: List<TrackPoint>): Int? =
        (14 downTo 10).firstOrNull { countLineTiles(points, ROUTE_MIN_Z.toInt(), it) <= MAX_TILES }

    // ---------- Zonas de MapLibre ----------

    private fun metadata(name: String) = JSONObject().put("name", name).toString().toByteArray()

    fun saveRoute(ctx: Context, styleUrl: String, points: List<TrackPoint>, name: String, listener: Listener): String? {
        val maxZ = routeMaxZoom(points) ?: return "La ruta es demasiado larga para guardarla entera. Guarda tramos con «Zona que ves»."
        val simplified = GroupManager.simplify(points, 2000)
        val line = LineString.fromLngLats(simplified.map { Point.fromLngLat(it.lon, it.lat) })
        val def = OfflineGeometryRegionDefinition(styleUrl, line, ROUTE_MIN_Z, maxZ.toDouble(), ctx.resources.displayMetrics.density)
        create(ctx, def, name, listener)
        return null
    }

    fun saveBounds(ctx: Context, styleUrl: String, bounds: LatLngBounds, currentZoom: Double, name: String, listener: Listener): String? {
        val minZ = (currentZoom.toInt() - 2).coerceIn(4, 12)
        val maxZ = 14
        val count = countBoxTiles(bounds.latitudeSouth, bounds.longitudeWest, bounds.latitudeNorth, bounds.longitudeEast, minZ, maxZ)
        if (count > MAX_TILES) return "La zona es demasiado grande ($count teselas, máximo $MAX_TILES). Acerca más el mapa."
        val def = OfflineTilePyramidRegionDefinition(styleUrl, bounds, minZ.toDouble(), maxZ.toDouble(), ctx.resources.displayMetrics.density)
        create(ctx, def, name, listener)
        return null
    }

    interface Listener {
        fun onProgress(done: Long, required: Long)
        fun onFinished()
        fun onFailed(message: String)
    }

    private fun create(ctx: Context, def: org.maplibre.android.offline.OfflineRegionDefinition, name: String, listener: Listener) {
        OfflineManager.getInstance(ctx).createOfflineRegion(def, metadata(name), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        listener.onProgress(status.completedResourceCount, status.requiredResourceCount)
                        if (status.isComplete) {
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            offlineRegion.setObserver(null)
                            listener.onFinished()
                        }
                    }

                    override fun onError(error: OfflineRegionError) {
                        if (error.reason != OfflineRegionError.REASON_CONNECTION) listener.onFailed(error.message)
                    }

                    override fun mapboxTileCountLimitExceeded(limit: Long) {
                        offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                        listener.onFailed("Se ha superado el límite de $limit teselas")
                    }
                })
                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }

            override fun onError(error: String) = listener.onFailed(error)
        })
    }

    fun listZones(ctx: Context, onResult: (List<SavedZone>) -> Unit) {
        OfflineManager.getInstance(ctx).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val regions = offlineRegions?.toList() ?: emptyList()
                if (regions.isEmpty()) { onResult(emptyList()); return }
                val out = arrayOfNulls<SavedZone>(regions.size)
                var pending = regions.size
                regions.forEachIndexed { i, r ->
                    val name = runCatching { JSONObject(String(r.metadata)).optString("name") }.getOrNull()?.ifBlank { null } ?: "Zona ${r.id}"
                    r.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            out[i] = SavedZone(r, name, status?.completedResourceSize ?: 0, status?.isComplete == true)
                            if (--pending == 0) onResult(out.filterNotNull())
                        }

                        override fun onError(error: String?) {
                            out[i] = SavedZone(r, name, 0, false)
                            if (--pending == 0) onResult(out.filterNotNull())
                        }
                    })
                }
            }

            override fun onError(error: String) = onResult(emptyList())
        })
    }

    fun deleteZone(zone: SavedZone, onDone: () -> Unit) {
        zone.region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() = onDone()
            override fun onError(error: String) = onDone()
        })
    }

    // ---------- PMTiles ----------

    private fun styleCache(ctx: Context) = File(ctx.filesDir, "estilo-vectorial.json")

    /** Guarda el estilo vectorial para poder montar los .pmtiles sin conexión. */
    fun cacheVectorStyle(ctx: Context, styleUrl: String) {
        runCatching {
            val text = httpGet(styleUrl)
            JSONObject(text) // valida
            styleCache(ctx).writeText(text)
        }
    }

    /**
     * Estilo vectorial con sus fuentes de teselas cambiadas por el archivo .pmtiles local.
     * Las tipografías e iconos salen de la caché de MapLibre (basta abrir el mapa una vez con conexión).
     */
    fun pmtilesStyleJson(ctx: Context, file: File, styleUrl: String): String {
        val cache = styleCache(ctx)
        val text = if (cache.exists()) cache.readText() else httpGet(styleUrl).also { cache.writeText(it) }
        val style = JSONObject(text)
        val sources = style.getJSONObject("sources")
        val keys = sources.keys().asSequence().toList()
        for (k in keys) {
            val src = sources.getJSONObject(k)
            if (src.optString("type") == "vector") {
                sources.put(k, JSONObject().put("type", "vector").put("url", "pmtiles://file://" + file.absolutePath))
            } else {
                sources.remove(k)
            }
        }
        // Capas de fuentes que se han quitado (sombreado de relieve, etc.)
        val layers = style.getJSONArray("layers")
        val kept = org.json.JSONArray()
        for (i in 0 until layers.length()) {
            val l = layers.getJSONObject(i)
            val src = l.optString("source", "")
            if (src.isEmpty() || sources.has(src)) kept.put(l)
        }
        style.put("layers", kept)
        return style.toString()
    }

    private fun httpGet(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000 }
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    /**
     * Descarga un .pmtiles por HTTP, reanudable (cabecera Range). Si el servidor tiene otra versión
     * del archivo (ETag distinto), empieza de cero. Bloquea: llamar fuera del hilo principal.
     */
    fun downloadPmtiles(ctx: Context, url: String, onProgress: (Long, Long) -> Unit, isCancelled: () -> Boolean, headers: Map<String, String> = emptyMap()): File {
        val name = url.substringAfterLast('/').substringBefore('?').ifBlank { "mapa.pmtiles" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".pmtiles")) it else "$it.pmtiles" }
        val dest = File(pmtilesDir(ctx), name)
        val part = File(pmtilesDir(ctx), "$name.part")
        val tagFile = File(pmtilesDir(ctx), "$name.etag")
        var have = if (part.exists()) part.length() else 0L
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (have > 0) {
                setRequestProperty("Range", "bytes=$have-")
                if (tagFile.exists()) setRequestProperty("If-Range", tagFile.readText())
            }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            if (code == 200) have = 0 // el servidor no reanuda o el archivo cambió
            conn.getHeaderField("ETag")?.let { tagFile.writeText(it) }
            val total = have + conn.contentLengthLong.coerceAtLeast(0)
            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(have)
                raf.seek(have)
                conn.inputStream.use { input ->
                    val buf = ByteArray(256 * 1024)
                    var done = have
                    var lastReport = 0L
                    while (true) {
                        if (isCancelled()) error("Descarga pausada")
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 2_000_000) { lastReport = done; onProgress(done, total) }
                    }
                    onProgress(done, total)
                }
            }
            check(part.renameTo(dest)) { "No se pudo guardar el archivo" }
            tagFile.delete()
            return dest
        } finally { conn.disconnect() }
    }
}
