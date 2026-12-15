package com.trailsync.nativo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Paleta de la PWA (variables --ts-* de index.html): tema crema por defecto y tema oscuro. */
object Ts {
    var dark by mutableStateOf(false)

    val bg get() = if (dark) Color(0xFF161B26) else Color(0xFFF5F2EB)
    val panel get() = if (dark) Color(0xFF0F172A) else Color(0xFFFFFCF6)
    val card get() = if (dark) Color(0xFF1E293B) else Color(0xFFFFFFFF)
    val card2 get() = if (dark) Color(0xFF252E42) else Color(0xFFECE7DB)
    val input get() = if (dark) Color(0xFF131824) else Color(0xFFFFFFFF)
    val border get() = if (dark) Color(0xFF334155) else Color(0xFFDAD4C6)
    val text get() = if (dark) Color(0xFFF8FAFC) else Color(0xFF1C2230)
    val text2 get() = if (dark) Color(0xFFCBD5E1) else Color(0xFF3F4654)
    val muted get() = if (dark) Color(0xFF94A3B8) else Color(0xFF6B7080)
    val sky get() = if (dark) Color(0xFF38BDF8) else Color(0xFF0369A1)
    val green get() = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val amber get() = if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val accent get() = if (dark) Color(0xFFFB923C) else Color(0xFFC2410C)
    val red get() = if (dark) Color(0xFFF87171) else Color(0xFFB91C1C)
    val purple get() = if (dark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)

    // Colores fijos de los botones de la PWA
    val orange = Color(0xFFF97316)
    val blue = Color(0xFF0284C7)
    val emerald = Color(0xFF10B981)
    val ringSky = Color(0xFF38BDF8)
    val ringPurple = Color(0xFF7C3AED)
    val ringRed = Color(0xFFEF4444)
    val ringOrange = Color(0xFFF97316)
    val pink = Color(0xFFF472B6)

    fun scheme(): ColorScheme = if (dark) darkColorScheme(
        primary = orange, onPrimary = Color.White, secondary = blue, onSecondary = Color.White,
        secondaryContainer = card2, onSecondaryContainer = text, background = bg, surface = card, onSurface = text,
        surfaceVariant = card2, onSurfaceVariant = text2, outline = border, error = red,
    ) else lightColorScheme(
        primary = orange, onPrimary = Color.White, secondary = blue, onSecondary = Color.White,
        secondaryContainer = card2, onSecondaryContainer = text, background = bg, surface = card, onSurface = text,
        surfaceVariant = card2, onSurfaceVariant = text2, outline = border, error = red,
    )
}

@Composable
fun TrailSyncTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Ts.scheme(),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

/**
 * Sustituye al AlertDialog de Material en toda la app: tarjeta crema redondeada,
 * título grande en negrita y botón redondo de cierre, como los modales de la PWA.
 * Con [sheet] sale desde abajo con el asa, como los paneles "sheet-mode" de la PWA.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: @Composable () -> Unit = {},
    sheet: Boolean = false,
    borderColor: Color? = null,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = if (sheet) Alignment.BottomCenter else Alignment.Center) {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = if (sheet) 0.dp else 16.dp, vertical = if (sheet) 0.dp else 24.dp),
                shape = if (sheet) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(28.dp),
                color = Ts.panel,
                contentColor = Ts.text,
                border = BorderStroke(if (borderColor != null) 2.dp else 1.dp, borderColor ?: Ts.border),
                shadowElevation = 12.dp,
            ) {
                Column(Modifier.padding(start = 22.dp, end = 18.dp, top = if (sheet) 8.dp else 18.dp, bottom = 12.dp).let { if (sheet) it.navigationBarsPadding() else it }) {
                    if (sheet) Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(40.dp).height(5.dp).background(Ts.muted.copy(alpha = 0.6f), RoundedCornerShape(3.dp)).clickable { onDismissRequest() })
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.weight(1f).padding(top = 6.dp)) {
                            ProvideTextStyle(TextStyle(fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text, lineHeight = 27.sp)) { title() }
                        }
                        Surface(onClick = onDismissRequest, shape = CircleShape, color = Ts.card2, border = BorderStroke(1.dp, Ts.border), modifier = Modifier.size(42.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("✕", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ts.text) }
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    Box(Modifier.weight(1f, fill = false)) {
                        ProvideTextStyle(TextStyle(fontSize = 15.sp, color = Ts.text2, lineHeight = 21.sp)) { text() }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        dismissButton(); confirmButton()
                    }
                }
            }
        }
    }
}

/** Subtítulo gris de los paneles (.ts-sheet-sub). */
@Composable
fun SheetSub(text: String) {
    Text(text, fontSize = 14.sp, color = Ts.muted, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 10.dp))
}

/** Icono vectorial o PNG copiado de la PWA. [tint] solo para los iconos de un color (currentColor). */
@Composable
fun Ico(res: Int, size: Dp = 22.dp, tint: Color? = null, modifier: Modifier = Modifier) {
    Image(painterResource(res), null, modifier.size(size), colorFilter = tint?.let { ColorFilter.tint(it) })
}

/** Chip redondeado: naranja cuando está elegido (chips de km y de tipo de ruta). */
@Composable
fun TsChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50),
        color = if (selected) Ts.orange else Ts.card,
        border = BorderStroke(1.dp, if (selected) Ts.orange else Ts.border),
    ) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else Ts.text2, maxLines = 1)
    }
}

/** Botón blanco con borde y texto de color (opciones de "Pedir parada", "Durante 2 horas"…). */
@Composable
fun OutlineAction(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(50),
        color = Ts.card, border = BorderStroke(1.5.dp, Ts.text2.copy(alpha = 0.6f)),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Tarjeta de perfil de ruta con la insignia de la PWA. */
@Composable
fun ProfileCard(badge: Int, name: String, sub: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(18.dp),
        color = if (selected) Color(0xFFE0F2FE) else Ts.card,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Color(0xFF38BDF8) else Ts.border),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(badge), name, Modifier.size(70.dp))
            Spacer(Modifier.size(4.dp))
            Text(name, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = if (selected) Color(0xFF1C2230) else Ts.text, textAlign = TextAlign.Center, maxLines = 1)
            Text(sub, fontSize = 11.sp, color = if (selected) Color(0xFF3F4654) else Ts.muted, textAlign = TextAlign.Center, lineHeight = 13.sp)
        }
    }
}

/** Etiqueta de sección con fondo de color (🛣️ CARRETERA (ASFALTO)). */
@Composable
fun SectionBadge(text: String, fg: Color, bg: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg, border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)), modifier = Modifier.padding(vertical = 8.dp)) {
        Text(text.uppercase(), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = fg, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 0.8.sp)
    }
}

/** Opción con círculo de radio, título, etiquetas y descripción (capas del mapa, familia). */
@Composable
fun RadioOption(title: String, desc: String?, selected: Boolean, tags: List<Pair<String, Color>> = emptyList(), onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 2.dp).size(24.dp).border(2.dp, if (selected) Color(0xFFDC2626) else Ts.muted, CircleShape).padding(5.dp)
                .background(if (selected) Color(0xFFDC2626) else Color.Transparent, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ts.text, modifier = Modifier.weight(1f, fill = false))
                tags.forEach { (t, c) ->
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(6.dp), color = c.copy(alpha = 0.15f), border = BorderStroke(1.dp, c.copy(alpha = 0.5f))) {
                        Text(t, Modifier.padding(horizontal = 6.dp, vertical = 1.dp), color = c, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            desc?.let { Text(it, fontSize = 13.sp, color = Ts.muted, lineHeight = 17.sp) }
        }
    }
}

/** Casilla con fondo naranja claro (selector de POIs). */
@Composable
fun CheckTile(text: String, checked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(12.dp),
        color = if (checked) Color(0xFFFFEDD5).copy(alpha = if (Ts.dark) 0.15f else 1f) else Ts.card,
        border = BorderStroke(1.dp, if (checked) Ts.orange.copy(alpha = 0.6f) else Ts.border),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CheckMark(checked)
            Spacer(Modifier.width(8.dp))
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ts.text, lineHeight = 15.sp)
        }
    }
}

@Composable
fun CheckMark(checked: Boolean) {
    Box(
        Modifier.size(20.dp).background(if (checked) Ts.orange else Ts.card, RoundedCornerShape(5.dp))
            .border(1.5.dp, if (checked) Ts.orange else Ts.muted, RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) { if (checked) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black) }
}

/** Fila de ajuste con casilla azul, como los checkbox de Ajustes de la PWA. */
@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).background(if (checked) Color(0xFF1A73E8) else Ts.card, RoundedCornerShape(4.dp))
                .border(1.5.dp, if (checked) Color(0xFF1A73E8) else Ts.muted, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black) }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 16.sp, color = Ts.text, lineHeight = 21.sp)
    }
}

/** Casilla de la telemetría (KILOMETRAJE 0.00 km). */
@Composable
fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Ts.muted, lineHeight = 12.sp)
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = color, maxLines = 1)
        }
    }
}

/** Los 5 colores de línea de ruta de la PWA. */
val ROUTE_COLORS = listOf("VERDE" to "#22C55E", "ROSA" to "#FF0A9C", "CIAN" to "#00E5FF", "NARANJA" to "#FF5A00", "AMARILLO" to "#FFE600")

@Composable
fun RouteColorPicker(selected: String, onPick: (String) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🎨 COLOR DE LÍNEA DE RUTA", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2)
                Text(ROUTE_COLORS.firstOrNull { it.second.equals(selected, true) }?.first ?: "", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Ts.green)
            }
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ROUTE_COLORS.forEach { (_, hex) ->
                    val c = Color(android.graphics.Color.parseColor(hex))
                    val sel = hex.equals(selected, true)
                    Box(
                        Modifier.size(40.dp).background(c, CircleShape).border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                            .clickable { onPick(hex) }
                    )
                }
            }
        }
    }
}

/** Tarjeta blanca con borde suave, como .lobby-card. */
@Composable
fun TsCard(modifier: Modifier = Modifier, highlight: Color? = null, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = if (highlight != null) Ts.panel else Ts.card,
        contentColor = Ts.text,
        border = BorderStroke(if (highlight != null) 1.5.dp else 1.dp, highlight ?: Ts.border),
        shadowElevation = 3.dp,
    ) { Column(Modifier.padding(20.dp)) { content() } }
}

@Composable
fun SectionLabel(text: String, color: Color = Ts.muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = color, letterSpacing = 0.6.sp)
}

/** Botón ancho de color sólido, como .solid-btn / .primary-cta. */
@Composable
fun SolidButton(text: String, color: Color, modifier: Modifier = Modifier, textColor: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(20.dp),
        color = if (enabled) color else color.copy(alpha = 0.45f),
        shadowElevation = if (enabled) 3.dp else 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(text, color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Botón redondo flotante con aro de color (centrar, STOP, menú, pantalla completa). */
@Composable
fun RingButton(ring: Color, modifier: Modifier = Modifier, filled: Boolean = false, size: Dp = 60.dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CircleShape,
        color = if (filled) ring else Ts.panel,
        border = BorderStroke(3.dp, ring),
        shadowElevation = 6.dp,
    ) { Box(contentAlignment = Alignment.Center) { content() } }
}

/** Botón redondo de la columna derecha (DÍA, BLOQ, POIs): icono y etiqueta corta. */
@Composable
fun SideButton(icon: String, label: String, modifier: Modifier = Modifier, active: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(58.dp),
        shape = CircleShape,
        color = if (active) Ts.amber.copy(alpha = 0.25f) else Ts.panel,
        border = BorderStroke(1.dp, Ts.border),
        shadowElevation = 6.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(icon, fontSize = 18.sp)
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2, maxLines = 1)
        }
    }
}

/** Icono de la barra superior. */
@Composable
fun TopIcon(icon: String, color: Color = Ts.text, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(44.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(icon, fontSize = 22.sp, color = color, fontWeight = FontWeight.Bold) }
    }
}

/** Una celda de la barra de telemetría inferior. */
@Composable
fun TeleCell(icon: String, iconColor: Color, value: String, unit: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(icon, fontSize = 18.sp, color = iconColor, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Column {
            Text(value, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text, maxLines = 1)
            Text(unit.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Ts.muted, maxLines = 1)
        }
    }
}

/** Entrada del menú principal: icono en cuadrado de color, título y subtítulo. */
@Composable
fun MenuCard(icon: String, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Ts.card,
        border = BorderStroke(1.dp, Ts.border),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = tint.copy(alpha = 0.16f), modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) { Text(icon, fontSize = 22.sp) }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ts.text)
                Text(subtitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ts.muted)
            }
        }
    }
}

/** Chip de la portada (Offline · MAPAS). */
@Composable
fun FeatureChip(title: String, sub: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Ts.text, maxLines = 1)
            Text(sub.uppercase(), fontWeight = FontWeight.Bold, fontSize = 10.sp, color = Ts.muted, letterSpacing = 1.sp, maxLines = 1)
        }
    }
}

/** Píldora con texto (código de grupo en la cabecera, versión). */
@Composable
fun Pill(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(0.dp),
    ) {
        Surface(shape = RoundedCornerShape(50), color = bg) {
            Text(text, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = fg, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
        }
    }
}
