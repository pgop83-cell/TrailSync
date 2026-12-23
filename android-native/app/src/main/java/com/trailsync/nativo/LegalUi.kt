package com.trailsync.nativo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class LegalStatus { PENDING, AVOIDED, KEPT }

/** Un tramo del repaso. El número no cambia aunque se esquiven otros. */
data class LegalItem(val no: Int, val mid: TrackPoint, val lengthM: Double, val status: LegalStatus = LegalStatus.PENDING, val note: String = "")

enum class LegalScreen { CLOSED, SUMMARY, SEGMENT, ALTS, DONE }

/** Estado del repaso legal de la ruta que hay en el mapa. */
data class LegalReview(
    val title: String,
    /** Ruta tal como se cargó y como va quedando con las alternativas elegidas. */
    val original: List<TrackPoint>,
    val points: List<TrackPoint>,
    /** true: es solo un GPX a la vista; false: la ruta que se navega. */
    val gpxOnly: Boolean,
    val data: LegalData? = null,
    val segments: List<LegalSegment> = emptyList(),
    val items: List<LegalItem> = emptyList(),
    val barriers: List<String> = emptyList(),
    val screen: LegalScreen = LegalScreen.CLOSED,
    val seg: LegalSegment? = null,
    val alts: List<LegalAlt>? = null,
    val alt: Int = 0,
    val busy: String? = null,
    val error: String? = null,
    /** Falta descargar el mapa legal en el móvil. */
    val needsMap: Boolean = false,
    /** Las alternativas elegidas ya están en la ruta. */
    val applied: Boolean = true,
) {
    val route: NavRoute by lazy { routeFor(points) }
    val forbidden = segments.filter { it.level == LegalLevel.FORBIDDEN }
    /** En una ruta ya aceptada bastan los colores (y Menú, Legal). El cartel queda para lo que está sin decidir. */
    val showsChip get() = gpxOnly || !applied || needsMap
    fun metres(l: LegalLevel) = segments.filter { it.level == l }.sumOf { it.lengthM }

    fun itemOf(s: LegalSegment): LegalItem? = items.firstOrNull { it.status != LegalStatus.AVOIDED && inside(it, s) }
    fun segOf(i: LegalItem): LegalSegment? = segments.firstOrNull { inside(i, it) }

    private fun inside(i: LegalItem, s: LegalSegment): Boolean {
        val p = route.project(i.mid.lat, i.mid.lon)
        return p.offRouteM < 15 && p.alongM in (s.fromM - 5)..(s.toM + 5)
    }

    fun nextPending(): LegalItem? = items.firstOrNull { it.status == LegalStatus.PENDING && segOf(it) != null }

    /** Vuelve a poner en el repaso los tramos que se dejaron como estaban. */
    fun reopened() = copy(items = items.map { if (it.status == LegalStatus.KEPT) it.copy(status = LegalStatus.PENDING, note = "") else it })

    /** Da número a los tramos prohibidos que aún no lo tienen. */
    fun numbered(): LegalReview {
        var out = items
        forbidden.forEach { s ->
            if (out.none { it.status != LegalStatus.AVOIDED && inside(it, s) }) out = out + LegalItem(out.size + 1, route.pointAt((s.fromM + s.toM) / 2), s.lengthM)
        }
        return copy(items = out)
    }

    private companion object {
        private var cached: NavRoute? = null

        /** La misma ruta se consulta muchas veces: solo se prepara cuando cambia. */
        @Synchronized
        fun routeFor(p: List<TrackPoint>): NavRoute = cached?.takeIf { it.points === p } ?: NavRoute(p).also { cached = it }
    }

    fun mark(no: Int, status: LegalStatus, note: String) = copy(items = items.map { if (it.no == no) it.copy(status = status, note = note) else it })
}

private fun km(m: Double) = Geo.formatDistance(m)
private fun hex(c: String) = Color(android.graphics.Color.parseColor(c))
val LEGAL_ALT_COLORS = listOf("#0369A1", "#6D28D9", "#0F766E")

/** Aviso corto sobre el mapa con el resultado de la revisión; al tocarlo se abre el repaso. */
@Composable
fun LegalChip(r: LegalReview, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bad = r.forbidden.size
    val text = when {
        r.busy != null -> "⏳ ${r.busy}"
        r.needsMap -> "⚖️ Falta el mapa legal · Descargar"
        r.error != null -> "⚠️ Legalidad sin revisar · Reintentar"
        !r.applied -> "⚖️ Repaso a medias · Continuar"
        bad > 0 -> "⛔ $bad ${if (bad == 1) "tramo prohibido" else "tramos prohibidos"} · ${km(r.metres(LegalLevel.FORBIDDEN))}"
        r.metres(LegalLevel.CHECK) + r.metres(LegalLevel.UNKNOWN) > 0 -> "⚖️ Sin prohibiciones · ${km(r.metres(LegalLevel.CHECK) + r.metres(LegalLevel.UNKNOWN))} por comprobar"
        else -> "⚖️ Sin prohibiciones"
    }
    val color = when { r.busy != null -> Ts.accent; r.error != null -> Ts.amber; bad > 0 -> Ts.red; else -> Ts.green }
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50), color = Ts.panel, border = BorderStroke(1.5.dp, color), shadowElevation = 6.dp) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = color, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
    }
}

class LegalActions(
    val close: () -> Unit, val retry: () -> Unit, val review: () -> Unit, val keep: () -> Unit, val search: () -> Unit,
    val pick: (Int) -> Unit, val useAlt: () -> Unit, val back: () -> Unit, val undo: () -> Unit, val apply: () -> Unit, val again: () -> Unit, val avoidAll: () -> Unit,
)

/** Panel de abajo con el repaso: resumen, ficha del tramo, alternativas y resultado. */
@Composable
fun LegalPanel(r: LegalReview, maxH: Dp, modifier: Modifier, a: LegalActions) {
    Surface(modifier, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = Ts.panel, contentColor = Ts.text, border = BorderStroke(1.dp, Ts.border), shadowElevation = 12.dp) {
        Column(Modifier.heightIn(max = maxH).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) {
            val item = r.seg?.let { r.itemOf(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        r.busy != null -> r.busy
                        r.needsMap -> "Falta el mapa legal"
                        r.error != null -> "No he podido revisar la ruta"
                        r.screen == LegalScreen.SEGMENT -> item?.let { "Tramo ${it.no} de ${r.items.size}" } ?: "Tramo de la ruta"
                        r.screen == LegalScreen.ALTS -> r.alts.orEmpty().size.let { if (it == 0) "No encuentro alternativa" else if (it == 1) "1 forma de esquivarlo" else "$it formas de esquivarlo" }
                        r.screen == LegalScreen.DONE -> "Revisión terminada"
                        r.forbidden.size == 1 -> "1 tramo prohibido en tu ruta"
                        r.forbidden.isNotEmpty() -> "${r.forbidden.size} tramos prohibidos en tu ruta"
                        else -> "Sin tramos prohibidos"
                    },
                    Modifier.weight(1f), fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold,
                )
                Surface(onClick = a.close, shape = CircleShape, color = Ts.card2, modifier = Modifier.size(40.dp).semantics { contentDescription = "Cerrar legalidad" }) {
                    Box(contentAlignment = Alignment.Center) { Text("✕", fontWeight = FontWeight.Bold, color = Ts.text) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    r.busy != null -> Note(if (r.screen == LegalScreen.CLOSED || r.screen == LegalScreen.SUMMARY) "Comparo tu ruta con el mapa legal del móvil." else "Busco caminos que salgan y vuelvan a tu ruta sin pisar el tramo. Puede tardar medio minuto.")
                    r.error != null -> Note(r.error)
                    r.screen == LegalScreen.SEGMENT && r.seg != null -> SegmentBody(r.seg)
                    r.screen == LegalScreen.ALTS -> AltsBody(r, a.pick)
                    r.screen == LegalScreen.DONE -> DoneBody(r)
                    else -> SummaryBody(r)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val w = Modifier.weight(1f)
                when {
                    r.busy != null -> {}
                    r.error != null -> Go(if (r.needsMap) "Descargar mapa legal" else "Reintentar", w, true, a.retry)
                    r.screen == LegalScreen.SEGMENT -> { Go("Dejarlo así", w, false, a.keep); Go("Buscar alternativa", w, true, a.search) }
                    r.screen == LegalScreen.ALTS -> {
                        Go("Volver", w, false, a.back)
                        if (r.alts.isNullOrEmpty()) Go("Dejarlo así", w, true, a.keep) else Go("Usar la ${'A' + r.alt}", w, true, a.useAlt)
                    }
                    r.screen == LegalScreen.DONE ->
                        if (r.applied) Go("Cerrar", w, true, a.close) else { Go("Deshacer", w, false, a.undo); Go("Usar esta ruta", w, true, a.apply) }
                    r.nextPending() != null -> { Go("Repasar uno a uno", w, false, a.review); Go(if (r.forbidden.size == 1) "Esquivarlo" else "Esquivar todos", w, true, a.avoidAll) }
                    r.forbidden.isNotEmpty() -> { Go("Repasar otra vez", w, false, a.again); Go(if (r.forbidden.size == 1) "Esquivarlo" else "Esquivar todos", w, true, a.avoidAll) }
                    else -> Go("Cerrar", w, true, a.close)
                }
            }
        }
    }
}

@Composable
private fun Go(text: String, modifier: Modifier, primary: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
        color = if (primary) Color(0xFFC2410C) else Ts.card, border = if (primary) null else BorderStroke(1.dp, Ts.muted)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(text, color = if (primary) Color.White else Ts.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, fontSize = 14.sp, lineHeight = 19.sp, color = Ts.text2)

@Composable
private fun SummaryBody(r: LegalReview) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(LegalLevel.OK, LegalLevel.CHECK, LegalLevel.FORBIDDEN, LegalLevel.UNKNOWN).filter { it != LegalLevel.UNKNOWN || r.metres(it) > 0 }.forEach { l ->
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                Column {
                    Box(Modifier.fillMaxWidth().height(5.dp).background(hex(l.color)))
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(km(r.metres(l)), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1)
                        Text(l.label, fontSize = 12.sp, lineHeight = 14.sp, color = Ts.text2)
                    }
                }
            }
        }
    }
    Note("Toca un tramo de color en el mapa para ver el motivo. Es orientativo y manda la señal que haya en el sitio. Solo cubre España.")
}

@Composable
private fun SegmentBody(s: LegalSegment) {
    val v = s.verdict
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = if (s.level == LegalLevel.CHECK) Color(0xFFFFD28A) else hex(s.level.color)) {
        val on = if (s.level == LegalLevel.CHECK) Color(0xFF1C2230) else Color.White
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(s.level.label, color = on, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
            Text("Km ${kmNum(s.fromM)} a ${kmNum(s.toM)} · ${km(s.lengthM)}", color = on, fontSize = 14.sp)
        }
    }
    Text(v.reason, fontSize = 15.sp, lineHeight = 20.sp, color = Ts.text2)
    s.others.forEach { Note("También: $it") }
    listOfNotNull(v.wayType?.let { "Tipo de vía" to it }, v.grade?.let { "Firme" to it }, v.layer?.let { "Zona" to it }, "Fuente" to v.source, v.law?.let { "Norma" to it }).chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (k, value) ->
                Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(k, fontSize = 12.sp, color = Ts.muted)
                        Text(value, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun kmNum(m: Double) = String.format(java.util.Locale.ROOT, "%.1f", m / 1000).replace('.', ',')
private fun extra(m: Double) = if (m >= 0) "+" + km(m) else "−" + km(-m)

private fun summaryOf(alt: LegalAlt): String {
    val bad = alt.metres(LegalLevel.FORBIDDEN); val check = alt.metres(LegalLevel.CHECK) + alt.metres(LegalLevel.UNKNOWN)
    val track = alt.segments.filter { it.verdict.track }.sumOf { it.lengthM } / alt.lengthM.coerceAtLeast(1.0)
    return listOfNotNull(
        km(alt.lengthM), "${(track * 100).toInt().coerceAtMost(100)} % pista",
        if (bad > 0) "${km(bad)} prohibidos" else "sin prohibiciones",
        if (check > 0) "${km(check)} por comprobar" else null,
    ).joinToString(" · ")
}

@Composable
private fun AltsBody(r: LegalReview, pick: (Int) -> Unit) {
    val alts = r.alts.orEmpty()
    if (alts.isEmpty()) { Note("No hay otro camino que salga y vuelva a tu ruta sin pisar este tramo, o el servidor de rutas no ha respondido."); return }
    alts.forEachIndexed { i, alt ->
        val c = hex(LEGAL_ALT_COLORS[i % LEGAL_ALT_COLORS.size])
        val sel = i == r.alt
        Surface(onClick = { pick(i) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(if (sel) 3.dp else 1.dp, if (sel) c else Ts.border)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(22.dp).height(8.dp).background(c, RoundedCornerShape(4.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Alternativa ${'A' + i} · ${extra(alt.extraM)}", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(summaryOf(alt), fontSize = 13.sp, lineHeight = 17.sp, color = Ts.text2)
                }
                if (sel) Text("✓", color = if (Ts.dark) Ts.text else c, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun DoneBody(r: LegalReview) {
    r.items.filter { it.status != LegalStatus.PENDING }.forEach { i ->
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).background(hex(if (i.status == LegalStatus.AVOIDED) LegalLevel.OK.color else LegalLevel.FORBIDDEN.color), CircleShape), contentAlignment = Alignment.Center) {
                    Text("${i.no}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(when { i.status == LegalStatus.AVOIDED -> "Esquivado"; "sin alternativa" in i.note -> "Sin alternativa"; else -> "Mantenido por ti" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(i.note, fontSize = 13.sp, color = Ts.text2)
                }
            }
        }
    }
    val diff = r.route.lengthM - Geo.lengthM(r.original)
    Note("${km(r.route.lengthM)} en total" + when { diff > 20 -> ", ${km(diff)} más que la original."; diff < -20 -> ", ${km(-diff)} menos que la original."; else -> "." })
}

fun legalAltNote(alt: LegalAlt): String = extra(alt.extraM) + if (alt.metres(LegalLevel.FORBIDDEN) > 0) " · ${km(alt.metres(LegalLevel.FORBIDDEN))} prohibidos" else " · sin prohibiciones"
