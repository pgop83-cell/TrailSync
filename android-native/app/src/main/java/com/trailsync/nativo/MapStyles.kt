package com.trailsync.nativo

/** Capas base del mapa: las mismas fuentes que usa la PWA. */
enum class BaseLayer(val label: String) {
    VECTOR("Vectorial"),
    TOPO("Topográfico"),
    SATELLITE("Satélite");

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
