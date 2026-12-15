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
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.Switch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateListOf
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
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

data class NavInfo(val turn: Turn?, val toTurnM: Double?, val remainingM: Double, val offRoute: Boolean)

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

    // ---- Navegación ----
    private val stops = mutableStateListOf<Pair<Double, Double>>()
    private val profile = mutableStateOf(RouteProfile.TRAIL_EASY)
    private val loopKm = mutableStateOf(100)
    private val showNav = mutableStateOf(false)
    private val navBusy = mutableStateOf<String?>(null)
    private val nav = mutableStateOf<NavRoute?>(null)
    private val navTitle = mutableStateOf("")
    private val navColor = mutableStateOf("#F97316")
    private val navInfo = mutableStateOf<NavInfo?>(null)
    private val voiceOn = mutableStateOf(true)
    private var navStops: List<Pair<Double, Double>> = emptyList() // paradas pendientes, para recalcular
    private var lastSegment: Int? = null
    private var offRouteCount = 0
    private var rerouting = false
    private val announced = HashSet<String>()
    private val showGroup = mutableStateOf(false)
    private val showOffline = mutableStateOf(false)
    private val offlineFile = mutableStateOf<File?>(null)
    private val offlineStatus = mutableStateOf<String?>(null)
    private val zones = mutableStateOf<List<SavedZone>>(emptyList())
    private val pmtiles = mutableStateOf<List<File>>(emptyList())
    @Volatile private var cancelDownload = false
    private val prefs by lazy { getSharedPreferences("ajustes", MODE_PRIVATE) }
    private val zoneAlerts = mutableStateOf(true)
    private val showMore = mutableStateOf(false)
    private val showSummary = mutableStateOf(false)
    private val summary = mutableStateOf<RouteStats?>(null)
    private val summaryTitle = mutableStateOf("")
    private val showPois = mutableStateOf(false)
    private val activePois = mutableStateOf(PoiCategory.entries.toSet())
    private val rainLock = mutableStateOf(false)
    private val showSettings = mutableStateOf(false)
    private val darkPanels = mutableStateOf(false)
    private val showLobby = mutableStateOf(true)
    private val showMenu = mutableStateOf(false)
    private val poiOriginalFilters = HashMap<String, Expression?>()
    private var lastZoneCheck: Pair<Double, Double>? = null
    private var lastZoneCheckTs = 0L
    private var zoneCheckRunning = false
    private var lastZoneAlert = ""
    private var lastZoneAlertTs = 0L
    private val pendingInvite = mutableStateOf<Pair<String, String>?>(null)
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val routesDir by lazy { File(filesDir, "rutas").apply { mkdirs() } }

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.ACCESS_FINE_LOCATION] == true || res[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            onLocationPermission()
        } else {
            toast(getString(R.string.need_location))
        }
    }

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) VoiceChat.setMode(pendingVoiceMode) else toast("Sin permiso de micrófono no puedes hablar por el intercomunicador")
    }
    private var pendingVoiceMode = VoiceMode.OPEN

    private fun startVoice(mode: VoiceMode) {
        if (mode == VoiceMode.OPEN && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingVoiceMode = mode; askMic.launch(android.Manifest.permission.RECORD_AUDIO)
        } else VoiceChat.setMode(mode)
    }

    private val openPmtiles = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        offlineStatus.value = "Copiando el mapa…"
        lifecycleScope.launch(Dispatchers.IO) {
            val r = runCatching {
                val name = (displayName(uri) ?: "mapa.pmtiles").replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".pmtiles")) it else "$it.pmtiles" }
                val dest = File(OfflineMaps.pmtilesDir(this@MainActivity), name)
                contentResolver.openInputStream(uri)!!.use { i -> dest.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                dest
            }
            withContext(Dispatchers.Main) {
                r.onSuccess { offlineStatus.value = "Mapa importado: ${it.name}"; refreshOffline() }
                    .onFailure { offlineStatus.value = "No se pudo importar: ${it.message}" }
            }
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
        GroupManager.init(this)
        VoiceChat.init(this)
        if (GroupManager.state.value.code != null) showLobby.value = false
        MapLibre.getInstance(this)
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isAttributionEnabled = true
            m.addOnMapLongClickListener { p ->
                stops += p.latitude to p.longitude
                updateStopsLayer()
                toast(getString(R.string.stop_added, stops.size))
                true
            }
            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                .target(LatLng(40.4168, -3.7038)).zoom(5.0).build()
            loadStyle()
        }
        keepScreenOn.value = prefs.getBoolean("pantalla", true)
        voiceOn.value = prefs.getBoolean("voz", true)
        zoneAlerts.value = prefs.getBoolean("zonas", true)
        darkPanels.value = prefs.getBoolean("oscuro", false)
        Ts.dark = darkPanels.value
        activePois.value = prefs.getStringSet("pois", null)?.mapNotNull { n -> PoiCategory.entries.firstOrNull { it.name == n } }?.toSet()
            ?: PoiCategory.entries.toSet()
        AppLog.log("app", "Inicio TrailSync Nativa ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")
        applyKeepScreenOn()
        refreshRoutes()
        refreshOffline()
        lifecycleScope.launch(Dispatchers.IO) { BaseLayer.VECTOR.styleUrl()?.let { OfflineMaps.cacheVectorStyle(this@MainActivity, it) } }
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("es", "ES")
                ttsReady = true
            }
        }
        handleIncoming(intent)

        setContent {
            TrailSyncTheme { Screen() }
        }

        lifecycleScope.launch {
            TrackRepository.state.collectLatest { s ->
                s.location?.let { loc ->
                    map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.forceLocationUpdate(loc)
                }
                updateTrackLine(s.points)
                s.location?.let { onNavLocation(it); GroupManager.onLocation(it); checkZone(it, s.recording) }
            }
        }
        lifecycleScope.launch {
            GroupManager.events.collect { e ->
                toast(e.text)
                if (e.speak) speakAlert(e.text)
            }
        }
        lifecycleScope.launch {
            GroupManager.state.collectLatest { g -> updateGroupLayers(g) }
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
    override fun onDestroy() {
        tts?.shutdown()
        mapView.onDestroy()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState) }

    private fun applyKeepScreenOn() {
        if (keepScreenOn.value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- Mapa ----------

    private fun loadStyle() {
        val off = offlineFile.value
        if (off != null) {
            lifecycleScope.launch {
                val json = withContext(Dispatchers.IO) {
                    runCatching { OfflineMaps.pmtilesStyleJson(this@MainActivity, off, BaseLayer.VECTOR.styleUrl()!!) }
                }
                json.onSuccess { applyStyle(Style.Builder().fromJson(it)) }.onFailure {
                    toast("No se pudo montar el mapa offline: ${it.message}. Abre el mapa una vez con conexión.")
                    offlineFile.value = null
                    loadStyle()
                }
            }
            return
        }
        val layer = baseLayer.value
        applyStyle(layer.styleUrl()?.let { Style.Builder().fromUri(it) } ?: Style.Builder().fromJson(layer.styleJson()!!))
    }

    private fun applyStyle(builder: Style.Builder) {
        val m = map ?: return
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
            st.addSource(GeoJsonSource(SRC_ROUTE))
            st.addLayer(
                LineLayer(LAYER_ROUTE_CASE, SRC_ROUTE).withProperties(
                    PropertyFactory.lineColor(AColor.WHITE),
                    PropertyFactory.lineWidth(9f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            st.addLayer(
                LineLayer(LAYER_ROUTE, SRC_ROUTE).withProperties(
                    PropertyFactory.lineColor(AColor.parseColor(navColor.value)),
                    PropertyFactory.lineWidth(6f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            st.addSource(GeoJsonSource(SRC_STOPS))
            st.addLayer(
                CircleLayer(LAYER_STOPS, SRC_STOPS).withProperties(
                    PropertyFactory.circleRadius(8f),
                    PropertyFactory.circleColor(AColor.parseColor("#1D4ED8")),
                    PropertyFactory.circleStrokeColor(AColor.WHITE),
                    PropertyFactory.circleStrokeWidth(3f),
                )
            )
            st.addSource(GeoJsonSource(SRC_GROUP_ROUTE))
            st.addLayer(
                LineLayer(LAYER_GROUP_ROUTE, SRC_GROUP_ROUTE).withProperties(
                    PropertyFactory.lineColor(Expression.get("color")),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineOpacity(0.8f),
                    PropertyFactory.lineDasharray(arrayOf(2f, 1f)),
                )
            )
            st.addSource(GeoJsonSource(SRC_GROUP))
            st.addLayer(
                CircleLayer(LAYER_GROUP, SRC_GROUP).withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor(Expression.get("color")),
                    PropertyFactory.circleStrokeColor(AColor.WHITE),
                    PropertyFactory.circleStrokeWidth(3f),
                )
            )
            st.addLayer(
                SymbolLayer(LAYER_GROUP_LABEL, SRC_GROUP).withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.4f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(AColor.parseColor("#111827")),
                    PropertyFactory.textHaloColor(AColor.WHITE),
                    PropertyFactory.textHaloWidth(2f),
                    PropertyFactory.textAllowOverlap(true),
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
            nav.value?.let { showRouteLine(it.points) }
            updateStopsLayer()
            updateGroupLayers(GroupManager.state.value)
            poiOriginalFilters.clear()
            applyPoiFilter()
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

    // ---------- Mapas offline ----------

    private fun refreshOffline() {
        pmtiles.value = OfflineMaps.pmtilesFiles(this)
        OfflineMaps.listZones(this) { zones.value = it }
    }

    private val offlineListener = object : OfflineMaps.Listener {
        override fun onProgress(done: Long, required: Long) {
            runOnUiThread { offlineStatus.value = "Guardando mapa: ${if (required > 0) done * 100 / required else 0} %" }
        }
        override fun onFinished() = runOnUiThread { offlineStatus.value = "Mapa guardado. Ya puedes usarlo sin conexión."; refreshOffline() }
        override fun onFailed(message: String) = runOnUiThread { offlineStatus.value = "Error al guardar el mapa: $message"; refreshOffline() }
    }

    private fun activeRoutePoints(): Pair<List<TrackPoint>, String>? =
        nav.value?.let { it.points to navTitle.value }
            ?: loadedGpx.value?.let { it.allPoints to (it.name ?: "Ruta GPX") }
            ?: GroupManager.state.value.route?.let { it.points to it.title }

    private fun saveRouteOffline() {
        val (pts, title) = activeRoutePoints() ?: run { offlineStatus.value = "Carga o calcula una ruta primero."; return }
        offlineStatus.value = "Calculando el tamaño…"
        lifecycleScope.launch {
            val err = withContext(Dispatchers.Default) { OfflineMaps.routeMaxZoom(pts) }
            if (err == null) { offlineStatus.value = "La ruta es demasiado larga para guardarla entera. Guarda tramos con «Zona que ves»."; return@launch }
            OfflineMaps.saveRoute(this@MainActivity, BaseLayer.VECTOR.styleUrl()!!, pts, title, offlineListener)?.let { offlineStatus.value = it }
        }
    }

    private fun saveVisibleOffline() {
        val m = map ?: return
        val bounds = m.projection.visibleRegion.latLngBounds
        val name = "Zona " + SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(Date())
        OfflineMaps.saveBounds(this, BaseLayer.VECTOR.styleUrl()!!, bounds, m.cameraPosition.zoom, name, offlineListener)?.let { offlineStatus.value = it }
    }

    private fun downloadPmtiles(url: String) {
        cancelDownload = false
        offlineStatus.value = "Descargando…"
        lifecycleScope.launch(Dispatchers.IO) {
            val r = runCatching {
                OfflineMaps.downloadPmtiles(this@MainActivity, url.trim(), { done, total ->
                    runOnUiThread {
                        offlineStatus.value = "Descargando: ${done / 1_048_576} MB" + if (total > 0) " de ${total / 1_048_576} MB" else ""
                    }
                }, { cancelDownload })
            }
            withContext(Dispatchers.Main) {
                r.onSuccess { offlineStatus.value = "Mapa descargado: ${it.name}"; refreshOffline() }
                    .onFailure { offlineStatus.value = "Descarga detenida: ${it.message}. Vuelve a pulsar para continuar." }
            }
        }
    }

    // ---------- POIs, resumen y ajustes ----------

    private fun applyPoiFilter() {
        val st = style ?: return
        val (allowed, other) = PoiCategory.allowed(activePois.value)
        val sub = Expression.get("subclass")
        val show = if (other) Expression.any(
            Expression.`in`(sub, Expression.literal(allowed.toTypedArray<Any>())),
            Expression.not(Expression.`in`(sub, Expression.literal(PoiCategory.claimed.toTypedArray<Any>()))),
        ) else Expression.`in`(sub, Expression.literal(allowed.ifEmpty { listOf("__ninguno__") }.toTypedArray<Any>()))
        for (layer in st.layers) {
            val sl = layer as? SymbolLayer ?: continue
            if (sl.sourceLayer != "poi") continue
            runCatching {
                val original = poiOriginalFilters.getOrPut(sl.id) { sl.filter }
                sl.setFilter(if (original != null) Expression.all(original, show) else show)
            }.onFailure { AppLog.log("pois", "Filtro no aplicado en ${sl.id}: ${it.message}") }
        }
    }

    private fun openSummary() {
        val (pts, title) = activeRoutePoints() ?: run { toast("Carga o calcula una ruta primero"); return }
        summaryTitle.value = title
        summary.value = null
        showSummary.value = true
        lifecycleScope.launch {
            summary.value = withContext(Dispatchers.IO) { RouteSummary.build(pts) }
        }
    }

    private fun shareLog() {
        val f = File(cacheDir, "trailsync-registro.txt")
        f.writeText("TrailSync Nativa ${BuildConfig.VERSION_NAME}\n" + AppLog.dump())
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    private fun savePrefs() {
        prefs.edit().putBoolean("pantalla", keepScreenOn.value).putBoolean("voz", voiceOn.value).putBoolean("zonas", zoneAlerts.value)
            .putBoolean("oscuro", darkPanels.value).putStringSet("pois", activePois.value.map { it.name }.toSet()).apply()
    }

    // ---------- Zonas prohibidas ----------

    /** Como en la PWA: solo mientras se graba, cada 120 m o 20 s, y sin repetir el mismo aviso en 45 s. */
    private fun checkZone(loc: android.location.Location, recording: Boolean) {
        if (!zoneAlerts.value || !recording || zoneCheckRunning) return
        val now = System.currentTimeMillis()
        val moved = lastZoneCheck?.let { Geo.distanceM(it.first, it.second, loc.latitude, loc.longitude) } ?: Double.MAX_VALUE
        if (moved < 120 && now - lastZoneCheckTs < 20_000) return
        lastZoneCheck = loc.latitude to loc.longitude
        lastZoneCheckTs = now
        zoneCheckRunning = true
        lifecycleScope.launch {
            val v = runCatching { Zones.check(loc.latitude, loc.longitude) }.getOrNull()
            zoneCheckRunning = false
            if (v == null || v.level == ZoneLevel.GREEN) return@launch
            val key = "${v.level}|${v.reason}"
            if (key == lastZoneAlert && System.currentTimeMillis() - lastZoneAlertTs < 45_000) return@launch
            lastZoneAlert = key
            lastZoneAlertTs = System.currentTimeMillis()
            if (v.level == ZoneLevel.RED) {
                toast("Zona prohibida o restringida: ${v.reason}")
                speakAlert("Atención, zona restringida: ${v.reason}")
                GroupManager.sendZoneAlert(v.reason)
            } else {
                toast("Precaución: ${v.reason}")
                speakAlert("Precaución, ${v.reason}")
            }
        }
    }

    // ---------- Grupo ----------

    private fun updateGroupLayers(g: GroupState) {
        val st = style ?: return
        val now = System.currentTimeMillis()
        val features = g.peers.values.map { p ->
            val stale = now - p.lastSeen > 120_000
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
                addStringProperty("label", if (p.speedKmh > 2) "${p.nick} · ${p.speedKmh} km/h" else p.nick)
                addStringProperty("color", when { p.sos -> "#DC2626"; stale -> "#9CA3AF"; else -> "#7C3AED" })
            }
        } + g.waypoints.map { w ->
            Feature.fromGeometry(Point.fromLngLat(w.lon, w.lat)).apply {
                addStringProperty("label", "${w.label} (${w.author})")
                addStringProperty("color", "#F59E0B")
            }
        }
        st.getSourceAs<GeoJsonSource>(SRC_GROUP)?.setGeoJson(FeatureCollection.fromFeatures(features))
        val route = g.route
        val rf = if (route == null) FeatureCollection.fromFeatures(emptyList())
        else FeatureCollection.fromFeature(
            Feature.fromGeometry(LineString.fromLngLats(route.points.map { Point.fromLngLat(it.lon, it.lat) }))
                .apply { addStringProperty("color", route.color) }
        )
        st.getSourceAs<GeoJsonSource>(SRC_GROUP_ROUTE)?.setGeoJson(rf)
    }

    /** Avisos del grupo: voz aunque la guía por voz de la ruta esté apagada, y vibración. */
    private fun speakAlert(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "ts-g-" + System.nanoTime())
        runCatching {
            @Suppress("DEPRECATION")
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
        }
    }

    private fun shareText(text: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    private fun fitGroup() {
        val g = GroupManager.state.value
        val pts = g.peers.values.map { LatLng(it.lat, it.lon) } + listOfNotNull(currentPos()?.let { LatLng(it.first, it.second) })
        if (pts.size < 2) return
        following.value = false
        map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.cameraMode = CameraMode.NONE
        map?.animateCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(pts).build(), 120), 800)
    }

    // ---------- Navegación ----------

    private fun showRouteLine(points: List<TrackPoint>) {
        val st = style ?: return
        st.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(lineFeature(points))
        st.getLayerAs<LineLayer>(LAYER_ROUTE)?.setProperties(PropertyFactory.lineColor(AColor.parseColor(navColor.value)))
    }

    private fun updateStopsLayer() {
        val features = stops.map { (lat, lon) -> Feature.fromGeometry(Point.fromLngLat(lon, lat)) }
        style?.getSourceAs<GeoJsonSource>(SRC_STOPS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun currentPos(): Pair<Double, Double>? =
        TrackRepository.state.value.location?.let { it.latitude to it.longitude }

    private fun mapCenter(): Pair<Double, Double>? = map?.cameraPosition?.target?.let { it.latitude to it.longitude }

    /** Calcula con BRouter la ruta desde tu posición pasando por las paradas marcadas. */
    private fun computeRouteToStops() {
        val from = currentPos() ?: run { toast(getString(R.string.no_gps_yet)); return }
        if (stops.isEmpty()) { toast(getString(R.string.no_stops)); return }
        val prof = profile.value
        val pending = stops.toList()
        navBusy.value = getString(R.string.calculating)
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Brouter.route(listOf(from) + pending, prof) } }
            navBusy.value = null
            r.onSuccess { res ->
                showNav.value = false
                startNavigation(res.points, "${prof.label} · ${Geo.formatDistance(res.lengthM)}", prof.color, pending, fit = true)
            }.onFailure { toast(getString(R.string.route_error, it.message ?: "")) }
        }
    }

    private fun computeLoop() {
        val from = currentPos() ?: mapCenter() ?: return
        val prof = profile.value
        val km = loopKm.value
        navBusy.value = getString(R.string.calculating_loop, km)
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                Brouter.loop(from.first, from.second, km, prof, Math.random() * 360) { i ->
                    runOnUiThread { navBusy.value = getString(R.string.calculating_loop_try, km, i) }
                }
            }
            navBusy.value = null
            if (res == null || res.points.size < 2) { toast(getString(R.string.loop_error)); return@launch }
            showNav.value = false
            startNavigation(res.points, "Circular ${Geo.formatDistance(res.lengthM)} · ${prof.label}", prof.color, emptyList(), fit = true)
            // Se guarda como ruta para poder repetirla o compartirla
            val name = "Circular ${km} km " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date())
            withContext(Dispatchers.IO) { File(routesDir, safeFileName(name) + ".gpx").writeText(Gpx.write(name, res.points)) }
            refreshRoutes()
        }
    }

    private fun startNavigation(points: List<TrackPoint>, title: String, color: String, pendingStops: List<Pair<Double, Double>>, fit: Boolean) {
        val route = NavRoute(points)
        nav.value = route
        navTitle.value = title
        navColor.value = color
        navStops = pendingStops
        lastSegment = null
        offRouteCount = 0
        announced.clear()
        showRouteLine(points)
        if (fit && points.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lon) }).build()
            map?.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 100), 800)
            following.value = false
        }
        speak(getString(R.string.nav_started, Geo.formatDistance(route.lengthM)))
        TrackRepository.state.value.location?.let { onNavLocation(it) }
    }

    private fun stopNavigation() {
        nav.value = null
        navInfo.value = null
        navStops = emptyList()
        style?.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    }

    private fun onNavLocation(loc: android.location.Location) {
        val route = nav.value ?: return
        val prog = route.project(loc.latitude, loc.longitude, lastSegment)
        lastSegment = prog.segment
        val remaining = (route.lengthM - prog.alongM).coerceAtLeast(0.0)
        val turn = route.nextTurn(prog.alongM)
        val toTurn = turn?.let { (it.atM - prog.alongM).coerceAtLeast(0.0) }

        // Paradas ya alcanzadas (para recalcular solo hacia las que faltan)
        if (navStops.isNotEmpty() && Geo.distanceM(loc.latitude, loc.longitude, navStops[0].first, navStops[0].second) < 60) {
            navStops = navStops.drop(1)
        }

        val off = prog.offRouteM > OFF_ROUTE_M && (!loc.hasAccuracy() || loc.accuracy < 40f)
        offRouteCount = if (off) offRouteCount + 1 else 0
        navInfo.value = NavInfo(turn, toTurn, remaining, offRouteCount >= 3)

        if (remaining < 30) {
            speak(getString(R.string.arrived))
            toast(getString(R.string.arrived))
            stopNavigation()
            return
        }
        if (offRouteCount == 3) {
            speakOnce("off-${prog.segment / 50}", getString(R.string.off_route))
            if (navStops.isNotEmpty()) reroute(loc)
        }
        if (turn != null && toTurn != null && offRouteCount < 3) {
            val speedKmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
            val far = if (speedKmh > 70) 1000.0 else 400.0
            val near = if (speedKmh > 70) 300.0 else 120.0
            val stage = when {
                toTurn <= 35 -> "now"
                toTurn <= near -> "near"
                toTurn <= far -> "far"
                else -> null
            }
            if (stage != null) {
                val text = if (turn.kind == TurnKind.ARRIVE) "${NavRoute.spokenDistance(toTurn)}, ${turn.text}"
                else "${NavRoute.spokenDistance(toTurn)}, ${turn.text}"
                speakOnce("${turn.index}-$stage", text)
            }
        }
    }

    private fun reroute(loc: android.location.Location) {
        if (rerouting) return
        rerouting = true
        val pending = navStops
        val prof = profile.value
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Brouter.route(listOf(loc.latitude to loc.longitude) + pending, prof) } }
            rerouting = false
            r.onSuccess { res ->
                if (nav.value != null) {
                    startNavigation(res.points, navTitle.value, navColor.value, pending, fit = false)
                    speak(getString(R.string.rerouted))
                }
            }
        }
    }

    private fun speakOnce(key: String, text: String) {
        if (announced.add(key)) speak(text)
    }

    private fun speak(text: String) {
        if (!voiceOn.value || !ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ts-" + System.nanoTime())
    }

    // ---------- GPX ----------

    private fun handleIncoming(intent: Intent?) {
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data != null && (data.scheme == "https" || data.scheme == "http")) {
            GroupManager.parseInvite(data.toString())?.let { (code, name) ->
                pendingInvite.value = code to name
                showGroup.value = true
                showLobby.value = false
            }
            intent?.action = Intent.ACTION_MAIN
            return
        }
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
        val gs by GroupManager.state.collectAsStateWithLifecycle()
        Box(Modifier.fillMaxSize().background(Ts.bg)) {
            Column(Modifier.fillMaxSize()) {
                // ---- Barra superior, como el header de la PWA ----
                Surface(color = Ts.bg, contentColor = Ts.text, shadowElevation = 1.dp) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TopIcon("←") { showLobby.value = true }
                        Spacer(Modifier.width(4.dp))
                        if (gs.code != null) {
                            Pill("#${gs.code}", Ts.accent, Ts.card2, Modifier.clickable { showGroup.value = true })
                        } else {
                            Text("TRAILSYNC", fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 2.sp, color = Ts.text)
                        }
                        Spacer(Modifier.weight(1f))
                        TopIcon("👥", Ts.pink) { showGroup.value = true }
                        TopIcon(if (voiceOn.value) "🔊" else "🔇") { voiceOn.value = !voiceOn.value; savePrefs() }
                        TopIcon("⚙", Ts.text) { showSettings.value = true }
                        TopIcon("◈", Ts.text) { showLayers.value = true }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

                    navInfo.value?.let { info -> NavBanner(info, Modifier.align(Alignment.TopCenter).padding(top = 10.dp, start = 84.dp, end = 84.dp)) }
                    GroupAlerts(Modifier.align(Alignment.Center).padding(24.dp))

                    // Arriba a la izquierda: grabar
                    RingButton(if (s.recording) Ts.ringRed else Ts.ringSky, Modifier.align(Alignment.TopStart).padding(12.dp), onClick = { toggleRecording() }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (s.recording) "■" else "●", color = Ts.ringRed, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            Text("REC", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2)
                        }
                    }

                    // Columna derecha: norte, día/noche, bloqueo, POIs
                    Column(
                        Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            onClick = { map?.resetNorth() },
                            shape = CircleShape, color = Color(0xFFBAE6FD), shadowElevation = 6.dp, modifier = Modifier.size(58.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text("➤", fontSize = 18.sp, color = Color(0xFF0369A1), modifier = Modifier.padding(bottom = 1.dp))
                                Text("NORTE", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0369A1))
                            }
                        }
                        SideButton(if (darkPanels.value) "🌙" else "☀️", if (darkPanels.value) "NOCHE" else "DÍA") {
                            darkPanels.value = !darkPanels.value; Ts.dark = darkPanels.value; savePrefs()
                        }
                        SideButton("🔒", "BLOQ") { rainLock.value = true }
                        SideButton("📍", "POIs") { showPois.value = true }
                    }

                    // Abajo: tira de información de ruta, botones y telemetría
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                RingButton(Ts.ringPurple, onClick = { recenter() }) {
                                    Text("◎", fontSize = 26.sp, color = Ts.ringPurple, fontWeight = FontWeight.Black)
                                }
                                if (gs.code != null) RingButton(Ts.ringRed, onClick = {
                                    if (gs.stopIsMine) GroupManager.clearStop(true) else { GroupManager.requestStop(); speakAlert(getString(R.string.stop_requested)) }
                                }) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFDC2626)) {
                                        Text(if (gs.stopIsMine) "✕" else "STOP", Modifier.padding(horizontal = 5.dp, vertical = 3.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(shape = RoundedCornerShape(22.dp), color = Ts.panel, contentColor = Ts.text, shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border)) {
                                Column(Modifier.width(60.dp)) {
                                    Text("+", Modifier.fillMaxWidth().clickable { map?.animateCamera(CameraUpdateFactory.zoomIn()) }.padding(vertical = 10.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Ts.text)
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ts.border))
                                    Text("−", Modifier.fillMaxWidth().clickable { map?.animateCamera(CameraUpdateFactory.zoomOut()) }.padding(vertical = 10.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Ts.text)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        InfoStrip(gs)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RingButton(Ts.ringOrange, filled = showMenu.value, onClick = { showMenu.value = !showMenu.value }) {
                                Text("≡", fontSize = 30.sp, fontWeight = FontWeight.Black, color = if (showMenu.value) Color.White else Ts.text)
                            }
                            Spacer(Modifier.width(10.dp))
                            Surface(
                                Modifier.weight(1f).height(62.dp), shape = RoundedCornerShape(31.dp), color = Ts.panel, contentColor = Ts.text,
                                shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border),
                            ) {
                                val speedKmh = (s.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f
                                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TeleCell("◔", Ts.green, speedKmh.toInt().toString(), "km/h", Modifier.weight(1f))
                                    Box(Modifier.width(1.dp).height(34.dp).background(Ts.border))
                                    TeleCell("⛰", Ts.sky, s.location?.takeIf { it.hasAltitude() }?.altitude?.let { "${it.toInt()}m" } ?: "--m", "+${s.elevationGainM.toInt()}m", Modifier.weight(1f))
                                    Box(Modifier.width(1.dp).height(34.dp).background(Ts.border))
                                    TeleCell("◷", Ts.purple, String.format(Locale.ROOT, "%.1f km", s.distanceM / 1000.0), s.startedAt?.let { Geo.formatDuration(now - it) } ?: "00:00", Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (showMenu.value) {
                        Box(Modifier.fillMaxSize().background(Color(0x22000000)).clickable { showMenu.value = false })
                        Surface(
                            Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 60.dp, bottom = 86.dp).width(320.dp),
                            shape = RoundedCornerShape(28.dp), color = Ts.panel, contentColor = Ts.text,
                            border = BorderStroke(1.dp, Ts.border), shadowElevation = 12.dp,
                        ) {
                            Column(Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                fun go(a: () -> Unit) { showMenu.value = false; a() }
                                MenuCard("👥", Ts.sky, "Grupo", "QR e invitación por WhatsApp") { go { showGroup.value = true } }
                                MenuCard("🧭", Ts.accent, "Navegar", "Destino o ida y vuelta") { go { showNav.value = true } }
                                MenuCard("⭐", Ts.amber, "Track y GPX", "Guardados e importar") { go { refreshRoutes(); showRoutes.value = true } }
                                MenuCard("🗺️", Ts.green, "Descarga de mapas", "Zonas sin conexión") { go { refreshOffline(); showOffline.value = true } }
                                MenuCard("⛰️", Ts.purple, "Resumen de ruta", "Perfil de altura y subidas") { go { openSummary() } }
                                MenuCard("📄", Ts.muted, "Log de funcionamiento", "Enviar por WhatsApp o archivo") { go { shareLog() } }
                            }
                        }
                    }
                }
            }
            if (rainLock.value) RainLock(s)
            if (showLobby.value) Lobby(gs)
        }

        if (showNav.value) NavDialog()
        if (showGroup.value) GroupDialog()
        if (showOffline.value) OfflineDialog()
        if (showMore.value) MoreDialog()
        if (showSummary.value) SummaryDialog()
        if (showPois.value) PoiDialog()
        if (showSettings.value) SettingsDialog()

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
                                    baseLayer.value = l; offlineFile.value = null; showLayers.value = false; loadStyle()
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
                title = { Text("Track y GPX") },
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
                confirmButton = {
                    Button(onClick = { showRoutes.value = false; openGpx.launch(arrayOf("*/*")) }) { Text("Importar GPX") }
                },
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

    /** Tira con la ruta activa, la ruta del grupo, las paradas y el GPX cargado, sobre la telemetría. */
    @Composable
    private fun InfoStrip(gs: GroupState) {
        val rows = mutableListOf<@Composable () -> Unit>()
        if (nav.value != null) rows += {
            StripRow("🧭 " + navTitle.value, Ts.accent) {
                TextButton(onClick = { stopNavigation() }) { Text("Terminar", color = Ts.red, fontWeight = FontWeight.Bold) }
            }
        }
        gs.route?.let { r -> rows += {
            StripRow("👥 Ruta del grupo: ${r.title}", Ts.purple) {
                TextButton(onClick = { startNavigation(r.points, r.title, r.color, emptyList(), fit = false); recenter() }) { Text("Seguir", fontWeight = FontWeight.Bold) }
                TextButton(onClick = { GroupManager.clearRoute() }) { Text("Ocultar", color = Ts.muted) }
            }
        } }
        if (stops.isNotEmpty() && nav.value == null) rows += {
            StripRow("📍 ${stops.size} parada(s) marcadas", Ts.sky) {
                TextButton(onClick = { showNav.value = true }) { Text("Calcular", fontWeight = FontWeight.Bold) }
                TextButton(onClick = { stops.clear(); updateStopsLayer() }) { Text("Borrar", color = Ts.muted) }
            }
        }
        loadedGpx.value?.let { g -> rows += {
            StripRow("⭐ ${g.name ?: "Ruta"} · ${Geo.formatDistance(Geo.lengthM(g.allPoints))}", Ts.sky) {
                TextButton(onClick = { startNavigation(g.allPoints, g.name ?: "Ruta GPX", "#2563EB", emptyList(), fit = false); recenter() }) { Text("Seguir", fontWeight = FontWeight.Bold) }
                TextButton(onClick = {
                    loadedGpx.value = null
                    style?.getSourceAs<GeoJsonSource>(SRC_GPX)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                }) { Text("Quitar", color = Ts.muted) }
            }
        } }
        if (rows.isEmpty()) return
        Surface(
            Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(22.dp), color = Ts.panel, contentColor = Ts.text,
            border = BorderStroke(1.dp, Ts.border), shadowElevation = 6.dp,
        ) { Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) { rows.forEach { it() } } }
    }

    @Composable
    private fun StripRow(label: String, color: Color, actions: @Composable () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
            actions()
        }
    }

    /** Portada, igual que el lobby de la PWA: nombre, crear grupo, unirse o ir al mapa. */
    @Composable
    private fun Lobby(gs: GroupState) {
        var nick by remember { mutableStateOf(GroupManager.savedNick()) }
        var code by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        Box(Modifier.fillMaxSize().background(Ts.bg).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
        }) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🧭", fontSize = 22.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("TRAILSYNC", fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 3.sp, color = Ts.text)
                    Spacer(Modifier.width(10.dp))
                    Pill("v${BuildConfig.VERSION_NAME}", Ts.green, Ts.green.copy(alpha = 0.15f))
                }
                Text(
                    buildAnnotatedString {
                        append("Tu ruta, ")
                        withStyle(SpanStyle(color = Ts.accent, fontStyle = FontStyle.Italic)) { append("sin cobertura") }
                        append(".")
                    },
                    fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, color = Ts.text, letterSpacing = (-1).sp,
                )
                Text(
                    buildAnnotatedString {
                        append("Mapas topográficos offline, rutas ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("BRouter") }
                        append(", tracks GPX, telemetría y grupo en vivo con tus compañeros de ruta.")
                    },
                    fontSize = 17.sp, lineHeight = 24.sp, color = Ts.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeatureChip("Offline", "Mapas", Modifier.weight(1f))
                    FeatureChip("GPX", "Tracks", Modifier.weight(1f))
                    FeatureChip("BRouter", "Rutas", Modifier.weight(1f))
                    FeatureChip("En vivo", "Grupo", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("Elige tu nombre", "Crea o únete a un grupo", "Carga tu GPX y rueda").forEachIndexed { i, t ->
                        Column(Modifier.weight(1f)) {
                            Text("PASO 0${i + 1}", color = Ts.accent, fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 1.5.sp)
                            Text(t, color = Ts.muted, fontSize = 13.sp)
                        }
                    }
                }
                TsCard(highlight = Ts.ringSky) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("🏍️ Tu nombre o indicativo", Ts.sky, Modifier.weight(1f))
                        Text("Guardado en dispositivo", fontSize = 12.sp, color = Ts.muted, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(nick, { nick = it.take(40) }, Modifier.fillMaxWidth(), placeholder = { Text("Escribe tu nombre o indicativo") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                }
                if (gs.code != null) {
                    TsCard {
                        SectionLabel("Grupo activo", Ts.green)
                        Spacer(Modifier.height(10.dp))
                        SolidButton("Volver al grupo #${gs.code}", Ts.emerald) { showLobby.value = false }
                    }
                } else {
                    TsCard {
                        SectionLabel("Crear grupo en vivo", Ts.accent)
                        Spacer(Modifier.height(10.dp))
                        SolidButton("🚀 Crear nuevo grupo en vivo", Ts.orange) {
                            if (nick.isBlank()) error = "Escribe tu nombre" else {
                                GroupManager.create("", nick.trim()); error = null; showLobby.value = false
                            }
                        }
                    }
                    TsCard {
                        SectionLabel("Unirse a un grupo")
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                code, { code = it }, Modifier.weight(1f), placeholder = { Text("EJ. BS482X", letterSpacing = 2.sp) },
                                singleLine = true, shape = RoundedCornerShape(16.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            SolidButton("Unirse", Ts.blue, Modifier.width(110.dp)) {
                                val inv = GroupManager.parseInvite(code)
                                when {
                                    nick.isBlank() -> error = "Escribe tu nombre"
                                    inv == null -> error = "El código no es válido"
                                    else -> { GroupManager.join(inv.first, inv.second, nick.trim()); error = null; showLobby.value = false }
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = Ts.red, fontWeight = FontWeight.Bold) }
                SolidButton("🗺️ Ir al mapa sin grupo", Ts.card2, textColor = Ts.text) {
                    if (nick.isNotBlank()) GroupManager.setNick(nick.trim())
                    showLobby.value = false
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SolidButton(if (Ts.dark) "🌓 Tema claro" else "🌓 Tema oscuro", Ts.card, Modifier.weight(1f), textColor = Ts.text) {
                        darkPanels.value = !darkPanels.value; Ts.dark = darkPanels.value; savePrefs()
                    }
                    SolidButton("⚙ Ajustes", Ts.card, Modifier.weight(1f), textColor = Ts.text) { showSettings.value = true }
                }
            }
        }
    }

    @Composable
    private fun MoreDialog() {
        AlertDialog(
            onDismissRequest = { showMore.value = false },
            title = { Text("Más") },
            text = {
                Column {
                    listOf<Pair<String, () -> Unit>>(
                        "Resumen de la ruta (perfil de altura)" to { openSummary() },
                        "Puntos de interés del mapa" to { showPois.value = true },
                        "Bloqueo para lluvia" to { rainLock.value = true },
                        "Ajustes" to { showSettings.value = true },
                        "Enviar registro de diagnóstico" to { shareLog() },
                    ).forEach { (label, action) ->
                        Text(label, Modifier.fillMaxWidth().clickable { showMore.value = false; action() }.padding(vertical = 12.dp), fontSize = 16.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMore.value = false }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun SummaryDialog() {
        AlertDialog(
            onDismissRequest = { showSummary.value = false },
            title = { Text(summaryTitle.value) },
            text = {
                val st = summary.value
                if (st == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(12.dp)); Text("Calculando…") }
                } else Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${Geo.formatDistance(st.distanceKm * 1000)} · +${st.ascentM.toInt()} m / −${st.descentM.toInt()} m", fontWeight = FontWeight.Bold)
                    if (st.minEle != null && st.maxEle != null) Text("Altitud entre ${st.minEle.toInt()} y ${st.maxEle.toInt()} m")
                    Text(String.format(Locale.ROOT, "Pendiente máxima: subida %.0f %% · bajada %.0f %%", st.maxUphillPct, -st.maxDownhillPct))
                    Text("Tiempo estimado (${profile.value.label}): " + Geo.formatDuration((RouteSummary.estimatedHours(st, profile.value) * 3_600_000).toLong()))
                    if (st.estimatedElevation) Text("Altitudes obtenidas de Open-Meteo (la ruta no las traía).", fontSize = 12.sp, color = Color(0xFF6B7280))
                    if (st.samples.size >= 2) {
                        Spacer(Modifier.height(10.dp))
                        ElevationChart(st.samples)
                    } else Text("Sin datos de altitud.", color = Color(0xFF6B7280))
                    if (st.climbs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Subidas fuertes", fontWeight = FontWeight.SemiBold)
                        st.climbs.take(8).forEach { c ->
                            Text(String.format(Locale.ROOT, "km %.1f–%.1f · +%d m · hasta %.0f %%", c.startKm, c.endKm, c.meters.toInt(), c.maxPct), fontSize = 13.sp)
                        }
                    }
                    if (st.descents.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Bajadas fuertes", fontWeight = FontWeight.SemiBold)
                        st.descents.take(8).forEach { c ->
                            Text(String.format(Locale.ROOT, "km %.1f–%.1f · −%d m · hasta %.0f %%", c.startKm, c.endKm, c.meters.toInt(), c.maxPct), fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSummary.value = false }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun ElevationChart(samples: List<ProfileSample>) {
        val minE = samples.minOf { it.ele }; val maxE = samples.maxOf { it.ele }
        val maxKm = samples.last().km.coerceAtLeast(0.001)
        Column {
            Text("Perfil de altura (m)", fontSize = 12.sp, color = Color(0xFF6B7280))
            Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                val range = (maxE - minE).coerceAtLeast(20.0)
                fun pt(p: ProfileSample) = Offset((p.km / maxKm * size.width).toFloat(), (size.height - (p.ele - minE) / range * size.height * 0.9 - size.height * 0.05).toFloat())
                val line = Path().apply { samples.forEachIndexed { i, p -> val o = pt(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(area, Color(0x55EA580C))
                drawPath(line, Color(0xFFEA580C), style = Stroke(width = 4f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0 km · ${minE.toInt()} m", fontSize = 11.sp, color = Color(0xFF6B7280))
                Text("máx. ${maxE.toInt()} m", fontSize = 11.sp, color = Color(0xFF6B7280))
                Text(Geo.formatDistance(maxKm * 1000), fontSize = 11.sp, color = Color(0xFF6B7280))
            }
        }
    }

    @Composable
    private fun PoiDialog() {
        AlertDialog(
            onDismissRequest = { showPois.value = false },
            title = { Text("Puntos de interés") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { activePois.value = PoiCategory.entries.toSet(); applyPoiFilter(); savePrefs() }) { Text("Todos") }
                        TextButton(onClick = { activePois.value = emptySet(); applyPoiFilter(); savePrefs() }) { Text("Ninguno") }
                    }
                    PoiCategory.entries.forEach { c ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.label, Modifier.weight(1f))
                            Switch(checked = c in activePois.value, onCheckedChange = { on ->
                                activePois.value = if (on) activePois.value + c else activePois.value - c
                                applyPoiFilter(); savePrefs()
                            })
                        }
                    }
                    Text("Se aplican al mapa vectorial y a los mapas offline.", fontSize = 12.sp, color = Color(0xFF6B7280))
                }
            },
            confirmButton = { TextButton(onClick = { showPois.value = false }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun SettingsDialog() {
        var nick by remember { mutableStateOf(GroupManager.savedNick()) }
        AlertDialog(
            onDismissRequest = { showSettings.value = false },
            title = { Text("Ajustes") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Toggle("Pantalla siempre encendida", keepScreenOn.value) { keepScreenOn.value = it; applyKeepScreenOn() }
                    Toggle("Indicaciones por voz", voiceOn.value) { voiceOn.value = it }
                    Toggle("Avisar de zonas prohibidas al grabar", zoneAlerts.value) { zoneAlerts.value = it }
                    Toggle("Tema oscuro", darkPanels.value) { darkPanels.value = it; Ts.dark = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(nick, { nick = it.take(40) }, label = { Text("Tu nombre en el grupo") }, singleLine = true)
                    TextButton(onClick = { GroupManager.setNick(nick.trim()); toast("Nombre guardado") }, enabled = nick.isNotBlank()) { Text("Guardar nombre") }
                    Spacer(Modifier.height(8.dp))
                    Text("TrailSync Nativa ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Color(0xFF6B7280))
                }
            },
            confirmButton = { TextButton(onClick = { showSettings.value = false }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f)); Switch(checked = value, onCheckedChange = { onChange(it); savePrefs() })
        }
    }

    /** Pantalla bloqueada para la lluvia: ignora toques; se desbloquea manteniendo pulsado el candado 1,5 s. */
    @Composable
    private fun RainLock(s: TrackState) {
        var holding by remember { mutableStateOf(false) }
        Box(
            Modifier.fillMaxSize().background(Color(0x33000000)).pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
            }
        ) {
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val kmh = ((s.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f).toInt()
                Text("$kmh km/h", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("${Geo.formatDistance(s.distanceM)} · +${s.elevationGainM.toInt()} m", fontSize = 18.sp, color = Color.White)
            }
            Surface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(32.dp).size(96.dp).pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        holding = true
                        val releasedEarly = kotlinx.coroutines.withTimeoutOrNull(1500) { tryAwaitRelease() }
                        holding = false
                        if (releasedEarly == null) rainLock.value = false
                    })
                },
                shape = RoundedCornerShape(48.dp),
                color = if (holding) Color(0xFF16A34A) else Color(0xFFDC2626),
                shadowElevation = 8.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(if (holding) "Mantén…" else "Bloqueado\nmantén 1,5 s", color = Color.White, textAlign = TextAlign.Center, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    @Composable
    private fun OfflineDialog() {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOffline.value = false },
            title = { Text("Mapas sin conexión") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    offlineStatus.value?.let { Text(it, color = Color(0xFF9A3412), fontSize = 13.sp); Spacer(Modifier.height(8.dp)) }
                    Text("Guardar el mapa vectorial", fontWeight = FontWeight.SemiBold)
                    Text("Se guarda con detalle hasta zoom 14 (máximo ${OfflineMaps.MAX_TILES} teselas por zona).", fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { saveRouteOffline() }, enabled = activeRoutePoints() != null) { Text("Alrededor de la ruta") }
                        FilledTonalButton(onClick = { saveVisibleOffline() }) { Text("Zona que ves") }
                    }
                    zones.value.forEach { z ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${z.name} · ${z.sizeBytes / 1_048_576} MB" + if (!z.complete) " (incompleto)" else "", Modifier.weight(1f), fontSize = 13.sp)
                            TextButton(onClick = { OfflineMaps.deleteZone(z) { runOnUiThread { refreshOffline() } } }) { Text("Borrar", color = Color(0xFFDC2626)) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Mapas completos (.pmtiles)", fontWeight = FontWeight.SemiBold)
                    Text("Archivos de un país o provincia en formato OpenMapTiles, como los de la versión web.", fontSize = 13.sp)
                    FilledTonalButton(onClick = { openPmtiles.launch(arrayOf("*/*")) }) { Text("Importar archivo") }
                    OutlinedTextField(url, { url = it }, label = { Text("Enlace de descarga (.pmtiles)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { downloadPmtiles(url) }, enabled = url.startsWith("http")) { Text("Descargar") }
                        TextButton(onClick = { cancelDownload = true }) { Text("Pausar") }
                    }
                    pmtiles.value.forEach { f ->
                        val active = offlineFile.value?.absolutePath == f.absolutePath
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${f.nameWithoutExtension} · ${f.length() / 1_048_576} MB", Modifier.weight(1f), fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                            TextButton(onClick = {
                                offlineFile.value = if (active) null else f
                                showOffline.value = false
                                loadStyle()
                            }) { Text(if (active) "Dejar de usar" else "Usar") }
                            TextButton(onClick = {
                                if (active) { offlineFile.value = null; loadStyle() }
                                f.delete(); refreshOffline()
                            }) { Text("Borrar", color = Color(0xFFDC2626)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOffline.value = false }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun GroupAlerts(modifier: Modifier) {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            g.sosFrom?.let { who ->
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xF2B91C1C), shadowElevation = 8.dp) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("S.O.S. de $who", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        g.peers.values.firstOrNull { it.nick == who }?.let { p ->
                            val d = currentPos()?.let { Geo.formatDistance(Geo.distanceM(it.first, it.second, p.lat, p.lon)) }
                            Text(listOfNotNull(d?.let { "A $it" }, String.format(Locale.ROOT, "%.5f, %.5f", p.lat, p.lon)).joinToString(" · "), color = Color.White)
                            TextButton(onClick = {
                                stops.clear(); stops += p.lat to p.lon; updateStopsLayer(); computeRouteToStops()
                            }) { Text("Ir hasta ahí", color = Color.White) }
                        }
                        TextButton(onClick = { GroupManager.dismissSos() }) { Text("Entendido", color = Color.White) }
                    }
                }
            }
            g.stopAlert?.let { text ->
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xF2DC2626), shadowElevation = 8.dp) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PARADA", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(text, color = Color.White, textAlign = TextAlign.Center)
                        TextButton(onClick = { GroupManager.clearStop(g.stopIsMine) }) {
                            Text(if (g.stopIsMine) "Cancelar mi parada" else "Entendido", color = Color.White)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GroupDialog() {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        var nick by remember { mutableStateOf(g.nick) }
        var name by remember { mutableStateOf("") }
        var codeText by remember { mutableStateOf(pendingInvite.value?.first ?: "") }
        var confirmSos by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showGroup.value = false; pendingInvite.value = null },
            title = { Text(if (g.code == null) "Grupo" else g.name.ifBlank { "Grupo" }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (g.code == null) {
                        Text("Las posiciones, paradas y S.O.S. van cifrados y funcionan con quien use la versión web.", fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(nick, { nick = it.take(40) }, label = { Text("Tu nombre") }, singleLine = true)
                        Spacer(Modifier.height(12.dp))
                        Text("Unirme a un grupo", fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(codeText, { codeText = it }, label = { Text("Código o enlace de invitación") }, singleLine = true)
                        Button(onClick = {
                            val inv = GroupManager.parseInvite(codeText)
                            when {
                                nick.isBlank() -> error = "Escribe tu nombre"
                                inv == null -> error = "El código no es válido"
                                else -> {
                                    GroupManager.join(inv.first, inv.second.ifBlank { pendingInvite.value?.second ?: "" }, nick.trim())
                                    pendingInvite.value = null; error = null
                                }
                            }
                        }) { Text("Unirme") }
                        Spacer(Modifier.height(12.dp))
                        Text("Crear un grupo nuevo", fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nombre del grupo") }, singleLine = true)
                        Button(onClick = {
                            if (nick.isBlank()) error = "Escribe tu nombre" else { GroupManager.create(name.trim(), nick.trim()); error = null }
                        }) { Text("Crear grupo") }
                        error?.let { Text(it, color = Color(0xFFDC2626)) }
                    } else {
                        Text("Código: ${g.code}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            when {
                                !g.ready -> "Preparando el cifrado…"
                                g.brokersOnline == 0 -> "Sin conexión con el grupo" + if (g.pendingQueue > 0) " (${g.pendingQueue} mensajes pendientes)" else ""
                                else -> "Conectado (${g.brokersOnline} de 2 servidores)"
                            },
                            fontSize = 13.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                GroupManager.inviteUrl()?.let { shareText("Únete a mi grupo \"${g.name}\" en TrailSync (código ${g.code}): $it") }
                            }) { Text("Invitar") }
                            FilledTonalButton(onClick = { showGroup.value = false; fitGroup() }) { Text("Ver a todos") }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("En el grupo", fontWeight = FontWeight.SemiBold)
                        Text("${g.nick} (tú)")
                        val me = currentPos()
                        g.peers.values.sortedBy { it.nick }.forEach { p ->
                            val dist = me?.let { " · " + Geo.formatDistance(Geo.distanceM(it.first, it.second, p.lat, p.lon)) } ?: ""
                            val ago = (System.currentTimeMillis() - p.lastSeen) / 60_000
                            Text("${p.nick}$dist · ${p.status}" + if (ago >= 2) " · hace $ago min" else "", color = if (p.sos) Color(0xFFDC2626) else Color.Unspecified)
                        }
                        Spacer(Modifier.height(10.dp))
                        val v by VoiceChat.state.collectAsStateWithLifecycle()
                        Text("Intercomunicador", fontWeight = FontWeight.SemiBold)
                        Text(
                            when (v.mode) {
                                VoiceMode.OFF -> "Apagado. Habla con el grupo como un walkie, compatible con la web."
                                else -> (if (v.mode == VoiceMode.OPEN) "Hablando y escuchando" else "Solo escuchando") +
                                    " · " + (if (v.connected.isEmpty()) "esperando a otros" else v.connected.mapNotNull { g.peers[it]?.nick ?: it }.joinToString())
                            },
                            fontSize = 13.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(onClick = { startVoice(VoiceMode.OPEN) }, enabled = v.mode != VoiceMode.OPEN) { Text("Hablar") }
                            FilledTonalButton(onClick = { startVoice(VoiceMode.MUTED) }, enabled = v.mode != VoiceMode.MUTED) { Text("Escuchar") }
                            TextButton(onClick = { VoiceChat.setMode(VoiceMode.OFF) }, enabled = v.mode != VoiceMode.OFF) { Text("Apagar") }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Marcar un punto para el grupo", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Peligro", "Gasolinera", "Agua", "Foto").forEach { l ->
                                Surface(onClick = { GroupManager.sendWaypoint(l) }, shape = RoundedCornerShape(10.dp), color = Color(0xFFFDE68A)) {
                                    Text(l, Modifier.padding(horizontal = 8.dp, vertical = 6.dp), fontSize = 13.sp)
                                }
                            }
                        }
                        nav.value?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(onClick = { GroupManager.shareRoute(r.points, navTitle.value, navColor.value); toast(getString(R.string.route_shared)) }) {
                                Text("Compartir mi ruta con el grupo")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Seguimiento familiar", fontWeight = FontWeight.SemiBold)
                        Text("Tu familia te ve en el mapa desde el navegador, sin instalar nada, y recibe tus S.O.S.", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(4, 12, 24).forEach { h ->
                                TextButton(onClick = {
                                    GroupManager.familyUrl(h)?.let { shareText("Sigue mi ruta en vivo (${g.nick}) durante $h horas: $it") }
                                }) { Text("$h h") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (!confirmSos) {
                            Button(onClick = { confirmSos = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C))) { Text("S.O.S.") }
                        } else {
                            Text("¿Enviar un S.O.S. con tu posición a todo el grupo y a tu familia?", color = Color(0xFFB91C1C))
                            Row {
                                Button(onClick = {
                                    GroupManager.sendSos(); confirmSos = false; speakAlert(getString(R.string.sos_sent)); toast(getString(R.string.sos_sent))
                                }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C))) { Text("Enviar S.O.S.") }
                                TextButton(onClick = { confirmSos = false }) { Text("No") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        TextButton(onClick = { VoiceChat.setMode(VoiceMode.OFF); GroupManager.leave() }) { Text("Salir del grupo", color = Color(0xFFDC2626)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGroup.value = false; pendingInvite.value = null }) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun NavDialog() {
        AlertDialog(
            onDismissRequest = { if (navBusy.value == null) showNav.value = false },
            title = { Text("Navegar") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Tipo de ruta", fontWeight = FontWeight.SemiBold)
                    RouteProfile.entries.forEach { p ->
                        Text(
                            (if (p == profile.value) "● " else "○ ") + p.label,
                            Modifier.fillMaxWidth().clickable { profile.value = p }.padding(vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("A un destino", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (stops.isEmpty()) "Mantén pulsado el mapa para marcar el destino y hasta 10 paradas."
                        else "${stops.size} parada(s). La ruta sale de tu posición y pasa por ellas en orden.",
                        fontSize = 13.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { computeRouteToStops() }, enabled = stops.isNotEmpty() && navBusy.value == null) { Text("Calcular ruta") }
                        if (stops.isNotEmpty()) TextButton(onClick = { stops.removeAt(stops.size - 1); updateStopsLayer() }) { Text("Quitar última") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Ruta circular", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(50, 100, 150, 200).forEach { km ->
                            val sel = loopKm.value == km
                            Surface(
                                onClick = { loopKm.value = km },
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) Color(0xFFEA580C) else Color(0xFFE5E7EB),
                            ) { Text("$km km", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = if (sel) Color.White else Color(0xFF111827)) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { computeLoop() }, enabled = navBusy.value == null) { Text("Crear ruta circular") }
                    navBusy.value?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, fontSize = 13.sp, color = Color(0xFF9A3412))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showNav.value = false }, enabled = navBusy.value == null) { Text("Cerrar") } },
        )
    }

    @Composable
    private fun NavBanner(info: NavInfo, modifier: Modifier) {
        Surface(modifier.wrapContentWidth(), shape = RoundedCornerShape(14.dp), color = if (info.offRoute) Color(0xF2B91C1C) else Color(0xF2065F46), shadowElevation = 6.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (info.offRoute) {
                    Text("Fuera de ruta", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                } else {
                    Text(info.turn?.arrow ?: "↑", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(info.toTurnM?.let { Geo.formatDistance(it) } ?: "", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(info.turn?.text?.replaceFirstChar { it.uppercase() } ?: "Sigue la ruta", color = Color.White, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text("Quedan\n${Geo.formatDistance(info.remainingM)}", color = Color(0xFFD1FAE5), fontSize = 12.sp, textAlign = TextAlign.End)
            }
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
        private const val SRC_ROUTE = "ts-route"
        private const val LAYER_ROUTE = "ts-route-line"
        private const val LAYER_ROUTE_CASE = "ts-route-case"
        private const val SRC_STOPS = "ts-stops"
        private const val LAYER_STOPS = "ts-stops-circle"
        private const val OFF_ROUTE_M = 60.0
        private const val SRC_GROUP = "ts-group"
        private const val LAYER_GROUP = "ts-group-circle"
        private const val LAYER_GROUP_LABEL = "ts-group-label"
        private const val SRC_GROUP_ROUTE = "ts-group-route"
        private const val LAYER_GROUP_ROUTE = "ts-group-route-line"
        private const val SRC_GPX = "ts-gpx"
        private const val LAYER_GPX = "ts-gpx-line"
    }
}
