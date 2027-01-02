package com.trailsync.nativo

/** Aviso de incidencia que está ahora en pantalla. [near]: se enseña hasta que se pasa de largo; si no, unos segundos. */
data class IncidentAlert(val wp: GroupWaypoint, val distanceM: Double?, val near: Boolean, val since: Long)

/**
 * Cuándo se avisa de las incidencias que marcan los demás del grupo: al llegar, con la distancia, y otra vez al acercarse.
 * Sin Android ni red, para poder probarlo.
 */
class IncidentWatch {
    private val last = HashMap<String, Double>()
    private val told = HashSet<String>()
    private var closest = 0.0

    fun reset() { last.clear(); told.clear() }

    /** Qué se enseña al llegar [wp]. Lo viejo y lejano solo va al mapa: quien entra tarde al grupo no lo oye todo seguido. */
    fun arrives(wp: GroupWaypoint, distM: Double?, now: Long): IncidentAlert? {
        distM?.let { last[wp.id] = it }
        if (now - wp.ts > FRESH_MS && (distM == null || distM > 3000)) return null
        if (distM != null && distM <= NEAR_M) told += wp.id // ya se dice aquí lo cerca que está
        return IncidentAlert(wp, distM, near = false, since = now)
    }

    /** Con cada posición: lo que hay que enseñar ahora y si toca decirlo en voz alta. */
    fun step(incidents: List<GroupWaypoint>, shown: IncidentAlert?, lat: Double, lon: Double, now: Long): Pair<IncidentAlert?, Boolean> {
        var near: Pair<GroupWaypoint, Double>? = null
        var current = shown
        for (wp in incidents) {
            if (now - wp.ts > MAX_AGE_MS) continue
            val d = Geo.distanceM(lat, lon, wp.lat, wp.lon)
            val before = last[wp.id]
            // Solo cuenta un cambio claro: parado, el GPS baila unos metros
            val closing = before != null && d < before - MOVE_M
            val leaving = before != null && d > before + MOVE_M
            if (before == null || closing || leaving) last[wp.id] = d
            if (d > NEAR_M * 2) told.remove(wp.id)
            if (d <= NEAR_M && closing && wp.id !in told && (near == null || d < near.second)) near = wp to d
            if (current?.wp?.id == wp.id) {
                // Se ha pasado de largo cuando queda claramente más lejos que en el punto más cercano
                closest = minOf(closest, d)
                current = if (current.near && d > closest + PASSED_M) null else current.copy(distanceM = d)
            }
        }
        if (near != null) { told += near.first.id; closest = near.second; return IncidentAlert(near.first, near.second, near = true, since = now) to true }
        return current?.takeUnless { now - it.since > if (it.near) NEAR_SHOW_MS else SHOW_MS } to false
    }

    companion object {
        const val NEAR_M = 500.0
        const val MOVE_M = 8.0
        const val PASSED_M = 50.0
        const val SHOW_MS = 25_000L
        const val NEAR_SHOW_MS = 180_000L
        const val FRESH_MS = 10 * 60_000L
        const val MAX_AGE_MS = 6 * 3600_000L

        /** «Incidencia» o «Tramo cortado», sin el dibujo que lleva delante. */
        fun what(wp: GroupWaypoint) = wp.label.removePrefix("⚠️").trim().ifBlank { "Incidencia" }

        fun meters(d: Double): String = if (d < 950) "${maxOf(50, (Math.round(d / 50) * 50).toInt())} metros"
        else String.format(java.util.Locale("es"), "%.1f", d / 1000).removeSuffix(",0").let { if (it == "1") "1 kilómetro" else "$it kilómetros" }

        fun spoken(a: IncidentAlert): String {
            val w = what(a.wp).lowercase()
            return when {
                a.near -> "Atención, $w a ${meters(a.distanceM ?: 0.0)}"
                a.distanceM == null -> "${a.wp.author} avisa: $w"
                else -> "${a.wp.author} avisa: $w a ${meters(a.distanceM)}"
            }
        }

        fun banner(a: IncidentAlert) = "⚠️ " + (a.distanceM?.let { "A ${Geo.formatDistance(it)} · " } ?: "") + what(a.wp) + " · " + a.wp.author
    }
}
