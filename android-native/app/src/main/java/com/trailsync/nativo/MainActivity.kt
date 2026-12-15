package com.trailsync.nativo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class MainActivity : ComponentActivity() {

    private lateinit var mapView: MapView
    private var map: MapLibreMap? = null
    private var style: Style? = null

    private val baseLayer = mutableStateOf(BaseLayer.VECTOR)
    private val following = mutableStateOf(true)
    private val keepScreenOn = mutableStateOf(true)
    private val loadedGpx = mutableStateOf<GpxData?>(null)
    private val savedRoutes = mutableStateOf<List<File>>(emptyList())
    private val showRoutes = mutableStateOf(false)
    private val showLayers = mutableStateOf(false)
    private val pendingSaveName = mutableStateOf<String?>(null)
    private var lastRecorded: List<TrackPoint> = emptyList()

    private val routesDir by lazy { File(filesDir, "rutas").apply { mkdirs() } }

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.ACCESS_FINE_LOCATION] == true || res[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            onLocationPermission()
        } else {
            toast(getString(R.string.need_location))
        }
    }

    private val openGpx = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importGpx(it) }
    }

    private val exportGpx = registerForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        val pts = lastRecorded
        if (uri != null && pts.isNotEmpty()) {
            lifecycleScope.launch(Dispatchers.IO) {
                contentResolver.openOutputStream(uri)?.use { it.write(Gpx.write(displayName(uri) ?: "TrailSync", pts).toByteArray()) }
                withContext(Dispatchers.Main) { toast(getString(R.string.exported)) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        TrackRepository.init(this)
        MapLibre.getInstance(this)
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isAttributionEnabled = true
            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                .target(LatLng(40.4168, -3.7038)).zoom(5.0).build()
            loadStyle()
        }
        applyKeepScreenOn()
        refreshRoutes()
        handleIncoming(intent)

        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFFEA580C), secondary = Color(0xFF16A34A))) {
                Screen()
            }
        }

        lifecycleScope.launch {
            TrackRepository.state.collectLatest { s ->
                s.location?.let { loc ->
                    map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.forceLocationUpdate(loc)
                }
                updateTrackLine(s.points)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    // ---------- Permisos y GPS ----------

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun requestPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        askLocation.launch(perms.toTypedArray())
    }

    private fun onLocationPermission() {
        TrackingService.start(this)
        style?.let { enableLocationComponent(it) }
    }

    override fun onStart() {
        super.onStart()
        mapView.onStart()
        if (hasLocationPermission()) onLocationPermission() else requestPermissions()
    }

    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }

    override fun onStop() {
        mapView.onStop()
        // Si no se está grabando, el GPS se apaga al salir de la app para no gastar batería
        if (!TrackRepository.state.value.recording) TrackingService.stop(this)
        super.onStop()
    }

    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() { mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState) }

    private fun applyKeepScreenOn() {
        if (keepScreenOn.value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- Mapa ----------

    private fun loadStyle() {
        val m = map ?: return
        val layer = baseLayer.value
        val builder = layer.styleUrl()?.let { Style.Builder().fromUri(it) } ?: Style.Builder().fromJson(layer.styleJson()!!)
        m.setStyle(builder) { st ->
            style = st
            st.addSource(GeoJsonSource(SRC_GPX))
            st.addLayer(
                LineLayer(LAYER_GPX, SRC_GPX).withProperties(
                    PropertyFactory.lineColor(AColor.parseColor("#2563EB")),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineOpacity(0.85f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            st.addSource(GeoJsonSource(SRC_TRACK))
            st.addLayer(
                LineLayer(LAYER_TRACK, SRC_TRACK).withProperties(
                    PropertyFactory.lineColor(AColor.parseColor("#EA580C")),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            loadedGpx.value?.let { showGpxOnMap(it, fit = false) }
            updateTrackLine(TrackRepository.state.value.points)
            if (hasLocationPermission()) enableLocationComponent(st)
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableLocationComponent(st: Style) {
        val m = map ?: return
        val lc = m.locationComponent
        if (!lc.isLocationComponentActivated) {
            lc.activateLocationComponent(
                LocationComponentActivationOptions.builder(this, st).useDefaultLocationEngine(false).build()
            )
            lc.addOnCameraTrackingChangedListener(object : OnCameraTrackingChangedListener {
                override fun onCameraTrackingDismissed() { following.value = false }
                override fun onCameraTrackingChanged(currentMode: Int) { following.value = currentMode != CameraMode.NONE }
            })
        }
        lc.isLocationComponentEnabled = true
        lc.renderMode = RenderMode.GPS
        if (following.value) lc.cameraMode = CameraMode.TRACKING_GPS
        TrackRepository.state.value.location?.let { lc.forceLocationUpdate(it) }
    }

    private fun recenter() {
        val lc = map?.locationComponent ?: return
        if (!lc.isLocationComponentActivated) return
        following.value = true
        lc.cameraMode = CameraMode.TRACKING_GPS
        lc.zoomWhileTracking(16.0)
    }

    private fun lineFeature(points: List<TrackPoint>): FeatureCollection =
        if (points.size < 2) FeatureCollection.fromFeatures(emptyList())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })))

    private fun updateTrackLine(points: List<TrackPoint>) {
        style?.getSourceAs<GeoJsonSource>(SRC_TRACK)?.setGeoJson(lineFeature(points))
    }

    private fun showGpxOnMap(gpx: GpxData, fit: Boolean) {
        val st = style ?: return
        val features = gpx.segments.filter { it.size >= 2 }.map { seg ->
            Feature.fromGeometry(LineString.fromLngLats(seg.map { Point.fromLngLat(it.lon, it.lat) }))
        }
        st.getSourceAs<GeoJsonSource>(SRC_GPX)?.setGeoJson(FeatureCollection.fromFeatures(features))
        val all = gpx.allPoints
        if (fit && all.size >= 2) {
            following.value = false
            map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.cameraMode = CameraMode.NONE
            val bounds = LatLngBounds.Builder().includes(all.map { LatLng(it.lat, it.lon) }).build()
            map?.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80), 800)
        }
    }

    // ---------- GPX ----------

    private fun handleIncoming(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> streamUri(intent)
            else -> null
        }
        if (uri != null) {
            importGpx(uri)
            intent?.action = Intent.ACTION_MAIN
        }
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    private fun importGpx(uri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("no se pudo leer")
                    require(Gpx.looksLikeGpx(text)) { "no es un GPX" }
                    val gpx = Gpx.parse(text)
                    require(gpx.allPoints.size >= 2) { "el GPX no tiene puntos" }
                    // Copia en las rutas guardadas de la app
                    val name = (displayName(uri) ?: gpx.name ?: "ruta").removeSuffix(".gpx").removeSuffix(".GPX")
                    File(routesDir, safeFileName(name) + ".gpx").writeText(text)
                    gpx.copy(name = gpx.name ?: name)
                }
            }
            result.onSuccess { gpx ->
                loadedGpx.value = gpx
                showGpxOnMap(gpx, fit = true)
                refreshRoutes()
                toast(getString(R.string.gpx_loaded, gpx.name ?: "", Geo.formatDistance(Geo.lengthM(gpx.allPoints))))
            }.onFailure { toast(getString(R.string.gpx_error, it.message ?: "")) }
        }
    }

    private fun loadSavedRoute(f: File) {
        lifecycleScope.launch {
            val gpx = withContext(Dispatchers.IO) { runCatching { Gpx.parse(f.readText()) }.getOrNull() }
            if (gpx == null) { toast(getString(R.string.gpx_error, f.name)); return@launch }
            loadedGpx.value = gpx.copy(name = gpx.name ?: f.nameWithoutExtension)
            showGpxOnMap(gpx, fit = true)
        }
    }

    private fun refreshRoutes() {
        savedRoutes.value = routesDir.listFiles { f -> f.extension.equals("gpx", true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    private fun toggleRecording() {
        if (TrackRepository.state.value.recording) {
            val pts = TrackRepository.stopRecording()
            TrackingService.start(this) // actualiza la notificación
            if (pts.size >= 2) {
                lastRecorded = pts
                pendingSaveName.value = "Ruta " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date(pts.first().time ?: System.currentTimeMillis()))
            } else {
                TrackRepository.clearTrack()
                toast(getString(R.string.track_too_short))
            }
        } else {
            if (!hasLocationPermission()) { requestPermissions(); return }
            TrackRepository.startRecording()
            TrackingService.start(this)
            recenter()
        }
    }

    private fun saveRecorded(name: String) {
        val pts = lastRecorded
        val file = File(routesDir, safeFileName(name) + ".gpx")
        lifecycleScope.launch(Dispatchers.IO) {
            file.writeText(Gpx.write(name, pts))
            withContext(Dispatchers.Main) {
                refreshRoutes()
                TrackRepository.clearTrack()
                toast(getString(R.string.saved_as, file.name))
            }
        }
    }

    private fun shareFile(f: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/gpx+xml")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, f.name))
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null } ?: uri.lastPathSegment

    private fun safeFileName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]+"), "_").trim().take(80).ifEmpty { "ruta" }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---------- Interfaz ----------

    @Composable
    private fun Screen() {
        val s by TrackRepository.state.collectAsStateWithLifecycle()
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) { delay(1000); now = System.currentTimeMillis() }
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

            Column(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End,
            ) {
                MapButton("Capas") { showLayers.value = true }
                MapButton("Rutas") { refreshRoutes(); showRoutes.value = true }
                MapButton(if (keepScreenOn.value) "Pantalla: sí" else "Pantalla: no") {
                    keepScreenOn.value = !keepScreenOn.value; applyKeepScreenOn()
                }
                if (!following.value) MapButton("Centrar") { recenter() }
            }

            Surface(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(10.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xF2F5F2EB),
                shadowElevation = 6.dp,
            ) {
                Column(Modifier.padding(12.dp)) {
                    val speedKmh = (s.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Stat("km/h", speedKmh.toInt().toString(), big = true)
                        Stat("Distancia", Geo.formatDistance(s.distanceM))
                        Stat("Tiempo", s.startedAt?.let { Geo.formatDuration(now - it) } ?: "0:00:00")
                        Stat("Altitud", s.location?.takeIf { it.hasAltitude() }?.altitude?.let { "${it.toInt()} m" } ?: "—")
                        Stat("Subida", "${s.elevationGainM.toInt()} m")
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { toggleRecording() },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = if (s.recording) Color(0xFFDC2626) else Color(0xFFEA580C)),
                        ) { Text(if (s.recording) "Parar grabación" else "Grabar ruta") }
                        FilledTonalButton(onClick = { openGpx.launch(arrayOf("*/*")) }) { Text("Abrir GPX") }
                    }
                    loadedGpx.value?.let { g ->
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${g.name ?: "Ruta"} · ${Geo.formatDistance(Geo.lengthM(g.allPoints))}",
                                Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFF1E3A8A),
                            )
                            TextButton(onClick = {
                                loadedGpx.value = null
                                style?.getSourceAs<GeoJsonSource>(SRC_GPX)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                            }) { Text("Quitar") }
                        }
                    }
                }
            }
        }

        if (showLayers.value) {
            AlertDialog(
                onDismissRequest = { showLayers.value = false },
                title = { Text("Capa del mapa") },
                text = {
                    Column {
                        BaseLayer.entries.forEach { l ->
                            Text(
                                (if (l == baseLayer.value) "● " else "○ ") + l.label,
                                Modifier.fillMaxWidth().clickable {
                                    baseLayer.value = l; showLayers.value = false; loadStyle()
                                }.padding(vertical = 12.dp),
                                fontSize = 17.sp,
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showLayers.value = false }) { Text("Cerrar") } },
            )
        }

        if (showRoutes.value) {
            AlertDialog(
                onDismissRequest = { showRoutes.value = false },
                title = { Text("Rutas guardadas") },
                text = {
                    if (savedRoutes.value.isEmpty()) Text("Todavía no hay rutas. Graba una o abre un GPX.")
                    else LazyColumn {
                        items(savedRoutes.value, key = { it.absolutePath }) { f ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    f.nameWithoutExtension,
                                    Modifier.weight(1f).clickable { showRoutes.value = false; loadSavedRoute(f) }.padding(vertical = 8.dp),
                                )
                                TextButton(onClick = { shareFile(f) }) { Text("Compartir") }
                                TextButton(onClick = { f.delete(); refreshRoutes() }) { Text("Borrar", color = Color(0xFFDC2626)) }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showRoutes.value = false }) { Text("Cerrar") } },
            )
        }

        pendingSaveName.value?.let { initial ->
            var name by remember(initial) { mutableStateOf(initial) }
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Guardar la ruta grabada") },
                text = {
                    Column {
                        Text("${Geo.formatDistance(Geo.lengthM(lastRecorded))} grabados.")
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true)
                    }
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = { exportGpx.launch(safeFileName(name) + ".gpx") }) { Text("Exportar") }
                        TextButton(onClick = { pendingSaveName.value = null; saveRecorded(name) }) { Text("Guardar") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingSaveName.value = null; TrackRepository.clearTrack() }) { Text("Descartar", color = Color(0xFFDC2626)) }
                },
            )
        }
    }

    @Composable
    private fun MapButton(label: String, onClick: () -> Unit) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF2F5F2EB),
            shadowElevation = 4.dp,
        ) {
            Text(label, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontWeight = FontWeight.SemiBold, color = Color(0xFF1F2937))
        }
    }

    @Composable
    private fun Stat(label: String, value: String, big: Boolean = false) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(if (big) 72.dp else 64.dp)) {
            Text(value, fontSize = if (big) 30.sp else 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.Center)
            Text(label, fontSize = 11.sp, color = Color(0xFF6B7280))
        }
    }

    companion object {
        private const val SRC_TRACK = "ts-track"
        private const val LAYER_TRACK = "ts-track-line"
        private const val SRC_GPX = "ts-gpx"
        private const val LAYER_GPX = "ts-gpx-line"
    }
}
