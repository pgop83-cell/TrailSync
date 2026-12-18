package com.trailsync.nativo

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * Carreteras de los mapas de alto contraste con la leyenda que pidió Pablo:
 * carretera y enlace rojo, principal naranja, secundaria amarilla, terciaria gris, residencial gris claro,
 * pista marrón con trazos crema, camino turquesa, caballos magenta, acera roja y carril bici azul.
 * Encima, el firme de pistas y caminos (de muy rugoso a firme) sacado de OpenStreetMap con Overpass.
 */
object TrailRoads {
    const val SRC_SURFACE = "ts-surface"
    private val ROAD_LAYERS = listOf(
        "ts-road-casing", "ts-track-casing", "ts-track-dash", "ts-path-casing", "ts-path-dash",
        "ts-bridle-casing", "ts-bridle-dash", "ts-foot", "ts-cycle", "ts-road-fill", "ts-surface-casing", "ts-surface-dash",
    )

    /** Último resultado del firme, para volver a pintarlo al cambiar de estilo. */
    @Volatile var surface: FeatureCollection = FeatureCollection.fromFeatures(emptyList())
    private var fetchedBox: DoubleArray? = null // s, w, n, e

    private fun width(z8: Float, z12: Float, z15: Float, z18: Float): Expression =
        Expression.interpolate(Expression.exponential(1.4f), zoom(), stop(8, z8), stop(12, z12), stop(15, z15), stop(18, z18))

    private fun cls(vararg c: String) = Expression.any(*c.map { v -> Expression.eq(get("class"), literal(v)) }.toTypedArray())

    private fun sub(vararg c: String) = Expression.any(*c.map { v -> Expression.eq(get("subclass"), literal(v)) }.toTypedArray())

    /** Aplica el estilo de carreteras. [dark] = contraste noche. */
    fun apply(st: Style, dark: Boolean) {
        val src = st.sources.firstOrNull { it is VectorSource }?.id ?: return
        // Oculta las carreteras del estilo base
        st.layers.forEach { l ->
            if (l is LineLayer && l.sourceLayer == "transportation" && !l.id.startsWith("ts-")) {
                l.setProperties(PropertyFactory.visibility(Property.NONE))
            }
        }
        val below = st.layers.firstOrNull { it is SymbolLayer }?.id
        fun add(l: LineLayer) {
            st.getLayer(l.id)?.let { st.removeLayer(it) }
            l.sourceLayer = "transportation"
            if (below != null) st.addLayerBelow(l, below) else st.addLayer(l)
        }
        val outline = if (dark) "#000000" else "#1A1A1A"
        val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
        val roads = cls("motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service")

        add(LineLayer("ts-road-casing", src).withFilter(roads).withProperties(
            PropertyFactory.lineColor(outline), PropertyFactory.lineWidth(width(1.4f, 4.5f, 10f, 22f)), *round))
        add(LineLayer("ts-track-casing", src).withFilter(cls("track")).withProperties(
            PropertyFactory.lineColor("#5A3510"), PropertyFactory.lineWidth(width(0.8f, 2.4f, 5f, 10f)), *round))
        add(LineLayer("ts-track-dash", src).withFilter(cls("track")).withProperties(
            PropertyFactory.lineColor("#F3E2BF"), PropertyFactory.lineWidth(width(0.4f, 1.2f, 2.4f, 5f)),
            PropertyFactory.lineDasharray(arrayOf(1.4f, 1.4f))))
        val paths = Expression.all(cls("path"), Expression.not(sub("footway", "pedestrian", "steps", "cycleway", "bridleway")))
        add(LineLayer("ts-path-casing", src).withFilter(paths).withProperties(
            PropertyFactory.lineColor("#0C3C39"), PropertyFactory.lineWidth(width(0.6f, 2f, 4.2f, 8f)), *round))
        add(LineLayer("ts-path-dash", src).withFilter(paths).withProperties(
            PropertyFactory.lineColor("#19C3B8"), PropertyFactory.lineWidth(width(0.3f, 1f, 2.2f, 4.5f)),
            PropertyFactory.lineDasharray(arrayOf(1.4f, 1.4f))))
        val bridle = Expression.all(cls("path"), sub("bridleway"))
        add(LineLayer("ts-bridle-casing", src).withFilter(bridle).withProperties(
            PropertyFactory.lineColor("#3B0A3F"), PropertyFactory.lineWidth(width(0.6f, 2f, 4.2f, 8f)), *round))
        add(LineLayer("ts-bridle-dash", src).withFilter(bridle).withProperties(
            PropertyFactory.lineColor("#E040FB"), PropertyFactory.lineWidth(width(0.3f, 1f, 2.2f, 4.5f)),
            PropertyFactory.lineDasharray(arrayOf(1.4f, 1.4f))))
        add(LineLayer("ts-foot", src).withFilter(Expression.all(cls("path"), sub("footway", "pedestrian", "steps"))).withProperties(
            PropertyFactory.lineColor("#E05A47"), PropertyFactory.lineWidth(width(0.3f, 0.9f, 1.8f, 3.5f)),
            PropertyFactory.lineDasharray(arrayOf(2f, 1.5f))))
        add(LineLayer("ts-cycle", src).withFilter(Expression.all(cls("path"), sub("cycleway"))).withProperties(
            PropertyFactory.lineColor("#3D3DF0"), PropertyFactory.lineWidth(width(0.3f, 0.9f, 1.8f, 3.5f)),
            PropertyFactory.lineDasharray(arrayOf(2f, 1.5f))))
        add(LineLayer("ts-road-fill", src).withFilter(roads).withProperties(
            PropertyFactory.lineColor(
                Expression.match(get("class"), literal(if (dark) "#5F6B73" else "#C8C8C8"),
                    stop("motorway", "#E00000"), stop("trunk", "#E00000"),
                    stop("primary", "#FF8C00"), stop("secondary", "#FFE600"),
                    stop("tertiary", if (dark) "#9AA4AA" else "#7A7A7A"),
                    stop("minor", if (dark) "#5F6B73" else "#C8C8C8"),
                    stop("service", if (dark) "#4B555C" else "#DADADA"))
            ),
            PropertyFactory.lineWidth(width(0.8f, 3f, 7.5f, 18f)), *round))

        // Firme de OpenStreetMap (GeoJSON), por encima de pistas y caminos
        if (st.getSource(SRC_SURFACE) == null) st.addSource(GeoJsonSource(SRC_SURFACE, surface)) else st.getSourceAs<GeoJsonSource>(SRC_SURFACE)?.setGeoJson(surface)
        val rough = get("r")
        fun surfLayer(id: String) = LineLayer(id, SRC_SURFACE).also { l ->
            st.getLayer(id)?.let { st.removeLayer(it) }
            if (below != null) st.addLayerBelow(l, below) else st.addLayer(l)
        }
        surfLayer("ts-surface-casing").setProperties(
            PropertyFactory.lineColor(Expression.match(rough, literal("#3A2A10"),
                stop(5, "#7A0000"), stop(4, "#8A4300"), stop(3, "#6E6500"), stop(2, "#1F6B16"), stop(1, "#005C00"))),
            PropertyFactory.lineWidth(width(0.8f, 2.6f, 5.2f, 10f)), *round)
        surfLayer("ts-surface-dash").setProperties(
            PropertyFactory.lineColor(Expression.match(rough, literal("#F3E2BF"),
                stop(5, "#FF1A1A"), stop(4, "#FF8A00"), stop(3, "#FFF000"), stop(2, "#7CE36A"), stop(1, "#00D000"))),
            PropertyFactory.lineWidth(width(0.4f, 1.3f, 2.6f, 5f)),
            PropertyFactory.lineDasharray(arrayOf(1.4f, 1.4f)))
    }

    /** Quita el estilo propio (modo DÍA o NOCHE normales): se recarga el estilo base, así que no hace falta. */
    fun layerIds() = ROAD_LAYERS

    /** Nivel de firme 1 (firme sin asfaltar) a 5 (muy rugoso); 0 = asfaltado o sin datos. */
    fun roughness(tags: JSONObject): Int {
        var r = 0
        when (tags.optString("tracktype")) {
            "grade1" -> r = maxOf(r, 1); "grade2" -> r = maxOf(r, 2); "grade3" -> r = maxOf(r, 3)
            "grade4" -> r = maxOf(r, 4); "grade5" -> r = maxOf(r, 5)
        }
        when (tags.optString("surface")) {
            "gravel", "fine_gravel", "compacted", "unpaved", "pebblestone", "shells" -> r = maxOf(r, 1)
            "wood" -> r = maxOf(r, 2)
            "ground", "dirt", "earth", "grass", "soil", "woodchips", "grass_paver" -> r = maxOf(r, 4)
            "rock", "rocks", "stone", "mud", "sand", "scree" -> r = maxOf(r, 5)
        }
        when (tags.optString("smoothness")) {
            "intermediate" -> r = maxOf(r, if (r > 0) 2 else 0)
            "bad", "very_bad" -> r = maxOf(r, 3)
            "horrible" -> r = maxOf(r, 4)
            "very_horrible", "impassable" -> r = maxOf(r, 5)
        }
        return r
    }

    private val ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    )

    /** true si la vista ya está dentro de lo descargado. */
    fun covered(s: Double, w: Double, n: Double, e: Double): Boolean =
        fetchedBox?.let { b -> s >= b[0] && w >= b[1] && n <= b[2] && e <= b[3] } ?: false

    /** Descarga el firme de la zona (bloquea: fuera del hilo principal). Devuelve null si falla. */
    fun fetch(s: Double, w: Double, n: Double, e: Double): FeatureCollection? {
        val bbox = String.format(java.util.Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", s, w, n, e)
        val q = "[out:json][timeout:25];way[\"highway\"~\"^(track|path|unclassified|service|residential|bridleway|footway|cycleway)$\"]" +
            "[~\"^(surface|tracktype|smoothness)$\"~\".\"]($bbox);out tags geom;"
        for (ep in ENDPOINTS) {
            val r = runCatching {
                val c = (URL(ep).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000; readTimeout = 30_000; requestMethod = "POST"; doOutput = true
                    setRequestProperty("User-Agent", "TrailSync-Android")
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                }
                try {
                    c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                    if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
                    val els = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }).getJSONArray("elements")
                    val feats = ArrayList<Feature>()
                    for (i in 0 until els.length()) {
                        val el = els.getJSONObject(i)
                        val tags = el.optJSONObject("tags") ?: continue
                        val rough = roughness(tags)
                        if (rough == 0) continue
                        val geom = el.optJSONArray("geometry") ?: continue
                        if (geom.length() < 2) continue
                        val pts = (0 until geom.length()).map { k -> geom.getJSONObject(k).let { Point.fromLngLat(it.getDouble("lon"), it.getDouble("lat")) } }
                        feats += Feature.fromGeometry(LineString.fromLngLats(pts)).apply { addNumberProperty("r", rough) }
                    }
                    FeatureCollection.fromFeatures(feats)
                } finally { c.disconnect() }
            }
            r.getOrNull()?.let { fc ->
                fetchedBox = doubleArrayOf(s, w, n, e)
                surface = fc
                AppLog.log("firme", "${fc.features()?.size ?: 0} vías con firme")
                return fc
            }
        }
        return null
    }
}
