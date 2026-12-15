package com.trailsync.nativo

/** Capas base del mapa: las mismas fuentes que usa la PWA. */
enum class BaseLayer(val label: String, val desc: String, val tag: String) {
    VECTOR("Vectorial 3D (recomendado)", "Mapa vectorial fluido con pistas, carreteras con casing y edificios en 3D · Descargable offline por países", "VECTORIAL"),
    TOPO("OpenStreetMap + Curvas de relieve", "Online · Pistas forestales, senderos, curvas de nivel y relieve de montaña", "TOPO"),
    IGN("IGN Topográfico MTN25/50", "Online · Cartografía oficial de España con pistas forestales, cortafuegos y cotas", "IGN"),
    SATELLITE("Satélite", "Online · Ortofoto aérea de alta resolución (IGN España / Mundial)", "");

    /** URL de estilo (vectorial) o JSON de estilo (raster). */
    fun styleUrl(): String? = when (this) {
        VECTOR -> "https://tiles.openfreemap.org/styles/liberty"
        else -> null
    }

    fun styleJson(): String? = when (this) {
        VECTOR -> null
        TOPO -> raster(
            listOf("https://a.tile.opentopomap.org/{z}/{x}/{y}.png", "https://b.tile.opentopomap.org/{z}/{x}/{y}.png", "https://c.tile.opentopomap.org/{z}/{x}/{y}.png"),
            17, "© OpenTopoMap (CC-BY-SA) © OpenStreetMap",
        )
        IGN -> raster(
            listOf("https://www.ign.es/wmts/mapa-raster?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=MTN&STYLE=default&FORMAT=image/jpeg&TILEMATRIXSET=GoogleMapsCompatible&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}"),
            19, "© Instituto Geográfico Nacional (IGN España)",
        )
        SATELLITE -> raster(
            listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"),
            19, "© Esri, Maxar, Earthstar Geographics",
        )
    }

    private fun raster(tiles: List<String>, maxZoom: Int, attribution: String): String {
        val tilesJson = tiles.joinToString(",") { "\"$it\"" }
        return """
            {"version":8,"glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
             "sources":{"base":{"type":"raster","tiles":[$tilesJson],"tileSize":256,"maxzoom":$maxZoom,"attribution":"$attribution"}},
             "layers":[{"id":"base","type":"raster","source":"base"}]}
        """.trimIndent()
    }
}
