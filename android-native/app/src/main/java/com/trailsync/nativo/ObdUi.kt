package com.trailsync.nativo

import android.content.Intent
import android.bluetooth.BluetoothAdapter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val RPM_GREEN = Color(0xFF22A45D)
private val RPM_AMBER = Color(0xFFF5A623)
private val RPM_RED = Color(0xFFE5383B)

private fun rpmColor(f: Float) = when { f > 0.8f -> RPM_RED; f > 0.55f -> RPM_AMBER; else -> RPM_GREEN }
private fun rpmText(rpm: Double?) = rpm?.let { String.format(Locale.ROOT, "%.1fk", it / 1000) } ?: "--"

/** Tamaño que ocupa a lo ancho la barra en horizontal, con su etiqueta centrada. */
val RPM_RAIL_WIDTH = 46.dp

/** Barra de revoluciones: se enciende de abajo arriba, de verde a rojo, con el valor a la altura a la que va.
 *  En horizontal es oscura, como el perfil de la ruta; en vertical es clara y lleva el valor a la derecha. */
@Composable
fun RpmRail(horizontal: Boolean, modifier: Modifier = Modifier) {
    val s by ObdManager.state.collectAsStateWithLifecycle()
    val c by ObdManager.config.collectAsStateWithLifecycle()
    val f = ((s.rpm ?: 0.0) / c.maxRpm).toFloat().coerceIn(0f, 1f)
    if (horizontal) {
        Column(modifier.width(RPM_RAIL_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(6.dp), color = Ts.panel.copy(alpha = 0.85f)) {
                Text("RPM", Modifier.padding(horizontal = 4.dp), fontSize = 11.sp, fontWeight = FontWeight.Black, color = Ts.text)
            }
            Spacer(Modifier.height(4.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                RpmTrack(f, 48, Color(0xFF1C2230), Color(0xFF39414F), Modifier.width(17.dp).fillMaxHeight())
                val label = 34.dp
                Surface(Modifier.offset(y = ((maxHeight - label) * (1 - f))).width(RPM_RAIL_WIDTH).height(label), shape = RoundedCornerShape(10.dp),
                    color = Ts.panel, border = BorderStroke(1.dp, Ts.border), shadowElevation = 4.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(rpmText(s.rpm), fontSize = 14.sp, lineHeight = 15.sp, fontWeight = FontWeight.Black, color = if (f > 0.8f) RPM_RED else Ts.text, maxLines = 1)
                        Text("rpm", fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = Ts.muted)
                    }
                }
            }
        }
    } else {
        BoxWithConstraints(modifier) {
            Surface(Modifier.width(22.dp).fillMaxHeight(), shape = RoundedCornerShape(11.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border), shadowElevation = 4.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${c.maxRpm / 1000}k", Modifier.height(18.dp).padding(top = 2.dp), fontSize = 9.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Ts.text2, maxLines = 1)
                    RpmTrack(f, 40, Color.Transparent, Ts.border, Modifier.width(18.dp).weight(1f))
                    Text("0", Modifier.height(18.dp), fontSize = 9.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Ts.text2)
                }
            }
            val track = maxHeight - 36.dp
            Surface(Modifier.offset(x = 26.dp, y = (18.dp + track * (1 - f) - 17.dp).coerceIn(0.dp, (maxHeight - 34.dp).coerceAtLeast(0.dp))),
                shape = RoundedCornerShape(8.dp), color = Ts.panel.copy(alpha = 0.85f)) {
                Column(Modifier.padding(horizontal = 5.dp, vertical = 1.dp)) {
                    Text(rpmText(s.rpm), fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Black, color = if (f > 0.8f) RPM_RED else Ts.text, maxLines = 1)
                    Text("RPM", fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, color = Ts.muted)
                }
            }
        }
    }
}

@Composable
private fun RpmTrack(f: Float, n: Int, back: Color, off: Color, modifier: Modifier) {
    Canvas(modifier) {
        val inner = 3.dp.toPx()
        drawRoundRect(back, cornerRadius = CornerRadius(size.width / 2))
        val step = (size.height - inner * 2) / n
        for (k in 0 until n) {
            val mid = (k + 0.5f) / n
            drawRoundRect(if (mid <= f) rpmColor(mid) else off, Offset(inner, size.height - inner - step * (k + 1) + step * 0.12f),
                Size(size.width - inner * 2, step * 0.76f), CornerRadius(1.5.dp.toPx()))
        }
    }
}

/** Tarjeta de velocidad, igual que la del giro. Si la moto no la da, enseña la del GPS y lo dice. */
@Composable
fun ObdSpeedCard(gpsKmh: Float, width: Dp, modifier: Modifier = Modifier) {
    val s by ObdManager.state.collectAsStateWithLifecycle()
    val bike = remember(s, gpsKmh) { ObdManager.bikeSpeed(gpsKmh) }
    Surface(modifier.width(width), shape = RoundedCornerShape(18.dp), color = Color(0xFF141917), border = BorderStroke(3.dp, Color(0xFFE8A33D)), shadowElevation = 12.dp) {
        Column(Modifier.border(1.dp, Color(0x33E8A33D), RoundedCornerShape(15.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(width * 0.36f), contentAlignment = Alignment.Center) { Ico(R.drawable.ic_tele_speed, width * 0.36f, Color(0xFFE8A33D)) }
            Text("${(bike ?: gpsKmh.toDouble()).roundToInt()}", color = Color.White, fontSize = (width.value * 0.32f).sp, lineHeight = (width.value * 0.34f).sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(if (bike != null) "km/h" else "km/h · GPS", color = Color(0xFFAEB4B1), fontSize = (width.value * 0.12f).sp, lineHeight = (width.value * 0.14f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Filas del panel con los datos elegidos de la moto y, al final, [last] (los km que quedan). */
@Composable
fun ObdCells(last: (@Composable (Modifier) -> Unit)? = null) {
    val s by ObdManager.state.collectAsStateWithLifecycle()
    val c by ObdManager.config.collectAsStateWithLifecycle()
    val cells = c.shown.mapNotNull { ObdPids[it] }.map<ObdPid, @Composable (Modifier) -> Unit> { p -> { m -> ObdCell(p, s.values[p.id], m) } } + listOfNotNull(last)
    cells.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { it(Modifier.weight(1f)) } }
    }
}

@Composable
private fun ObdCell(p: ObdPid, v: Double?, modifier: Modifier) {
    val color = when {
        v == null -> Ts.muted
        p.id == ObdPids.COOLANT && v >= 115 -> Ts.red
        p.id == ObdPids.COOLANT && v >= 105 -> Ts.amber
        p.id == ObdPids.BATTERY && v < 11.8 -> Ts.red
        else -> Ts.text
    }
    Surface(modifier.height(36.dp), shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            when (p.id) {
                ObdPids.BATTERY -> Ico(R.drawable.ic_obd_battery, 16.dp)
                ObdPids.COOLANT -> Ico(R.drawable.ic_obd_temp, 16.dp)
                else -> Text(p.short, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Ts.muted, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Text(v?.let { p.format(it) } ?: "--", color = color, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
        }
    }
}

/** Ajustes › Lector OBD2: activar, buscar y emparejar, elegir los datos y leer los errores de la moto. */
@Composable
fun ObdDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val c by ObdManager.config.collectAsStateWithLifecycle()
    val s by ObdManager.state.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val found = remember { mutableStateMapOf<String, ObdDevice>() }

    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (ObdBluetooth.adapter(ctx)?.isEnabled == true) afterPermission?.invoke() else notice = "Enciende el Bluetooth del móvil para usar el lector."
    }
    fun withBluetooth() {
        when {
            ObdBluetooth.adapter(ctx) == null -> notice = "Este móvil no tiene Bluetooth."
            ObdBluetooth.adapter(ctx)?.isEnabled != true -> enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> afterPermission?.invoke()
        }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ObdBluetooth.hasPermissions(ctx)) withBluetooth() else notice = "Sin el permiso de «Dispositivos cercanos» no se puede usar el lector. Puedes darlo en los ajustes de Android."
    }
    /** Pide el permiso y encender el Bluetooth si hace falta, y después hace [then]. */
    fun ready(then: () -> Unit) {
        notice = null; afterPermission = then
        if (ObdBluetooth.hasPermissions(ctx)) withBluetooth() else askPermission.launch(ObdBluetooth.permissions)
    }
    fun search() = ready { found.clear(); searching = true }

    if (searching) {
        DisposableEffect(Unit) {
            val stop = ObdBluetooth.scan(ctx) { d -> if (found[d.address]?.let { it.bonded && !d.bonded } != true) found[d.address] = d }
            onDispose { stop() }
        }
        LaunchedEffect(Unit) { delay(20_000); searching = false }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🏍️ Lector OBD2 de la moto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CheckRow(if (c.enabled) "Lector ACTIVADO" else "Lector DESACTIVADO", c.enabled) { on ->
                    when {
                        !on -> ObdManager.setEnabled(false)
                        c.demo -> ObdManager.setEnabled(true)
                        c.address == null -> search()
                        else -> ready { ObdManager.setEnabled(true) }
                    }
                }
                val (dot, text) = when (s.phase) {
                    ObdPhase.LIVE -> "🟢" to if (c.demo) "Moto simulada en marcha" else "Conectado con la moto"
                    ObdPhase.CONNECTING -> "🟡" to s.message
                    ObdPhase.NO_VEHICLE -> "🟠" to s.message
                    ObdPhase.ERROR -> "🔴" to "${s.message}. Se vuelve a intentar solo."
                    ObdPhase.OFF -> "⚪" to if (c.address == null) "Todavía no has elegido ningún lector" else "Lector apagado en la app"
                }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("$dot $text", fontWeight = FontWeight.Bold, color = Ts.text)
                        if (!c.demo && c.address != null) Text("${c.name} · ${c.address}", fontSize = 13.sp, color = Ts.muted)
                        if (s.phase == ObdPhase.LIVE) {
                            val now = listOfNotNull(s.rpm?.let { "${it.toInt()} rpm" }, s.speedKmh?.let { "${it.toInt()} km/h" })
                            if (now.isNotEmpty()) Text(now.joinToString(" · "), fontSize = 13.sp, color = Ts.text2)
                        }
                    }
                }
                notice?.let { Text(it, color = Ts.red, fontWeight = FontWeight.Bold) }

                SolidButton(if (searching) "Buscando… (toca para parar)" else "🔍 Buscar y emparejar lector", Ts.blue) { if (searching) searching = false else search() }
                val list = found.values.sortedWith(compareByDescending<ObdDevice> { it.likely }.thenByDescending { it.bonded }.thenBy { it.name })
                list.forEach { d ->
                    MenuCard(if (d.likely) "🔌" else "📶", if (d.likely) Ts.green else Ts.muted, d.name,
                        (if (d.bonded) "Ya emparejado" else "Toca para emparejar") + if (d.le) " · Bluetooth LE" else "") { searching = false; found.clear(); ObdManager.choose(d) }
                }
                if (searching && list.isEmpty()) Text("Enchufa el lector a la moto y da el contacto.", fontSize = 13.sp, color = Ts.muted)
                if (list.isNotEmpty()) Text("Si Android pide un PIN, suele ser 1234 o 0000.", fontSize = 13.sp, color = Ts.muted)

                SectionLabel("Datos en pantalla")
                Text("Las revoluciones y la velocidad salen siempre. Elige hasta ${ObdManager.MAX_SHOWN} más.", fontSize = 13.sp, color = Ts.muted)
                val known = c.supported.isNotEmpty()
                val options = if (known) ObdPids.selectable(c.supported) else ObdPids.selectable(setOf(ObdPids.COOLANT))
                // Uno elegido que esta moto no da se sigue viendo, para poder quitarlo
                (options + c.shown.mapNotNull { ObdPids[it] }.filter { it !in options }).forEach { p ->
                    val v = s.values[p.id]
                    val extra = when { v != null -> " · ${p.format(v)}"; known && p !in options -> " · esta moto no lo da"; else -> "" }
                    CheckRow(p.label + extra, p.id in c.shown) { ObdManager.toggleShown(p.id) }
                }
                if (!known) Text("Al conectar con la moto aparecerán aquí todos los datos que da.", fontSize = 13.sp, color = Ts.muted)

                Text("Tope de la barra de revoluciones: ${c.maxRpm} rpm", fontWeight = FontWeight.Bold, color = Ts.text)
                Slider(c.maxRpm.toFloat(), { ObdManager.setMaxRpm((it / 500).roundToInt() * 500) }, valueRange = 5000f..16_000f, steps = 21)

                SectionLabel("Errores de la moto")
                SolidButton(if (s.faultsBusy) "Leyendo…" else "⚠️ Leer errores", Ts.orange, enabled = s.phase == ObdPhase.LIVE && !s.faultsBusy) { confirmClear = false; ObdManager.readFaults() }
                s.faultsMessage?.let { Text(it, color = Ts.amber, fontWeight = FontWeight.Bold) }
                s.faults?.let { f ->
                    if (f.codes.isEmpty()) Text("✅ La moto no tiene errores de motor guardados.", fontWeight = FontWeight.Bold, color = Ts.green)
                    if (f.milOn == true) Text("Testigo de avería del motor encendido.", fontWeight = FontWeight.Bold, color = Ts.red)
                    f.codes.forEach { e ->
                        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(e.code + if (e.pending) " · pendiente de confirmar" else "", fontWeight = FontWeight.Black, color = if (e.pending) Ts.amber else Ts.red)
                                Text(e.text, fontSize = 14.sp, color = Ts.text)
                            }
                        }
                    }
                    if (f.codes.isNotEmpty() && s.phase == ObdPhase.LIVE) {
                        if (!confirmClear) OutlineAction("Borrar errores", Ts.red) { confirmClear = true }
                        else {
                            Text("Apunta antes los códigos: al borrarlos se pierden y, si la avería sigue, volverán. Hazlo con el motor parado y el contacto dado.", fontSize = 13.sp, color = Ts.text2)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlineAction("Cancelar", Ts.text, Modifier.weight(1f)) { confirmClear = false }
                                OutlineAction("Sí, borrar", Ts.red, Modifier.weight(1f)) { confirmClear = false; ObdManager.clearFaults() }
                            }
                        }
                    }
                }
                Text("Solo se leen los errores del motor. Los del ABS y otros propios de la marca necesitan su herramienta.", fontSize = 13.sp, color = Ts.muted)

                OutlineAction(if (c.demo) "Terminar la simulación" else "Probar sin lector (moto simulada)", Ts.text) { ObdManager.setDemo(!c.demo) }
            }
        },
    )
}
