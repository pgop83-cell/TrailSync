package com.trailsync.nativo

/** Categorías de puntos de interés del mapa vectorial (las mismas que la PWA, subclases de OpenMapTiles). */
enum class PoiCategory(val emoji: String, val label: String, val subclasses: List<String>?) {
    FUEL("⛽", "Gasolineras", listOf("fuel")),
    EV("🔌", "Cargadores EV", listOf("charging_station")),
    PHARMACY("💊", "Farmacias", listOf("pharmacy")),
    HEALTH("🏥", "Hospitales y médicos", listOf("hospital", "clinic", "doctors", "dentist", "veterinary")),
    FOOD("🍴", "Restaurantes", listOf("restaurant", "fast_food", "bakery", "ice_cream")),
    BAR("🍺", "Bares y cafés", listOf("cafe", "bar", "pub")),
    SHOP("🛒", "Supermercados y tiendas", listOf("supermarket", "convenience", "grocery", "butcher")),
    LODGING("🛏️", "Alojamiento", listOf("hotel", "hostel", "guest_house", "lodging", "alpine_hut", "shelter")),
    CAMPING("⛺", "Camping y picnic", listOf("camp_site", "caravan_site", "campsite", "picnic_site")),
    PARKING("🅿️", "Aparcamientos", listOf("parking")),
    REPAIR("🔧", "Talleres y motos", listOf("car_repair", "bicycle", "motorcycle", "car")),
    WATER("🚰", "Agua y fuentes", listOf("drinking_water")),
    WC("🚻", "Baños", listOf("toilets")),
    VIEW("👁️", "Miradores y cultura", listOf("viewpoint", "attraction", "monument", "museum", "artwork", "information", "place_of_worship")),
    OTHER("📍", "Otros servicios", null);

    companion object {
        val claimed: List<String> = entries.flatMap { it.subclasses ?: emptyList() }

        /** Subclases visibles con las categorías activas; [otherOn] indica si se muestran las no clasificadas. */
        fun allowed(active: Set<PoiCategory>): Pair<List<String>, Boolean> =
            active.flatMap { it.subclasses ?: emptyList() } to (OTHER in active)
    }
}
