package com.trailsync.nativo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {},
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = Ts.panel,
            contentColor = Ts.text,
            border = BorderStroke(1.dp, Ts.border),
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        ProvideTextStyle(TextStyle(fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text)) { title() }
                    }
                    Surface(onClick = onDismissRequest, shape = CircleShape, color = Ts.card2, border = BorderStroke(1.dp, Ts.border), modifier = Modifier.size(40.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("✕", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ts.text) }
                    }
                }
                Spacer(Modifier.size(12.dp))
                Box(Modifier.weight(1f, fill = false)) { text() }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    dismissButton(); confirmButton()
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
