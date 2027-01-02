package com.trailsync.nativo

import androidx.compose.runtime.produceState
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import com.journeyapps.barcodescanner.ScanContract
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.journeyapps.barcodescanner.ScanOptions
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.runtime.DisposableEffect
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    private var loadedStyle: Style? = null
    /** Solo el estilo actual y ya cargado: mientras se carga otro (cambio de capa, girar la pantalla, tamaño de
     *  letra) MapLibre lanza una excepción si se toca el anterior, y la brújula o el GPS cerraban la app. */
    private val style: Style? get() = loadedStyle?.takeIf { it.isFullyLoaded }

    private val baseLayer = mutableStateOf(BaseLayer.VECTOR)
    private val following = mutableStateOf(true)
    private val keepScreenOn = mutableStateOf(true)
    private val loadedGpx = mutableStateOf<GpxData?>(null)
    private val savedRoutes = mutableStateOf<List<File>>(emptyList())
    private val showRoutes = mutableStateOf(false)
    private val showLayers = mutableStateOf(false)
    private val pendingSaveName = mutableStateOf<String?>(null)
    private var lastRecorded: List<TrackPoint> = emptyList()
    private var lastMarks: List<Mark> = emptyList()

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
    private var brujulaHooked = false
    /** Si cambias la vista desde Android Auto, el móvil la sigue. */
    private val brujulaListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "brujula") {
            val v = sp.getInt("brujula", 0).coerceIn(0, 2)
            if (v != compassMode.value) runOnUiThread { compassMode.value = v; applyCompassMode() }
        }
    }
    /** Tramos marcados como cortados durante esta navegación (lat, lon, radio m). */
    private val blockedNogos = mutableListOf<Triple<Double, Double, Double>>()
    /** Repaso legal de la ruta del mapa, y si se revisa sola al cargar una ruta. */
    private val legal = mutableStateOf<LegalReview?>(null)
    private val legalOn = mutableStateOf(true)
    private val legalMapOn = mutableStateOf(false)
    private val skipUpdate = mutableStateOf(false)
    private val skipLegalUpdate = mutableStateOf(false)
    private var legalJob: kotlinx.coroutines.Job? = null
    /** Tramos esquivados en la ruta que se navega: los recálculos tampoco pasan por ellos. */
    private var legalBarriers: List<String> = emptyList()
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
    private val compassMode = mutableStateOf(0) // 0 NORTE, 1 RUMBO, 2 3D (tsCompassTap)
    private val mapDisplay = mutableStateOf("normal") // DISPLAY_MODES de la PWA
    private val showDisplayMenu = mutableStateOf(false)
    private val plannerDest = mutableStateOf<Pair<Double, Double>?>(null)
    private val plannerBusy = mutableStateOf<String?>(null)
    private var lastSelfHeading = 0.0
    // Ajustes de vistas (NORTE, RUMBO, 3D) y tramos de zoom por velocidad, editables en Ajustes › Vistas y zoom
    private val viewTilt = mutableStateListOf(0f, 0f, 45f)
    private val viewZoom = mutableStateListOf(16f, 16f, 16.5f)
    private val bandSpeeds = mutableStateListOf(25f, 55f, 90f)
    private val bandZooms = mutableStateListOf(16.5f, 15.5f, 14.5f, 13.5f)
    private val showViewSettings = mutableStateOf(false)
    private var movingFast = false
    private var lastSelfLoc: android.location.Location? = null
    private var lastCompassDraw = 0L
    private var compassHooked = false
    private val navAlongM = mutableStateOf(0.0)
    private var userZoomAt = 0L
    private var selfLabelKey = ""
    private val showSettings = mutableStateOf(false)
    private val showObd = mutableStateOf(false)
    /** Altura a la que empiezan los botones de abajo a la izquierda, para la barra de revoluciones en vertical. */
    private val leftButtonsTop = mutableStateOf(0f)
    private var overlayCoords: androidx.compose.ui.layout.LayoutCoordinates? = null
    private val darkPanels = mutableStateOf(false)
    private val showLobby = mutableStateOf(true)
    private val showMenu = mutableStateOf(false)
    private val showLeave = mutableStateOf(false)
    private val showStopReasons = mutableStateOf(false)
    private val showSosSent = mutableStateOf(false)
    private val showFamily = mutableStateOf(false)
    private val showQr = mutableStateOf(false)
    private val showPlaceSearch = mutableStateOf(false)
    private val showGoto = mutableStateOf(false)
    private val showTelemetry = mutableStateOf(false)
    private val showLog = mutableStateOf(false)
    private val showWaypoint = mutableStateOf(false)
    private val showLoop = mutableStateOf(false)
    private val gpxJoin = mutableStateOf<GpxData?>(null)
    private val navStep = mutableStateOf(1)
    private val navMode = mutableStateOf("dest")
    private val navPts = mutableStateListOf<NavPoint>()
    private val pickingOnMap = mutableStateOf(false)
    private val fuelOn = mutableStateOf(false)
    private val fuelKm = mutableStateOf(150)
    private var fuelNotified = 0
    private val routeColor = mutableStateOf("#22C55E")
    private val lagAlert = mutableStateOf(true)
    private val dynZoom = mutableStateOf(true)
    private val gloveMode = mutableStateOf(true)
    private val offRouteAlert = mutableStateOf(true)
    private val tbtOn = mutableStateOf(true)
    private val familySos = mutableStateOf("5min")
    private val vecBase = mutableStateOf("")
    private val bearing = mutableStateOf(0f)
    private val fullscreen = mutableStateOf(false)
    private var afterSaveGoLobby = false
    private val lagWarned = HashSet<String>()
    private var lastAutoZoom = 0.0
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
    private val askMicOnly = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var lobbyNick = ""
    private val scanQr = registerForActivityResult(ScanContract()) { r ->
        val inv = r.contents?.let { GroupManager.parseInvite(it) }
        if (inv == null) { if (r.contents != null) toast("Ese QR no es de un grupo de TrailSync"); return@registerForActivityResult }
        GroupManager.join(inv.first, inv.second, lobbyNick)
        showLobby.value = false
        startRideIfNeeded()
    }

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
        ObdManager.init(this)
        GroupManager.init(this)
        VoiceChat.init(this)
        Rides.init(this)
        Rides.schedule()
        if (GroupManager.state.value.code != null) showLobby.value = false
        if (savedInstanceState?.getBoolean("enMapa") == true) showLobby.value = false
        MapLibre.getInstance(this)
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isAttributionEnabled = true
            // Gestos como Google Maps: girar e inclinar con dos dedos. Sin inercia en zoom/giro para que no "patine".
            m.uiSettings.isTiltGesturesEnabled = true
            m.uiSettings.isRotateGesturesEnabled = true
            m.uiSettings.setDisableRotateWhenScaling(false)
            m.uiSettings.setIncreaseRotateThresholdWhenScaling(true)
            m.uiSettings.isScaleVelocityAnimationEnabled = false
            m.uiSettings.isRotateVelocityAnimationEnabled = false
            m.uiSettings.isQuickZoomGesturesEnabled = true
            // Dedo entero: algunas pantallas lo leen como dos dedos muy juntos y el mapa gira o hace zoom solo.
            // Se ignoran los "dos dedos" muy juntos y hace falta mover un poco el dedo antes de desplazar el mapa.
            runCatching {
                val dpx = resources.displayMetrics.density
                val gm = m.gesturesManager
                gm.standardScaleGestureDetector.setSpanThreshold(90f * dpx)
                gm.rotateGestureDetector.setSpanThreshold(90f * dpx)
                gm.shoveGestureDetector.setSpanThreshold(90f * dpx)
                gm.standardScaleGestureDetector.setSpanSinceStartThreshold(18f * dpx)
                gm.moveGestureDetector.setMoveThreshold(8f * dpx)
            }
            m.addOnScaleListener(object : MapLibreMap.OnScaleListener {
                override fun onScaleBegin(detector: org.maplibre.android.gestures.StandardScaleGestureDetector) { userZoomAt = System.currentTimeMillis() }
                override fun onScale(detector: org.maplibre.android.gestures.StandardScaleGestureDetector) { userZoomAt = System.currentTimeMillis() }
                override fun onScaleEnd(detector: org.maplibre.android.gestures.StandardScaleGestureDetector) { userZoomAt = System.currentTimeMillis() }
            })
            m.addOnRotateListener(object : MapLibreMap.OnRotateListener {
                override fun onRotateBegin(detector: org.maplibre.android.gestures.RotateGestureDetector) { userGestureAt = System.currentTimeMillis() }
                override fun onRotate(detector: org.maplibre.android.gestures.RotateGestureDetector) { userGestureAt = System.currentTimeMillis() }
                override fun onRotateEnd(detector: org.maplibre.android.gestures.RotateGestureDetector) { userGestureAt = System.currentTimeMillis() }
            })
            m.addOnShoveListener(object : MapLibreMap.OnShoveListener {
                override fun onShoveBegin(detector: org.maplibre.android.gestures.ShoveGestureDetector) { userGestureAt = System.currentTimeMillis() }
                override fun onShove(detector: org.maplibre.android.gestures.ShoveGestureDetector) { userGestureAt = System.currentTimeMillis() }
                override fun onShoveEnd(detector: org.maplibre.android.gestures.ShoveGestureDetector) { userGestureAt = System.currentTimeMillis() }
            })
            mapView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) applyTrackingPadding() }
            m.addOnCameraMoveListener { bearing.value = m.cameraPosition.bearing.toFloat() }
            m.addOnCameraIdleListener { refreshSurface() }
            m.addOnMapClickListener { p ->
                if (pickingOnMap.value) {
                    pickingOnMap.value = false
                    navPts += NavPoint(p.latitude, p.longitude, String.format(Locale.ROOT, "%.4f, %.4f", p.latitude, p.longitude))
                    if (navMode.value == "dest") while (navPts.size > 1) navPts.removeAt(0)
                    showNav.value = true
                    true
                } else onLegalTap(p)
            }
            m.addOnMapLongClickListener { p ->
                // Como la PWA: mantener pulsado abre directamente «Crear ruta rutable para el grupo»
                plannerDest.value = p.latitude to p.longitude
                true
            }
            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                .target(LatLng(40.4168, -3.7038)).zoom(5.0).build()
            loadStyle()
        }
        keepScreenOn.value = prefs.getBoolean("pantalla", true)
        voiceOn.value = prefs.getBoolean("voz", true)
        zoneAlerts.value = prefs.getBoolean("zonas", true)
        legalOn.value = prefs.getBoolean("legalidad", true)
        legalMapOn.value = prefs.getBoolean("capaLegal", false)
        darkPanels.value = prefs.getBoolean("oscuro", false)
        Ts.dark = darkPanels.value
        mapDisplay.value = prefs.getString("estiloMapa", "normal") ?: "normal"
        // El último mapa elegido (capa base o mapa descargado) vuelve a salir al abrir la app
        prefs.getString("capaBase", null)?.let { n -> BaseLayer.entries.firstOrNull { it.name == n } }?.let { baseLayer.value = it }
        prefs.getString("mapaOffline", null)?.let { File(it) }?.takeIf { it.exists() }?.let { offlineFile.value = it }
        compassMode.value = prefs.getInt("brujula", 0).coerceIn(0, 2)
        if (!brujulaHooked) { prefs.registerOnSharedPreferenceChangeListener(brujulaListener); brujulaHooked = true }
        loadViewPrefs()
        routeColor.value = prefs.getString("colorRuta", "#22C55E") ?: "#22C55E"
        lagAlert.value = prefs.getBoolean("retraso", true)
        dynZoom.value = prefs.getBoolean("zoomDinamico", true)
        gloveMode.value = prefs.getBoolean("guante", true)
        offRouteAlert.value = prefs.getBoolean("desvio", true)
        tbtOn.value = prefs.getBoolean("pasoAPaso", true)
        familySos.value = prefs.getString("sosFamilia", "5min") ?: "5min"
        vecBase.value = prefs.getString("servidorMapas", "") ?: ""
        MapServer.override = vecBase.value
        lifecycleScope.launch { MapDownloads.status.collect { st -> if (st != null) offlineStatus.value = st } }
        // Cada vez que se vuelve a la app, por si lleva días abierta; dentro se limita a una vez cada 6 horas
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { withContext(Dispatchers.IO) { Updates.check(applicationContext) } } }
        lifecycleScope.launch {
            Updates.legalChanged.collect { n ->
                if (n == 0) return@collect
                style?.let { addLegalOverlay(it) }
                // El mapa o las normas han cambiado: la ruta abierta se vuelve a revisar si no está a medias
                legal.value?.takeIf { it.busy == null && it.applied && it.screen == LegalScreen.CLOSED }?.let { startLegal(it.points, it.title, it.gpxOnly, open = it.needsMap) }
            }
        }
        lifecycleScope.launch { MapDownloads.finished.collect { if (it > 0) refreshOffline() } }
        fuelOn.value = prefs.getBoolean("repostaje", false)
        fuelKm.value = prefs.getInt("repostajeKm", 150)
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

        val showSplash = savedInstanceState == null
        setContent {
            TrailSyncTheme {
                Box(Modifier.fillMaxSize()) {
                    Screen()
                    // Pantalla de inicio con la imagen de TrailSync (2,5 s y fundido)
                    var splash by remember { mutableStateOf(showSplash) }
                    LaunchedEffect(Unit) { delay(2500); splash = false }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = splash,
                        enter = androidx.compose.animation.EnterTransition.None,
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(600)),
                    ) {
                        androidx.compose.foundation.layout.BoxWithConstraints(
                            Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { splash = false } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painterResource(R.drawable.splash_trailsync), "TrailSync",
                                Modifier.fillMaxSize(),
                                contentScale = if (maxWidth > maxHeight) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        }
                    }
                }
            }
        }

        lifecycleScope.launch {
            TrackRepository.state.collectLatest { s ->
                s.location?.let { loc ->
                    map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.forceLocationUpdate(loc)
                }
                updateTrackLine(s.points)
                s.location?.let { updateHeadingSource(it); onNavLocation(it); GroupManager.onLocation(it); checkZone(it, s.recording); dynamicZoom(it); updateSelfLabel(it) }
                if (s.recording) checkFuel(s.distanceM)
            }
        }
        lifecycleScope.launch {
            GroupManager.events.collect { e ->
                toast(e.text)
                if (e.speak) speakAlert(e.text)
            }
        }
        lifecycleScope.launch {
            GroupManager.state.collectLatest { g -> updateGroupLayers(g); checkLaggards(g) }
        }
        // Las chinchetas siguen a los puntos que vas añadiendo, quitando o reordenando en el asistente
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow { listOf(navPts.toList(), showNav.value, pickingOnMap.value, nav.value != null) }
                .collect { updateNavPins() }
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
        // Se graba desde que se abre la app, también en la pantalla de inicio
        if (!TrackRepository.state.value.recording && TrackRepository.state.value.points.isEmpty()) startRideIfNeeded()
        style?.let { enableLocationComponent(it) }
    }

    override fun onStart() {
        super.onStart()
        TrackRepository.visible = true
        mapView.onStart()
        ObdManager.resume()
        if (hasLocationPermission()) onLocationPermission() else requestPermissions()
    }

    override fun onResume() { super.onResume(); mapView.onResume(); applySystemBars() }
    override fun onPause() { mapView.onPause(); super.onPause() }

    override fun onStop() {
        mapView.onStop()
        TrackRepository.visible = false
        // Si no se está grabando, el GPS se apaga al salir de la app para no gastar batería
        if (!TrackRepository.state.value.recording) { TrackingService.stop(this); if (!isChangingConfigurations) ObdManager.pause() }
        super.onStop()
    }

    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        // Cerrar la app (no girar la pantalla): se suelta el GPS aunque se estuviera grabando
        if (isFinishing && !isChangingConfigurations) {
            TrackRepository.discard()
            NavState.stop()
            TrackingService.stop(this)
            ObdManager.pause()
        }
        tts?.shutdown()
        mapView.onDestroy()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Si cambia el tamaño de letra o el tema con la app abierta, se vuelve al mapa y no a la portada
        outState.putBoolean("enMapa", !showLobby.value)
        mapView.onSaveInstanceState(outState)
    }

    private fun applyKeepScreenOn() {
        if (keepScreenOn.value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- Mapa ----------

    private fun loadStyle() {
        val off = offlineFile.value
        prefs.edit().putString("capaBase", baseLayer.value.name).putString("mapaOffline", off?.absolutePath).apply()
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
            loadedStyle = st
            applyMapPalette(st)
            st.addSource(GeoJsonSource(SRC_GPX))
            st.addLayer(
                LineLayer(LAYER_GPX, SRC_GPX).withProperties(
                    PropertyFactory.lineColor(AColor.parseColor(routeColor.value)),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineOpacity(0.85f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                )
            )
            st.addSource(GeoJsonSource(SRC_ROUTE))
            st.addLayer(
                LineLayer(LAYER_ROUTE_CASE, SRC_ROUTE).withProperties(
                    PropertyFactory.lineColor(AColor.parseColor("#0B1F12")),
                    PropertyFactory.lineWidth(10f),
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
            addLegalOverlay(st)
            // Repaso legal: la ruta por colores, el tramo bloqueado a puntos y los números de los tramos
            st.addSource(GeoJsonSource(SRC_LEGAL))
            fun kind(k: String) = Expression.eq(Expression.get("kind"), Expression.literal(k))
            st.addLayer(LineLayer(LAYER_LEGAL_CASE, SRC_LEGAL).withProperties(
                PropertyFactory.lineColor(AColor.parseColor("#1C2230")), PropertyFactory.lineWidth(11f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ).withFilter(kind("line")))
            st.addLayer(LineLayer(LAYER_LEGAL_CUT, SRC_LEGAL).withProperties(
                PropertyFactory.lineColor(Expression.get("color")), PropertyFactory.lineWidth(4f),
                PropertyFactory.lineDasharray(arrayOf(1f, 1.5f)),
            ).withFilter(kind("cut")))
            st.addLayer(LineLayer(LAYER_LEGAL, SRC_LEGAL).withProperties(
                PropertyFactory.lineColor(Expression.get("color")), PropertyFactory.lineWidth(7f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ).withFilter(kind("line")))
            st.addLayer(SymbolLayer(LAYER_LEGAL_PINS, SRC_LEGAL).withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            ).withFilter(kind("pin")))
            st.addSource(GeoJsonSource(SRC_NAV_PINS))
            st.addLayer(
                SymbolLayer(LAYER_NAV_PINS, SRC_NAV_PINS).withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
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
            // Motos del grupo: la flecha de la PWA (buildGoogleMapsMotoSvg) en el color de cada compañero
            RIDER_PALETTE.forEach { hex -> st.addImage("rider-$hex", moto3dBitmap(this, hex, 58)) }
            st.addImage("rider-stale", moto3dBitmap(this, "stale", 58))
            st.addImage("rider-sos", moto3dBitmap(this, "sos", 64))
            st.addImage("incident", incidentBitmap((34 * resources.displayMetrics.density).toInt()))
            st.addSource(GeoJsonSource(SRC_GROUP))
            st.addLayer(
                CircleLayer(LAYER_GROUP, SRC_GROUP).withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor(Expression.get("color")),
                    PropertyFactory.circleStrokeColor(AColor.WHITE),
                    PropertyFactory.circleStrokeWidth(3f),
                ).withFilter(Expression.eq(Expression.get("kind"), Expression.literal("wp")))
            )
            st.addLayer(
                SymbolLayer(LAYER_GROUP_RIDERS, SRC_GROUP).withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")),
                    PropertyFactory.iconRotate(Expression.get("heading")),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                    PropertyFactory.iconSize(1f),
                ).withFilter(Expression.eq(Expression.get("kind"), Expression.literal("rider")))
            )
            st.addLayer(
                SymbolLayer(LAYER_GROUP_LABEL, SRC_GROUP).withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(2.4f, 0f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT),
                    PropertyFactory.textColor(AColor.parseColor("#1C2230")),
                    PropertyFactory.textHaloColor(AColor.parseColor("#FFFCF6")),
                    PropertyFactory.textHaloWidth(3f),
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
            // Tu moto: flecha naranja de la PWA (buildGoogleMapsMotoSvg) girada con tu rumbo, y "● Nombre (tú)"
            st.addImage("self-arrow", moto3dBitmap(this, "self", 72))
            st.addSource(GeoJsonSource(SRC_SELF))
            st.addLayer(
                SymbolLayer(LAYER_SELF_ARROW, SRC_SELF).withProperties(
                    PropertyFactory.iconImage("self-arrow"),
                    PropertyFactory.iconRotate(Expression.get("heading")),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconSize(1f),
                )
            )
            // Píldora "● Nombre (tú)" de la PWA, dibujada como imagen
            selfLabelKey = ""
            st.addLayer(
                SymbolLayer(LAYER_SELF_LABEL, SRC_SELF).withProperties(
                    PropertyFactory.iconImage("self-label"),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_LEFT),
                    PropertyFactory.iconOffset(arrayOf(30f, 0f)),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            )
            TrackRepository.state.value.location?.let { updateSelfLabel(it) }
            loadedGpx.value?.let { showGpxOnMap(it, fit = false) }
            updateTrackLine(TrackRepository.state.value.points)
            nav.value?.let { showRouteLine(it.points) }
            updateStopsLayer()
            updateNavPins()
            drawLegal()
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
            val opts = org.maplibre.android.location.LocationComponentOptions.builder(this)
                .foregroundDrawable(R.drawable.ts_transparent).gpsDrawable(R.drawable.ts_transparent)
                .backgroundDrawable(R.drawable.ts_transparent).bearingDrawable(R.drawable.ts_transparent)
                .foregroundDrawableStale(R.drawable.ts_transparent).backgroundDrawableStale(R.drawable.ts_transparent)
                .accuracyAlpha(0f)
                .trackingGesturesManagement(true)
                .build()
            lc.activateLocationComponent(
                LocationComponentActivationOptions.builder(this, st).useDefaultLocationEngine(false).locationComponentOptions(opts).build()
            )
            lc.addOnCameraTrackingChangedListener(object : OnCameraTrackingChangedListener {
                override fun onCameraTrackingDismissed() { following.value = false }
                override fun onCameraTrackingChanged(currentMode: Int) { following.value = currentMode != CameraMode.NONE }
            })
            lc.applyStyle(opts)
        }
        lc.isLocationComponentEnabled = true
        lc.renderMode = RenderMode.GPS
        if (!compassHooked) lc.compassEngine?.addCompassListener(object : org.maplibre.android.location.CompassListener {
            override fun onCompassChanged(userHeading: Float) {
                // Parado o despacio: la moto apunta hacia donde mira el móvil/manillar
                val loc = lastSelfLoc ?: return
                if (loc.hasSpeed() && loc.speed > 3f && loc.hasBearing()) return
                val now = System.currentTimeMillis()
                if (now - lastCompassDraw < 100) return
                lastCompassDraw = now
                lastSelfHeading = userHeading.toDouble()
                drawSelf(loc)
            }
            override fun onCompassAccuracyChange(compassStatus: Int) {}
        }).also { compassHooked = true }
        if (following.value) { lc.cameraMode = trackingCameraMode(); lc.tiltWhileTracking(compassTilt()) }
        TrackRepository.state.value.location?.let { lc.forceLocationUpdate(it) }
    }

    private fun recenter() {
        val lc = map?.locationComponent ?: return
        if (!lc.isLocationComponentActivated) return
        following.value = true
        userGestureAt = 0L; userZoomAt = 0L; lastAutoZoom = 0.0
        if (compassMode.value == 0) northUp()
        // Todo en una sola transición (si no, MapLibre ignora el zoom y la inclinación mientras cambia de modo)
        lc.setCameraMode(trackingCameraMode(), 750, if (dynZoom.value) zoomForSpeed(TrackRepository.state.value.location?.takeIf { it.hasSpeed() }?.speed?.times(3.6) ?: 0.0) else viewZoomFor(), if (compassMode.value == 0) 0.0 else null, compassTilt(),
            object : org.maplibre.android.location.OnLocationCameraTransitionListener {
                override fun onLocationCameraTransitionFinished(cameraMode: Int) { applyTrackingPadding(); if (compassMode.value == 0) northUp() }
                override fun onLocationCameraTransitionCanceled(cameraMode: Int) { applyTrackingPadding(); if (compassMode.value == 0) northUp() }
            })
        applyTrackingPadding()
    }

    // ---------- Brújula: NORTE -> RUMBO -> 3D (tsCompassTap de la PWA) ----------

    /** Como tsRiderScreenAnchorPoint de la PWA: con ruta o en rumbo/3D tu moto va abajo
     *  (abajo a la derecha en horizontal) para ver más camino por delante. */
    private fun applyTrackingPadding() {
        val m = map ?: return
        val w = mapView.width.toDouble(); val h = mapView.height.toDouble()
        if (w <= 0 || h <= 0) return
        val land = w > h * 1.15
        val anchored = nav.value != null || compassMode.value != 0
        val ax = if (!anchored) 0.5 else if (land) 0.64 else 0.5
        val ay = if (!anchored) 0.5 else if (land) 0.86 else 0.78
        val pad = doubleArrayOf(
            ((2 * ax - 1) * w).coerceAtLeast(0.0), ((2 * ay - 1) * h).coerceAtLeast(0.0),
            ((1 - 2 * ax) * w).coerceAtLeast(0.0), ((1 - 2 * ay) * h).coerceAtLeast(0.0),
        )
        val lc = m.locationComponent
        if (lc.isLocationComponentActivated && following.value) lc.paddingWhileTracking(pad, 500)
        else if (!anchored) m.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, 0.0))
    }

    // RUMBO y 3D giran el mapa con la brújula/giroscopio del móvil (como la PWA con deviceorientation)
    // NORTE: sin girar. RUMBO y 3D: en marcha manda el rumbo del GPS (la brújula del móvil se desvía con la moto
    // y el soporte); parado o despacio, la brújula/giroscopio del móvil.
    private fun trackingCameraMode() = when {
        compassMode.value == 0 -> CameraMode.TRACKING
        movingFast -> CameraMode.TRACKING_GPS
        else -> CameraMode.TRACKING_COMPASS
    }
    private fun compassTilt() = viewTilt[compassMode.value].toDouble()
    private fun viewZoomFor() = viewZoom[compassMode.value].toDouble()

    /** Cambia entre rumbo del GPS y brújula según la velocidad (con margen para que no oscile). */
    private fun updateHeadingSource(loc: android.location.Location) {
        val v = if (loc.hasSpeed()) loc.speed else 0f
        val fast = if (movingFast) v > 1.4f else v > 2.8f
        if (fast == movingFast) return
        movingFast = fast
        val lc = map?.locationComponent ?: return
        if (lc.isLocationComponentActivated && following.value && compassMode.value != 0) lc.cameraMode = trackingCameraMode()
    }

    private fun loadViewPrefs() {
        fun list(key: String, def: List<Float>) = prefs.getString(key, null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == def.size } ?: def
        list("vistaTilt", viewTilt.toList()).let { viewTilt.clear(); viewTilt.addAll(it) }
        list("vistaZoom", viewZoom.toList()).let { viewZoom.clear(); viewZoom.addAll(it) }
        list("tramosVel", bandSpeeds.toList()).let { bandSpeeds.clear(); bandSpeeds.addAll(it) }
        list("tramosZoom", bandZooms.toList()).let { bandZooms.clear(); bandZooms.addAll(it) }
    }

    private fun saveViewPrefs() {
        prefs.edit().putString("vistaTilt", viewTilt.joinToString(",")).putString("vistaZoom", viewZoom.joinToString(","))
            .putString("tramosVel", bandSpeeds.joinToString(",")).putString("tramosZoom", bandZooms.joinToString(",")).apply()
    }

    private fun zoomForSpeed(kmh: Double): Double {
        val i = bandSpeeds.indexOfFirst { kmh <= it }.let { if (it < 0) bandSpeeds.size else it }
        return bandZooms[i].toDouble()
    }

    private fun cycleCompass() {
        compassMode.value = (compassMode.value + 1) % 3
        prefs.edit().putInt("brujula", compassMode.value).apply()
        applyCompassMode()
        when (compassMode.value) {
            0 -> { toast("🧭 Norte arriba"); speak("Mapa orientado al norte") }
            1 -> { toast("🧭 Mapa en el sentido de la marcha"); speak("Mapa en el sentido de la marcha") }
            else -> { toast("🧭 Vista 3D"); speak("Vista tres de") }
        }
    }

    private fun applyCompassMode() {
        val m = map ?: return
        val lc = m.locationComponent
        applyTrackingPadding()
        val active = lc.isLocationComponentActivated && TrackRepository.state.value.location != null
        if (active && compassMode.value != 0 && !following.value) following.value = true
        userGestureAt = 0L
        if (active && following.value) {
            if (compassMode.value == 0) { lc.cameraMode = CameraMode.TRACKING; northUp() }
            lc.setCameraMode(trackingCameraMode(), 600, null, if (compassMode.value == 0) 0.0 else null, compassTilt(),
                object : org.maplibre.android.location.OnLocationCameraTransitionListener {
                    override fun onLocationCameraTransitionFinished(cameraMode: Int) { applyTrackingPadding(); if (compassMode.value == 0) northUp() }
                    override fun onLocationCameraTransitionCanceled(cameraMode: Int) { if (compassMode.value == 0) northUp() }
                })
        } else {
            val b = when {
                compassMode.value == 0 -> 0.0
                else -> TrackRepository.state.value.location?.takeIf { it.hasBearing() }?.bearing?.toDouble() ?: m.cameraPosition.bearing
            }
            val cp = org.maplibre.android.camera.CameraPosition.Builder(m.cameraPosition).bearing(b).tilt(compassTilt()).build()
            m.animateCamera(CameraUpdateFactory.newCameraPosition(cp), 600)
        }
    }

    // ---------- Estilos de mapa DÍA / CONT. DÍA / CONT. NOCHE / NOCHE (DISPLAY_MODES de la PWA) ----------

    private class DisplayMode(val key: String, val icon: String, val label: String, val name: String, val sub: String)

    private val displayModes = listOf(
        DisplayMode("normal", "☀️", "DÍA", "Día (Estándar)", "Colores diurnos equilibrados para carretera y campo"),
        DisplayMode("contrast", "🔆", "CONT. DÍA", "Alto Contraste Día", "Fondo claro nítido para distinguir caminos y pistas al sol"),
        DisplayMode("contrast_night", "🌗", "CONT. NOCHE", "Alto Contraste Noche", "Fondo oscuro de alto contraste para distinguir caminos de noche"),
        DisplayMode("night", "🌙", "NOCHE", "Noche / Baja Luz", "Tonos oscuros suaves para conducción nocturna"),
    )

    private fun currentDisplay() = displayModes.firstOrNull { it.key == mapDisplay.value } ?: displayModes[0]

    private class MapPalette(
        val bg: String, val land: String, val water: String, val roadMajor: String, val roadMinor: String,
        val roadTrack: String, val trackPath: String, val trackSecondary: String, val building: String,
        val outline: String, val label: String, val halo: String, val dark: Boolean,
    )

    /** getMapLibreThemePalette de la PWA. */
    private fun paletteFor(key: String): MapPalette? = when (key) {
        "contrast" -> MapPalette("#F1F5F9", "#E2E8F0", "#0284C7", "#D97706", "#334155", "#15803D", "#0F172A", "#BE123C", "#CBD5E1", "#0F172A", "#0F172A", "#FFFFFF", false)
        "contrast_night" -> MapPalette("#0C1013", "#111A1F", "#22D3EE", "#EAB308", "#CBD5E1", "#4ADE80", "#F8FAFC", "#FB7185", "#182026", "#64748B", "#F8FAFC", "#0C1013", true)
        "night" -> MapPalette("#0B101B", "#0F172A", "#0369A1", "#38BDF8", "#64748B", "#F97316", "#94A3B8", "#7DD3FC", "#334155", "#64748B", "#CBD5E1", "#0B101B", true)
        else -> null
    }

    /** Recolorea las capas del mapa base (no la interfaz) con la paleta del estilo elegido. */
    private fun applyMapPalette(st: Style) {
        val pal = paletteFor(mapDisplay.value) ?: return
        if (mapDisplay.value.startsWith("contrast") && baseLayer.value == BaseLayer.VECTOR || mapDisplay.value.startsWith("contrast") && offlineFile.value != null) {
            runCatching { TrailRoads.apply(st, pal.dark) }.onFailure { AppLog.log("estilo", "carreteras: ${it.message}") }
            mapView.post { refreshSurface() }
        }
        val satellite = baseLayer.value == BaseLayer.SATELLITE && offlineFile.value == null
        st.layers.forEach { layer ->
            val id = layer.id.lowercase(Locale.ROOT)
            if (id.startsWith("ts-")) return@forEach
            runCatching {
                when (layer) {
                    is org.maplibre.android.style.layers.BackgroundLayer -> layer.setProperties(PropertyFactory.backgroundColor(pal.bg))
                    is org.maplibre.android.style.layers.FillExtrusionLayer -> layer.setProperties(PropertyFactory.fillExtrusionColor(pal.building))
                    is org.maplibre.android.style.layers.FillLayer -> layer.setProperties(
                        PropertyFactory.fillColor(
                            when {
                                "water" in id || "ocean" in id || "lake" in id -> pal.water
                                "building" in id -> pal.building
                                ("wood" in id || "forest" in id || "park" in id) && mapDisplay.value.startsWith("contrast") ->
                                    if (pal.dark) "#13261A" else "#D4EDC9"
                                else -> pal.land
                            }
                        ),
                        PropertyFactory.fillOutlineColor(pal.outline),
                    )
                    is LineLayer -> layer.setProperties(
                        PropertyFactory.lineColor(
                            when {
                                "water" in id || "river" in id || "stream" in id || "canal" in id -> pal.water
                                "boundary" in id || "admin" in id || "rail" in id || "casing" in id || "outline" in id -> pal.outline
                                "track" in id -> pal.roadTrack
                                "path" in id || "foot" in id || "cycle" in id || "pedestrian" in id || "steps" in id || "trail" in id -> pal.trackPath
                                "motorway" in id || "trunk" in id || "primary" in id || "major" in id -> pal.roadMajor
                                "secondary" in id || "tertiary" in id -> pal.trackSecondary
                                else -> pal.roadMinor
                            }
                        )
                    )
                    is SymbolLayer -> layer.setProperties(PropertyFactory.textColor(pal.label), PropertyFactory.textHaloColor(pal.halo))
                    is org.maplibre.android.style.layers.RasterLayer -> when {
                        satellite && pal.dark -> layer.setProperties(PropertyFactory.rasterBrightnessMax(0.55f))
                        satellite -> layer.setProperties(PropertyFactory.rasterContrast(0.25f))
                        pal.dark -> layer.setProperties(
                            // invert(0.9) + hue-rotate(180deg), como el filtro CSS de la PWA
                            PropertyFactory.rasterBrightnessMin(0.9f),
                            PropertyFactory.rasterBrightnessMax(0.1f),
                            PropertyFactory.rasterHueRotate(180f),
                            PropertyFactory.rasterContrast(if (mapDisplay.value == "contrast_night") 0.3f else 0f),
                        )
                        else -> layer.setProperties(PropertyFactory.rasterContrast(0.35f), PropertyFactory.rasterSaturation(0.2f))
                    }
                    else -> Unit
                }
            }
        }
    }

    private var surfaceJob: kotlinx.coroutines.Job? = null

    /** Firme de pistas y caminos de la zona visible (solo en los modos de alto contraste, desde zoom 12). */
    private fun refreshSurface() {
        val m = map ?: return
        if (!mapDisplay.value.startsWith("contrast") || m.cameraPosition.zoom < 12.0) return
        val b = m.projection.visibleRegion.latLngBounds
        val dLat = (b.latitudeNorth - b.latitudeSouth) * 0.25; val dLon = (b.longitudeEast - b.longitudeWest) * 0.25
        val s = b.latitudeSouth - dLat; val n = b.latitudeNorth + dLat; val w = b.longitudeWest - dLon; val e = b.longitudeEast + dLon
        if ((n - s) > 0.35 || (e - w) > 0.5) return
        if (TrailRoads.covered(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)) return
        if (surfaceJob?.isActive == true) return
        surfaceJob = lifecycleScope.launch {
            delay(700)
            val fc = withContext(Dispatchers.IO) { TrailRoads.fetch(s, w, n, e) } ?: return@launch
            style?.getSourceAs<GeoJsonSource>(TrailRoads.SRC_SURFACE)?.setGeoJson(fc)
        }
    }

    private fun selectDisplay(key: String) {
        showDisplayMenu.value = false
        if (key == mapDisplay.value) return
        mapDisplay.value = key
        prefs.edit().putString("estiloMapa", key).apply()
        loadStyle()
        toast("${currentDisplay().icon} ${currentDisplay().name}")
    }

    // ---------- Mantener pulsado: «Crear ruta rutable para el grupo» (routePlannerModal) ----------

    private fun computePlannerRoute(prof: RouteProfile) {
        val dest = plannerDest.value ?: return
        if (plannerBusy.value != null) return
        val from = currentPos() ?: run { toast(getString(R.string.no_gps_yet)); return }
        profile.value = prof
        plannerBusy.value = "⏳ Calculando track con BRouter y sincronizando con el grupo..."
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Brouter.route(listOf(from, dest), prof) } }
            plannerBusy.value = null
            r.onSuccess { res ->
                plannerDest.value = null
                val title = prof.label + " · " + Geo.formatDistance(res.lengthM)
                startNavigation(res.points, title, prof.color, listOf(dest), fit = true)
            }.onFailure { toast(getString(R.string.route_error, it.message ?: "")) }
        }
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

    private fun downloadPmtiles(url: String, headers: Map<String, String> = emptyMap()) {
        cancelDownload = false
        offlineStatus.value = "Descargando…"
        lifecycleScope.launch(Dispatchers.IO) {
            val r = runCatching {
                OfflineMaps.downloadPmtiles(this@MainActivity, url.trim(), { done, total ->
                    runOnUiThread {
                        offlineStatus.value = "Descargando: ${done / 1_048_576} MB" + if (total > 0) " de ${total / 1_048_576} MB" else ""
                    }
                }, { cancelDownload }, headers)
            }
            withContext(Dispatchers.Main) {
                r.onSuccess { offlineStatus.value = "Mapa descargado: ${it.name}"; refreshOffline() }
                    .onFailure {
                        val msg = it.message.orEmpty()
                        offlineStatus.value = when {
                            it is java.net.ConnectException || it is java.net.SocketTimeoutException || it is java.net.UnknownHostException ->
                                "El ordenador de mapas no responde (¿apagado?). Lo ya descargado se guarda: vuelve a pulsar cuando esté encendido."
                            msg.contains("404") -> "Ese mapa no está disponible en el servidor del grupo."
                            else -> "Descarga detenida: $msg. Vuelve a pulsar para continuar."
                        }
                    }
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
        prefs.edit().putBoolean("pantalla", keepScreenOn.value).putBoolean("voz", voiceOn.value).putBoolean("zonas", zoneAlerts.value).putBoolean("legalidad", legalOn.value).putBoolean("capaLegal", legalMapOn.value)
            .putBoolean("oscuro", darkPanels.value)
            .putString("colorRuta", routeColor.value).putBoolean("retraso", lagAlert.value).putBoolean("zoomDinamico", dynZoom.value)
            .putBoolean("guante", gloveMode.value).putBoolean("desvio", offRouteAlert.value).putBoolean("pasoAPaso", tbtOn.value)
            .putString("sosFamilia", familySos.value).putString("servidorMapas", vecBase.value)
            .putBoolean("repostaje", fuelOn.value).putInt("repostajeKm", fuelKm.value).putStringSet("pois", activePois.value.map { it.name }.toSet()).apply()
    }

    // ---------- Legalidad de la ruta ----------

    private fun setLegal(r: LegalReview?) { legal.value = r; drawLegal() }

    private fun clearLegal() { legalJob?.cancel(); legalJob = null; if (legal.value != null) setLegal(null) }

    /** Revisa la ruta en segundo plano y la pinta por colores. [open]: enseña el resumen si hay tramos prohibidos. */
    private fun startLegal(points: List<TrackPoint>, title: String, gpxOnly: Boolean, open: Boolean, force: Boolean = false) {
        legalJob?.cancel()
        if ((!legalOn.value && !force) || points.size < 2) { setLegal(null); return }
        setLegal(LegalReview(title, points, points, gpxOnly, busy = "Revisando la legalidad…", screen = if (force) LegalScreen.SUMMARY else LegalScreen.CLOSED))
        legalJob = lifecycleScope.launch {
            val res = try {
                val data = withContext(Dispatchers.IO) {
                    val map = Updates.map(this@MainActivity)
                    if (map == null) {
                        withContext(Dispatchers.Main) {
                            legal.value?.let { setLegal(it.copy(busy = null, needsMap = true, error = "La ruta se revisa con un mapa legal de toda España que se descarga una sola vez" +
                                (Updates.legal.value?.let { m -> " (${m.bytes / 1_048_576} MB)" } ?: "") + ". Después funciona también sin cobertura.")) }
                        }
                        return@withContext null
                    }
                    map.around(listOf(points), Updates.rules(this@MainActivity))
                } ?: return@launch
                withContext(Dispatchers.Default) {
                    LegalReview(title, points, points, gpxOnly, data, Legal.classifyRoute(points, data)).numbered()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                AppLog.log("legal", "Sin revisar: ${e.message}")
                val cur = legal.value ?: return@launch
                setLegal(cur.copy(busy = null, error = "No he podido leer el mapa legal del móvil. La ruta funciona igual, pero sin colores."))
                return@launch
            }
            val moving = (TrackRepository.state.value.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f > 10
            val wasOpen = legal.value?.let { it.screen != LegalScreen.CLOSED } ?: false
            val show = wasOpen || (open && !moving && res.forbidden.isNotEmpty())
            setLegal(res.copy(screen = if (show) LegalScreen.SUMMARY else LegalScreen.CLOSED))
            if (show) showOnMap(points)
            AppLog.log("legal", "${res.segments.size} tramos, ${res.forbidden.size} prohibidos")
        }
    }

    private fun openLegal() {
        val r = legal.value
        when {
            r == null -> nav.value?.let { startLegal(it.points, navTitle.value, gpxOnly = false, open = true, force = true) }
            r.error != null -> retryLegal()
            r.busy != null -> legal.value = r.copy(screen = if (r.screen == LegalScreen.CLOSED) LegalScreen.SUMMARY else r.screen)
            // Con el repaso a medias se vuelve donde estaba
            !r.applied -> nextLegal(r)
            else -> { setLegal(r.copy(screen = LegalScreen.SUMMARY, seg = null, alts = null)); showOnMap(r.points) }
        }
    }

    private fun retryLegal() {
        if (legal.value?.needsMap == true && Updates.map(this) == null) { downloadLegalMap(); closeLegal(); toast("Descargando el mapa legal. La ruta se revisará sola al terminar."); return }
        legal.value?.let { startLegal(it.points, it.title, it.gpxOnly, open = true, force = true) }
    }

    private fun downloadLegalMap() { lifecycleScope.launch(Dispatchers.IO) { Updates.downloadLegal(applicationContext) } }

    /** Cierra el panel. Si la búsqueda de alternativas estaba en marcha, se cancela. */
    private fun closeLegal() {
        val r = legal.value ?: return
        if (r.busy != null && r.data != null) legalJob?.cancel()
        setLegal(r.copy(screen = LegalScreen.CLOSED, seg = null, alts = null, busy = if (r.data != null) null else r.busy))
        if (nav.value != null && !r.gpxOnly) recenter()
    }

    private fun openSegment(r: LegalReview, s: LegalSegment) {
        setLegal(r.copy(screen = LegalScreen.SEGMENT, seg = s, alts = null))
        showOnMap(portion(r.route, s.fromM - 150, s.toM + 150))
    }

    private fun nextLegal(r: LegalReview) {
        val item = r.nextPending()
        val seg = item?.let { r.segOf(it) }
        if (seg != null) openSegment(r, seg)
        else { setLegal(r.copy(screen = LegalScreen.DONE, seg = null, alts = null)); showOnMap(r.points) }
    }

    private fun keepSegment() {
        val r = legal.value ?: return
        val item = r.seg?.let { r.itemOf(it) }
        // Un tramo por comprobar que se ha tocado en el mapa no entra en el repaso: se vuelve al resumen
        if (item == null) { setLegal(r.copy(screen = LegalScreen.SUMMARY, seg = null, alts = null)); showOnMap(r.points); return }
        nextLegal(r.mark(item.no, LegalStatus.KEPT, "${Geo.formatDistance(r.seg.lengthM)} · te avisará por voz antes de llegar"))
    }

    private fun searchAlternatives() {
        val r = legal.value ?: return
        val seg = r.seg ?: return
        val data = r.data ?: return
        setLegal(r.copy(busy = "Buscando alternativas…"))
        val prof = profile.value
        legalJob?.cancel()
        legalJob = lifecycleScope.launch {
            val res = try { withContext(Dispatchers.Default) { Legal.alternatives(r.route, seg, prof, r.barriers, data, Updates.map(this@MainActivity)!!) } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { AppLog.log("legal", "Alternativas: ${e.message}"); emptyList<LegalAlt>() to data }
            setLegal(r.copy(busy = null, screen = LegalScreen.ALTS, alts = res.first, alt = 0, data = res.second))
            showOnMap(res.first.flatMap { it.points } + portion(r.route, seg.fromM - 150, seg.toM + 150))
        }
    }

    private fun useAlternative() {
        val r = legal.value ?: return
        val seg = r.seg ?: return
        val data = r.data ?: return
        val alt = r.alts?.getOrNull(r.alt) ?: return
        setLegal(r.copy(busy = "Cambiando la ruta…"))
        legalJob?.cancel()
        legalJob = lifecycleScope.launch { nextLegal(withContext(Dispatchers.Default) { withAlternative(r, seg, alt, data) }) }
    }

    /** La revisión con [alt] puesta en lugar de [seg]. */
    private fun withAlternative(r: LegalReview, seg: LegalSegment, alt: LegalAlt, data: LegalData): LegalReview {
        val withItem = if (r.itemOf(seg) != null) r
            else r.copy(items = r.items + LegalItem(r.items.size + 1, r.route.pointAt((seg.fromM + seg.toM) / 2), seg.lengthM))
        val no = withItem.itemOf(seg)!!.no
        val pts = Legal.splice(r.route, alt)
        return withItem.mark(no, LegalStatus.AVOIDED, legalAltNote(alt)).copy(
            points = pts, data = data, segments = Legal.classifyRoute(pts, data), applied = false, busy = null,
            barriers = r.barriers + Legal.barriers(r.route, seg.fromM, seg.toM),
        ).numbered()
    }

    /** «Esquivar todos»: pone en cada tramo prohibido la mejor alternativa y enseña el resultado antes de usarlo. */
    private fun avoidAll() {
        var r = legal.value ?: return
        if (r.nextPending() == null) r = r.reopened()
        val map = Updates.map(this) ?: return
        val prof = profile.value
        legalJob?.cancel()
        legalJob = lifecycleScope.launch {
            try {
                for (round in 1..25) {
                    val item = r.nextPending() ?: break
                    val seg = r.segOf(item) ?: break
                    val data = r.data ?: break
                    setLegal(r.copy(screen = LegalScreen.SEGMENT, seg = null, alts = null, busy = "Esquivando el tramo ${item.no} de ${r.items.size}…"))
                    val (alts, more) = withContext(Dispatchers.Default) { Legal.alternatives(r.route, seg, prof, r.barriers, data, map) }
                    r = if (alts.isEmpty()) r.mark(item.no, LegalStatus.KEPT, "${Geo.formatDistance(seg.lengthM)} · sin alternativa; te avisará por voz antes de llegar")
                        else withContext(Dispatchers.Default) { withAlternative(r, seg, alts.first(), more) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { AppLog.log("legal", "Esquivar todos: ${e.message}") }
            nextLegal(r.copy(busy = null))
        }
    }

    private fun undoLegal() {
        val r = legal.value ?: return
        val data = r.data ?: return
        legalJob?.cancel()
        legalJob = lifecycleScope.launch {
            val segs = withContext(Dispatchers.Default) { Legal.classifyRoute(r.original, data) }
            setLegal(r.copy(points = r.original, segments = segs, items = emptyList(), barriers = emptyList(), applied = true, screen = LegalScreen.SUMMARY, seg = null, alts = null).numbered())
            showOnMap(r.original)
        }
    }

    /** «Usar esta ruta»: sustituye la que se navega (o el GPX que se está viendo) y la comparte si era la del grupo. */
    private fun applyLegal() {
        val r = legal.value ?: return
        val done = r.copy(original = r.points, applied = true, screen = LegalScreen.CLOSED, seg = null, alts = null)
        if (r.gpxOnly) {
            val g = loadedGpx.value ?: return
            loadedGpx.value = g.copy(segments = listOf(r.points))
            loadedGpx.value?.let { showGpxOnMap(it, fit = true) }
            setLegal(done)
        } else {
            legalBarriers = legalBarriers + r.barriers
            startNavigation(r.points, navTitle.value, navColor.value, navStops, fit = false, review = done)
            recenter()
        }
        if (GroupManager.state.value.route?.author == GroupManager.state.value.nick) shareWithGroup(r.points, r.title, routeColor.value)
        toast("⚖️ Ruta cambiada: ${Geo.formatDistance(Geo.lengthM(r.points))}")
    }

    /** Avisa por voz 300 m antes de cada tramo prohibido que siga en la ruta. */
    private fun warnForbiddenAhead(route: NavRoute, alongM: Double) {
        val r = legal.value?.takeIf { !it.gpxOnly && it.applied && it.points === route.points } ?: return
        val s = r.forbidden.firstOrNull { it.fromM - alongM in 0.0..300.0 } ?: return
        speakOnce("legal-${s.fromM.toInt()}", "${NavRoute.spokenDistance(s.fromM - alongM)}, tramo prohibido")
    }

    private fun portion(route: NavRoute, from: Double, to: Double): List<TrackPoint> {
        val a = from.coerceAtLeast(0.0); val b = to.coerceAtMost(route.lengthM)
        return listOf(route.pointAt(a)) + route.points.filterIndexed { i, _ -> route.cumM[i] > a && route.cumM[i] < b } + route.pointAt(b)
    }

    /** Encuadra [pts] en la parte del mapa que el panel deja libre. */
    private fun showOnMap(pts: List<TrackPoint>) {
        val m = map ?: return
        if (pts.size < 2 || mapView.height <= 0) return
        following.value = false
        m.locationComponent.takeIf { it.isLocationComponentActivated }?.cameraMode = CameraMode.NONE
        val d = resources.displayMetrics.density
        val land = mapView.width > mapView.height * 1.15
        val edge = (48 * d).toInt()
        val box = LatLngBounds.Builder().includes(pts.map { LatLng(it.lat, it.lon) }).build()
        // El relleno que deja el seguimiento de la moto descolocaría el encuadre
        m.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, 0.0))
        m.animateCamera(
            if (land) CameraUpdateFactory.newLatLngBounds(box, 0.0, 0.0, edge, edge, mapView.width / 2 + edge / 2, edge)
            else CameraUpdateFactory.newLatLngBounds(box, 0.0, 0.0, edge, edge, edge, mapView.height / 2 + edge / 2), 700)
    }

    private fun legalPin(n: Int): android.graphics.Bitmap {
        val d = resources.displayMetrics.density
        val size = 32f * d
        val bmp = android.graphics.Bitmap.createBitmap(size.toInt(), size.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = AColor.WHITE; c.drawCircle(size / 2, size / 2, size / 2, p)
        p.color = AColor.parseColor(LegalLevel.FORBIDDEN.color); c.drawCircle(size / 2, size / 2, size / 2 - 2.5f * d, p)
        p.color = AColor.WHITE; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; p.textAlign = android.graphics.Paint.Align.CENTER
        p.textSize = (if (n >= 10) 13f else 16f) * d
        c.drawText(n.toString(), size / 2, size / 2 - (p.descent() + p.ascent()) / 2, p)
        return bmp
    }

    /** Pinta el repaso: la ruta por colores o, buscando alternativa, el tramo a puntos y las opciones. */
    private fun legalOverlayColors(): Expression {
        val stops = Updates.rules(this).levels(LegalRules.today()).filterValues { it == LegalLevel.FORBIDDEN || it == LegalLevel.CHECK }
            .map { (k, l) -> Expression.stop(k.first * 16 + k.second, Expression.color(AColor.parseColor(if (l == LegalLevel.FORBIDDEN) "#66DC2626" else "#40F59E0B"))) }
        val code = Expression.sum(Expression.product(Expression.toNumber(Expression.get("r")), Expression.literal(16)), Expression.toNumber(Expression.get("b")))
        return Expression.match(code, Expression.color(AColor.TRANSPARENT), *stops.toTypedArray())
    }

    /** Capa «Mapa legal»: zonas en rojo o naranja según la norma de cada comunidad, y las vías pecuarias. Va debajo de las rutas. */
    private fun addLegalOverlay(st: Style) {
        listOf(LAYER_LEGALMAP_LINE, LAYER_LEGALMAP).forEach { st.removeLayer(it) }
        st.getSource(SRC_LEGALMAP)?.let { st.removeSource(it) }
        if (!legalMapOn.value) return
        val f = Updates.legalFile(this) ?: return
        st.addSource(org.maplibre.android.style.sources.VectorSource(SRC_LEGALMAP, "pmtiles://file://" + f.absolutePath))
        val zones = org.maplibre.android.style.layers.FillLayer(LAYER_LEGALMAP, SRC_LEGALMAP).withSourceLayer("zona")
            .withProperties(PropertyFactory.fillColor(legalOverlayColors()), PropertyFactory.fillAntialias(false))
        val droves = LineLayer(LAYER_LEGALMAP_LINE, SRC_LEGALMAP).withSourceLayer("pecuaria").withProperties(
            PropertyFactory.lineColor(AColor.parseColor("#B91C1C")), PropertyFactory.lineOpacity(0.85f),
            PropertyFactory.lineWidth(Expression.interpolate(Expression.exponential(1.6f), Expression.zoom(), Expression.stop(7, 0.4f), Expression.stop(11, 1.6f), Expression.stop(15, 6f))),
        )
        st.addLayerBelow(zones, LAYER_GPX); st.addLayerBelow(droves, LAYER_GPX)
    }

    private fun setLegalOverlay(on: Boolean) {
        legalMapOn.value = on; savePrefs()
        if (on && Updates.legalFile(this) == null) { downloadLegalMap(); toast("Descargando el mapa legal. La capa aparecerá al terminar.") }
        style?.let { addLegalOverlay(it) }
    }

    private fun drawLegal() {
        val st = style ?: return
        val r = legal.value
        val on = r != null && r.segments.isNotEmpty()
        val base = PropertyFactory.visibility(if (on && !r!!.gpxOnly) Property.NONE else Property.VISIBLE)
        st.getLayer(LAYER_ROUTE)?.setProperties(base); st.getLayer(LAYER_ROUTE_CASE)?.setProperties(base)
        st.getLayer(LAYER_GPX)?.setProperties(PropertyFactory.visibility(if (on && r!!.gpxOnly) Property.NONE else Property.VISIBLE))
        val out = ArrayList<Feature>()
        if (on && r != null) {
            fun line(pts: List<TrackPoint>, kind: String, color: String, key: String? = null, i: Int = 0) {
                if (pts.size < 2) return
                out += Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it.lon, it.lat) })).apply {
                    addStringProperty("kind", kind); addStringProperty("color", color); if (key != null) addNumberProperty(key, i)
                }
            }
            val choosing = r.screen == LegalScreen.ALTS && !r.alts.isNullOrEmpty()
            if (r.points !== r.original) line(r.original, "cut", "#6B7080")
            r.segments.forEachIndexed { i, s ->
                line(portion(r.route, s.fromM, s.toM), if (choosing && s == r.seg) "cut" else "line", s.level.color, "seg", i)
            }
            // La elegida, la última: queda encima
            if (choosing) r.alts!!.indices.sortedBy { it == r.alt }.forEach { i -> line(r.alts[i].points, "line", LEGAL_ALT_COLORS[i % LEGAL_ALT_COLORS.size], "alt", i) }
            r.forbidden.forEach { s ->
                val item = r.itemOf(s) ?: return@forEach
                val id = "legal-${item.no}"
                if (st.getImage(id) == null) st.addImage(id, legalPin(item.no))
                val p = r.route.pointAt((s.fromM + s.toM) / 2)
                out += Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
                    addStringProperty("kind", "pin"); addStringProperty("icon", id); addNumberProperty("seg", r.segments.indexOf(s))
                }
            }
        }
        st.getSourceAs<GeoJsonSource>(SRC_LEGAL)?.setGeoJson(FeatureCollection.fromFeatures(out))
    }

    /** Toque en el mapa: abre la ficha del tramo o elige la alternativa tocada. */
    private fun onLegalTap(p: LatLng): Boolean {
        val r = legal.value?.takeIf { it.busy == null && it.segments.isNotEmpty() } ?: return false
        val m = map ?: return false
        val at = m.projection.toScreenLocation(p)
        val d = 18 * resources.displayMetrics.density
        val hits = m.queryRenderedFeatures(android.graphics.RectF(at.x - d, at.y - d, at.x + d, at.y + d), LAYER_LEGAL_PINS, LAYER_LEGAL)
        if (r.screen == LegalScreen.ALTS) {
            val i = hits.firstOrNull { it.hasProperty("alt") }?.getNumberProperty("alt")?.toInt() ?: return false
            setLegal(r.copy(alt = i)); return true
        }
        val seg = hits.filter { it.hasProperty("seg") }.mapNotNull { r.segments.getOrNull(it.getNumberProperty("seg").toInt()) }
            .filter { it.level != LegalLevel.OK }.maxByOrNull { it.level.ordinal } ?: return false
        openSegment(r, seg)
        return true
    }

    @Composable
    private fun LegalStatusChip(modifier: Modifier) {
        val r = legal.value ?: return
        if (r.screen == LegalScreen.CLOSED && r.showsChip) LegalChip(r, modifier) { openLegal() }
    }

    @Composable
    private fun LegalOverlay() {
        val r = legal.value ?: return
        if (r.screen == LegalScreen.CLOSED) return
        androidx.activity.compose.BackHandler { closeLegal() }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val land = maxWidth > maxHeight * 1.15f
            LegalPanel(
                r, if (land) maxHeight * 0.92f else maxHeight * 0.52f,
                if (land) Modifier.align(Alignment.BottomEnd).width(maxWidth * 0.5f) else Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                LegalActions(
                    close = { closeLegal() }, retry = { retryLegal() }, review = { legal.value?.let { nextLegal(it) } },
                    keep = { keepSegment() }, search = { searchAlternatives() }, pick = { i -> legal.value?.let { setLegal(it.copy(alt = i)) } },
                    useAlt = { useAlternative() }, back = { legal.value?.let { v -> v.seg?.let { openSegment(v, it) } } },
                    undo = { undoLegal() }, apply = { applyLegal() }, avoidAll = { avoidAll() }, again = { legal.value?.let { nextLegal(it.reopened()) } },
                ),
            )
        }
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
            val v = runCatching {
                val map = withContext(Dispatchers.IO) { Updates.map(this@MainActivity) }
                if (map == null) Zones.check(loc.latitude, loc.longitude)
                else Zones.checkLegal(loc.latitude, loc.longitude, if (loc.hasBearing()) loc.bearing.toDouble() else null, map, Updates.rules(this@MainActivity))
            }.getOrNull()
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

    private fun riderColor(peerId: String): String = RIDER_PALETTE[Math.abs(peerId.hashCode() % RIDER_PALETTE.size)]

    /** La flecha de moto de la PWA (buildGoogleMapsMotoSvg, viewBox 64) en el color pedido. */
    private fun riderBitmap(hex: String): android.graphics.Bitmap {
        val size = (42 * resources.displayMetrics.density).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.scale(size / 64f, size / 64f)
        val body = android.graphics.Path().apply { moveTo(32f, 6f); lineTo(53f, 54f); lineTo(32f, 42f); lineTo(11f, 54f); close() }
        val shine = android.graphics.Path().apply { moveTo(32f, 12f); lineTo(46f, 46f); lineTo(32f, 39f); close() }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.FILL; p.color = AColor.parseColor(hex); c.drawPath(body, p)
        p.style = android.graphics.Paint.Style.STROKE; p.color = AColor.WHITE; p.strokeWidth = 4f; p.strokeJoin = android.graphics.Paint.Join.ROUND; c.drawPath(body, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = AColor.argb(61, 255, 255, 255); c.drawPath(shine, p)
        return bmp
    }

    /** Chincheta numerada (gota naranja con el número en blanco) para los puntos de la ruta que vas marcando. */
    private fun pinBitmap(n: Int): android.graphics.Bitmap {
        val d = resources.displayMetrics.density
        val w = 34f * d; val h = 46f * d; val r = w / 2 - 2f * d
        val bmp = android.graphics.Bitmap.createBitmap(w.toInt(), h.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val cx = w / 2; val cy = r + 2f * d
        val drop = android.graphics.Path().apply {
            addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
            moveTo(cx - r * 0.62f, cy + r * 0.78f); lineTo(cx, h - 1.5f * d); lineTo(cx + r * 0.62f, cy + r * 0.78f); close()
        }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.FILL; p.color = AColor.parseColor("#EA580C"); c.drawPath(drop, p)
        p.style = android.graphics.Paint.Style.STROKE; p.color = AColor.WHITE; p.strokeWidth = 2.5f * d; p.strokeJoin = android.graphics.Paint.Join.ROUND
        c.drawPath(drop, p)
        val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = AColor.WHITE; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER
            textSize = (if (n >= 10) 13f else 16f) * d
        }
        c.drawText(n.toString(), cx, cy - (tp.descent() + tp.ascent()) / 2, tp)
        return bmp
    }

    /** Puntos de la ruta que se está navegando (asistente «Navegar»), para dejar sus chinchetas puestas. */
    private var wizardPins: List<NavPoint> = emptyList()

    /** Chinchetas en el mapa: mientras marcas los puntos (hasta 10) y durante la ruta que se generó con ellos. */
    private fun updateNavPins() {
        val st = style ?: return
        val pts = when {
            nav.value != null -> wizardPins
            showNav.value || pickingOnMap.value -> navPts.toList()
            else -> emptyList()
        }
        pts.indices.forEach { i -> if (st.getImage("pin-${i + 1}") == null) st.addImage("pin-${i + 1}", pinBitmap(i + 1)) }
        st.getSourceAs<GeoJsonSource>(SRC_NAV_PINS)?.setGeoJson(FeatureCollection.fromFeatures(pts.mapIndexed { i, p ->
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply { addStringProperty("icon", "pin-${i + 1}") }
        }))
    }

    private fun selfLabelBitmap(text: String): android.graphics.Bitmap {
        val d = resources.displayMetrics.density
        val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f * d; typeface = android.graphics.Typeface.DEFAULT_BOLD; color = AColor.parseColor("#1C2230")
        }
        val dot = "● "
        val padH = 12f * d; val hgt = 30f * d
        val wid = padH * 2 + tp.measureText(text)
        val bmp = android.graphics.Bitmap.createBitmap(wid.toInt() + 4, hgt.toInt() + 4, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val r = android.graphics.RectF(2f, 2f, wid + 2f, hgt + 2f)
        val bg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(242, 255, 252, 246) }
        c.drawRoundRect(r, hgt / 2, hgt / 2, bg)
        bg.style = android.graphics.Paint.Style.STROKE; bg.strokeWidth = 2f * d; bg.color = AColor.parseColor("#F59E0B")
        c.drawRoundRect(r, hgt / 2, hgt / 2, bg)
        val y = r.centerY() - (tp.descent() + tp.ascent()) / 2
        val dp = android.graphics.Paint(tp).apply { color = AColor.parseColor("#F59E0B") }
        c.drawText(dot, r.left + padH, y, dp)
        c.drawText(text.removePrefix(dot), r.left + padH + tp.measureText(dot), y, tp)
        return bmp
    }

    private fun updateSelfLabel(loc: android.location.Location) {
        val nick = GroupManager.savedNick().ifBlank { "Tú" }
        lastSelfLoc = loc
        if (loc.hasBearing() && loc.hasSpeed() && loc.speed > 3f) lastSelfHeading = loc.bearing.toDouble()
        drawSelf(loc)
    }

    private fun drawSelf(loc: android.location.Location) {
        val nick = GroupManager.savedNick().ifBlank { "Tú" }
        val key = "$nick|${Ts.dark}"
        if (key != selfLabelKey) style?.let { st -> selfLabelKey = key; st.addImage("self-label", selfLabelBitmap("● $nick (tú)")) }
        style?.getSourceAs<GeoJsonSource>(SRC_SELF)?.setGeoJson(
            Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)).apply {
                addStringProperty("label", " ● $nick (tú) ")
                addNumberProperty("heading", lastSelfHeading)
            }
        )
    }

    private fun updateGroupLayers(g: GroupState) {
        val st = style ?: return
        val now = System.currentTimeMillis()
        val features = g.peers.values.map { p ->
            val stale = now - p.lastSeen > 120_000
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
                addStringProperty("kind", "rider")
                addStringProperty("label", if (p.speedKmh > 2) "${p.nick} · ${p.speedKmh} km/h" else p.nick)
                addStringProperty("icon", when { p.sos -> "rider-sos"; stale -> "rider-stale"; else -> "rider-" + riderColor(p.peerId) })
                addNumberProperty("heading", p.heading)
            }
        } + g.waypoints.map { w ->
            Feature.fromGeometry(Point.fromLngLat(w.lon, w.lat)).apply {
                // Las incidencias, con el rombo de las obras; los demás puntos, con un círculo
                addStringProperty("kind", if (w.incident) "rider" else "wp")
                if (w.incident) { addStringProperty("icon", "incident"); addNumberProperty("heading", 0) }
                addStringProperty("label", "${if (w.incident) IncidentWatch.what(w) else w.label} (${w.author})")
                addStringProperty("color", "#F59E0B")
            }
        }
        st.getSourceAs<GeoJsonSource>(SRC_GROUP)?.setGeoJson(FeatureCollection.fromFeatures(features))
        // Tu propia ruta (o la del grupo que ya sigues) ya se pinta como ruta de navegación con tu color:
        // si se pintara también la del grupo, discontinua encima, saldría a tramos de dos colores
        val route = g.route?.takeUnless { r -> r.author == g.nick || (nav.value != null && navTitle.value == r.title) }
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

    /** Color de la pista elegido por el usuario: se aplica al momento a la ruta y al GPX del mapa. */
    private fun setRouteColor(c: String) {
        routeColor.value = c; savePrefs()
        navColor.value = c
        style?.getLayer(LAYER_ROUTE)?.setProperties(PropertyFactory.lineColor(AColor.parseColor(c)))
        style?.getLayer(LAYER_GPX)?.setProperties(PropertyFactory.lineColor(AColor.parseColor(c)))
        val n = NavState.state.value
        if (n.points.isNotEmpty()) { NavState.start(n.points, n.title, c); NavState.update(n.info) }
        toast("🎨 Color de la pista cambiado")
    }

    private fun startNavigation(points: List<TrackPoint>, title: String, @Suppress("UNUSED_PARAMETER") profileColor: String, pendingStops: List<Pair<Double, Double>>, fit: Boolean, review: LegalReview? = null) {
        val color = routeColor.value
        val route = NavRoute(points)
        nav.value = route
        NavState.start(points, title, color)
        navAlongM.value = 0.0
        mapView.post { applyTrackingPadding() }
        navTitle.value = title
        navColor.value = color
        navStops = pendingStops
        if (fit) { wizardPins = emptyList(); updateNavPins() } // ruta nueva: sus chinchetas las pone quien la generó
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
        // Como en la PWA: toda ruta nueva (BRouter, circular, asistente, GPX, guardada) se comparte con el grupo.
        // No se comparten los recálculos por desvío (fit = false) ni seguir la ruta de otro.
        if (fit) shareWithGroup(points, title, color)
        updateGroupLayers(GroupManager.state.value)
        if (review != null) setLegal(review) else {
            if (fit) legalBarriers = emptyList()
            startLegal(points, title, gpxOnly = false, open = fit)
        }
        TrackRepository.state.value.location?.let { onNavLocation(it) }
    }

    private fun shareWithGroup(points: List<TrackPoint>, title: String, color: String) {
        if (GroupManager.state.value.code == null || points.size < 2) return
        GroupManager.shareRoute(points, title, color)
        toast(getString(R.string.route_shared))
    }

    private fun stopNavigation() {
        blockedNogos.clear()
        legalBarriers = emptyList()
        nav.value = null
        clearLegal()
        NavState.stop()
        navAlongM.value = 0.0
        applyTrackingPadding()
        navInfo.value = null
        navStops = emptyList()
        wizardPins = emptyList(); updateNavPins()
        updateGroupLayers(GroupManager.state.value)
        style?.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    }

    private fun onNavLocation(loc: android.location.Location) {
        val route = nav.value ?: return
        val prog = route.project(loc.latitude, loc.longitude, lastSegment)
        lastSegment = prog.segment
        navAlongM.value = prog.alongM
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
        NavState.update(navInfo.value)

        if (remaining < 30) {
            speak(getString(R.string.arrived))
            toast(getString(R.string.arrived))
            stopNavigation()
            return
        }
        if (offRouteCount == 3) {
            if (offRouteAlert.value) speakOnce("off-${prog.segment / 50}", getString(R.string.off_route))
            if (navStops.isNotEmpty()) reroute(loc)
        }
        if (offRouteCount < 3) warnForbiddenAhead(route, prog.alongM)
        if (tbtOn.value && turn != null && toTurn != null && offRouteCount < 3) {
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

    /** «Camino cortado»: prohíbe el tramo del track que tienes justo delante y busca el desvío más corto
     *  (aunque haya que dar la vuelta) para volver a entrar en el track más adelante. */
    private fun roadBlocked() {
        val route = nav.value ?: return
        val loc = TrackRepository.state.value.location ?: run { toast("Sin posición GPS todavía"); return }
        if (rerouting) return
        val prog = route.project(loc.latitude, loc.longitude, lastSegment)
        val along = prog.alongM
        val left = route.lengthM - along
        if (left < 80) { toast("Ya estás llegando al final del track"); return }
        // Zona prohibida: el track justo por delante, sin tocar tu posición (si no, BRouter no puede salir)
        val gap = (prog.offRouteM + 25.0).coerceAtLeast(35.0)
        val cut = route.pointAt(along + gap + 30.0)
        blockedNogos += Triple(cut.lat, cut.lon, 30.0)
        TrackRepository.mark("cortado", TrackPoint(cut.lat, cut.lon))
        val nogos = blockedNogos.toList()
        val prof = profile.value
        val title = navTitle.value; val color = navColor.value; val stops = navStops
        val rejoins = listOf(250.0, 600.0, 1200.0, 2500.0, 5000.0).map { along + gap + 60.0 + it }.filter { it < route.lengthM - 10 }
            .ifEmpty { listOf(route.lengthM) }
        rerouting = true
        navBusy.value = "Buscando desvío…"
        speak("Camino cortado. Buscando un desvío para volver al track")
        lifecycleScope.launch {
            val results = withContext(Dispatchers.IO) {
                rejoins.map { m ->
                    async {
                        val p = route.pointAt(m)
                        runCatching { Brouter.route(listOf(loc.latitude to loc.longitude, p.lat to p.lon), prof, nogos = nogos, polylines = Legal.limit(legalBarriers)) }.getOrNull()?.let { m to it }
                    }
                }.awaitAll().filterNotNull()
            }
            rerouting = false
            navBusy.value = null
            if (nav.value !== route) return@launch
            // El mejor: el desvío más corto, penalizando el trozo de track que te saltas
            val best = results.minByOrNull { (m, r) -> r.lengthM + 0.5 * (m - along) }
            if (best == null) {
                blockedNogos.removeAt(blockedNogos.size - 1)
                toast("No encuentro un desvío. Prueba otra vez un poco más adelante")
                speak("No encuentro un desvío")
                return@launch
            }
            val (m, r) = best
            startNavigation(r.points + route.pointsFrom(m), title, color, stops, fit = false)
            if (GroupManager.state.value.route?.author == GroupManager.state.value.nick) shareWithGroup(r.points + route.pointsFrom(m), title, color)
            val txt = "Desvío de ${Geo.formatDistance(r.lengthM)} para volver al track"
            toast("⛔ $txt"); speak(txt)
        }
    }

    private fun reroute(loc: android.location.Location) {
        if (rerouting) return
        rerouting = true
        val pending = navStops
        val prof = profile.value
        val barriers = legalBarriers
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val fetch = { lines: String -> Brouter.route(listOf(loc.latitude to loc.longitude) + pending, prof, polylines = lines) }
                    val legalMap = if (legalOn.value) Updates.map(this@MainActivity) else null
                    if (legalMap == null) fetch(Legal.limit(barriers))
                    else Legal.legalRoute(barriers, { legalMap.around(listOf(it), Updates.rules(this@MainActivity)) }, fetch)
                }
            }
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
                if (legal.value?.gpxOnly == true) clearLegal()
                showGpxOnMap(gpx, fit = true)
                refreshRoutes()
                gpxJoin.value = gpx
                toast(getString(R.string.gpx_loaded, gpx.name ?: "", Geo.formatDistance(Geo.lengthM(gpx.allPoints))))
            }.onFailure { toast(getString(R.string.gpx_error, it.message ?: "")) }
        }
    }

    private fun loadSavedRoute(f: File) {
        lifecycleScope.launch {
            val gpx = withContext(Dispatchers.IO) { runCatching { Gpx.parse(f.readText()) }.getOrNull() }
            if (gpx == null) { toast(getString(R.string.gpx_error, f.name)); return@launch }
            loadedGpx.value = gpx.copy(name = gpx.name ?: f.nameWithoutExtension)
            if (legal.value?.gpxOnly == true) clearLegal()
            showGpxOnMap(gpx, fit = true)
            gpxJoin.value = loadedGpx.value
        }
    }

    private fun refreshRoutes() {
        savedRoutes.value = routesDir.listFiles { f -> f.extension.equals("gpx", true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    private fun toggleRecording() {
        if (TrackRepository.state.value.recording) {
            val pts = TrackRepository.stopRecording()
            lastMarks = TrackRepository.state.value.marks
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

    /** Un toque en marcha: se guarda el sitio y la hora, sin preguntar nada. Lo que ha pasado lo pregunta PlanRutero al analizar la salida. */
    private fun markIncident() {
        when (TrackRepository.mark()) {
            TrackRepository.Marked.YES -> {
                val g = GroupManager.state.value
                when {
                    g.code == null -> { speakAlert("Incidencia marcada"); toast("⚠️ Incidencia marcada. Al acabar, PlanRutero te pregunta qué ha pasado") }
                    g.brokersOnline == 0 -> { speakAlert("Incidencia marcada. Aviso al grupo cuando haya cobertura"); toast("⚠️ Marcada. Se avisa al grupo cuando haya cobertura") }
                    else -> { speakAlert("Incidencia marcada. Aviso enviado al grupo"); toast("⚠️ Marcada y avisada al grupo") }
                }
            }
            TrackRepository.Marked.REPEATED -> {}
            TrackRepository.Marked.NO_GPS -> { speakAlert("Sin señal de GPS"); toast("No hay buena señal de GPS. Prueba otra vez en unos segundos") }
            TrackRepository.Marked.NOT_RECORDING -> toast("Solo se pueden marcar mientras se graba la salida")
        }
    }

    private fun saveRecorded(name: String, desc: String = "", upload: Boolean = false, mounted: Boolean = false) {
        val pts = lastRecorded
        val marks = lastMarks
        val file = File(routesDir, safeFileName(name) + ".gpx")
        lifecycleScope.launch(Dispatchers.IO) {
            val id = Rides.newRideId()
            val gpx = Gpx.write(name, pts, desc = desc, ride = Gpx.RideTag(id, mounted, upload), marks = marks)
            file.writeText(gpx)
            Rides.toCommonFolder(file.name, gpx)
            val sent = if (!upload) null else runCatching { Rides.enqueue(id, name, gpx, mounted) }.onFailure { AppLog.log("salidas", "No se pudo poner en cola: ${it.javaClass.simpleName}") }
            withContext(Dispatchers.Main) {
                refreshRoutes()
                TrackRepository.clearTrack()
                toast(getString(R.string.saved_as, file.name) + when {
                    sent == null -> ""
                    sent.getOrNull() == true -> ". PlanRutero la está analizando"
                    sent.isSuccess -> ". Se sube sola en cuanto haya conexión"
                    else -> ". No se ha podido preparar la subida"
                })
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

    // ---------- Pantallas copiadas de la PWA: lógica de apoyo ----------

    data class NavPoint(val lat: Double, val lon: Double, val name: String)
    data class PlaceHit(val name: String, val lat: Double, val lon: Double)

    /** Al abrir la app se graba sola. Al entrar al mapa, además, se centra. */
    private fun startRideIfNeeded() {
        if (TrackRepository.state.value.recording) { recenter(); return }
        if (!hasLocationPermission()) { requestPermissions(); return }
        fuelNotified = 0
        TrackRepository.startRecording(auto = true)
        TrackingService.start(this)
        recenter()
    }

    /** Termina la salida: para la grabación y, si hay recorrido, pregunta si se guarda. */
    private fun finishRide(thenLobby: Boolean) {
        val pts = if (TrackRepository.state.value.recording) TrackRepository.stopRecording() else TrackRepository.state.value.points
        lastMarks = TrackRepository.state.value.marks
        TrackingService.start(this)
        if (pts.size >= 5 || Geo.lengthM(pts) >= 200) {
            lastRecorded = pts
            afterSaveGoLobby = thenLobby
            pendingSaveName.value = ""
        } else {
            TrackRepository.clearTrack()
            if (thenLobby) showLobby.value = true
        }
    }

    private fun onBackArrow() {
        if (GroupManager.state.value.code != null) showLeave.value = true else finishRide(thenLobby = true)
    }

    private fun leaveGroupNow() {
        VoiceChat.setMode(VoiceMode.OFF)
        GroupManager.leave()
        finishRide(thenLobby = true)
    }

    private fun toggleFullscreen() {
        fullscreen.value = !fullscreen.value
        applySystemBars()
    }

    /** La barra de navegación de Android (atrás, inicio, recientes) se oculta siempre: aparece deslizando
     *  desde el borde y se vuelve a esconder sola. En pantalla completa se oculta también la barra de estado. */
    private fun applySystemBars() {
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        if (fullscreen.value) c.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        else c.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        toast("Copiado")
    }

    /** Abre WhatsApp con el texto; si no está instalado, el menú de compartir. */
    private fun shareWhatsApp(text: String) {
        val wa = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage("com.whatsapp")
        try { startActivity(wa) } catch (_: Exception) { shareText(text) }
    }

    private fun openInGoogleMaps(lat: Double, lon: Double) {
        val url = String.format(Locale.ROOT, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", lat, lon)
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun openMyPositionInGoogleMaps() {
        val p = currentPos() ?: run { toast(getString(R.string.no_gps_yet)); return }
        openInGoogleMaps(p.first, p.second)
    }

    /** Código QR del enlace de invitación (ZXing). */
    private fun qrBitmap(text: String, size: Int = 720): android.graphics.Bitmap {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
        val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) AColor.BLACK else AColor.WHITE }
        return android.graphics.Bitmap.createBitmap(px, size, size, android.graphics.Bitmap.Config.ARGB_8888)
    }

    /** Búsqueda de lugares con Nominatim, como la PWA. */
    private suspend fun searchPlaces(q: String): List<PlaceHit> = withContext(Dispatchers.IO) {
        val url = java.net.URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&accept-language=es&q=" + java.net.URLEncoder.encode(q, "UTF-8"))
        val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000; setRequestProperty("User-Agent", "TrailSync-Android")
        }
        conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.let { body ->
            val arr = org.json.JSONArray(body)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PlaceHit(o.optString("display_name"), o.optString("lat").toDouble(), o.optString("lon").toDouble())
            }
        }
    }

    /** Coordenadas en decimal, en grados-minutos-segundos o dentro de un enlace de Google Maps. */
    private fun parseCoords(text: String): Pair<Double, Double>? {
        val t = text.trim()
        Regex("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)").find(t)?.let { return it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }
        Regex("[?&](?:q|query|ll|destination)=(-?\\d+\\.?\\d*)[ ,%2C]+(-?\\d+\\.?\\d*)").find(t)?.let { return it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }
        val dms = Regex("(\\d+)[°º]\\s*(\\d+)['′]\\s*([\\d.]+)?[\"″]?\\s*([NSns])[,\\s]+(\\d+)[°º]\\s*(\\d+)['′]\\s*([\\d.]+)?[\"″]?\\s*([EWOewo])").find(t)
        if (dms != null) {
            val g = dms.groupValues
            fun v(d: String, m: String, s: String) = d.toDouble() + m.toDouble() / 60 + (s.toDoubleOrNull() ?: 0.0) / 3600
            val lat = v(g[1], g[2], g[3]) * if (g[4].equals("S", true)) -1 else 1
            val lon = v(g[5], g[6], g[7]) * if (g[8].uppercase() in listOf("W", "O")) -1 else 1
            return lat to lon
        }
        Regex("(-?\\d{1,2}\\.\\d+)\\s*[, ;]\\s*(-?\\d{1,3}\\.\\d+)").find(t)?.let {
            val lat = it.groupValues[1].toDouble(); val lon = it.groupValues[2].toDouble()
            if (lat in -90.0..90.0 && lon in -180.0..180.0) return lat to lon
        }
        return null
    }

    /** Ruta del asistente Navegar: destino, o ida y vuelta pasando por las paradas. */
    private fun generateWizardRoute() {
        val from = currentPos() ?: run { toast(getString(R.string.no_gps_yet)); return }
        val pts = navPts.toList()
        if (pts.isEmpty()) { toast("Añade al menos un punto"); return }
        val prof = profile.value
        val chain = listOf(from) + pts.map { it.lat to it.lon } + if (navMode.value == "loop") listOf(from) else emptyList()
        navBusy.value = getString(R.string.calculating)
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Brouter.route(chain, prof) } }
            navBusy.value = null
            r.onSuccess { res ->
                showNav.value = false; navStep.value = 1
                val title = (if (navMode.value == "loop") "Ida y vuelta" else pts.last().name.take(40)) + " · " + Geo.formatDistance(res.lengthM)
                startNavigation(res.points, title, prof.color, chain.drop(1), fit = true)
                wizardPins = pts; updateNavPins()
            }.onFailure { toast(getString(R.string.route_error, it.message ?: "")) }
        }
    }

    /** Opciones al cargar un GPX: ir al principio, al punto más cercano o solo mostrarlo. */
    private fun startGpxJoin(g: GpxData, mode: String) {
        gpxJoin.value = null
        val track = g.allPoints
        val title = g.name ?: "Ruta GPX"
        if (mode == "only") { shareWithGroup(track, title, routeColor.value); if (nav.value == null) startLegal(track, title, gpxOnly = true, open = true); return }
        val from = currentPos() ?: run { startNavigation(track, title, routeColor.value, emptyList(), fit = true); return }
        val idx = if (mode == "start") 0 else track.indices.minByOrNull { Geo.distanceM(from.first, from.second, track[it].lat, track[it].lon) } ?: 0
        val rest = track.drop(idx)
        navBusy.value = getString(R.string.calculating)
        lifecycleScope.launch {
            val link = withContext(Dispatchers.IO) { runCatching { Brouter.route(listOf(from, rest.first().lat to rest.first().lon), profile.value).points }.getOrNull() }
            navBusy.value = null
            val full = (link ?: listOf(TrackPoint(from.first, from.second), rest.first())) + rest
            startNavigation(full, title, routeColor.value, emptyList(), fit = true)
        }
    }

    /** Aviso de repostaje cada N km recorridos (planificador de la PWA). */
    private fun checkFuel(distanceM: Double) {
        if (!fuelOn.value) return
        val every = fuelKm.value * 1000.0
        val n = (distanceM / every).toInt()
        if (n > fuelNotified) {
            fuelNotified = n
            speakAlert("Llevas ${n * fuelKm.value} kilómetros. Toca repostar.")
            toast("⛽ ${n * fuelKm.value} km: toca repostar")
        }
    }

    /** Aviso si un compañero lleva más de 2 minutos sin dar posición. */
    private fun checkLaggards(g: GroupState) {
        if (!lagAlert.value) return
        val now = System.currentTimeMillis()
        g.peers.values.forEach { p ->
            val late = now - p.lastSeen > 120_000
            if (late && lagWarned.add(p.peerId)) speakAlert("${p.nick} se ha retrasado")
            if (!late) lagWarned.remove(p.peerId)
        }
    }

    /** En marcha mantiene siempre la vista elegida en «Vistas y zoom»: inclinación, zoom (por tramos de velocidad
     *  o fijo) y, en NORTE, el norte arriba. Si tocas el mapa con los dedos, se respeta 30 s y luego vuelve. */
    private fun dynamicZoom(loc: android.location.Location) {
        val m = map ?: return
        val lc = m.locationComponent
        if (!lc.isLocationComponentActivated || !following.value) return
        val now = System.currentTimeMillis()
        val cam = m.cameraPosition
        if (now - userGestureAt >= 30_000) {
            val t = compassTilt()
            if (kotlin.math.abs(cam.tilt - t) > 1.0) lc.tiltWhileTracking(t, 800)
            if (compassMode.value == 0 && kotlin.math.abs(normBearing(cam.bearing)) > 0.5) northUp()
        }
        if (now - userZoomAt >= 30_000) {
            val kmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
            val z = if (dynZoom.value) zoomForSpeed(kmh) else viewZoomFor()
            if (kotlin.math.abs(cam.zoom - z) > 0.15 && (z != lastAutoZoom || now - lastZoomCmd > 1500)) {
                lastAutoZoom = z; lastZoomCmd = now; lc.zoomWhileTracking(z, 1200)
            }
        }
    }
    private var lastZoomCmd = 0L
    private var userGestureAt = 0L
    private fun normBearing(b: Double) = ((b % 360) + 540) % 360 - 180

    /** Pone el norte arriba. En modo TRACKING MapLibre no toca el giro, así que lo fijamos nosotros. */
    private fun northUp() {
        val m = map ?: return
        if (kotlin.math.abs(normBearing(m.cameraPosition.bearing)) < 0.1) return
        m.moveCamera(CameraUpdateFactory.bearingTo(0.0))
        bearing.value = 0f
    }

    data class Telemetry(val km: Double, val totalMs: Long, val movingMs: Long, val maxKmh: Double, val avgKmh: Double,
                         val maxEle: Double?, val minEle: Double?, val up: Double, val down: Double, val maxIncl: Double, val minIncl: Double)

    private fun telemetry(s: TrackState, now: Long): Telemetry {
        val pts = s.points
        var moving = 0L; var up = 0.0; var down = 0.0; var maxI = 0.0; var minI = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val d = Geo.distanceM(a.lat, a.lon, b.lat, b.lon)
            val dt = (b.time ?: 0L) - (a.time ?: 0L)
            if (dt in 1..60_000 && d / (dt / 1000.0) > 1.0) moving += dt
            if (a.ele != null && b.ele != null) {
                val de = b.ele - a.ele
                if (de > 0) up += de else down -= de
                if (d > 15) { val pct = de / d * 100; if (pct > maxI) maxI = pct; if (pct < minI) minI = pct }
            }
        }
        val eles = pts.mapNotNull { it.ele }
        val total = s.startedAt?.let { now - it } ?: 0L
        val km = s.distanceM / 1000.0
        return Telemetry(km, total, moving, s.maxSpeedMs * 3.6, if (moving > 0) km / (moving / 3_600_000.0) else 0.0,
            eles.maxOrNull(), eles.minOrNull(), up, down, maxI.coerceAtMost(60.0), minI.coerceAtLeast(-60.0))
    }

    private val exportLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) lifecycleScope.launch(Dispatchers.IO) {
            contentResolver.openOutputStream(uri)?.use { it.write(("TrailSync Nativa ${BuildConfig.VERSION_NAME}\n" + AppLog.dump()).toByteArray()) }
            withContext(Dispatchers.Main) { toast(getString(R.string.exported)) }
        }
    }

    private fun shareLogWhatsApp() {
        val text = "TrailSync Nativa ${BuildConfig.VERSION_NAME}\n" + AppLog.dump().takeLast(60_000)
        shareWhatsApp(text)
    }

    /** Exporta el recorrido grabado hasta ahora (con los puntos del grupo como incidencias). */
    private fun exportCurrentTrack() {
        val pts = TrackRepository.state.value.points
        if (pts.size < 2) { toast(getString(R.string.track_too_short)); return }
        lastRecorded = pts
        exportGpx.launch(safeFileName("TrailSync " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date())) + ".gpx")
    }

    /** Guarda la ruta activa (navegación o GPX cargado) en Track y GPX. */
    private fun saveActiveRouteToFavorites() {
        val (pts, name) = activeRoutePoints() ?: run { toast("No hay ninguna ruta activa"); return }
        val n = safeFileName(name.ifBlank { "Ruta" })
        lifecycleScope.launch(Dispatchers.IO) {
            File(routesDir, "$n.gpx").writeText(Gpx.write(n, pts))
            withContext(Dispatchers.Main) { refreshRoutes(); toast(getString(R.string.saved_as, "$n.gpx")) }
        }
    }

    /** Nombre en castellano de un país del servidor (Canarias y Kosovo no son países ISO estándar). */
    private fun serverCountryName(cc: String): String = when (cc.uppercase()) {
        "IC" -> "Canarias"
        "XK" -> "Kosovo"
        "GB" -> "Reino Unido"
        "BA" -> "Bosnia y Herzegovina"
        "MK" -> "Macedonia del Norte"
        "CZ" -> "Chequia"
        else -> countryName(cc.uppercase())
    }

    private fun countryName(cc: String): String = Locale("", cc).getDisplayCountry(Locale("es", "ES")).replaceFirstChar { it.uppercase() }
    private fun countryFlag(cc: String): String = String(Character.toChars(0x1F1E6 + cc[0].code - 65)) + String(Character.toChars(0x1F1E6 + cc[1].code - 65))


    // ---------- Interfaz (copia de las pantallas de la PWA) ----------

    @Composable
    private fun Screen() {
        val s by TrackRepository.state.collectAsStateWithLifecycle()
        val gs by GroupManager.state.collectAsStateWithLifecycle()
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) { delay(1000); now = System.currentTimeMillis() }
        }
        val ring = if (gloveMode.value && nav.value != null) 68.dp else 60.dp
        Box(Modifier.fillMaxSize().background(Ts.bg)) {
            Column(Modifier.fillMaxSize()) {
                val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                if (!fullscreen.value && !(landscape && nav.value != null)) TopBar(gs)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                    if (fullscreen.value) Box(Modifier.statusBarsPadding())

                    // Borde rojo y aviso fijo cuando alguien pide parar (#stopScreenGlowBorder / #stopPersistentBanner)
                    gs.stopAlert?.let { text ->
                        Box(Modifier.fillMaxSize().border(4.dp, Color(0xFFFF2A2A), RoundedCornerShape(26.dp)))
                        Surface(
                            onClick = { GroupManager.clearStop(gs.stopIsMine) },
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                            shape = RoundedCornerShape(50), color = Ts.panel.copy(alpha = 0.96f), contentColor = Ts.text,
                            border = BorderStroke(2.dp, Color(0xFFEF4444)), shadowElevation = 10.dp,
                        ) {
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).background(Color(0xFFEF4444), CircleShape))
                                Spacer(Modifier.width(9.dp))
                                Text(text, fontWeight = FontWeight.Black, fontSize = 14.sp, maxLines = 1)
                            }
                        }
                    }

                    // Incidencia que ha marcado otro del grupo: al llegar y otra vez al acercarse. Se quita tocándola
                    gs.incidentAlert?.let { a ->
                        Box(Modifier.fillMaxSize().border(4.dp, Color(0xFFF59E0B), RoundedCornerShape(26.dp)))
                        Surface(
                            onClick = { GroupManager.dismissIncident() },
                            modifier = Modifier.align(Alignment.TopCenter).offset(x = if (landscape) 90.dp else 0.dp).padding(top = if (gs.stopAlert != null) 64.dp else 12.dp, start = 12.dp, end = 12.dp)
                                .widthIn(max = if (landscape) 380.dp else 600.dp),
                            shape = RoundedCornerShape(50), color = Color(0xFFFFCC00), contentColor = Color(0xFF14181D),
                            border = BorderStroke(2.dp, Color(0xFF14181D)), shadowElevation = 10.dp,
                        ) {
                            Text(IncidentWatch.banner(a), Modifier.padding(horizontal = 18.dp, vertical = 9.dp), fontWeight = FontWeight.Black, fontSize = 16.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }

                    SosAlert(gs, Modifier.align(Alignment.Center).padding(24.dp))
                    // Los botones y datos sobre el mapa ya van en proporción a la pantalla: la «letra grande» del
                    // sistema no los agranda, porque cortaba sus textos (DÍA, BLOQ, STOP, km/h…)
                    val dens = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, 1f)
                    ) {
                        // Durante el repaso legal solo se ve el mapa: los botones y el giro taparían la ruta
                        if (legal.value.let { it == null || it.screen == LegalScreen.CLOSED }) MapOverlay(s, gs, now)
                    }

                    if (showMenu.value) QuickMenu(gs)
                    LegalOverlay()
                }
            }
            if (showDisplayMenu.value) DisplayMenu()
            if (rainLock.value) RainLock(s, now)
            if (showLobby.value) Lobby(gs)
        }

        plannerDest.value?.let { RoutePlanner(it) }
        if (showNav.value) NavWizard()
        if (showLoop.value) LoopDialog()
        if (showGroup.value) GroupDialog()
        if (showQr.value) QrDialog()
        if (showFamily.value) FamilyDialog()
        if (showLeave.value) LeaveDialog()
        if (showStopReasons.value) StopReasonsDialog()
        if (showSosSent.value) SosSentDialog()
        if (showWaypoint.value) WaypointDialog()
        if (showOffline.value) OfflineDialog()
        if (showSummary.value) SummaryDialog()
        if (showPois.value) PoiDialog()
        if (showSettings.value) SettingsDialog()
        if (showViewSettings.value) ViewSettingsScreen()
        if (showObd.value) ObdDialog { showObd.value = false }
        if (showLayers.value) LayersDialog()
        if (nav.value == null) { UpdateDialog(); LegalUpdateDialog() }
        if (showRoutes.value) TracksDialog()
        if (showTelemetry.value) TelemetryDialog(s, now)
        if (showLog.value) LogDialog()
        if (showGoto.value) GotoDialog()
        if (showPlaceSearch.value) PlaceSearchDialog()
        gpxJoin.value?.let { GpxJoinDialog(it) }
        pendingSaveName.value?.let { SaveFinishedDialog(it) }
    }

    /** Barra superior: los 6 botones y el título se reparten el ancho de la pantalla (en proporción, no en
     *  píxeles fijos), así que en un móvil pequeño o con letra grande no desaparece ninguno ni se pisan,
     *  y en uno grande no se quedan diminutos. */
    @Composable
    private fun TopBar(gs: GroupState) {
        Surface(color = Ts.bg, contentColor = Ts.text, shadowElevation = 1.dp) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp)) {
                val w = maxWidth
                // 6 botones de ~11 % del ancho cada uno (en horizontal, del alto que haya) y el resto para el título
                val slot = (w * 0.11f).coerceIn(36.dp, 64.dp)
                val icon = slot * 0.54f
                val density = androidx.compose.ui.platform.LocalDensity.current
                // Tamaño del texto en proporción al botón, sin que lo agrande la «letra grande» del sistema
                val titleSize = with(density) { (slot * 0.38f).toSp() }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TopIconRes(R.drawable.ic_back, desc = "Atrás", tint = Ts.text, slot = slot, icon = icon) { onBackArrow() }
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (gs.code != null) {
                            Surface(onClick = { showGroup.value = true }, shape = RoundedCornerShape(50), color = Ts.card2, border = BorderStroke(1.dp, Ts.accent.copy(alpha = 0.35f))) {
                                Text("#${gs.code}", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Ts.accent, fontWeight = FontWeight.ExtraBold,
                                    fontSize = titleSize, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        } else {
                            Text("TRAILSYNC", fontWeight = FontWeight.Black, fontSize = titleSize, letterSpacing = with(density) { (slot * 0.04f).toSp() }, color = Ts.text,
                                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
                        }
                    }
                    TopIconRes(R.drawable.ic_search, desc = "Buscar", tint = null, slot = slot, icon = icon) { showPlaceSearch.value = true }
                    TopIconRes(R.drawable.ic_family, desc = "Familia", tint = null, slot = slot, icon = icon) { showFamily.value = true }
                    Surface(onClick = { voiceOn.value = !voiceOn.value; savePrefs() }, shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(slot)) {
                        Box(contentAlignment = Alignment.Center) { Text(if (voiceOn.value) "🔊" else "🔇", fontSize = with(density) { (icon * 0.9f).toSp() }) }
                    }
                    TopIconRes(R.drawable.ic_settings, desc = "Ajustes", tint = Ts.text, slot = slot, icon = icon) { showSettings.value = true }
                    TopIconRes(R.drawable.ic_layers, desc = "Capas", tint = Ts.text, slot = slot, icon = icon) { showLayers.value = true }
                }
            }
        }
    }

    @Composable
    private fun TopIconRes(res: Int, tint: Color?, desc: String = "", slot: androidx.compose.ui.unit.Dp = 46.dp, icon: androidx.compose.ui.unit.Dp = 24.dp, onClick: () -> Unit) {
        Surface(onClick = onClick, shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(slot).semantics { contentDescription = desc }) {
            Box(contentAlignment = Alignment.Center) { Ico(res, icon, tint) }
        }
    }

    @Composable
    private fun SideIconButton(res: Int, label: String, onClick: () -> Unit) {
        Surface(onClick = onClick, modifier = Modifier.size(60.dp), shape = CircleShape, color = Ts.panel, border = BorderStroke(1.dp, Ts.border), shadowElevation = 6.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Ico(res, 20.dp)
                Text(label, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2, maxLines = 1)
            }
        }
    }

    @Composable
    private fun TeleCell(res: Int, value: String, unit: String, modifier: Modifier = Modifier) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Ico(res, 22.dp)
            Spacer(Modifier.width(6.dp))
            Column {
                Text(value, fontSize = 21.sp, fontWeight = FontWeight.Black, color = Ts.text, maxLines = 1)
                Text(unit.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Ts.muted, maxLines = 1)
            }
        }
    }

    /** Botones, tarjeta de giro y telemetría sobre el mapa, con la disposición de la PWA ([v22]):
     *  tamaño de botón según la pantalla; en horizontal todo en una columna a la izquierda,
     *  telemetría 2x2, perfil de la ruta a la derecha y zoom abajo a la derecha. */
    @Composable
    private fun MapOverlay(s: TrackState, gs: GroupState, now: Long) {
        val isLand = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val safe = androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
            if (fullscreen.value || (isLand && nav.value != null)) androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Vertical
            else androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(safe).onGloballyPositioned { overlayCoords = it }) {
            val W = maxWidth; val H = maxHeight
            val land = W > H * 1.15f
            val navigating = nav.value != null
            val btn = if (land) (H * 0.102f).coerceIn(38.dp, 60.dp)
                else (minOf(W, H) * 0.125f).coerceIn(44.dp, 60.dp).let { if (gloveMode.value && navigating) it + 8.dp else it }
            val gap = if (land) (H * 0.022f).coerceIn(5.dp, 14.dp) else 12.dp
            val edge = if (land) 10.dp else 12.dp
            // En horizontal no cabe todo más abajo: el aviso de incidencia va entre las dos columnas de botones
            val topPad = 56.dp * listOfNotNull(gs.stopAlert, gs.incidentAlert?.takeIf { !land }).size
            val speedKmh = (s.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f
            val obd = ObdManager.config.collectAsStateWithLifecycle().value.enabled

            val compass: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(onClick = { cycleCompass() }, shape = CircleShape, color = Color(0xFFBAE6FD), shadowElevation = 6.dp, modifier = Modifier.size(btn)) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(Modifier.size(btn * 0.56f).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                                Ico(R.drawable.ic_compass, btn * 0.36f, modifier = Modifier.rotate(-bearing.value))
                            }
                        }
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = Color.White, modifier = Modifier.offset(y = (-7).dp)) {
                        Text(listOf("NORTE", "RUMBO", "3D")[compassMode.value], Modifier.padding(horizontal = 5.dp), fontSize = (btn.value * 0.17f).sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0284C7))
                    }
                }
            }
            val display: @Composable () -> Unit = {
                Surface(onClick = { showDisplayMenu.value = !showDisplayMenu.value }, modifier = Modifier.size(btn), shape = CircleShape,
                    color = if (showDisplayMenu.value) Ts.amber.copy(alpha = 0.25f) else Ts.panel, border = BorderStroke(1.dp, Ts.border), shadowElevation = 6.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(currentDisplay().icon, fontSize = (btn.value * 0.32f).sp, lineHeight = (btn.value * 0.36f).sp)
                        Text(currentDisplay().label, fontSize = (btn.value * 0.16f).sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2, maxLines = 1)
                    }
                }
            }
            val iconBtn: @Composable (Int, String, () -> Unit) -> Unit = { res, label, click ->
                Surface(onClick = click, modifier = Modifier.size(btn), shape = CircleShape, color = Ts.panel, border = BorderStroke(1.dp, Ts.border), shadowElevation = 6.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Ico(res, btn * 0.34f)
                        Text(label, fontSize = (btn.value * 0.17f).sp, fontWeight = FontWeight.ExtraBold, color = Ts.text2, maxLines = 1)
                    }
                }
            }
            val fullscreenBtn: @Composable () -> Unit = {
                RingButton(Ts.ringSky, size = btn, onClick = { toggleFullscreen() }) { Ico(R.drawable.ic_fullscreen, btn * 0.46f, Ts.text) }
            }
            val blockedBtn: @Composable () -> Unit = {
                RingButton(Color(0xFFDC2626), size = btn, onClick = { roadBlocked() }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("⛔", fontSize = (btn.value * 0.30f).sp, lineHeight = (btn.value * 0.34f).sp)
                        Text("CORTADO", fontSize = (btn.value * 0.13f).sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFDC2626), maxLines = 1)
                    }
                }
            }
            val incidentBtn: @Composable () -> Unit = {
                RingButton(Ts.ringOrange, Modifier.semantics { contentDescription = "Marcar incidencia" }, size = btn, onClick = { markIncident() }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("⚠️", fontSize = (btn.value * 0.30f).sp, lineHeight = (btn.value * 0.34f).sp)
                        Text(if (s.marks.isEmpty()) "AVISO" else "AVISO ${s.marks.size}", fontSize = (btn.value * 0.15f).sp, fontWeight = FontWeight.ExtraBold, color = Ts.text, maxLines = 1)
                    }
                }
            }
            val centerBtn: @Composable () -> Unit = {
                RingButton(Ts.ringPurple, size = btn, onClick = { recenter() }) { Ico(R.drawable.ic_center, btn * 0.46f, Ts.purple) }
            }
            val stopBtn: @Composable () -> Unit = {
                Box(Modifier.size(btn).pointerInput(gs.stopIsMine, gs.stopAlert) {
                    detectTapGestures(
                        onTap = {
                            if (gs.stopAlert != null) GroupManager.clearStop(gs.stopIsMine)
                            else { val t = GroupManager.requestStop(); speakAlert(t) }
                        },
                        onLongPress = { showStopReasons.value = true },
                    )
                }) {
                    Surface(Modifier.fillMaxSize(), shape = CircleShape, color = if (gs.stopAlert != null) Color(0xFFFEE2E2) else Ts.panel,
                        border = BorderStroke(3.dp, Ts.ringRed), shadowElevation = 6.dp) {
                        Box(contentAlignment = Alignment.Center) {
                            Ico(R.drawable.ic_stop, btn * 0.56f)
                            Text("STOP", color = Color.White, fontSize = (btn.value * 0.13f).sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
            val menuBtn: @Composable () -> Unit = {
                RingButton(Ts.ringOrange, Modifier.semantics { contentDescription = "Menú" }, filled = showMenu.value, size = btn, onClick = { showMenu.value = !showMenu.value }) {
                    Ico(R.drawable.ic_menu, btn * 0.46f, if (showMenu.value) Color.White else Ts.text)
                }
            }
            val zoomIn = { map?.animateCamera(CameraUpdateFactory.zoomIn(), 250); userZoomAt = System.currentTimeMillis() }
            val zoomOut = { map?.animateCamera(CameraUpdateFactory.zoomOut(), 250); userZoomAt = System.currentTimeMillis() }

            if (land) {
                // Con el lector OBD2, la barra de revoluciones va por fuera de los botones: aprovecha el margen que
                // Android deja junto a la cámara y, si la cámara está en ese lado, se pone justo a su derecha
                val railCenter = cutoutRight().let { if (it > 0.dp) it else 4.dp } + RPM_RAIL_WIDTH / 2
                val safeLeft = with(androidx.compose.ui.platform.LocalDensity.current) { safe.getLeft(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toDp() }
                val left = if (obd) maxOf(edge, railCenter + RPM_RAIL_WIDTH / 2 + 4.dp - safeLeft) else edge
                if (obd) RpmRail(true, Modifier.align(Alignment.TopStart).offset(x = railCenter - RPM_RAIL_WIDTH / 2 - safeLeft).fillMaxHeight().padding(top = edge + topPad, bottom = edge))
                // Columna izquierda única
                Column(
                    Modifier.align(Alignment.TopStart).fillMaxHeight().padding(start = left, top = edge + topPad, bottom = edge),
                    verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    fullscreenBtn(); display()
                    iconBtn(R.drawable.ic_lock, "BLOQ") { rainLock.value = true }
                    iconBtn(R.drawable.ic_poi, "POIs") { showPois.value = true }
                    Spacer(Modifier.weight(1f))
                    if (navigating) blockedBtn()
                    centerBtn(); stopBtn(); menuBtn()
                }
                // Brújula y perfil de la ruta a la derecha
                Column(
                    Modifier.align(Alignment.TopEnd).padding(end = edge, top = edge + topPad, bottom = btn + edge * 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    compass()
                    nav.value?.let { r -> Spacer(Modifier.height(4.dp)); RouteRail(r, Modifier.weight(1f, fill = false).heightIn(max = H * 0.62f)) }
                }
                // Zoom horizontal abajo a la derecha
                Surface(Modifier.align(Alignment.BottomEnd).padding(end = edge, bottom = edge), shape = RoundedCornerShape(btn * 0.32f),
                    color = Ts.panel, contentColor = Ts.text, shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border)) {
                    Row(Modifier.height(btn * 0.9f), verticalAlignment = Alignment.CenterVertically) {
                        Text("+", Modifier.width(btn).clickable { zoomIn() }, fontSize = (btn.value * 0.5f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Ts.border))
                        Text("−", Modifier.width(btn).clickable { zoomOut() }, fontSize = (btn.value * 0.5f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
                // La columna de la izquierda ya va llena: el botón de incidencia, junto al zoom
                if (s.recording) Box(Modifier.align(Alignment.BottomEnd).padding(end = edge * 2 + btn * 2, bottom = edge)) { incidentBtn() }
                // Telemetría y tarjeta de giro centrada encima
                val teleLeft = left + btn + 8.dp
                Column(
                    Modifier.align(Alignment.BottomStart).padding(start = teleLeft, bottom = edge),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (navigating) NavTelemetryGrid(s, speedKmh, Modifier.width(if (obd) (W * 0.31f).coerceIn(270.dp, 330.dp) else (W * 0.27f).coerceIn(220.dp, 300.dp)))
                    else {
                        if (obd) ObdPanel(Modifier.padding(bottom = 6.dp).width((W * 0.42f).coerceIn(260.dp, 420.dp)))
                        TelemetryPill(s, now, speedKmh, Modifier.width((W * 0.42f).coerceIn(260.dp, 420.dp)).height(56.dp))
                    }
                }
                val card = (H * 0.30f).coerceIn(100.dp, 124.dp)
                if (obd) TurnAndSpeed(speedKmh, card, Modifier.align(Alignment.TopStart).padding(top = edge + topPad, start = teleLeft))
                else navInfo.value?.let { info ->
                    TbtHud(info, Modifier.align(Alignment.TopStart).padding(top = edge + topPad, start = teleLeft + ((W * 0.27f).coerceIn(220.dp, 300.dp) - (H * 0.30f).coerceIn(100.dp, 140.dp)) / 2),
                        (H * 0.30f).coerceIn(100.dp, 140.dp))
                }
                // Con el lector, centrado en el hueco que dejan las dos tarjetas y la brújula
                if (navBusy.value == null) LegalStatusChip(Modifier.align(Alignment.TopCenter).padding(top = edge)
                    .let { if (obd) it.padding(start = teleLeft + card * 2 + 16.dp, end = btn + edge * 2) else it })
                // Avisos de ruta (desvío, cálculo) sin tapar el mapa
                if (!navigating) Box(Modifier.align(Alignment.BottomCenter).padding(start = teleLeft + (W * 0.42f).coerceIn(260.dp, 420.dp) + 8.dp, end = btn * 3 + edge * 3, bottom = edge)) { InfoStrip(gs) }
                else navBusy.value?.let { b -> Surface(Modifier.align(Alignment.TopCenter).padding(top = edge), shape = RoundedCornerShape(50), color = Ts.panel) { Text("⏳ $b", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), color = Ts.accent, fontWeight = FontWeight.Bold) } }
            } else {
                // Vertical: pantalla completa arriba a la izquierda, columna derecha, acciones abajo a la izquierda
                Box(Modifier.align(Alignment.TopStart).padding(start = edge, top = edge + topPad)) { fullscreenBtn() }
                if (obd) {
                    // La barra llena el hueco entre pantalla completa y los botones de abajo, tengan el alto que tengan
                    val top = edge + topPad + btn + 10.dp
                    val room = with(androidx.compose.ui.platform.LocalDensity.current) { leftButtonsTop.value.toDp() } - top - 10.dp
                    if (room >= 90.dp) RpmRail(false, Modifier.align(Alignment.TopStart).padding(start = edge, top = top).height(room))
                }
                Column(
                    Modifier.align(Alignment.TopEnd).padding(top = edge + topPad, end = edge),
                    verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    compass(); display()
                    iconBtn(R.drawable.ic_lock, "BLOQ") { rainLock.value = true }
                    iconBtn(R.drawable.ic_poi, "POIs") { showPois.value = true }
                }
                if (obd) TurnAndSpeed(speedKmh, (W * 0.27f).coerceIn(92.dp, 124.dp), Modifier.align(Alignment.TopCenter).padding(top = edge + topPad))
                else navInfo.value?.let { info ->
                    TbtHud(info, Modifier.align(Alignment.TopCenter).padding(top = edge + topPad), (W * 0.30f).coerceIn(104.dp, 132.dp))
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = edge).padding(bottom = edge)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.onGloballyPositioned { leftButtonsTop.value = overlayCoords?.takeIf { o -> o.isAttached }?.localPositionOf(it, Offset.Zero)?.y ?: 0f }, verticalArrangement = Arrangement.spacedBy(gap)) { if (s.recording) incidentBtn(); if (navigating) blockedBtn(); centerBtn(); stopBtn() }
                        Spacer(Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(btn * 0.32f), color = Ts.panel, contentColor = Ts.text, shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border)) {
                            Column(Modifier.width(btn)) {
                                Text("+", Modifier.fillMaxWidth().clickable { zoomIn() }.padding(vertical = 6.dp), fontSize = (btn.value * 0.5f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Ts.border))
                                Text("−", Modifier.fillMaxWidth().clickable { zoomOut() }.padding(vertical = 6.dp), fontSize = (btn.value * 0.5f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    Spacer(Modifier.height(gap))
                    LegalStatusChip(Modifier.align(Alignment.CenterHorizontally).padding(bottom = gap))
                    if (!navigating) InfoStrip(gs)
                    else navBusy.value?.let { b -> InfoStrip(gs) }
                    if (obd && !navigating) ObdPanel(Modifier.padding(start = btn + 10.dp, bottom = 6.dp).fillMaxWidth())
                    Row(verticalAlignment = Alignment.Bottom) {
                        menuBtn()
                        Spacer(Modifier.width(10.dp))
                        if (navigating) NavTelemetryGrid(s, speedKmh, Modifier.weight(1f))
                        else TelemetryPill(s, now, speedKmh, Modifier.weight(1f).height(btn + 4.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun TelemetryPill(s: TrackState, now: Long, speedKmh: Float, modifier: Modifier) {
        Surface(
            onClick = { showTelemetry.value = true }, modifier = modifier, shape = RoundedCornerShape(32.dp), color = Ts.panel, contentColor = Ts.text,
            shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border),
        ) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Con el lector OBD2 la velocidad va en su tarjeta grande
                if (!ObdManager.config.collectAsStateWithLifecycle().value.enabled) {
                    TeleCell(R.drawable.ic_tele_speed, speedKmh.toInt().toString(), "km/h", Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(30.dp).background(Ts.border))
                }
                TeleCell(R.drawable.ic_tele_alt, s.location?.takeIf { it.hasAltitude() }?.altitude?.let { "${it.toInt()}m" } ?: "--m", "+${s.elevationGainM.toInt()}m", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(30.dp).background(Ts.border))
                TeleCell(R.drawable.ic_tele_dist, String.format(Locale.ROOT, "%.1f km", s.distanceM / 1000.0), s.startedAt?.let { Geo.formatDuration(now - it) } ?: "00:00", Modifier.weight(1f))
            }
        }
    }

    /** Tarjeta del giro y, a su lado, la de velocidad de la moto. */
    @Composable
    private fun TurnAndSpeed(speedKmh: Float, width: androidx.compose.ui.unit.Dp, modifier: Modifier) {
        val info = navInfo.value
        if (info?.offRoute == true) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TbtHud(info, Modifier, width); ObdSpeedCard(speedKmh, width)
            }
        } else Row(modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            info?.let { TbtHud(it, Modifier.fillMaxHeight(), width) }
            ObdSpeedCard(speedKmh, width, Modifier.fillMaxHeight())
        }
    }

    /** Datos de la moto sobre la telemetría cuando no hay ruta en marcha. */
    @Composable
    private fun ObdPanel(modifier: Modifier) {
        if (ObdManager.config.collectAsStateWithLifecycle().value.shown.isEmpty()) return
        Surface(onClick = { showObd.value = true }, modifier = modifier, shape = RoundedCornerShape(18.dp), color = Ts.panel, contentColor = Ts.text,
            shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border)) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { ObdCells() }
        }
    }

    /** Hasta dónde llega por la izquierda el hueco de la cámara (0 si no está en ese lado). */
    @Composable
    private fun cutoutRight(): androidx.compose.ui.unit.Dp {
        if (Build.VERSION.SDK_INT < 28) return 0.dp
        val view = androidx.compose.ui.platform.LocalView.current
        val r = view.rootWindowInsets?.displayCutout?.boundingRects?.filter { it.left < view.width / 4 && it.height() < view.height * 0.8 && it.top > 0 }?.maxOfOrNull { it.right } ?: 0
        return with(androidx.compose.ui.platform.LocalDensity.current) { r.toDp() }
    }

    /** Telemetría 2x2 durante la navegación: desnivel, llegada estimada, velocidad y km que quedan. */
    @Composable
    private fun NavTelemetryGrid(s: TrackState, speedKmh: Float, modifier: Modifier) {
        val remM = navInfo.value?.remainingM ?: nav.value?.let { it.lengthM - navAlongM.value } ?: 0.0
        val eff = if (speedKmh > 12) speedKmh.toDouble() else 42.0
        val mins = maxOf(1, Math.round(remM / 1000.0 / eff * 60).toInt())
        val eta = if (mins >= 60) "~${mins / 60}h ${String.format(Locale.ROOT, "%02d", mins % 60)}m" else "~$mins min"
        val rem = if (remM < 1000) "${remM.toInt()} m" else String.format(Locale.ROOT, "%.1f", remM / 1000)
        Surface(onClick = { showTelemetry.value = true }, modifier = modifier, shape = RoundedCornerShape(18.dp), color = Ts.panel, contentColor = Ts.text,
            shadowElevation = 6.dp, border = BorderStroke(1.dp, Ts.border)) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GridCell(R.drawable.ic_tele_alt, "+${s.elevationGainM.toInt()}m", Color(0xFF16A34A), Modifier.weight(1f))
                    GridCell(R.drawable.ic_tele_time, eta, Color(0xFFEA580C), Modifier.weight(1f))
                }
                if (ObdManager.config.collectAsStateWithLifecycle().value.enabled) {
                    // La velocidad pasa a su tarjeta y su sitio lo ocupan los datos de la moto
                    ObdCells { GridCell(R.drawable.ic_tele_dist, rem, Color(0xFF0369A1), it) }
                } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GridCell(R.drawable.ic_tele_speed, "${speedKmh.toInt()}", Color(0xFF16A34A), Modifier.weight(1f))
                    GridCell(R.drawable.ic_tele_dist, rem, Color(0xFF0369A1), Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    private fun GridCell(res: Int, value: String, valueColor: Color, modifier: Modifier) {
        Surface(modifier.height(36.dp), shape = RoundedCornerShape(12.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(res, 18.dp)
                Spacer(Modifier.weight(1f))
                Text(value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
    }

    /** Barra vertical con el perfil de la ruta: % hecho arriba, longitud abajo y tu posición. */
    @Composable
    private fun RouteRail(r: NavRoute, modifier: Modifier) {
        val pts = r.points
        val segs = remember(r) {
            // 40 tramos con su pendiente media
            val n = 40
            val cum = DoubleArray(pts.size)
            for (i in 1 until pts.size) cum[i] = cum[i - 1] + Geo.distanceM(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            val total = cum.lastOrNull()?.takeIf { it > 0 } ?: 1.0
            (0 until n).map { k ->
                val a = total * k / n; val b = total * (k + 1) / n
                val ia = cum.indexOfFirst { it >= a }.coerceAtLeast(0); val ib = cum.indexOfFirst { it >= b }.let { if (it < 0) pts.lastIndex else it }
                val ea = pts[ia].ele; val eb = pts[ib].ele
                if (ea != null && eb != null && b > a) (eb - ea) / (b - a) * 100 else 0.0
            }
        }
        val frac = (navAlongM.value / r.lengthM.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(8.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                Text("${(frac * 100).toInt()}%", Modifier.padding(horizontal = 5.dp, vertical = 1.dp), fontSize = 11.sp, fontWeight = FontWeight.Black, color = Ts.text)
            }
            Spacer(Modifier.height(4.dp))
            Canvas(Modifier.width(18.dp).weight(1f, fill = false).heightIn(min = 120.dp).fillMaxHeight()) {
                val w = size.width; val h = size.height
                drawRoundRect(Color(0xFF1C2230), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
                val inner = 3.dp.toPx()
                val ih = h - inner * 2
                segs.forEachIndexed { k, g ->
                    // de abajo (salida) hacia arriba (llegada)
                    val y1 = inner + ih * (1 - (k + 1f) / segs.size); val y0 = inner + ih * (1 - k.toFloat() / segs.size)
                    val c = when { g > 6 -> Color(0xFFB45309); g > 2 -> Color(0xFFD6A15B); g < -2 -> Color(0xFF94A3B8); else -> Color(0xFFC9B48A) }
                    drawRect(c, topLeft = androidx.compose.ui.geometry.Offset(inner, y1), size = androidx.compose.ui.geometry.Size(w - inner * 2, y0 - y1))
                }
                val py = inner + ih * (1 - frac)
                drawRect(Color(0x66000000), topLeft = androidx.compose.ui.geometry.Offset(inner, py), size = androidx.compose.ui.geometry.Size(w - inner * 2, h - inner - py))
                drawCircle(Color(0xFFF97316), radius = w / 2.2f, center = androidx.compose.ui.geometry.Offset(w / 2, py))
                drawCircle(Color.White, radius = w / 2.2f, center = androidx.compose.ui.geometry.Offset(w / 2, py), style = Stroke(2.dp.toPx()))
            }
            Spacer(Modifier.height(4.dp))
            Surface(shape = RoundedCornerShape(8.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                Text(String.format(Locale.ROOT, "%.1fk", r.lengthM / 1000), Modifier.padding(horizontal = 5.dp, vertical = 1.dp), fontSize = 11.sp, fontWeight = FontWeight.Black, color = Ts.text)
            }
        }
    }

    /** HUD de navegación paso a paso (tbt-v2 de la PWA): tarjeta oscura con borde ámbar,
     *  flecha naranja grande y la distancia en grande con la unidad pequeña. */
    @Composable
    private fun TbtHud(info: NavInfo, modifier: Modifier, width: androidx.compose.ui.unit.Dp = 120.dp) {
        if (info.offRoute) {
            val off = currentPos()?.let { (la, lo) -> nav.value?.points?.minOfOrNull { Geo.distanceM(la, lo, it.lat, it.lon) } }
            Surface(onClick = { recenter() }, modifier = modifier, shape = RoundedCornerShape(50), color = Color(0xFFDC2626), shadowElevation = 8.dp) {
                Text("🧭 Desvío de ruta" + (off?.let { ": ${it.toInt()} m" } ?: ""), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = Color.White, fontWeight = FontWeight.Black, fontSize = 15.sp)
            }
            return
        }
        val arrive = info.turn?.kind == TurnKind.ARRIVE
        val icon = when (info.turn?.kind) {
            TurnKind.SLIGHT_LEFT -> R.drawable.ic_turn_slight_left
            TurnKind.LEFT, TurnKind.SHARP_LEFT -> R.drawable.ic_turn_sharp_left
            TurnKind.SLIGHT_RIGHT -> R.drawable.ic_turn_slight_right
            TurnKind.RIGHT, TurnKind.SHARP_RIGHT -> R.drawable.ic_turn_sharp_right
            TurnKind.UTURN -> R.drawable.ic_turn_uturn
            TurnKind.ARRIVE -> R.drawable.ic_turn_finish
            null -> R.drawable.ic_turn_straight
        }
        val dist = Geo.formatDistance(info.toTurnM ?: info.remainingM)
        val num = dist.substringBeforeLast(' ')
        val unit = dist.substringAfterLast(' ', "")
        Surface(
            onClick = { info.turn?.let { speak("${NavRoute.spokenDistance(info.toTurnM ?: 0.0)}, ${it.text}") } },
            modifier = modifier.width(width), shape = RoundedCornerShape(18.dp), color = Color(0xFF141917),
            border = BorderStroke(3.dp, if (arrive) Color(0xFF22C55E) else Color(0xFFE8A33D)), shadowElevation = 12.dp,
        ) {
            Column(
                Modifier.border(1.dp, Color(0x33E8A33D), RoundedCornerShape(15.dp)).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Ico(icon, width * 0.5f, if (arrive) Color(0xFF22C55E) else Color(0xFFFF6A3D))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(num, color = Color.White, fontSize = (width.value * 0.32f).sp, fontWeight = FontWeight.Black, lineHeight = (width.value * 0.34f).sp, maxLines = 1)
                    Spacer(Modifier.width(3.dp))
                    Text(unit, Modifier.padding(bottom = 4.dp), color = Color(0xFFAEB4B1), fontSize = (width.value * 0.13f).sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    @Composable
    private fun SosAlert(g: GroupState, modifier: Modifier) {
        val who = g.sosFrom ?: return
        Surface(modifier, shape = RoundedCornerShape(24.dp), color = Ts.panel, contentColor = Ts.text, border = BorderStroke(2.dp, Color(0xFFEF4444)), shadowElevation = 12.dp) {
            Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🆘 S.O.S. de $who", color = Ts.red, fontSize = 22.sp, fontWeight = FontWeight.Black)
                g.peers.values.firstOrNull { it.nick == who }?.let { p ->
                    val d = currentPos()?.let { Geo.formatDistance(Geo.distanceM(it.first, it.second, p.lat, p.lon)) }
                    Text(listOfNotNull(d?.let { "A $it" }, String.format(Locale.ROOT, "%.5f, %.5f", p.lat, p.lon)).joinToString(" · "), color = Ts.text2)
                    Spacer(Modifier.height(10.dp))
                    SolidButton("🗺️ Ver en Google Maps", Ts.blue) { openInGoogleMaps(p.lat, p.lon) }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("🧭 Ir hasta ahí", Ts.orange) {
                        navPts.clear(); navPts += NavPoint(p.lat, p.lon, who); navMode.value = "dest"; generateWizardRoute()
                    }
                }
                Spacer(Modifier.height(8.dp))
                SolidButton("Entendido", Ts.card2, textColor = Ts.text) { GroupManager.dismissSos() }
            }
        }
    }

    /** Menú de las tres rayas (#quickMenuPopover). */
    @Composable
    private fun QuickMenu(gs: GroupState) {
        Box(Modifier.fillMaxSize().background(Color(0x22000000)).clickable { showMenu.value = false }) {
            Surface(
                Modifier.align(Alignment.BottomStart).padding(start = 84.dp, end = 40.dp, bottom = 12.dp).width(320.dp),
                shape = RoundedCornerShape(28.dp), color = Ts.panel, contentColor = Ts.text,
                border = BorderStroke(1.dp, Ts.border), shadowElevation = 12.dp,
            ) {
                Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    fun go(a: () -> Unit) { showMenu.value = false; a() }
                    val sameAsGroup = gs.route?.title == navTitle.value
                    if (nav.value != null) {
                        Surface(shape = RoundedCornerShape(18.dp), color = Ts.card, border = BorderStroke(1.5.dp, Ts.accent.copy(alpha = 0.5f))) {
                            Column(Modifier.padding(12.dp)) {
                                Text("🧭 ${navTitle.value}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Ts.text, maxLines = 1)
                                Text(Geo.formatDistance(nav.value?.lengthM ?: 0.0) + if (sameAsGroup) " · navegando · ruta compartida del grupo" else " · navegando", fontSize = 12.sp, color = Ts.muted)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniPill("Ver ruta") { go { openSummary() } }
                                    MiniPill("⚖️ Legal") { go { openLegal() } }
                                    nav.value?.let { r -> MiniPill("Guardar") { go { saveRouteFile(navTitle.value, r.points) } } }
                                    MiniPill("Terminar", Ts.red) { go { stopNavigation() } }
                                }
                            }
                        }
                    }
                    gs.route?.takeIf { !(nav.value != null && sameAsGroup) }?.let { r ->
                        Surface(shape = RoundedCornerShape(18.dp), color = Ts.card, border = BorderStroke(1.5.dp, Ts.purple.copy(alpha = 0.5f))) {
                            Column(Modifier.padding(12.dp)) {
                                Text("🧭 ${r.title}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Ts.text, maxLines = 1)
                                Text(Geo.formatDistance(Geo.lengthM(r.points)) + " · ruta compartida del grupo", fontSize = 12.sp, color = Ts.muted)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniPill("Ver ruta") { go { openSummaryFor(r.points, r.title) } }
                                    MiniPill("Seguir") { go { startNavigation(r.points, r.title, r.color, emptyList(), fit = false); recenter() } }
                                    MiniPill("Guardar") { go { saveRouteFile(r.title, r.points) } }
                                    MiniPill("✕", Ts.red) { go { GroupManager.clearRoute() } }
                                }
                            }
                        }
                    }
                    MenuCard("👥", Ts.sky, "Grupo", "QR e invitación por WhatsApp") { go { if (gs.code != null) showQr.value = true else showLobby.value = true } }
                    MenuCard("🧭", Ts.accent, "Navegar", "Destino o ida y vuelta") { go { navStep.value = 1; showNav.value = true } }
                    MenuCard("⭐", Ts.amber, "Track y GPX", "Guardados e importar") { go { refreshRoutes(); showRoutes.value = true } }
                    MenuCard("🗺️", Ts.green, "Descarga de mapas", "Países sin conexión") { go { refreshOffline(); showOffline.value = true } }
                }
            }
        }
    }

    @Composable
    private fun MiniPill(text: String, color: Color = Ts.text, onClick: () -> Unit) {
        Surface(onClick = onClick, shape = RoundedCornerShape(50), color = Ts.card2, border = BorderStroke(1.dp, Ts.border)) {
            Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = color)
        }
    }

    private fun openSummaryFor(points: List<TrackPoint>, title: String) {
        summaryTitle.value = title
        summary.value = null
        showSummary.value = true
        lifecycleScope.launch { summary.value = withContext(Dispatchers.IO) { RouteSummary.build(points) } }
    }

    private fun saveRouteFile(name: String, points: List<TrackPoint>) {
        val n = safeFileName(name)
        lifecycleScope.launch(Dispatchers.IO) {
            File(routesDir, "$n.gpx").writeText(Gpx.write(n, points))
            withContext(Dispatchers.Main) { refreshRoutes(); toast(getString(R.string.saved_as, "$n.gpx")) }
        }
    }

    /** Tira con la ruta activa y el GPX cargado, sobre la telemetría. */
    @Composable
    private fun InfoStrip(gs: GroupState) {
        val rows = mutableListOf<@Composable () -> Unit>()
        if (nav.value != null) rows += {
            StripRow("🧭 " + navTitle.value, Ts.accent) {
                TextButton(onClick = { openSummary() }) { Text("Ver", fontWeight = FontWeight.Bold) }
                TextButton(onClick = { stopNavigation() }) { Text("Terminar", color = Ts.red, fontWeight = FontWeight.Bold) }
            }
        }
        if (stops.isNotEmpty() && nav.value == null) rows += {
            StripRow("📍 ${stops.size} parada(s) marcadas", Ts.sky) {
                TextButton(onClick = { computeRouteToStops() }) { Text("Calcular", fontWeight = FontWeight.Bold) }
                TextButton(onClick = { stops.clear(); updateStopsLayer() }) { Text("Borrar", color = Ts.muted) }
            }
        }
        loadedGpx.value?.let { g -> if (nav.value == null) rows += {
            StripRow("⭐ ${g.name ?: "Ruta"} · ${Geo.formatDistance(Geo.lengthM(g.allPoints))}", Ts.sky) {
                TextButton(onClick = { gpxJoin.value = g }) { Text("Seguir", fontWeight = FontWeight.Bold) }
                TextButton(onClick = {
                    loadedGpx.value = null
                    if (legal.value?.gpxOnly == true) clearLegal()
                    style?.getSourceAs<GeoJsonSource>(SRC_GPX)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                }) { Text("Quitar", color = Ts.muted) }
            }
        } }
        navBusy.value?.let { b -> rows += { StripRow("⏳ $b", Ts.accent) {} } }
        if (rows.isEmpty()) return
        Surface(
            Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(22.dp), color = Ts.panel, contentColor = Ts.text,
            border = BorderStroke(1.dp, Ts.border), shadowElevation = 6.dp,
        ) { Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) { rows.forEach { it() } } }
    }

    @Composable
    private fun StripRow(label: String, color: Color, actions: @Composable () -> Unit) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
            actions()
        }
    }

    // ---------- Navegar (#navWizardModal) ----------

    private val profileBadges = listOf(
        Triple(RouteProfile.ROAD_FAST, R.drawable.badge_road_fast, "Rápida" to "Autovías y vías rápidas"),
        Triple(RouteProfile.ROAD_FUN, R.drawable.badge_road_fun, "Divertida" to "Carreteras secundarias sin autovía"),
        Triple(RouteProfile.ROAD_CURVY, R.drawable.badge_road_curvy, "Con más curvas" to "Puertos de montaña y curvas cerradas"),
        Triple(RouteProfile.TRAIL_EASY, R.drawable.badge_trail_easy, "Trail Fácil" to "Pista de grava y pistas anchas"),
        Triple(RouteProfile.TRAIL_MEDIUM, R.drawable.badge_trail_medium, "Trail Medio" to "Pista rota / pedregosa y desnivel"),
        Triple(RouteProfile.TRAIL_HARD, R.drawable.badge_trail_hard, "Trail Difícil" to "Sendero de montaña y tramo técnico"),
    )

    @Composable
    private fun FuelPlanner() {
        Surface(shape = RoundedCornerShape(18.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.badge_fuel_stop), "Gasolinera", Modifier.size(62.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("⛽ Repostaje del grupo (km)", Modifier.weight(1f), color = Ts.accent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Row(Modifier.clickable { fuelOn.value = !fuelOn.value; savePrefs() }, verticalAlignment = Alignment.CenterVertically) {
                                CheckMark(fuelOn.value); Spacer(Modifier.width(4.dp)); Text("Activar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ts.text)
                            }
                        }
                        Text(
                            if (fuelOn.value) "Aviso por voz cada ${fuelKm.value} km · Gasolineras siempre visibles en el mapa."
                            else "Sin paradas forzadas · Gasolineras siempre visibles en el mapa.",
                            fontSize = 12.sp, color = Ts.muted, lineHeight = 15.sp,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100, 150, 200, 250, 300).forEach { km ->
                        val sel = fuelKm.value == km
                        Surface(
                            onClick = { fuelKm.value = km; fuelOn.value = true; savePrefs() }, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) Color(0xFFF6C99A) else Ts.card,
                            border = BorderStroke(1.dp, if (sel) Color(0xFFF6C99A) else Ts.border),
                        ) { Text("$km km", Modifier.padding(vertical = 7.dp), fontSize = 12.sp, textAlign = TextAlign.Center, color = if (sel) Color.White else Ts.muted, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    @Composable
    private fun ProfileGrid() {
        SectionBadge("🛣️ Carretera (Asfalto)", Color(0xFF0369A1), Color(0xFFE0F2FE))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            profileBadges.take(3).forEach { (p, badge, t) -> ProfileCard(badge, t.first, t.second, profile.value == p, Modifier.weight(1f)) { profile.value = p } }
        }
        SectionBadge("⛰️ Off-Road (Pistas y Caminos)", Color(0xFFC2410C), Color(0xFFFFEDD5))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            profileBadges.drop(3).forEach { (p, badge, t) -> ProfileCard(badge, t.first, t.second, profile.value == p, Modifier.weight(1f)) { profile.value = p } }
        }
    }

    @Composable
    private fun NavWizard() {
        val close = { if (navBusy.value == null) { showNav.value = false } }
        AlertDialog(
            onDismissRequest = close, sheet = true,
            title = {
                Text(when (navStep.value) { 1 -> "🧭 Navegar"; 2 -> "¿Adónde vamos?"; else -> if (navMode.value == "loop") "Ida y vuelta" else "Destino" })
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when (navStep.value) {
                        1 -> {
                            SheetSub("Elige el tipo de ruta y cada cuántos km quieres repostar.")
                            FuelPlanner()
                            ProfileGrid()
                            Spacer(Modifier.height(16.dp))
                            SolidButton("Continuar", Ts.orange) { navStep.value = 2 }
                        }
                        2 -> {
                            SheetSub("Un destino concreto o una vuelta que sale y vuelve a tu posición pasando por los sitios que elijas.")
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                NavBigButton("🏁", "Destino", "De aquí a un punto", Modifier.weight(1f)) { navMode.value = "dest"; navPts.clear(); navStep.value = 3 }
                                NavBigButton("🔁", "Ida y vuelta", "Hasta 10 paradas", Modifier.weight(1f)) { navMode.value = "loop"; navPts.clear(); navStep.value = 3 }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlineAction("🔁 Ruta circular", Ts.accent, Modifier.weight(1f)) { showNav.value = false; showLoop.value = true }
                                OutlineAction("📍 Coordenadas", Ts.sky, Modifier.weight(1f)) { showNav.value = false; showGoto.value = true }
                            }
                            Spacer(Modifier.height(10.dp))
                            SolidButton("Atrás", Ts.card2, textColor = Ts.text) { navStep.value = 1 }
                        }
                        else -> NavPointsStep()
                    }
                }
            },
        )
    }

    @Composable
    private fun NavBigButton(icon: String, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
        Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(20.dp), color = Ts.card, border = BorderStroke(1.5.dp, Ts.border), shadowElevation = 2.dp) {
            Column(Modifier.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(icon, fontSize = 32.sp)
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Ts.text)
                Text(sub, fontSize = 12.sp, color = Ts.muted)
            }
        }
    }

    @Composable
    private fun NavPointsStep() {
        var q by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<PlaceHit>>(emptyList()) }
        var searching by remember { mutableStateOf(false) }
        LaunchedEffect(q) {
            if (q.trim().length < 3) { hits = emptyList(); return@LaunchedEffect }
            delay(600)
            searching = true
            hits = runCatching { searchPlaces(q.trim()) }.getOrDefault(emptyList())
            searching = false
        }
        val max = if (navMode.value == "loop") 10 else 1
        SheetSub(if (navMode.value == "loop") "Sale y vuelve a tu posición pasando por las paradas en orden (máximo 10)." else "Busca el destino o elígelo en el mapa.")
        navPts.forEachIndexed { i, p ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 3.dp), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.size(26.dp).background(Ts.orange, CircleShape).padding(top = 3.dp), color = Color.White, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, fontSize = 13.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(p.name, Modifier.weight(1f), fontSize = 14.sp, color = Ts.text, maxLines = 2)
                    if (i > 0) TextButton(onClick = { navPts.add(i - 1, navPts.removeAt(i)) }) { Text("↑") }
                    TextButton(onClick = { navPts.removeAt(i) }) { Text("✕", color = Ts.red) }
                }
            }
        }
        if (navPts.size < max) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Busca un lugar…") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            if (searching) Text("Buscando…", fontSize = 13.sp, color = Ts.muted)
            hits.forEach { h ->
                Text(h.name, Modifier.fillMaxWidth().clickable {
                    navPts += NavPoint(h.lat, h.lon, h.name.substringBefore(",")); q = ""; hits = emptyList()
                }.padding(vertical = 8.dp), fontSize = 14.sp, color = Ts.text, maxLines = 2)
            }
            Spacer(Modifier.height(6.dp))
            SolidButton("📍 Seleccionar en el mapa", Ts.card2, textColor = Ts.text) {
                pickingOnMap.value = true; showNav.value = false; toast("Toca el mapa para elegir el punto")
            }
        }
        navBusy.value?.let { Text(it, Modifier.padding(top = 8.dp), color = Ts.accent, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SolidButton("Atrás", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { navStep.value = 2 }
            SolidButton("Generar ruta", Ts.orange, Modifier.weight(1f), enabled = navPts.isNotEmpty() && navBusy.value == null) { generateWizardRoute() }
        }
    }

    /** Ruta circular (#loopModal). */
    @Composable
    private fun LoopDialog() {
        var custom by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (navBusy.value == null) showLoop.value = false }, sheet = true,
            title = { Text("🔁 Ruta circular") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SheetSub("Un bucle que sale y vuelve a tu posición. Cada vez que lo generes saldrá una vuelta distinta.")
                    SectionLabel("Distancia")
                    Spacer(Modifier.height(6.dp))
                    FlowChips(listOf(50, 100, 150, 200).map { "$it km" to (loopKm.value == it && custom.isBlank()) }) { i -> loopKm.value = listOf(50, 100, 150, 200)[i]; custom = "" }
                    OutlinedTextField(custom, { v -> custom = v.filter { it.isDigit() }.take(3); custom.toIntOrNull()?.let { loopKm.value = it.coerceIn(10, 400) } },
                        Modifier.width(170.dp).padding(top = 6.dp), placeholder = { Text("A medida") }, singleLine = true, shape = RoundedCornerShape(50))
                    Spacer(Modifier.height(12.dp))
                    SectionLabel("Tipo de ruta")
                    Spacer(Modifier.height(6.dp))
                    val names = listOf("Carretera rápida", "Carretera divertida", "Con curvas", "Trail fácil", "Trail medio", "Trail difícil")
                    FlowChips(names.mapIndexed { i, n -> n to (profile.value == RouteProfile.entries[i]) }) { i -> profile.value = RouteProfile.entries[i] }
                    Spacer(Modifier.height(14.dp))
                    SolidButton(navBusy.value ?: "🔁 Generar ruta circular", Ts.orange, enabled = navBusy.value == null) { showLoop.value = false; computeLoop() }
                    Spacer(Modifier.height(10.dp))
                    Text("Necesita conexión. La distancia es aproximada: se ajusta el bucle hasta acercarse a lo pedido y se te dice la real. Puede repetir algún tramo si hay pocas vías alrededor.", fontSize = 12.sp, color = Ts.muted)
                }
            },
        )
    }

    @Composable
    private fun FlowChips(items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        // Filas de hasta 3 chips (sin FlowRow para no depender de APIs experimentales)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(3).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { c, (t, sel) -> TsChip(t, sel) { onPick(r * 3 + c) } }
                }
            }
        }
    }

    // ---------- Grupo ----------

    @Composable
    private fun GroupDialog() {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        val v by VoiceChat.state.collectAsStateWithLifecycle()
        val s by TrackRepository.state.collectAsStateWithLifecycle()
        var confirmSos by remember { mutableStateOf(false) }
        if (g.code == null) {
            // Sin grupo: la portada es donde se crea o se une uno
            LaunchedEffect(Unit) { showGroup.value = false; showLobby.value = true }
            return
        }
        AlertDialog(
            onDismissRequest = { showGroup.value = false; pendingInvite.value = null },
            title = { Text("Grupo: ${g.name.ifBlank { g.code ?: "" }}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        (if (s.recording) "Grabación activa" else "Grabación detenida") + " · ${s.points.size} puntos · ${g.waypoints.size} incidencias",
                        fontSize = 15.sp, color = Ts.text2,
                    )
                    Text(
                        when {
                            !g.ready -> "Preparando el cifrado…"
                            g.brokersOnline == 0 -> "Sin conexión con el grupo" + if (g.pendingQueue > 0) " (${g.pendingQueue} pendientes)" else ""
                            else -> "Conectado (${g.brokersOnline} de 2 servidores)"
                        }, fontSize = 12.sp, color = Ts.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    val link = GroupManager.inviteUrl() ?: ""
                    Surface(shape = RoundedCornerShape(16.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Enlace directo para que tus amigos entren sin escribir código:", fontSize = 13.sp, color = Ts.muted)
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(Modifier.weight(1f), shape = RoundedCornerShape(10.dp), color = Ts.card2, border = BorderStroke(1.dp, Ts.border)) {
                                    Text(link, Modifier.padding(8.dp), fontSize = 12.sp, maxLines = 1, color = Ts.text2)
                                }
                                Spacer(Modifier.width(8.dp))
                                SolidButton("Copiar", Ts.blue, Modifier.width(96.dp)) { copyText("Enlace TrailSync", link) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SolidButton("📲 WhatsApp", Color(0xFF25D366), Modifier.weight(1f)) { shareWhatsApp("Únete a mi grupo \"${g.name}\" en TrailSync (código ${g.code}): $link") }
                        SolidButton("🗺️ Ver todos", Color(0xFF6366F1), Modifier.weight(1f)) { showGroup.value = false; fitGroup() }
                        SolidButton("🏁 QR", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { showGroup.value = false; showQr.value = true }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SolidButton(if (v.mode == VoiceMode.OPEN) "🎙️ Canal abierto" else "🎙️ Abrir canal", Color(0xFF10B981), Modifier.weight(1f)) {
                            if (v.mode == VoiceMode.OPEN) VoiceChat.setMode(VoiceMode.OFF) else startVoice(VoiceMode.OPEN)
                        }
                        SolidButton(if (v.mode == VoiceMode.MUTED) "🔈 Solo escuchar" else "🔇 Silenciar micro", Color(0xFFEF4444), Modifier.weight(1f)) {
                            if (v.mode == VoiceMode.MUTED) VoiceChat.setMode(VoiceMode.OFF) else startVoice(VoiceMode.MUTED)
                        }
                    }
                    if (v.mode != VoiceMode.OFF) Text(
                        "Intercomunicador: " + if (v.connected.isEmpty()) "esperando a otros" else v.connected.mapNotNull { g.peers[it]?.nick ?: it }.joinToString(),
                        fontSize = 12.sp, color = Ts.muted, modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("En el grupo", fontWeight = FontWeight.ExtraBold, color = Ts.text)
                    Text("${g.nick} (tú)", color = Ts.text2)
                    val me = currentPos()
                    g.peers.values.sortedBy { it.nick }.forEach { p ->
                        val dist = me?.let { " · " + Geo.formatDistance(Geo.distanceM(it.first, it.second, p.lat, p.lon)) } ?: ""
                        val ago = (System.currentTimeMillis() - p.lastSeen) / 60_000
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(Color(AColor.parseColor(riderColor(p.peerId))), CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text("${p.nick}$dist" + if (ago >= 2) " · hace $ago min" else "", color = if (p.sos) Ts.red else Ts.text2)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Incidencias y chinchetas registradas:", fontWeight = FontWeight.ExtraBold, color = Ts.text)
                    if (g.waypoints.isEmpty()) Text("Todavía no hay ninguna.", fontSize = 13.sp, color = Ts.muted)
                    g.waypoints.takeLast(12).reversed().forEach { w -> Text("• ${w.label} · ${w.author}", fontSize = 13.sp, color = Ts.text2) }
                    Spacer(Modifier.height(8.dp))
                    OutlineAction("📌 Marcar punto compartido", Ts.accent) { showGroup.value = false; showWaypoint.value = true }
                    Spacer(Modifier.height(8.dp))
                    nav.value?.let { r ->
                        OutlineAction("🧭 Compartir mi ruta con el grupo", Ts.purple) { GroupManager.shareRoute(r.points, navTitle.value, navColor.value); toast(getString(R.string.route_shared)) }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (!confirmSos) {
                        SolidButton("🆘 S.O.S.", Color(0xFFB91C1C)) { confirmSos = true }
                    } else {
                        Text("¿Enviar un S.O.S. con tu posición a todo el grupo y a tu familia?", color = Ts.red, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SolidButton("Enviar S.O.S.", Color(0xFFB91C1C), Modifier.weight(1f)) {
                                GroupManager.sendSos(); confirmSos = false; speakAlert(getString(R.string.sos_sent))
                                showGroup.value = false; showSosSent.value = true
                            }
                            SolidButton("No", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { confirmSos = false }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("💾 Descargar GPX", Color(0xFFEA580C)) { exportCurrentTrack() }
                }
            },
        )
    }

    /** QR del grupo (#groupQrShareModal). */
    @Composable
    private fun QrDialog() {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        val link = GroupManager.inviteUrl() ?: ""
        val bmp = remember(link) { runCatching { qrBitmap(link) }.getOrNull() }
        AlertDialog(
            onDismissRequest = { showQr.value = false },
            title = { Text("🏁 QR del grupo", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Escanea este QR desde otro móvil para entrar al grupo \"${g.name.ifBlank { "Grupo " + g.code }}\" automáticamente.", textAlign = TextAlign.Center, color = Ts.text2)
                    Spacer(Modifier.height(12.dp))
                    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 4.dp) {
                        bmp?.let { Image(it.asImageBitmap(), "QR", Modifier.padding(14.dp).size(230.dp)) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("${g.name.ifBlank { "Grupo " + g.code }} · #${g.code}", color = Ts.sky, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 2.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SolidButton("💬 Enviar por WhatsApp", Color(0xFF25D366), Modifier.weight(1f)) { shareWhatsApp("Únete a mi grupo \"${g.name}\" en TrailSync (código ${g.code}): $link") }
                        SolidButton("📋 Copiar enlace", Ts.blue, Modifier.weight(1f)) { copyText("Enlace TrailSync", link) }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showQr.value = false; showGroup.value = true }) { Text("Ver el grupo y el intercomunicador", fontWeight = FontWeight.Bold) }
                }
            },
        )
    }

    /** Compartir con la familia (#familyModal). */
    @Composable
    private fun FamilyDialog() {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { showFamily.value = false },
            title = { Text("Compartir con la familia") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        buildAnnotatedString {
                            append("Genera un enlace temporal en tiempo real que caduca automáticamente al elegir duración, o abre tu posición en ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Google Maps") }
                            append(" al momento.")
                        }, color = Ts.text2,
                    )
                    Spacer(Modifier.height(12.dp))
                    SolidButton("🗺️ Abrir mi ubicación actual en Google Maps", Ts.blue) { openMyPositionInGoogleMaps() }
                    Spacer(Modifier.height(12.dp))
                    Text("Si lanzas un S.O.S., tu familia lo ve:", fontWeight = FontWeight.ExtraBold, color = Ts.text)
                    listOf("5min" to "A los 5 minutos", "now" to "Al momento", "never" to "Nunca").forEach { (k, t) ->
                        RadioOption(t, null, familySos.value == k) { familySos.value = k; savePrefs() }
                    }
                    Text("Solo si no pulsas «Estoy bien» antes: el grupo lo recibe al momento.", fontSize = 13.sp, color = Ts.muted)
                    Spacer(Modifier.height(12.dp))
                    if (g.code == null) Text("Para compartir tu ruta en vivo, crea o únete a un grupo primero.", color = Ts.accent, fontWeight = FontWeight.Bold)
                    else listOf("Durante 2 horas" to 2, "Mientras esté en ruta" to 12, "Durante 24 horas" to 24).forEach { (t, h) ->
                        OutlineAction(t, Ts.red, Modifier.padding(vertical = 4.dp)) {
                            GroupManager.familyUrl(h)?.let { shareWhatsApp("Sigue mi ruta en vivo (${g.nick}): $it") }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showFamily.value = false }) { Text("Cancelar", color = Ts.red, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                    }
                }
            },
        )
    }

    @Composable
    private fun LeaveDialog() {
        val g by GroupManager.state.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { showLeave.value = false },
            title = { Text("🚪 Salir del grupo", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("¿Quieres salir del grupo \"${g.name.ifBlank { g.code ?: "" }}\" (#${g.code})? Se avisará a tus compañeros y dejarán de verte en el mapa.", textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SolidButton("🚪 Sí, salir ahora", Color(0xFFDC2626), Modifier.weight(1f)) { showLeave.value = false; leaveGroupNow() }
                        SolidButton("Cancelar", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { showLeave.value = false }
                    }
                }
            },
        )
    }

    /** Pedir parada al grupo (#stopModal): mantén pulsado STOP. */
    @Composable
    private fun StopReasonsDialog() {
        AlertDialog(
            onDismissRequest = { showStopReasons.value = false },
            title = { Text("Pedir parada al grupo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Envía alerta al grupo y guarda el punto en el archivo GPX.")
                    listOf("⛽ Repostar gasolina", "🔧 Avería / Pinchazo", "🏁 Reagrupar / Descanso", "📍 Marcar peligro en pista").forEach { r ->
                        OutlineAction(r, Color(0xFFB91C1C)) {
                            showStopReasons.value = false
                            val t = GroupManager.requestStop(r); speakAlert(t)
                            if (r.startsWith("📍")) GroupManager.sendWaypoint("⚠️ Peligro")
                        }
                    }
                }
            },
        )
    }

    @Composable
    private fun SosSentDialog() {
        AlertDialog(
            onDismissRequest = { showSosSent.value = false }, borderColor = Color(0xFFEF4444),
            title = { Text("🆘 S.O.S. ENVIADO AL GRUPO", color = Ts.red) },
            text = {
                Column {
                    Text("Tu ubicación exacta y alerta sonora ya se han enviado al grupo y registrado en el GPX.")
                    Spacer(Modifier.height(12.dp))
                    SolidButton("🗺️ Ver en Google Maps", Ts.blue) { openMyPositionInGoogleMaps() }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("Cerrar", Ts.card2, textColor = Ts.text) { showSosSent.value = false }
                }
            },
        )
    }

    /** Marcar punto compartido en el mapa (#waypointModal). */
    @Composable
    private fun WaypointDialog() {
        AlertDialog(
            onDismissRequest = { showWaypoint.value = false }, sheet = true,
            title = { Text("📌 Marcar punto compartido en el mapa") },
            text = {
                Column {
                    SheetSub("Coloca una chincheta visible para todo el grupo en tu posición actual y guárdala en el archivo GPX.")
                    listOf("🚧 Pista cortada", "⚠️ Barro / Peligro", "🔀 Cruce clave", "💧 Fuente / Agua", "⛽ Gasolinera", "🏁 Reagrupamiento").chunked(2).forEach { row ->
                        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { l ->
                                Surface(onClick = { GroupManager.sendWaypoint(l); showWaypoint.value = false; toast("Punto marcado: $l") },
                                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                                    Text(l, Modifier.padding(horizontal = 12.dp, vertical = 12.dp), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Ts.text)
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    // ---------- Mapas sin conexión (#offlineModal) ----------

    private val countryCodes = ("ES PT AD FR IT DE GB IE NL BE LU CH AT LI MC SM VA MT IS NO SE FI DK EE LV LT PL CZ SK HU SI HR BA RS ME MK AL XK GR BG RO MD UA BY RU TR CY GE AM AZ " +
        "MA DZ TN LY EG MR SN ML NE NG GH CI CM ET KE TZ UG ZA NA BW MZ MG " +
        "US CA MX GT CR PA CO VE EC PE BO CL AR UY PY BR CU DO PR " +
        "IL JO LB SA AE OM KZ UZ KG TJ MN IN NP LK TH VN KH LA MY ID PH JP KR CN TW AU NZ").split(" ")

    @Composable
    private fun OfflineDialog() {
        var refreshKey by remember { mutableStateOf(0) }
        var serverIndex by remember { mutableStateOf<Map<String, Long>?>(null) }
        var showServerEdit by remember { mutableStateOf(false) }
        LaunchedEffect(refreshKey) {
            serverIndex = null
            serverIndex = withContext(Dispatchers.IO) { MapServer.index() } ?: emptyMap()
        }
        // Países del servidor: los que anuncia index.json (se va ampliando sin recompilar), más los de fábrica
        // y los que ya tengas descargados aunque el PC esté apagado
        val groupCountries = remember(serverIndex, pmtiles.value) {
            val files = LinkedHashMap<String, String>()
            MapServer.countries.forEach { (cc, f) -> files[f.lowercase()] = cc }
            // Un país grande (más de 5 GB) llega en zonas: de-n, de-s, de-e, de-o, de-c
            val rx = Regex("^[a-z]{2}(-[nseoc])?$")
            serverIndex?.keys?.filter { rx.matches(it) }?.forEach { f -> files.getOrPut(f) { f.take(2).uppercase() } }
            pmtiles.value.map { it.nameWithoutExtension.lowercase() }.filter { rx.matches(it) }.forEach { f -> files.getOrPut(f) { f.take(2).uppercase() } }
            // Si el servidor ya trae el país en zonas, el fichero entero de fábrica sobra (salvo que ya lo tengas)
            val zoned = files.keys.filter { it.length == 4 }.map { it.take(2) }.toSet()
            zoned.forEach { cc -> if (pmtiles.value.none { it.nameWithoutExtension.lowercase() == cc }) files.remove(cc) }
            val first = listOf("ES", "IC", "PT", "AD", "FR", "MA")
            val zoneOrder = listOf("", "n", "s", "e", "o", "c")
            files.map { (f, cc) -> cc to f }.sortedWith(compareBy<Pair<String, String>> { first.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
                .thenBy { serverCountryName(it.first) }.thenBy { zoneOrder.indexOf(it.second.substringAfter('-', "")) })
        }
        var q by remember { mutableStateOf("") }
        val prio = listOf("ES", "PT", "AD", "FR")
        val list = remember(q) {
            fun norm(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            countryCodes.map { it to countryName(it) }.filter { q.isBlank() || norm(it.second).contains(norm(q)) }
                .sortedWith(compareBy<Pair<String, String>> { prio.indexOf(it.first).let { i -> if (i < 0) 99 else i } }.thenBy { it.second })
        }
        AlertDialog(
            onDismissRequest = { showOffline.value = false },
            title = { Text("🗺️ Mapas") },
            text = {
                LazyColumn {
                    item {
                        Text(
                            buildAnnotatedString {
                                append("Mapa "); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("vectorial") }
                                append(" guardado en tu dispositivo (un archivo .pmtiles por país, mucho más ligero que las teselas). Funciona sin cobertura y ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("nunca se borra solo") }
                                append(". Las capas OpenTopoMap, IGN y Satélite son solo online.")
                            }, color = Ts.text2,
                        )
                        Spacer(Modifier.height(10.dp))
                        // Estado del servidor de mapas del grupo (la dirección nunca se muestra)
                        val st = serverIndex
                        if (MapServer.configured || MapServer.hasKey) Surface(shape = RoundedCornerShape(12.dp), color = when { st == null -> Ts.card2; st.isEmpty() -> Color(0x22DC2626); else -> Color(0x2216A34A) },
                            border = BorderStroke(1.dp, Ts.border), modifier = Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures(onLongPress = { showServerEdit = true }) }) {
                            Text(
                                when {
                                    !MapServer.configured -> "⚪ Falta la dirección del servidor de mapas. Mantén pulsado aquí para escribirla."
                                    st == null -> "⏳ Comprobando el servidor de mapas del grupo…"
                                    st.isEmpty() -> "🔴 " + when (MapServer.lastError) {
                                        "HTTP" -> if (MapServer.lastCode == 404) "El servidor responde pero no acepta la clave de esta versión de la app (404)." else "El servidor responde con error ${MapServer.lastCode}."
                                        "DNS" -> "No se encuentra el servidor: la dirección está mal o incompleta."
                                        "TIEMPO" -> "El servidor no contesta a tiempo: el ordenador de mapas puede estar apagado."
                                        "CONEXION" -> "Conexión rechazada: el ordenador de mapas está apagado o sin internet."
                                        "TLS" -> "Fallo del certificado seguro (https) con el servidor."
                                        "DATOS" -> "El servidor contesta, pero no con la lista de mapas esperada."
                                        "" -> "Sin respuesta del servidor de mapas."
                                        else -> "Error de conexión (${MapServer.lastError})."
                                    } + "\n(" + MapServer.describe() + ". Mantén pulsado aquí para cambiarla.)"
                                    else -> "🟢 Servidor de mapas del grupo disponible"
                                }, Modifier.padding(10.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ts.text,
                            )
                        }
                        if (showServerEdit) {
                            var nu by remember { mutableStateOf("") }
                            OutlinedTextField(nu, { nu = it.trim() }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = { Text("Nueva dirección del servidor") },
                                singleLine = true, shape = RoundedCornerShape(14.dp),
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                OutlineAction("Guardar", Ts.accent, Modifier.weight(1f)) {
                                    vecBase.value = nu; MapServer.override = nu; savePrefs(); showServerEdit = false; refreshKey++
                                }
                                OutlineAction("Por defecto", Ts.muted, Modifier.weight(1f)) {
                                    vecBase.value = ""; MapServer.override = ""; savePrefs(); showServerEdit = false; refreshKey++
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Surface(shape = RoundedCornerShape(10.dp), color = Ts.card2, border = BorderStroke(1.dp, Ts.border)) {
                            Text("Carpeta del dispositivo: TrailSync/mapas/vector/ (dentro de la app).", Modifier.padding(8.dp).fillMaxWidth(), fontSize = 12.sp, color = Ts.text2)
                        }
                        offlineStatus.value?.let { Text(it, Modifier.padding(top = 8.dp), color = Ts.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineAction("📂 Importar .pmtiles", Ts.sky, Modifier.weight(1f)) { openPmtiles.launch(arrayOf("*/*")) }
                            OutlineAction("⏸ Pausar", Ts.muted, Modifier.weight(1f)) { cancelDownload = true; MapDownloads.pause() }
                        }
                        Spacer(Modifier.height(12.dp))
                        SectionLabel("Zonas guardadas del mapa vectorial")
                        Text("Hasta zoom 14 (máximo ${OfflineMaps.MAX_TILES} teselas por zona).", fontSize = 12.sp, color = Ts.muted)
                        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineAction("Alrededor de la ruta", Ts.accent, Modifier.weight(1f)) { if (activeRoutePoints() != null) saveRouteOffline() else toast("No hay ninguna ruta activa") }
                            OutlineAction("Zona que ves", Ts.accent, Modifier.weight(1f)) { saveVisibleOffline() }
                        }
                        zones.value.forEach { z ->
                            CountryRow("📦", z.name, "${z.sizeBytes / 1_048_576} MB" + if (!z.complete) " · incompleto" else "", "Borrar", Ts.red) {
                                OfflineMaps.deleteZone(z) { runOnUiThread { refreshOffline() } }
                            }
                        }
                        pmtiles.value.filter { f -> groupCountries.none { f.name == MapServer.fileName(it.second) } }.forEach { f ->
                            val active = offlineFile.value?.absolutePath == f.absolutePath
                            CountryRow("🗂️", f.nameWithoutExtension, "${f.length() / 1_048_576} MB" + if (active) " · en uso" else "", if (active) "Quitar" else "Usar", Ts.orange) {
                                offlineFile.value = if (active) null else f; showOffline.value = false; loadStyle()
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (MapServer.configured) SectionLabel("Países del grupo")
                    }
                    items(if (MapServer.configured) groupCountries else emptyList(), key = { it.second }) { (cc, file) ->
                        val f = pmtiles.value.firstOrNull { it.name == MapServer.fileName(file) }
                        val active = f != null && offlineFile.value?.absolutePath == f.absolutePath
                        val zone = when (file.substringAfter('-', "")) { "n" -> "Norte"; "s" -> "Sur"; "e" -> "Este"; "o" -> "Oeste"; "c" -> "Centro"; else -> null }
                        val name = serverCountryName(cc) + (zone?.let { " · $it" } ?: "")
                        val remote = serverIndex?.get(file.lowercase())?.takeIf { it > 0 }?.let { " · ${it / 1_048_576} MB" } ?: ""
                        CountryRow(countryFlag(cc), name, f?.let { "${it.length() / 1_048_576} MB" + if (active) " · en uso" else "" } ?: "No descargado$remote",
                            when { f == null -> "Descargar"; active -> "Quitar"; else -> "Usar" }, Ts.orange) {
                            when {
                                f != null -> { offlineFile.value = if (active) null else f; showOffline.value = false; loadStyle() }
                                !MapServer.configured -> toast("El servidor de mapas del grupo aún no está configurado")
                                serverIndex?.isEmpty() == true -> toast("El ordenador de mapas está apagado. Inténtalo cuando esté encendido.")
                                else -> { MapDownloads.start(this@MainActivity, file, name); offlineStatus.value = "Descarga de $name iniciada: sigue aunque apagues la pantalla." }
                            }
                        }
                    }
                    item {
                        Text("Si se corta la descarga, se reanuda donde se quedó. Para borrar un país, mantén pulsado su botón.", Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Ts.muted)
                    }
                }
            },
        )
    }

    @Composable
    private fun CountryRow(flag: String, name: String, meta: String, action: String, color: Color, onAction: () -> Unit) {
        Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(16.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$flag $name", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Ts.text)
                    Text(meta, fontSize = 12.sp, color = Ts.muted)
                }
                Surface(onClick = onAction, shape = RoundedCornerShape(50), color = color) {
                    Text(action, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }
        }
    }

    /** Puntos de interés (#poiModal). */
    @Composable
    private fun PoiDialog() {
        AlertDialog(
            onDismissRequest = { showPois.value = false }, sheet = true,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📍 Puntos de interés")
                    Spacer(Modifier.width(8.dp))
                    Text(if (activePois.value.size == PoiCategory.entries.size) "Todos" else "${activePois.value.size}", fontSize = 13.sp, color = Ts.sky, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SheetSub("Elige qué puntos de interés se muestran en el mapa.")
                    PoiCategory.entries.chunked(2).forEach { row ->
                        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c ->
                                CheckTile("${c.emoji} ${c.label}", c in activePois.value, Modifier.weight(1f)) {
                                    activePois.value = if (c in activePois.value) activePois.value - c else activePois.value + c
                                    applyPoiFilter(); savePrefs()
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SolidButton("Mostrar todos", Ts.card2, Modifier.weight(1f), textColor = Ts.text) { activePois.value = PoiCategory.entries.toSet(); applyPoiFilter(); savePrefs() }
                        SolidButton("Ocultar todos", Ts.panel, Modifier.weight(1f), textColor = Ts.text) { activePois.value = emptySet(); applyPoiFilter(); savePrefs() }
                    }
                }
            },
        )
    }

    /** Ajustes de ruta y App (#settingsModal). */
    /** Ajustes › Vistas y zoom: inclinación y zoom de cada vista con vista previa, y tramos de zoom por velocidad. */
    @Composable
    private fun ViewSettingsScreen() {
        var sel by remember { mutableStateOf(compassMode.value) }
        var simKmh by remember { mutableStateOf(0f) }
        var useSpeed by remember { mutableStateOf(false) }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val preview = remember {
            MapView(ctx).apply { onCreate(null) }
        }
        var pmap by remember { mutableStateOf<MapLibreMap?>(null) }
        DisposableEffect(Unit) {
            preview.onStart(); preview.onResume()
            preview.getMapAsync { m ->
                m.uiSettings.setAllGesturesEnabled(false)
                m.uiSettings.isAttributionEnabled = false; m.uiSettings.isLogoEnabled = false
                m.setStyle(Style.Builder().fromUri(BaseLayer.VECTOR.styleUrl()!!)) { st -> applyMapPalette(st) }
                pmap = m
            }
            onDispose { preview.onPause(); preview.onStop(); preview.onDestroy() }
        }
        val tilt = viewTilt[sel]; val zoomV = if (useSpeed) zoomForSpeed(simKmh.toDouble()).toFloat() else viewZoom[sel]
        LaunchedEffect(pmap, sel, tilt, zoomV) {
            val m = pmap ?: return@LaunchedEffect
            val pos = currentPos()?.let { LatLng(it.first, it.second) } ?: m.cameraPosition.target ?: LatLng(43.35, -3.37)
            val w = preview.width.toDouble(); val h = preview.height.toDouble()
            val pad = if (sel == 0 || h <= 0) doubleArrayOf(0.0, 0.0, 0.0, 0.0) else doubleArrayOf(0.0, h * 0.56, 0.0, 0.0)
            m.easeCamera(CameraUpdateFactory.newCameraPosition(
                org.maplibre.android.camera.CameraPosition.Builder().target(pos).zoom(zoomV.toDouble()).tilt(tilt.toDouble())
                    .bearing(if (sel == 0) 0.0 else 25.0).padding(pad).build()), 400)
        }
        AlertDialog(
            onDismissRequest = { saveViewPrefs(); showViewSettings.value = false; if (following.value) recenter() },
            title = { Text("🎛️ Vistas y zoom", fontWeight = FontWeight.Black) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("NORTE", "RUMBO", "3D").forEachIndexed { i, t ->
                            Surface(onClick = { sel = i; useSpeed = false }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(50),
                                color = if (sel == i) Ts.sky else Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                                Text(t, Modifier.padding(vertical = 8.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Black,
                                    color = if (sel == i) Color.White else Ts.text)
                            }
                        }
                    }
                    // Vista previa con la moto en su sitio
                    Box(Modifier.fillMaxWidth().height(220.dp).background(Ts.card, RoundedCornerShape(16.dp)).border(1.dp, Ts.border, RoundedCornerShape(16.dp))) {
                        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize().padding(2.dp))
                        Image(painterResource(R.drawable.moto3d_self), "Tu moto",
                            Modifier.align(if (sel == 0) Alignment.Center else Alignment.BottomCenter).padding(bottom = if (sel == 0) 0.dp else 28.dp).size(54.dp))
                        Surface(Modifier.align(Alignment.TopStart).padding(8.dp), shape = RoundedCornerShape(8.dp), color = Ts.panel.copy(alpha = 0.9f)) {
                            Text(String.format(Locale.ROOT, "Zoom %.1f · Inclinación %d°", zoomV, tilt.toInt()) + if (useSpeed) " · ${simKmh.toInt()} km/h" else "",
                                Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ts.text)
                        }
                    }
                    SectionLabel("Vista ${listOf("NORTE", "RUMBO", "3D")[sel]}")
                    Text("Inclinación: ${tilt.toInt()}°", fontWeight = FontWeight.Bold, color = Ts.text)
                    androidx.compose.material3.Slider(tilt, { viewTilt[sel] = it.roundToInt().toFloat(); useSpeed = false }, valueRange = 0f..60f, steps = 11)
                    Text(String.format(Locale.ROOT, "Zoom al centrar: %.1f", viewZoom[sel]), fontWeight = FontWeight.Bold, color = Ts.text)
                    androidx.compose.material3.Slider(viewZoom[sel], { viewZoom[sel] = (it * 2).roundToInt() / 2f; useSpeed = false }, valueRange = 12f..19f, steps = 13)

                    SectionLabel("Zoom por velocidad")
                    Text("Con «Zoom dinámico» activado en Ajustes, el mapa se aleja al ir más rápido. Ajusta cada tramo:", fontSize = 12.sp, color = Ts.muted)
                    for (i in 0..bandSpeeds.size) {
                        val from = if (i == 0) 0 else bandSpeeds[i - 1].toInt()
                        val to = bandSpeeds.getOrNull(i)?.toInt()
                        Surface(shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Text((if (to != null) "De $from a $to km/h" else "Más de $from km/h") + String.format(Locale.ROOT, " → zoom %.1f", bandZooms[i]),
                                    fontWeight = FontWeight.Bold, color = Ts.text, fontSize = 14.sp)
                                androidx.compose.material3.Slider(bandZooms[i], {
                                    bandZooms[i] = (it * 2).roundToInt() / 2f; useSpeed = true
                                    simKmh = ((from + (to ?: (from + 30))) / 2f)
                                }, valueRange = 11f..18f, steps = 13)
                                if (to != null) {
                                    Text("Límite del tramo: $to km/h", fontSize = 12.sp, color = Ts.muted)
                                    val min = (if (i == 0) 5f else bandSpeeds[i - 1] + 5f)
                                    val max = (bandSpeeds.getOrNull(i + 1)?.minus(5f) ?: 160f).coerceAtLeast(min + 1f)
                                    androidx.compose.material3.Slider(bandSpeeds[i].coerceIn(min, max), { bandSpeeds[i] = (it / 5).roundToInt() * 5f }, valueRange = min..max)
                                }
                            }
                        }
                    }
                    Text("Simular velocidad en la vista previa: ${simKmh.toInt()} km/h", fontWeight = FontWeight.Bold, color = Ts.text)
                    androidx.compose.material3.Slider(simKmh, { simKmh = it.roundToInt().toFloat(); useSpeed = true }, valueRange = 0f..140f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineAction("Valores de fábrica", Ts.muted, Modifier.weight(1f)) {
                            viewTilt.clear(); viewTilt.addAll(listOf(0f, 0f, 45f)); viewZoom.clear(); viewZoom.addAll(listOf(16f, 16f, 16.5f))
                            bandSpeeds.clear(); bandSpeeds.addAll(listOf(25f, 55f, 90f)); bandZooms.clear(); bandZooms.addAll(listOf(16.5f, 15.5f, 14.5f, 13.5f))
                        }
                        OutlineAction("Guardar", Ts.accent, Modifier.weight(1f)) {
                            saveViewPrefs(); showViewSettings.value = false; if (following.value) recenter(); toast("Vistas guardadas")
                        }
                    }
                }
            },
        )
    }

    @Composable
    private fun SettingsDialog() {
        var nick by remember { mutableStateOf(GroupManager.savedNick()) }
        AlertDialog(
            onDismissRequest = { if (nick.isNotBlank()) GroupManager.setNick(nick.trim()); showSettings.value = false },
            title = { Text("Ajustes de ruta y App") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Surface(shape = RoundedCornerShape(18.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Versión instalada: ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Black, color = Ts.text, fontSize = 16.sp)
                                Text("App nativa de Android. Avisa sola cuando hay una versión nueva.", fontSize = 13.sp, color = Ts.muted)
                            }
                            Spacer(Modifier.width(8.dp))
                            SolidButton("🔄 Buscar", Color(0xFF16A34A), Modifier.width(120.dp)) {
                                skipUpdate.value = false
                                lifecycleScope.launch {
                                    val ok = withContext(Dispatchers.IO) { Updates.check(applicationContext, force = true) }
                                    if (Updates.app.value != null) showSettings.value = false
                                    else toast(if (ok) "Ya tienes la última versión" else "No se ha podido comprobar. Revisa la conexión.")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SolidButton("🎛️ Vistas y zoom: inclinación, zoom y tramos por velocidad", Ts.sky) { showSettings.value = false; showViewSettings.value = true }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("🏍️ Lector OBD2 de la moto: buscar, activar y errores", Ts.accent) { showSettings.value = false; showObd.value = true }
                    Spacer(Modifier.height(14.dp))
                    Text("Tu indicativo en el mapa", color = Ts.muted)
                    OutlinedTextField(nick, { nick = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    CheckRow("🔊 Avisos de voz para intercomunicador", voiceOn.value) { voiceOn.value = it; savePrefs() }
                    CheckRow("🚨 Alertar si un compañero se retrasa (>2 min)", lagAlert.value) { lagAlert.value = it; savePrefs() }
                    CheckRow("🔍 Zoom dinámico según velocidad (estilo navegador off-road)", dynZoom.value) { dynZoom.value = it; savePrefs() }
                    CheckRow("🧤 Modo guante automático con ruta/track activo (botones XL)", gloveMode.value) { gloveMode.value = it; savePrefs() }
                    CheckRow("🧭 Aviso de desvío de track (> 60 m fuera de ruta)", offRouteAlert.value) { offRouteAlert.value = it; savePrefs() }
                    CheckRow("↪️ Navegación paso a paso (HUD y voz)", tbtOn.value) { tbtOn.value = it; savePrefs() }
                    CheckRow("⛔ Avisar de zonas prohibidas al grabar", zoneAlerts.value) { zoneAlerts.value = it; savePrefs() }
                    CheckRow("⚖️ Revisar la legalidad de cada ruta y pintarla por colores", legalOn.value) {
                        legalOn.value = it; savePrefs()
                        if (!it) clearLegal() else nav.value?.let { r -> startLegal(r.points, navTitle.value, gpxOnly = false, open = false) }
                    }
                    Spacer(Modifier.height(10.dp))
                    RouteColorPicker(routeColor.value) { setRouteColor(it) }
                    Spacer(Modifier.height(12.dp))
                    SolidButton(
                        if (keepScreenOn.value) "💡 Pantalla siempre encendida: ACTIVADA (Pulsa para apagar)" else "💡 Pantalla siempre encendida: DESACTIVADA (Pulsa para encender)",
                        if (keepScreenOn.value) Color(0xFFEAB308) else Ts.card2, textColor = if (keepScreenOn.value) Color(0xFF1C2230) else Ts.text,
                    ) { keepScreenOn.value = !keepScreenOn.value; applyKeepScreenOn(); savePrefs() }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("📡 Activar GPS real del dispositivo", Ts.blue) { if (hasLocationPermission()) { onLocationPermission(); toast("GPS activo") } else requestPermissions() }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("💾 Exportar GPX recorrido + incidencias", Ts.emerald) { exportCurrentTrack() }
                    Spacer(Modifier.height(10.dp))
                    OutlineAction("📄 Log de funcionamiento (WhatsApp / Copiar / Archivo)", Ts.text) { showSettings.value = false; showLog.value = true }
                    Spacer(Modifier.height(10.dp))
                    SolidButton(if (Ts.dark) "🌓 Tema claro" else "🌓 Tema oscuro", Ts.card2, textColor = Ts.text) { darkPanels.value = !darkPanels.value; Ts.dark = darkPanels.value; savePrefs() }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("Cerrar", Ts.border, textColor = Ts.text) { if (nick.isNotBlank()) GroupManager.setNick(nick.trim()); showSettings.value = false }
                }
            },
        )
    }

    /** Capa «Mapa legal de España»: descarga, encendido y leyenda. */
    @Composable
    private fun LegalMapCard() {
        val status by Updates.legalStatus.collectAsState()
        val remote by Updates.legal.collectAsState()
        val changed by Updates.legalChanged.collectAsState()
        val file = remember(changed) { Updates.legalFile(this) }
        val rules = remember(changed) { Updates.rules(this) }
        SectionLabel("⚖️ Mapa legal de España (se superpone a cualquier mapa)", Ts.muted)
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
            Column(Modifier.padding(12.dp)) {
                CheckRow("Ver zonas no aptas para moto", legalMapOn.value) { setLegalOverlay(it) }
                listOf("#DC2626" to "Prohibido por norma, salvo señal que lo autorice", "#F59E0B" to "Depende de señales, anchura o permiso", "#B91C1C" to "Línea: vía pecuaria, prohibida").forEach { (c, t) ->
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 22.dp, height = if (t.startsWith("Línea")) 4.dp else 14.dp).background(Color(AColor.parseColor(c))))
                        Spacer(Modifier.width(8.dp)); Text(t, fontSize = 13.sp, color = Ts.text2)
                    }
                }
                Text("Las carreteras siguen abiertas aunque crucen una zona de color. Es orientativo: manda la señal del sitio. Normas del ${rules.date}.", fontSize = 12.sp, color = Ts.muted)
                status?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ts.accent) }
                if (status == null && file != null) Text("✅ Mapa legal listo · ${file.length() / 1_048_576} MB, funciona sin conexión", Modifier.padding(top = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ts.text2)
                val downloading = status?.startsWith("Descargando") == true
                if (!downloading && (file == null || (remote != null && Updates.legalOutdated(this@MainActivity)))) {
                    Spacer(Modifier.height(8.dp))
                    SolidButton((if (file == null) "⬇️ Descargar mapa legal" else "🔄 Actualizar mapa legal") + (remote?.let { " (${it.bytes / 1_048_576} MB)" } ?: ""), Ts.orange) { downloadLegalMap() }
                }
            }
        }
    }

    /** Aviso de versión nueva de la app. */
    @Composable
    private fun UpdateDialog() {
        val r by Updates.app.collectAsState()
        val status by Updates.appStatus.collectAsState()
        val v = r ?: return
        if (skipUpdate.value) return
        AlertDialog(
            onDismissRequest = { skipUpdate.value = true },
            title = { Text("Hay una versión nueva: ${v.name}") },
            text = {
                Column {
                    if (v.notes.isNotBlank()) { Text(v.notes, color = Ts.text2); Spacer(Modifier.height(10.dp)) }
                    Text(status ?: "Se descarga aquí mismo. La primera vez Android te pedirá permiso para que TrailSync instale aplicaciones.", fontSize = 13.sp, color = Ts.muted)
                    Spacer(Modifier.height(12.dp))
                    if (status?.startsWith("Descargando") != true) SolidButton("⬇️ Actualizar ahora", Ts.orange) { lifecycleScope.launch(Dispatchers.IO) { Updates.installApp(applicationContext) } }
                    Spacer(Modifier.height(8.dp))
                    OutlineAction("Más tarde", Ts.muted) { skipUpdate.value = true }
                }
            },
        )
    }

    /** Aviso de mapa legal nuevo en el servidor. */
    @Composable
    private fun LegalUpdateDialog() {
        val r by Updates.legal.collectAsState()
        val app by Updates.app.collectAsState()
        val status by Updates.legalStatus.collectAsState()
        val changed by Updates.legalChanged.collectAsState()
        val v = r ?: return
        val outdated = remember(changed, v) { Updates.legalOutdated(this) }
        if (!outdated || skipLegalUpdate.value || status != null || (app != null && !skipUpdate.value)) return
        AlertDialog(
            onDismissRequest = { skipLegalUpdate.value = true },
            title = { Text("Hay un mapa legal nuevo") },
            text = {
                Column {
                    Text("Las zonas del MITECO han cambiado. El mapa nuevo ocupa ${v.bytes / 1_048_576} MB; mientras se descarga puedes seguir usando el que tienes.", color = Ts.text2)
                    Spacer(Modifier.height(12.dp))
                    SolidButton("⬇️ Descargar mapa legal", Ts.orange) { downloadLegalMap(); toast("Descargando el mapa legal. Verás el avance en Capas.") }
                    Spacer(Modifier.height(8.dp))
                    OutlineAction("Más tarde", Ts.muted) { skipLegalUpdate.value = true }
                }
            },
        )
    }

    /** Capas del mapa (#layersModal). */
    @Composable
    private fun LayersDialog() {
        AlertDialog(
            onDismissRequest = { showLayers.value = false }, sheet = true,
            title = { Text("Capas del mapa") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SectionLabel("🌐 Mapas online / descargables (requieren conexión inicial)", Ts.muted)
                    BaseLayer.entries.forEach { l ->
                        val sel = l == baseLayer.value && offlineFile.value == null
                        val tags = buildList {
                            if (l.tag.isNotBlank()) add(l.tag to Ts.accent)
                            if (sel) add("ACTIVO" to Color(0xFFDC2626))
                        }
                        RadioOption(l.label, l.desc, sel, tags) { baseLayer.value = l; offlineFile.value = null; showLayers.value = false; loadStyle() }
                    }
                    Spacer(Modifier.height(10.dp))
                    LegalMapCard()
                    Spacer(Modifier.height(10.dp))
                    SectionLabel("📦 Mapas offline (detección automática en TrailSync)", Ts.muted)
                    if (pmtiles.value.isEmpty()) Text("Todavía no hay mapas descargados. Descárgalos en «Descarga de mapas».", fontSize = 13.sp, color = Ts.muted)
                    pmtiles.value.forEach { f ->
                        val sel = offlineFile.value?.absolutePath == f.absolutePath
                        RadioOption(f.nameWithoutExtension.uppercase() + " · vectorial offline", "${f.length() / 1_048_576} MB · sin conexión", sel, listOf("OFFLINE" to Ts.accent)) {
                            offlineFile.value = if (sel) null else f; showLayers.value = false; loadStyle()
                        }
                    }
                }
            },
        )
    }

    /** Track y GPX (#savedTracksModal). */
    @Composable
    private fun TracksDialog() {
        AlertDialog(
            onDismissRequest = { showRoutes.value = false },
            title = { Text("⭐ Track y GPX") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Guarda rutas o tracks GPX con su dificultad, estrellas de disfrute, temporada y notas de terreno.")
                    Spacer(Modifier.height(12.dp))
                    SolidButton("📂 Importar GPX nuevo", Ts.orange) { showRoutes.value = false; openGpx.launch(arrayOf("*/*")) }
                    Spacer(Modifier.height(12.dp))
                    RouteColorPicker(routeColor.value) { setRouteColor(it) }
                    Spacer(Modifier.height(12.dp))
                    SolidButton("💾 Guardar ruta activa actual en favoritos", Color(0xFF16A34A)) { saveActiveRouteToFavorites() }
                    Spacer(Modifier.height(12.dp))
                    if (savedRoutes.value.isEmpty()) {
                        Surface(shape = RoundedCornerShape(14.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                            Text("Aún no tienes tracks guardados. Carga o calcula una ruta y pulsa «Guardar ruta activa actual en favoritos».", Modifier.padding(14.dp), textAlign = TextAlign.Center, fontSize = 13.sp, color = Ts.muted)
                        }
                    }
                    savedRoutes.value.forEach { f ->
                        Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(16.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                            Column(Modifier.padding(12.dp)) {
                                Text("⭐ " + f.nameWithoutExtension, fontWeight = FontWeight.ExtraBold, color = Ts.text, maxLines = 2)
                                Text(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es")).format(Date(f.lastModified())) + " · ${f.length() / 1024} KB", fontSize = 12.sp, color = Ts.muted)
                                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniPill("Cargar") { showRoutes.value = false; loadSavedRoute(f) }
                                    MiniPill("Compartir") { shareFile(f) }
                                    MiniPill("Borrar", Ts.red) { f.delete(); refreshRoutes() }
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    /** ¿Cómo quieres iniciar este track? (#gpxJoinEntryModal). */
    @Composable
    private fun GpxJoinDialog(g: GpxData) {
        AlertDialog(
            onDismissRequest = { gpxJoin.value = null }, sheet = true,
            title = { Text("🧭 ¿Cómo quieres iniciar este track?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Track cargado. Elige desde dónde quieres enlazar desde tu posición actual:")
                    JoinOption("🚩 Ir al principio del track", "Ruta desde tu posición al inicio + track completo hasta el final", Color(0xFFEA580C)) { startGpxJoin(g, "start") }
                    JoinOption("📍 Ir al punto más cercano del track", "Ruta al punto más próximo + resto del track hasta el final", Color(0xFF16A34A)) { startGpxJoin(g, "nearest") }
                    JoinOption("🗺️ Cargar solo el track original (sin tramo de enlace)", "Muestra únicamente el archivo GPX tal como viene", Ts.muted) { startGpxJoin(g, "only") }
                }
            },
        )
    }

    @Composable
    private fun JoinOption(title: String, sub: String, color: Color, onClick: () -> Unit) {
        Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Ts.card, border = BorderStroke(2.dp, color.copy(alpha = 0.7f))) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(title, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(sub, fontSize = 12.sp, color = Ts.muted)
            }
        }
    }

    /** ¿Guardar ruta realizada? (#saveFinishedRouteModal). */
    @Composable
    private fun SaveFinishedDialog(initial: String) {
        var name by remember(initial) { mutableStateOf(initial) }
        var desc by remember { mutableStateOf("") }
        fun done() { pendingSaveName.value = null; if (afterSaveGoLobby) showLobby.value = true }
        // Subida al servidor del grupo. Quién eres se pregunta solo la primera vez
        val owner by produceState<Rides.Rider?>(null) { value = withContext(Dispatchers.IO) { Rides.planruteroOwner() } }
        val canUpload = Rides.configured || owner != null
        var upload by remember(initial, canUpload) { mutableStateOf(canUpload) }
        var mounted by remember { mutableStateOf(Rides.mounted) }
        val known by produceState(emptyList<Rides.Rider>()) { if (canUpload) value = withContext(Dispatchers.IO) { Rides.riders() } }
        var who by remember { mutableStateOf(Rides.me?.name ?: GroupManager.savedNick()) }
        var askWho by remember { mutableStateOf(Rides.me == null) }
        // PlanRutero ya sabe de quién es el móvil: no se pregunta otra vez
        LaunchedEffect(owner) { owner?.let { if (Rides.me == null) { Rides.setMe(it.name, listOf(it)); who = it.name; askWho = false } } }
        val sensors = remember(initial) { lastRecorded.any { it.moto?.motion?.leanDeg != null } }
        fun save(): String {
            val n = finalNameOf(name)
            if (upload) { Rides.setMe(who, known); if (sensors) Rides.mounted = mounted }
            saveRecorded(n, desc, upload, sensors && mounted)
            return n
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text("💾 ¿Guardar ruta realizada?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Has detenido la grabación (${Geo.formatDistance(Geo.lengthM(lastRecorded))}). Indica los datos si quieres guardar esta ruta en tu historial o descargar el paquete.")
                    Spacer(Modifier.height(10.dp))
                    Text("Nombre de la ruta *", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ts.text2)
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), placeholder = { Text("Ej. Pistas Guriezo - Castro Urdiales") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Descripción y notas del recorrido", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ts.text2)
                    OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth().height(96.dp), placeholder = { Text("Estado de las pistas, puntos de interés, dificultad, observaciones...") }, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(12.dp))
                    if (canUpload) {
                        CheckLine("Subirla al grupo y analizarla", upload) { upload = it }
                        if (upload) {
                            if (sensors) CheckLine("El móvil iba fijo a la moto", mounted) { mounted = it }
                            if (askWho) {
                                Text("¿Quién eres? *", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ts.text2)
                                OutlinedTextField(who, { who = it.take(30) }, Modifier.fillMaxWidth(), placeholder = { Text("El mismo nombre que en PlanRutero") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                                if (known.isNotEmpty()) Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    known.forEach { r -> MiniPill(r.name) { who = r.name } }
                                }
                            } else Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("La sube $who", Modifier.weight(1f), fontSize = 13.sp, color = Ts.muted)
                                MiniPill("Cambiar") { askWho = true }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    val ready = !upload || who.isNotBlank()
                    SolidButton("💾 Guardar ruta", Color(0xFF16A34A), enabled = ready) { save(); done() }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("📁 Guardar ruta + descargar .GPX", Ts.blue, enabled = ready) { exportGpx.launch(safeFileName(save()) + ".gpx"); done() }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("No guardar (solo finalizar)", Ts.card2, textColor = Ts.text2) { TrackRepository.clearTrack(); done() }
                }
            },
        )
    }

    private fun finalNameOf(name: String) = name.ifBlank { "Ruta " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date()) }

    @Composable
    private fun CheckLine(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().clickable { onChange(!on) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(on, onChange)
            Text(text, fontSize = 14.sp, color = Ts.text)
        }
    }

    /** Telemetría del trayecto (#telemetryModal). */
    @Composable
    private fun TelemetryDialog(s: TrackState, now: Long) {
        val t = telemetry(s, now)
        AlertDialog(
            onDismissRequest = { showTelemetry.value = false },
            title = { Text("📊 Telemetría del trayecto") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Surface(shape = RoundedCornerShape(50), color = Color.Transparent, border = BorderStroke(1.5.dp, Ts.sky)) {
                        Text("TRACK GRABADO (${s.points.size} PTS)", Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = Ts.sky, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Telemetría real calculada a partir del trayecto recorrido en esta salida")
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(16.dp), color = Ts.panel, border = BorderStroke(1.dp, Ts.border)) {
                        Column(Modifier.padding(12.dp)) {
                            val prof = remember(s.points.size / 10) { RouteSummary.profileOf(s.points) }
                            Row {
                                Text("⛰️ Perfil de altitud", Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = Ts.text)
                                if (prof.size < 2) Text("Sin datos suficientes", fontSize = 12.sp, color = Ts.sky, fontWeight = FontWeight.Bold)
                            }
                            if (prof.size >= 2) ElevationChart(prof)
                            else Text("Inicia el movimiento con GPS activo para dibujar el perfil de altitud del trayecto", Modifier.fillMaxWidth().padding(vertical = 30.dp), textAlign = TextAlign.Center, fontSize = 13.sp, color = Ts.muted)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val f1 = { v: Double -> String.format(Locale.ROOT, "%.1f", v) }
                    val moto = remember(s.points) { MotoSummary.of(s.points) }
                    val deg = { v: Double? -> v?.let { "${it.toInt()}°" } ?: "--" }
                    val tiles = listOf(
                        Triple("Kilometraje", String.format(Locale.ROOT, "%.2f km", t.km), Ts.text),
                        Triple("Tiempo total", Geo.formatDuration(t.totalMs), Ts.text),
                        Triple("En movimiento", Geo.formatDuration(t.movingMs), Ts.green),
                        Triple("Vel. máxima", "${t.maxKmh.toInt()} km/h", Ts.accent),
                        Triple("Vel. media", "${f1(t.avgKmh)} km/h", Ts.sky),
                        Triple("Alt. máx / mín", "${t.maxEle?.toInt() ?: "--"} / ${t.minEle?.toInt() ?: "--"} m", Ts.text),
                        Triple("Desnivel + / −", "+${t.up.toInt()}m / -${t.down.toInt()}m", Ts.green),
                        Triple("Inclinación máx", "+${f1(t.maxIncl)}%", Ts.red),
                        Triple("Inclinación mín", "${f1(t.minIncl)}%", Ts.sky),
                        Triple("Tumbada izq / der", "${deg(moto.left)} / ${deg(moto.right)}", Ts.accent),
                        Triple("Saltos", if (moto.sensors) "${moto.jumps}" else "--", Ts.text),
                        Triple("Golpe máx", if (moto.sensors) "${f1(moto.maxG)} g" else "--", Ts.red),
                    )
                    tiles.chunked(3).forEach { row ->
                        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (l, v, c) -> StatTile(l, v, c, Modifier.weight(1f)) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("💾 Descargar GPX", Color(0xFFEA580C)) { exportCurrentTrack() }
                }
            },
        )
    }

    /** Log de funcionamiento (#unifiedLogModal). */
    @Composable
    private fun LogDialog() {
        AlertDialog(
            onDismissRequest = { showLog.value = false },
            title = { Text("📄 Log de funcionamiento") },
            text = {
                Column {
                    Text(buildAnnotatedString {
                        append("Todo el registro de funcionamiento de la app se guarda en un único archivo continuo (")
                        withStyle(SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) { append("trailsync_log_unico.txt") }
                        append(").")
                    })
                    Spacer(Modifier.height(8.dp))
                    Text("Líneas registradas en archivo único: ${AppLog.size()}", color = Ts.sky, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    SolidButton("📲 Enviar por WhatsApp", Color(0xFF25D366)) { shareLogWhatsApp() }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("📋 Copiar log completo", Ts.blue) { copyText("Log TrailSync", AppLog.dump()) }
                    Spacer(Modifier.height(8.dp))
                    SolidButton("💾 Descargar archivo único (.txt)", Ts.card2, textColor = Ts.text) { exportLog.launch("trailsync_log_unico.txt") }
                }
            },
        )
    }

    /** Ir a ubicación (#gotoModal). */
    @Composable
    private fun GotoDialog() {
        var text by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        fun go(lat: Double, lon: Double) {
            showGoto.value = false
            navMode.value = "dest"; navPts.clear(); navPts += NavPoint(lat, lon, String.format(Locale.ROOT, "%.4f, %.4f", lat, lon))
            navStep.value = 3; showNav.value = true
        }
        AlertDialog(
            onDismissRequest = { showGoto.value = false }, sheet = true,
            title = { Text("📍 Ir a ubicación") },
            text = {
                Column {
                    SheetSub("Pega unas coordenadas o un enlace de Google Maps. Después eliges cómo llegar: carretera u off-road.")
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("43.3420, -3.3090 · 43°20'31\"N 3°18'32\"W · enlace de Maps") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                    err?.let { Text(it, color = Ts.red, fontSize = 13.sp) }
                    Spacer(Modifier.height(10.dp))
                    SolidButton("🏁 Ir a estas coordenadas", Ts.orange) { parseCoords(text)?.let { go(it.first, it.second) } ?: run { err = "No reconozco esas coordenadas" } }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineAction("🔎 Buscar un lugar", Ts.text, Modifier.weight(1f)) { showGoto.value = false; showPlaceSearch.value = true }
                        OutlineAction("🎯 Centro del mapa", Ts.text, Modifier.weight(1f)) { mapCenter()?.let { go(it.first, it.second) } }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("También puedes mantener pulsado un punto del mapa. Sin conexión no se puede calcular la ruta por carreteras.", fontSize = 12.sp, color = Ts.muted)
                }
            },
        )
    }

    /** Buscar lugar, monte o pico (#placeSearchModal). */
    @Composable
    private fun PlaceSearchDialog() {
        var q by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<PlaceHit>?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        fun search() {
            if (q.isBlank()) return
            busy = true
            scope.launch { hits = runCatching { searchPlaces(q.trim()) }.getOrDefault(emptyList()); busy = false }
        }
        AlertDialog(
            onDismissRequest = { showPlaceSearch.value = false },
            title = { Text("🔎 Buscar lugar, monte o pico") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Busca una dirección, pueblo, monte, cumbre o pico. Te llevaremos al mapa y podrás decidir si quieres ir.", fontSize = 14.sp, color = Ts.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text("Ej. Pico Kolitza, Monte Ranero…") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                        Spacer(Modifier.width(8.dp))
                        SolidButton("Buscar", Ts.blue, Modifier.width(100.dp)) { search() }
                    }
                    if (busy) Text("Buscando…", Modifier.padding(top = 8.dp), color = Ts.muted)
                    hits?.let { if (it.isEmpty() && !busy) Text("Sin resultados", Modifier.padding(top = 8.dp), color = Ts.muted) }
                    hits?.forEach { h ->
                        Surface(Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp), color = Ts.card, border = BorderStroke(1.dp, Ts.border)) {
                            Column(Modifier.padding(10.dp)) {
                                Text(h.name, fontSize = 14.sp, color = Ts.text, maxLines = 2)
                                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniPill("Ver en el mapa") {
                                        showPlaceSearch.value = false; following.value = false
                                        map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.cameraMode = CameraMode.NONE
                                        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(h.lat, h.lon), 13.0), 900)
                                    }
                                    MiniPill("Ir aquí", Ts.accent) {
                                        showPlaceSearch.value = false
                                        navMode.value = "dest"; navPts.clear(); navPts += NavPoint(h.lat, h.lon, h.name.substringBefore(","))
                                        navStep.value = 3; showNav.value = true
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    /** Bloqueo para la lluvia (#rain-lock-shield): escudo transparente sobre el mapa con la barra
     *  inferior KM/H · KM · candado rojo · DESNIVEL · TIEMPO. Se desbloquea manteniendo el candado 1,5 s. */
    @Composable
    private fun RainLock(s: TrackState, now: Long) {
        val progress = remember { androidx.compose.animation.core.Animatable(0f) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
            }
        ) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp).padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(shape = RoundedCornerShape(50), color = Color(0xE6991B1B)) {
                    Text(
                        if (progress.value > 0f) "Mantén pulsado…" else "🌧️ Pantalla bloqueada · mantén el candado para desbloquear",
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(29.dp),
                    color = Ts.panel.copy(alpha = 0.94f), contentColor = Ts.text, border = BorderStroke(1.dp, Ts.border), shadowElevation = 10.dp,
                ) {
                    Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        val kmh = ((s.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f).toInt()
                        val km = String.format(Locale.ROOT, "%.1f", s.distanceM / 1000).replace('.', ',')
                        val time = s.startedAt?.let { Geo.formatDuration(now - it) } ?: "0:00:00"
                        DockCell("$kmh", "KM/H", Modifier.weight(1f))
                        DockCell(km, "KM", Modifier.weight(1f))
                        Box(
                            Modifier.size(48.dp).pointerInput(Unit) {
                                detectTapGestures(onPress = {
                                    val job = scope.launch {
                                        progress.snapTo(0f)
                                        progress.animateTo(1f, androidx.compose.animation.core.tween(1500, easing = androidx.compose.animation.core.LinearEasing))
                                    }
                                    val releasedEarly = kotlinx.coroutines.withTimeoutOrNull(1500) { tryAwaitRelease() }
                                    job.cancel()
                                    scope.launch { progress.snapTo(0f) }
                                    if (releasedEarly == null) rainLock.value = false
                                })
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.fillMaxSize().background(Color(0xF5991B1B), CircleShape).border(2.5.dp, Color(0xFFEF4444), CircleShape))
                            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                                drawArc(Color.White, -90f, 360f * progress.value, false, style = Stroke(width = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                            }
                            Ico(R.drawable.ic_rain_lock, 26.dp, Color.White)
                        }
                        DockCell("+${s.elevationGainM.toInt()}", "DESNIVEL", Modifier.weight(1f))
                        DockCell(time, "TIEMPO", Modifier.weight(1.2f))
                    }
                }
            }
        }
    }

    @Composable
    private fun DockCell(value: String, label: String, modifier: Modifier) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = Ts.text, maxLines = 1)
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Ts.muted, maxLines = 1, letterSpacing = 0.5.sp)
        }
    }

    /** Popover del botón DÍA (#displayStyleMenu): 4 estilos que cambian el propio mapa. */
    @Composable
    private fun DisplayMenu() {
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { showDisplayMenu.value = false }) {
            Surface(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 96.dp, end = 86.dp).width(300.dp),
                shape = RoundedCornerShape(22.dp), color = Ts.panel, contentColor = Ts.text,
                border = BorderStroke(1.dp, Ts.border), shadowElevation = 12.dp,
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🎨 Estilo del mapa", Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp), fontWeight = FontWeight.Black, fontSize = 15.sp)
                    displayModes.forEach { m ->
                        val sel = m.key == mapDisplay.value
                        Surface(
                            onClick = { selectDisplay(m.key) }, shape = RoundedCornerShape(16.dp),
                            color = if (sel) Ts.orange.copy(alpha = 0.12f) else Ts.card,
                            border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) Ts.orange else Ts.border),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.icon, fontSize = 24.sp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    Text(m.sub, fontSize = 11.sp, color = Ts.muted, lineHeight = 14.sp)
                                }
                                if (sel) Text("✓", color = Ts.orange, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    /** #routePlannerModal: se abre al mantener pulsado un punto; al tocar un perfil calcula la ruta. */
    @Composable
    private fun RoutePlanner(dest: Pair<Double, Double>) {
        val busy = plannerBusy.value
        AlertDialog(
            onDismissRequest = { if (plannerBusy.value == null) plannerDest.value = null },
            sheet = true,
            title = { Text("🧭 Crear ruta rutable para el grupo", fontWeight = FontWeight.Black) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        String.format(Locale.ROOT, "Destino: %.5f, %.5f · Mantén pulsado cualquier punto del mapa para cambiar el destino.", dest.first, dest.second),
                        fontSize = 13.sp, color = Ts.text2,
                    )
                    FuelPlanner()
                    SectionBadge("🛣️ Carretera (Asfalto)", Color(0xFF0369A1), Color(0xFFE0F2FE))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        profileBadges.take(3).forEach { (p, badge, t) -> ProfileCard(badge, t.first, t.second, busy != null && profile.value == p, Modifier.weight(1f)) { computePlannerRoute(p) } }
                    }
                    SectionBadge("⛰️ Off-Road (Pistas y Caminos)", Color(0xFFC2410C), Color(0xFFFFEDD5))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        profileBadges.drop(3).forEach { (p, badge, t) -> ProfileCard(badge, t.first, t.second, busy != null && profile.value == p, Modifier.weight(1f)) { computePlannerRoute(p) } }
                    }
                    busy?.let { Text(it, color = Ts.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                }
            },
            dismissButton = {
                Text(
                    "Cerrar", Modifier.clickable { if (plannerBusy.value == null) plannerDest.value = null }.padding(10.dp),
                    color = Ts.muted, fontWeight = FontWeight.Bold, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                )
            },
        )
    }

    @Composable
    private fun Lobby(gs: GroupState) {
        var nick by remember { mutableStateOf(GroupManager.savedNick()) }
        var code by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        // Tapa el mapa sin robar el arrastre al scroll ni los toques a los campos de texto
        Box(Modifier.fillMaxSize().background(Ts.bg).clickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
        ) {}) {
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
                                GroupManager.create("", nick.trim()); error = null; showLobby.value = false; startRideIfNeeded()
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
                                    else -> { GroupManager.join(inv.first, inv.second, nick.trim()); error = null; showLobby.value = false; startRideIfNeeded() }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            onClick = { if (nick.isBlank()) error = "Escribe tu nombre" else { lobbyNick = nick.trim(); scanQr.launch(ScanOptions().setPrompt("Apunta al QR de TrailSync de tu compañero").setBeepEnabled(false).setOrientationLocked(false)) } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(20.dp),
                            color = Ts.panel, border = BorderStroke(2.dp, Ts.ringSky),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                                Text("📷 Unirse escaneando QR con cámara", color = Ts.sky, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            }
                        }
                    }
                }
                error?.let { Text(it, color = Ts.red, fontWeight = FontWeight.Bold) }
                TsCard {
                    val gps = hasLocationPermission()
                    val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("Permisos del dispositivo", Ts.muted, Modifier.weight(1f))
                        if (!gps || !mic) Text("ACTIVAR", Modifier.clickable { requestPermissions(); if (!mic) askMicOnly.launch(Manifest.permission.RECORD_AUDIO) }, color = Color(0xFFFBBF24), fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("🛰️ GPS: " + (if (gps) "✅ Activo" else "⚠️ Pendiente") + " · 🎙️ Micrófono: " + (if (mic) "✅ Activo" else "⚠️ Pendiente"), color = Ts.text2, fontSize = 15.sp)
                }
                val rec by TrackRepository.state.collectAsState()
                if (rec.recording) Text("🔴 Grabando la salida: ${Geo.formatDistance(rec.distanceM)}. Para guardarla, entra al mapa y pulsa «Atrás».", color = Ts.text2, fontSize = 14.sp)
                SolidButton("🗺️ Ir al mapa sin grupo", Ts.card2, textColor = Ts.text) {
                    if (nick.isNotBlank()) GroupManager.setNick(nick.trim())
                    showLobby.value = false
                    startRideIfNeeded()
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


    companion object {
        private const val SRC_TRACK = "ts-track"
        private const val LAYER_TRACK = "ts-track-line"
        private const val SRC_ROUTE = "ts-route"
        private const val LAYER_ROUTE = "ts-route-line"
        private const val LAYER_ROUTE_CASE = "ts-route-case"
        private const val SRC_STOPS = "ts-stops"
        private const val LAYER_STOPS = "ts-stops-circle"
        private const val SRC_LEGALMAP = "ts-mapa-legal"
        private const val LAYER_LEGALMAP = "ts-mapa-legal-zonas"
        private const val LAYER_LEGALMAP_LINE = "ts-mapa-legal-pecuarias"
        private const val SRC_LEGAL = "ts-legal"
        private const val LAYER_LEGAL = "ts-legal-line"
        private const val LAYER_LEGAL_CASE = "ts-legal-case"
        private const val LAYER_LEGAL_CUT = "ts-legal-cut"
        private const val LAYER_LEGAL_PINS = "ts-legal-pins"
        private const val SRC_NAV_PINS = "ts-nav-pins"
        private const val LAYER_NAV_PINS = "ts-nav-pins-symbol"
        private const val OFF_ROUTE_M = 60.0
        private const val SRC_GROUP = "ts-group"
        private const val LAYER_GROUP = "ts-group-circle"
        private const val LAYER_GROUP_LABEL = "ts-group-label"
        private const val LAYER_GROUP_RIDERS = "ts-group-riders"
        private const val SRC_SELF = "ts-self"
        private const val LAYER_SELF_LABEL = "ts-self-label"
        private const val LAYER_SELF_ARROW = "ts-self-arrow"
        private val RIDER_PALETTE = listOf("#f59e0b", "#2563eb", "#16a34a", "#9333ea", "#e11d48", "#0891b2", "#d97706", "#4f46e5", "#059669")
        private const val SRC_GROUP_ROUTE = "ts-group-route"
        private const val LAYER_GROUP_ROUTE = "ts-group-route-line"
        private const val SRC_GPX = "ts-gpx"
        private const val LAYER_GPX = "ts-gpx-line"
    }
}
