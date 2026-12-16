package com.trailsync.nativo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Inclinación (grados) y zoom de una vista del mapa (NORTE, RUMBO o 3D). */
data class ViewCfg(val tilt: Double, val zoom: Double)

/** Tramo de zoom dinámico: hasta [upToKmh] km/h se usa [zoom]. El último tramo es abierto ([ViewSettings.OPEN]). */
data class SpeedBand(val upToKmh: Int, val zoom: Double)

/** Ajustes de las vistas del mapa y del zoom por velocidad. Todo puro (sin Android) para poder probarlo. */
object ViewSettings {
    val NAMES = listOf("NORTE", "RUMBO", "3D")
    const val OPEN = 999
    const val MIN_ZOOM = 12.0
    const val MAX_ZOOM = 19.0
    const val MAX_TILT = 60.0
    const val MAX_BANDS = 6
    /** Por debajo de esta velocidad se considera parado y se usa el zoom de la vista. */
    const val STOPPED_KMH = 5.0

    val DEFAULT_VIEWS = listOf(ViewCfg(0.0, 16.0), ViewCfg(0.0, 16.0), ViewCfg(45.0, 16.0))
    val DEFAULT_BANDS = listOf(SpeedBand(25, 16.5), SpeedBand(55, 15.5), SpeedBand(90, 14.5), SpeedBand(OPEN, 13.5))

    fun clampView(v: ViewCfg) = ViewCfg(v.tilt.coerceIn(0.0, MAX_TILT), v.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))

    /** Ordena, quita umbrales repetidos y deja el último tramo abierto. */
    fun normalize(bands: List<SpeedBand>): List<SpeedBand> {
        val closed = bands.filter { it.upToKmh in 1 until OPEN }
            .map { it.copy(zoom = it.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)) }
            .sortedBy { it.upToKmh }.distinctBy { it.upToKmh }
            .take(MAX_BANDS - 1)
        val lastZoom = (bands.lastOrNull { it.upToKmh >= OPEN } ?: bands.lastOrNull())?.zoom ?: DEFAULT_BANDS.last().zoom
        return closed + SpeedBand(OPEN, lastZoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    }

    fun encodeBands(bands: List<SpeedBand>): String =
        normalize(bands).joinToString(";") { "${it.upToKmh}:${String.format(Locale.ROOT, "%.1f", it.zoom)}" }

    fun decodeBands(s: String?): List<SpeedBand> {
        if (s.isNullOrBlank()) return DEFAULT_BANDS
        val parsed = s.split(';').mapNotNull { part ->
            val kv = part.split(':')
            val k = kv.getOrNull(0)?.trim()?.toIntOrNull()
            val z = kv.getOrNull(1)?.trim()?.toDoubleOrNull()
            if (kv.size == 2 && k != null && z != null && !z.isNaN()) SpeedBand(k, z) else null
        }
        return if (parsed.isEmpty()) DEFAULT_BANDS else normalize(parsed)
    }

    fun bandZoom(bands: List<SpeedBand>, kmh: Double): Double =
        (bands.firstOrNull { kmh <= it.upToKmh } ?: bands.last()).zoom

    /** Zoom que toca: el de la vista si estás parado o sin zoom dinámico; si no, el del tramo de velocidad. */
    fun targetZoom(view: ViewCfg, bands: List<SpeedBand>, kmh: Double, dynamic: Boolean): Double =
        if (!dynamic || kmh < STOPPED_KMH) view.zoom else bandZoom(bands, kmh)

    /** Añade un tramo partiendo el último (p. ej. "más de 90" pasa a "hasta 110" + "más de 110"). */
    fun addBand(bands: List<SpeedBand>): List<SpeedBand> {
        val n = normalize(bands)
        if (n.size >= MAX_BANDS) return n
        val prev = n.dropLast(1).lastOrNull()?.upToKmh ?: 0
        val last = n.last()
        val newLimit = (prev + 20).coerceAtMost(OPEN - 1)
        return normalize(n.dropLast(1) + SpeedBand(newLimit, last.zoom) + SpeedBand(OPEN, (last.zoom - 0.5).coerceAtLeast(MIN_ZOOM)))
    }

    /** Límites para el umbral del tramo [i]: entre el anterior + 5 y el siguiente − 5 km/h. */
    fun limitRange(bands: List<SpeedBand>, i: Int): IntRange {
        val lo = (bands.getOrNull(i - 1)?.upToKmh ?: STOPPED_KMH.toInt()) + 5
        val next = bands.getOrNull(i + 1)?.upToKmh ?: OPEN
        val hi = if (next >= OPEN) 250 else next - 5
        return lo..maxOf(lo, hi)
    }

    fun fmtZoom(z: Double) = String.format(Locale.ROOT, "%.1f", z)
}

// ---------------------------------------------------------------------------------------------
// Pantalla "Vistas del mapa": inclinación y zoom de cada vista con simulación + tramos de zoom.
// ---------------------------------------------------------------------------------------------

@Composable
fun ViewSettingsScreen(
    views: List<ViewCfg>,
    bands: List<SpeedBand>,
    dynamicZoom: Boolean,
    startMode: Int,
    onViews: (List<ViewCfg>) -> Unit,
    onBands: (List<SpeedBand>) -> Unit,
    onDynamicZoom: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var mode by remember { mutableIntStateOf(startMode.coerceIn(0, 2)) }
    var simKmh by remember { mutableFloatStateOf(0f) }
    val cfg = views[mode]
    val conf = LocalConfiguration.current
    val landscape = conf.screenWidthDp > conf.screenHeightDp * 1.15
    val shownZoom = ViewSettings.targetZoom(cfg, bands, simKmh.toDouble(), dynamicZoom)
    val sliderColors = SliderDefaults.colors(thumbColor = Ts.orange, activeTrackColor = Ts.orange, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)

    fun setView(v: ViewCfg) = onViews(views.toMutableList().also { it[mode] = ViewSettings.clampView(v) })

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Ts.bg, contentColor = Ts.text) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                // Cabecera
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(onClick = onClose, shape = RoundedCornerShape(50), color = Color.Transparent) {
                        Text("←", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ts.text)
                    }
                    Text("Vistas del mapa", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Ts.text)
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SheetSub("Elige una vista y ajusta su inclinación y su zoom. La ventana muestra cómo quedará el mapa en conducción.")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewSettings.NAMES.forEachIndexed { i, name ->
                            TsChip(name, mode == i, Modifier.weight(1f)) { mode = i }
                        }
                    }

                    // Simulación
                    Box(
                        Modifier.fillMaxWidth().height(if (landscape) 200.dp else 260.dp).clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFFF1EEE6)),
                    ) {
                        ViewPreview(mode, cfg.tilt, shownZoom, landscape, conf.screenWidthDp, Modifier.fillMaxSize())
                        Surface(
                            Modifier.align(Alignment.TopStart).padding(8.dp), shape = RoundedCornerShape(50),
                            color = Color(0xE6FFFFFF), border = BorderStroke(1.dp, Color(0xFFDAD4C6)),
                        ) {
                            Text(
                                "${ViewSettings.NAMES[mode]} · ${cfg.tilt.roundToInt()}° · zoom ${ViewSettings.fmtZoom(shownZoom)}" +
                                    if (simKmh >= ViewSettings.STOPPED_KMH && dynamicZoom) " · ${simKmh.roundToInt()} km/h" else "",
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1C2230),
                            )
                        }
                    }

                    // Inclinación y zoom de la vista
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                        Column(Modifier.padding(14.dp)) {
                            SliderLabel("Inclinación", "${cfg.tilt.roundToInt()}°")
                            Slider(
                                cfg.tilt.toFloat(), { setView(cfg.copy(tilt = it.roundToInt().toDouble())) },
                                valueRange = 0f..ViewSettings.MAX_TILT.toFloat(), colors = sliderColors,
                            )
                            SliderLabel("Zoom", ViewSettings.fmtZoom(cfg.zoom))
                            Slider(
                                cfg.zoom.toFloat(), { setView(cfg.copy(zoom = (it * 2).roundToInt() / 2.0)) },
                                valueRange = ViewSettings.MIN_ZOOM.toFloat()..ViewSettings.MAX_ZOOM.toFloat(), colors = sliderColors,
                            )
                            Text(
                                if (dynamicZoom) "Este zoom se usa parado (menos de ${ViewSettings.STOPPED_KMH.roundToInt()} km/h) y al pulsar Centrar. En marcha manda el zoom por velocidad."
                                else "El zoom por velocidad está apagado: esta vista usa siempre este zoom.",
                                fontSize = 12.sp, color = Ts.muted, lineHeight = 16.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlineAction("↺ Valores de fábrica de ${ViewSettings.NAMES[mode]}", Ts.text2) { setView(ViewSettings.DEFAULT_VIEWS[mode]) }
                        }
                    }

                    // Zoom por velocidad
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel("🔍 Zoom por velocidad", Ts.text2)
                            CheckRow("Zoom dinámico según la velocidad", dynamicZoom) { onDynamicZoom(it) }
                            bands.forEachIndexed { i, b ->
                                BandRow(bands, i, b, enabled = dynamicZoom, onChange = { onBands(ViewSettings.normalize(it)) })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (bands.size < ViewSettings.MAX_BANDS) {
                                    SolidButton("＋ Añadir tramo", Ts.card2, Modifier.weight(1f), textColor = Ts.text, enabled = dynamicZoom) { onBands(ViewSettings.addBand(bands)) }
                                }
                                SolidButton("↺ De fábrica", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { onBands(ViewSettings.DEFAULT_BANDS) }
                            }
                            SliderLabel("Simular velocidad en la ventana", "${simKmh.roundToInt()} km/h")
                            Slider(simKmh, { simKmh = (it / 5f).roundToInt() * 5f }, valueRange = 0f..150f, colors = sliderColors)
                            Text("Mueve la velocidad para ver arriba qué zoom pondrá cada tramo.", fontSize = 12.sp, color = Ts.muted)
                        }
                    }
                    SolidButton("Listo", Ts.orange) { onClose() }
                }
            }
        }
    }
}

@Composable
private fun SliderLabel(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ts.text)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ts.accent)
    }
}

@Composable
private fun BandRow(bands: List<SpeedBand>, i: Int, b: SpeedBand, enabled: Boolean, onChange: (List<SpeedBand>) -> Unit) {
    val last = b.upToKmh >= ViewSettings.OPEN
    val from = bands.getOrNull(i - 1)?.upToKmh ?: ViewSettings.STOPPED_KMH.roundToInt()
    fun replace(nb: SpeedBand) = bands.toMutableList().also { it[i] = nb }
    val alpha = if (enabled) 1f else 0.45f
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Ts.panel.copy(alpha = alpha), border = BorderStroke(1.dp, Ts.border)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (last) "Más de $from km/h" else "De $from a ${b.upToKmh} km/h",
                    Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text.copy(alpha = alpha),
                )
                if (!last && bands.size > 2) {
                    Surface(onClick = { if (enabled) onChange(bands.filterIndexed { j, _ -> j != i }) }, shape = RoundedCornerShape(50), color = Color.Transparent) {
                        Text("🗑", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 16.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!last) {
                    val r = ViewSettings.limitRange(bands, i)
                    Stepper("Hasta", "${b.upToKmh}", enabled,
                        { onChange(replace(b.copy(upToKmh = (b.upToKmh - 5).coerceIn(r)))) },
                        { onChange(replace(b.copy(upToKmh = (b.upToKmh + 5).coerceIn(r)))) }, Modifier.weight(1f))
                }
                Stepper("Zoom", ViewSettings.fmtZoom(b.zoom), enabled,
                    { onChange(replace(b.copy(zoom = (b.zoom - 0.5).coerceAtLeast(ViewSettings.MIN_ZOOM)))) },
                    { onChange(replace(b.copy(zoom = (b.zoom + 0.5).coerceAtMost(ViewSettings.MAX_ZOOM)))) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, enabled: Boolean, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = Ts.muted, modifier = Modifier.padding(end = 4.dp))
        StepBtn("−", enabled, onMinus)
        Text(value, Modifier.width(46.dp), fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ts.text, textAlign = TextAlign.Center)
        StepBtn("+", enabled, onPlus)
    }
}

@Composable
private fun StepBtn(t: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.size(38.dp), shape = RoundedCornerShape(12.dp), color = Ts.card2, border = BorderStroke(1.dp, Ts.border)) {
        Box(contentAlignment = Alignment.Center) { Text(t, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ts.text) }
    }
}

// ---------------------------------------------------------------------------------------------
// Simulación: un pueblo inventado dibujado con la misma cámara que MapLibre
// (distancia de cámara 1,5 × alto, giro según la vista, moto anclada abajo en RUMBO y 3D).
// ---------------------------------------------------------------------------------------------

private const val SIM_HEADING = 35.0   // rumbo de la moto en la simulación (grados desde el norte)
private const val SIM_LAT = 43.0

private class SimWorld {
    val mainRoad = ArrayList<Offset>()
    val crossRoad = ArrayList<Offset>()
    val track = ArrayList<Offset>()
    val river = ArrayList<Offset>()
    val streets = ArrayList<List<Offset>>()
    val blocks = ArrayList<List<Offset>>()

    init {
        val h = Math.toRadians(SIM_HEADING)
        val fwd = Offset(sin(h).toFloat(), cos(h).toFloat())
        val right = Offset(cos(h).toFloat(), -sin(h).toFloat())
        fun along(t: Float, side: Float) = fwd * t + right * side
        var t = -900f
        while (t <= 4000f) {
            val curve = if (t > 500f) ((t - 500f) / 1000f).let { it * it } * 260f else 0f
            mainRoad += along(t, curve); t += 40f
        }
        var s = -2500f
        while (s <= 2500f) { crossRoad += along(380f + s * 0.12f, s); s += 100f }
        var u = 0f
        while (u <= 2200f) { track += along(380f + u * 0.12f + sin(u / 260f) * 90f, -u - 60f + cos(u / 300f) * 70f); u += 50f }
        var e = -3000f
        while (e <= 3000f) { river += Offset(e, -520f + 90f * sin(e / 330f)); e += 60f }
        // Calles en cuadrícula norte-sur / este-oeste y manzanas de casas cerca del cruce
        val step = 140f
        for (k in -9..9) {
            val a = k * step
            streets += listOf(Offset(a, -1300f), Offset(a, 1300f))
            streets += listOf(Offset(-1300f, a), Offset(1300f, a))
        }
        for (i in -8..8) for (j in -8..8) {
            val c = Offset(i * step + step / 2, j * step + step / 2)
            if (c.getDistance() > 1200f) continue
            if (((i * 7 + j * 13) % 5 + 5) % 5 == 0) continue
            val w = 26f + ((i * 3 + j * 5) % 3 + 3) % 3 * 8f
            blocks += listOf(c + Offset(-w, -w), c + Offset(w, -w), c + Offset(w, w), c + Offset(-w, w))
        }
    }
}

private val simWorld by lazy { SimWorld() }

@Composable
fun ViewPreview(mode: Int, tiltDeg: Double, zoom: Double, landscape: Boolean, screenWidthDp: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawSim(mode, tiltDeg, zoom, landscape, screenWidthDp) }
}

private fun DrawScope.drawSim(mode: Int, tiltDeg: Double, zoom: Double, landscape: Boolean, screenWidthDp: Int) {
    val w = size.width; val h = size.height
    val anchored = mode != 0
    val ax = if (!anchored) 0.5f else if (landscape) 0.64f else 0.5f
    val ay = if (!anchored) 0.5f else if (landscape) 0.86f else 0.78f
    val cx = w * ax; val cy = h * ay
    val pitch = Math.toRadians(tiltDeg)
    val sp = sin(pitch).toFloat(); val cp = cos(pitch).toFloat()
    val d = 1.5f * h
    // La ventana representa la pantalla del móvil: metros por dp de MapLibre (teselas de 512) a ese zoom
    val metersPerDp = 40075016.0 * cos(Math.toRadians(SIM_LAT)) / (512.0 * 2.0.pow(zoom))
    val pxPerM = (w / screenWidthDp.coerceAtLeast(200) / metersPerDp).toFloat()
    val hd = Math.toRadians(if (anchored) SIM_HEADING else 0.0)
    val ch = cos(hd).toFloat(); val sh = sin(hd).toFloat()
    val zoomScale = 2.0.pow(zoom - 16.0).toFloat().coerceIn(0.35f, 2.2f)

    fun project(p: Offset): Offset? {
        val x = (p.x * ch - p.y * sh) * pxPerM
        val y = (p.x * sh + p.y * ch) * pxPerM
        val z = y * sp
        if (d + z < 0.08f * d) return null
        val k = d / (d + z)
        return Offset(cx + x * k, cy - y * cp * k)
    }

    // Cielo difuminado por encima del horizonte (como la PWA en 3D)
    if (tiltDeg > 0.5) {
        val horizon = cy - d * cp / sp.coerceAtLeast(0.001f)
        if (horizon > -h) {
            val bottom = (horizon + h * 0.10f).coerceAtLeast(0f)
            drawRect(Brush.verticalGradient(listOf(Color(0xFFC9D8E8), Color(0xFFF1EEE6)), startY = 0f, endY = bottom.coerceAtLeast(1f)))
        }
    }

    fun polyline(pts: List<Offset>, color: Color, width: Float, dashed: Boolean = false, subdivide: Float = 0f) {
        val path = Path(); var pen = false
        fun add(q: Offset) {
            val s = project(q)
            if (s == null) { pen = false; return }
            if (!pen) { path.moveTo(s.x, s.y); pen = true } else path.lineTo(s.x, s.y)
        }
        for (i in pts.indices) {
            if (subdivide > 0f && i > 0) {
                val a = pts[i - 1]; val b = pts[i]
                val n = ((b - a).getDistance() / subdivide).toInt().coerceAtLeast(1)
                for (k in 1..n) add(a + (b - a) * (k / n.toFloat()))
            } else add(pts[i])
        }
        drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(width * 2.2f, width * 1.6f)) else null))
    }

    val u = density
    polyline(simWorld.river, Color(0xFF38A3E8), 5f * u * zoomScale)
    simWorld.streets.forEach { polyline(it, Color(0xFFD9D4CA), 4f * u * zoomScale, subdivide = 60f) }
    simWorld.blocks.forEach { b ->
        val ps = b.map { project(it) }
        if (ps.any { it == null }) return@forEach
        val path = Path().apply { moveTo(ps[0]!!.x, ps[0]!!.y); for (k in 1 until ps.size) lineTo(ps[k]!!.x, ps[k]!!.y); close() }
        drawPath(path, Color(0xFFDCD6CB))
    }
    polyline(simWorld.track, Color(0xFF8B5A2B), 2.5f * u * zoomScale, dashed = true)
    polyline(simWorld.crossRoad, Color(0xFF6B6B6B), 6f * u * zoomScale, subdivide = 60f)
    polyline(simWorld.mainRoad, Color(0xFFB45309), 9f * u * zoomScale)
    polyline(simWorld.mainRoad, Color(0xFFF97316), 6.5f * u * zoomScale)
    polyline(simWorld.mainRoad.let { pts -> pts.subList(pts.size / 6, pts.size) }, Color(0xFF22C55E), 3.2f * u * zoomScale)

    // Moto: flecha naranja (hacia arriba en RUMBO/3D; con el rumbo en NORTE), aplastada por la inclinación
    val arrowRot = if (anchored) 0.0 else SIM_HEADING
    val ar = Math.toRadians(arrowRot); val ca = cos(ar).toFloat(); val sa = sin(ar).toFloat()
    val squash = (0.55f + 0.45f * cp)
    fun arrowPt(x: Float, y: Float) = Offset(cx + (x * ca - y * sa) * u, cy + (x * sa + y * ca) * u * squash)
    val arrow = Path().apply {
        moveTo(arrowPt(0f, -15f).x, arrowPt(0f, -15f).y)
        lineTo(arrowPt(11f, 12f).x, arrowPt(11f, 12f).y)
        lineTo(arrowPt(0f, 6f).x, arrowPt(0f, 6f).y)
        lineTo(arrowPt(-11f, 12f).x, arrowPt(-11f, 12f).y)
        close()
    }
    drawPath(arrow, Color(0xFFF59E0B))
    drawPath(arrow, Color.White, style = Stroke(2.5f * u, join = StrokeJoin.Round))
}
