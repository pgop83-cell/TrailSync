package com.trailsync.nativo

import android.Manifest
import android.app.Presentation
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.AppManager
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.util.TimeZone
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * Android Auto: TrailSync como app de navegación. Muestra el mapa, tu moto, la ruta y la
 * maniobra siguiente en la pantalla del coche. La ruta se elige en el móvil.
 */
class TrailSyncCarService : CarAppService() {
    // APK instalado fuera de Play: se acepta cualquier anfitrión (Android Auto en modo desarrollador)
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = TrailSyncCarSession()
}

class TrailSyncCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = TrailSyncCarScreen(carContext)
}

class TrailSyncCarScreen(ctx: CarContext) : Screen(ctx) {
    private val renderer = CarMapRenderer(ctx)
    private var navigating = false
    private val navManager: NavigationManager by lazy { ctx.getCarService(NavigationManager::class.java) }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                TrackRepository.init(carContext)
                GroupManager.init(carContext)
                if (ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    runCatching { TrackingService.start(carContext) }
                }
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer)
                navManager.setNavigationManagerCallback(object : NavigationManagerCallback {
                    override fun onStopNavigation() { NavState.stop() }
                    override fun onAutoDriveEnabled() {}
                })
                lifecycleScope.launch {
                    // Lo que avisan los demás del grupo, al llegar y al acercarse
                    GroupManager.state.map { g -> g.incidentAlert?.let { it.wp.id to it.near } }.distinctUntilChanged().collect {
                        GroupManager.state.value.incidentAlert?.let { a -> CarToast.makeText(carContext, IncidentWatch.banner(a), CarToast.LENGTH_LONG).show() }
                    }
                }
                lifecycleScope.launch {
                    combine(TrackRepository.state, NavState.state, GroupManager.state) { t, n, g -> Triple(t, n, g) }.collect { (t, n, g) ->
                        renderer.update(t, n, g)
                        val now = n.points.isNotEmpty()
                        if (now != navigating) {
                            navigating = now
                            runCatching { if (now) navManager.navigationStarted() else navManager.navigationEnded() }
                        }
                        invalidate()
                    }
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                runCatching { if (navigating) navManager.navigationEnded() }
                renderer.release()
            }
        })
    }

    /** El mismo botón de incidencia que en el móvil. */
    private fun markIncident() {
        val text = when (TrackRepository.mark()) {
            TrackRepository.Marked.YES, TrackRepository.Marked.REPEATED -> if (GroupManager.state.value.code != null) "Incidencia marcada y avisada al grupo" else "Incidencia marcada"
            TrackRepository.Marked.NO_GPS -> "Sin buena señal de GPS"
            TrackRepository.Marked.NOT_RECORDING -> "No se está grabando"
        }
        CarToast.makeText(carContext, text, CarToast.LENGTH_SHORT).show()
    }

    private fun icon(res: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    private fun distance(m: Double): Distance =
        if (m >= 1000) Distance.create(m / 1000.0, Distance.UNIT_KILOMETERS) else Distance.create((Math.round(m / 10.0) * 10).toDouble(), Distance.UNIT_METERS)

    override fun onGetTemplate(): Template {
        val n = NavState.state.value
        val strip = ActionStrip.Builder()
            .addAction(Action.Builder().setTitle(listOf("NORTE", "RUMBO", "3D")[renderer.viewMode]).setOnClickListener { renderer.cycleView(); invalidate() }.build())
            .apply { if (TrackRepository.state.value.recording) addAction(Action.Builder().setTitle("Aviso").setOnClickListener { markIncident() }.build()) }
            .addAction(Action.Builder().setTitle("Centrar").setOnClickListener { renderer.recenter() }.build())
            .apply { if (n.points.isNotEmpty()) addAction(Action.Builder().setTitle("Terminar").setOnClickListener { NavState.stop() }.build()) }
            .build()
        val mapStrip = ActionStrip.Builder()
            .addAction(Action.Builder().setIcon(icon(R.drawable.ic_car_zoom_in)).setOnClickListener { renderer.zoom(1.0) }.build())
            .addAction(Action.Builder().setIcon(icon(R.drawable.ic_car_zoom_out)).setOnClickListener { renderer.zoom(-1.0) }.build())
            .build()
        val b = NavigationTemplate.Builder().setActionStrip(strip).setMapActionStrip(mapStrip)
        val info = n.info
        when {
            n.points.isEmpty() -> b.setNavigationInfo(
                MessageInfo.Builder("TrailSync").setText("Elige o calcula una ruta en el móvil y aparecerá aquí.").setImage(icon(R.drawable.ic_rider_arrow)).build()
            )
            info == null -> {}
            else -> {
                // La indicación de giro la pinta TrailSync sobre el mapa (la misma tarjeta que en el móvil)
                if (!info.offRoute) {
                    val kmh = (TrackRepository.state.value.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f
                    val secs = (info.remainingM / (if (kmh > 10) kmh / 3.6 else 12.0)).toLong()
                    b.setDestinationTravelEstimate(
                        TravelEstimate.Builder(distance(info.remainingM), DateTimeWithZone.create(System.currentTimeMillis() + secs * 1000, TimeZone.getDefault()))
                            .setRemainingTimeSeconds(secs).build()
                    )
                }
            }
        }
        return b.build()
    }
}

/** Pinta un MapView de MapLibre en la superficie que da Android Auto (pantalla virtual + Presentation). */
class CarMapRenderer(private val ctx: CarContext) : SurfaceCallback {
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var follow = true
    private var lastFollowOff = 0L
    private var lastTrack: TrackState? = null
    private var lastNav: ActiveNav? = null
    private var lastGroup: GroupState? = null
    private var card: android.widget.ImageView? = null
    private var visible: android.graphics.Rect? = null
    private var surfW = 0; private var surfH = 0
    private var userZoomAt = 0L
    private val prefs = ctx.getSharedPreferences("ajustes", android.content.Context.MODE_PRIVATE)
    /** 0 NORTE, 1 RUMBO, 2 3D: la misma elección que en el móvil. */
    val viewMode: Int get() = prefs.getInt("brujula", 0).coerceIn(0, 2)

    private fun prefList(key: String, def: List<Float>) =
        prefs.getString(key, null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == def.size } ?: def

    fun cycleView() {
        prefs.edit().putInt("brujula", (viewMode + 1) % 3).commit()
        follow = true; userZoomAt = 0L
        mapView?.post { redraw() }
    }

    // Brújula del móvil: parado o despacio, en RUMBO y 3D el mapa gira hacia donde apunta el móvil (como en la app)
    private var compassDeg: Double? = null
    private var lastCompassMove = 0L
    private val sensorListener = object : android.hardware.SensorEventListener {
        private val rot = FloatArray(9); private val remap = FloatArray(9); private val ori = FloatArray(3)
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            android.hardware.SensorManager.getRotationMatrixFromVector(rot, e.values)
            val r = runCatching { ctx.getSystemService(DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY).rotation }.getOrDefault(0)
            val (ax, ay) = when (r) {
                android.view.Surface.ROTATION_90 -> android.hardware.SensorManager.AXIS_Y to android.hardware.SensorManager.AXIS_MINUS_X
                android.view.Surface.ROTATION_180 -> android.hardware.SensorManager.AXIS_MINUS_X to android.hardware.SensorManager.AXIS_MINUS_Y
                android.view.Surface.ROTATION_270 -> android.hardware.SensorManager.AXIS_MINUS_Y to android.hardware.SensorManager.AXIS_X
                else -> android.hardware.SensorManager.AXIS_X to android.hardware.SensorManager.AXIS_Y
            }
            android.hardware.SensorManager.remapCoordinateSystem(rot, ax, ay, remap)
            android.hardware.SensorManager.getOrientation(remap, ori)
            var deg = Math.toDegrees(ori[0].toDouble())
            if (deg < 0) deg += 360.0
            val prev = compassDeg
            // Suavizado para que no tiemble
            compassDeg = if (prev == null) deg else { val d = ((deg - prev + 540) % 360) - 180; (prev + d * 0.25 + 360) % 360 }
            val now = System.currentTimeMillis()
            if (now - lastCompassMove > 120 && usingCompass()) { lastCompassMove = now; mapView?.post { applyCompassBearing() } }
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }
    private fun usingCompass(): Boolean {
        if (viewMode == 0 || !follow || compassDeg == null) return false
        val loc = lastTrack?.location ?: return false
        return !(loc.hasBearing() && loc.hasSpeed() && loc.speed > 2.8f)
    }
    private fun applyCompassBearing() {
        val m = map ?: return
        val b = compassDeg ?: return
        if (Math.abs(((m.cameraPosition.bearing - b + 540) % 360) - 180) > 1.0) m.moveCamera(CameraUpdateFactory.bearingTo(b))
    }
    private fun startCompass() {
        val sm = ctx.getSystemService(android.hardware.SensorManager::class.java) ?: return
        val sen = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR) ?: return
        sm.registerListener(sensorListener, sen, android.hardware.SensorManager.SENSOR_DELAY_UI)
    }
    private fun stopCompass() { runCatching { ctx.getSystemService(android.hardware.SensorManager::class.java)?.unregisterListener(sensorListener) } }

    override fun onVisibleAreaChanged(visibleArea: android.graphics.Rect) { visible = android.graphics.Rect(visibleArea); mapView?.post { redraw() } }

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        val surface = c.surface ?: return
        release()
        MapLibre.getInstance(ctx)
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay("TrailSyncAuto", c.width, c.height, c.dpi, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        display = vd
        surfW = c.width; surfH = c.height
        val p = Presentation(ctx, vd.display)
        val mv = MapView(p.context)
        val root = android.widget.FrameLayout(p.context)
        root.addView(mv, android.widget.FrameLayout.LayoutParams(-1, -1))
        val iv = android.widget.ImageView(p.context)
        root.addView(iv, android.widget.FrameLayout.LayoutParams(-2, -2))
        card = iv
        p.setContentView(root)
        p.show()
        presentation = p
        mapView = mv
        mv.onCreate(null); mv.onStart(); mv.onResume()
        startCompass()
        mv.getMapAsync { m ->
            map = m
            m.uiSettings.isAttributionEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.cameraPosition = CameraPosition.Builder().target(LatLng(40.4168, -3.7038)).zoom(15.5).build()
            m.setStyle(Style.Builder().fromUri(BaseLayer.VECTOR.styleUrl()!!)) { st ->
                style = st
                st.addImage("ts-self", moto3dBitmap(ctx, "self", 72))
                RIDER_COLORS.forEach { st.addImage("rider-$it", moto3dBitmap(ctx, it, 58)) }
                st.addImage("incident", incidentBitmap((34 * ctx.resources.displayMetrics.density).toInt()))
                st.addSource(GeoJsonSource("route"))
                st.addLayer(LineLayer("route-case", "route").withProperties(
                    PropertyFactory.lineColor(AColor.WHITE), PropertyFactory.lineWidth(11f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
                st.addLayer(LineLayer("route-line", "route").withProperties(
                    PropertyFactory.lineColor(Expression.get("color")), PropertyFactory.lineWidth(7f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
                st.addSource(GeoJsonSource("track"))
                st.addLayer(LineLayer("track-line", "track").withProperties(
                    PropertyFactory.lineColor(AColor.parseColor("#EA580C")), PropertyFactory.lineWidth(5f)))
                st.addSource(GeoJsonSource("riders"))
                st.addLayer(SymbolLayer("riders", "riders").withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")), PropertyFactory.iconRotate(Expression.get("heading")),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.textField(Expression.get("label")), PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(14f), PropertyFactory.textOffset(arrayOf(1.8f, 0f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT), PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textColor(AColor.parseColor("#1C2230")), PropertyFactory.textHaloColor(AColor.WHITE), PropertyFactory.textHaloWidth(2f)))
                redraw()
            }
        }
    }

    override fun onSurfaceDestroyed(c: SurfaceContainer) = release()

    override fun onScroll(distanceX: Float, distanceY: Float) {
        follow = false; lastFollowOff = System.currentTimeMillis()
        map?.scrollBy(-distanceX, -distanceY, 0)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        userZoomAt = System.currentTimeMillis()
        map?.let { m -> m.moveCamera(CameraUpdateFactory.zoomBy(Math.log(scaleFactor.toDouble()) / Math.log(2.0))) }
    }

    fun zoom(delta: Double) { userZoomAt = System.currentTimeMillis(); map?.animateCamera(CameraUpdateFactory.zoomBy(delta), 300) }

    fun recenter() { follow = true; userZoomAt = 0L; mapView?.post { redraw() } }

    fun update(t: TrackState, n: ActiveNav, g: GroupState) {
        lastTrack = t; lastNav = n; lastGroup = g
        mapView?.post { redraw() }
    }

    private fun redraw() {
        val st = style ?: return
        val m = map ?: return
        val n = lastNav
        st.getSourceAs<GeoJsonSource>("route")?.setGeoJson(
            if (n == null || n.points.size < 2) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(n.points.map { Point.fromLngLat(it.lon, it.lat) }))
                .apply { addStringProperty("color", n.color) })
        )
        val t = lastTrack
        st.getSourceAs<GeoJsonSource>("track")?.setGeoJson(
            if (t == null || t.points.size < 2) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(t.points.map { Point.fromLngLat(it.lon, it.lat) })))
        )
        val feats = mutableListOf<Feature>()
        lastGroup?.peers?.values?.forEach { p ->
            feats += Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply {
                addStringProperty("icon", "rider-" + RIDER_COLORS[Math.abs(p.peerId.hashCode() % RIDER_COLORS.size)])
                addNumberProperty("heading", p.heading); addStringProperty("label", p.nick)
            }
        }
        lastGroup?.waypoints?.filter { it.incident }?.forEach { w ->
            feats += Feature.fromGeometry(Point.fromLngLat(w.lon, w.lat)).apply { addStringProperty("icon", "incident"); addNumberProperty("heading", 0); addStringProperty("label", IncidentWatch.what(w)) }
        }
        val loc = t?.location
        if (loc != null) {
            feats += Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)).apply {
                addStringProperty("icon", "ts-self")
                val fast = loc.hasBearing() && loc.hasSpeed() && loc.speed > 2.8f
                addNumberProperty("heading", if (fast) loc.bearing.toDouble() else compassDeg ?: if (loc.hasBearing()) loc.bearing.toDouble() else 0.0)
                addStringProperty("label", "")
            }
            if (!follow && System.currentTimeMillis() - lastFollowOff > 12_000) follow = true
            if (follow) {
                val bearing = when {
                    viewMode == 0 -> 0.0
                    loc.hasBearing() && loc.hasSpeed() && loc.speed > 2.8f -> loc.bearing.toDouble()
                    compassDeg != null -> compassDeg!!
                    else -> m.cameraPosition.bearing
                }
                val tilt = prefList("vistaTilt", listOf(0f, 0f, 45f))[viewMode].toDouble()
                val zoom = if (System.currentTimeMillis() - userZoomAt < 30_000) m.cameraPosition.zoom else {
                    if (prefs.getBoolean("zoomDinamico", true)) {
                        val speeds = prefList("tramosVel", listOf(25f, 55f, 90f)); val zooms = prefList("tramosZoom", listOf(16.5f, 15.5f, 14.5f, 13.5f))
                        val kmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
                        val i = speeds.indexOfFirst { kmh <= it }.let { if (it < 0) speeds.size else it }
                        zooms[i].toDouble()
                    } else prefList("vistaZoom", listOf(16f, 16f, 16.5f))[viewMode].toDouble()
                }
                // Tu moto: centrada en NORTE; abajo (como en el móvil) en RUMBO y 3D, dentro de la zona que no tapan las tarjetas
                val va = visible ?: android.graphics.Rect(0, 0, surfW, surfH)
                val ax = surfW / 2.0
                val ay = if (viewMode == 0) va.exactCenterY().toDouble() else va.top + va.height() * 0.80
                val w = surfW.toDouble(); val h = surfH.toDouble()
                val pad = doubleArrayOf((2 * ax - w).coerceAtLeast(0.0), (2 * ay - h).coerceAtLeast(0.0), (w - 2 * ax).coerceAtLeast(0.0), (h - 2 * ay).coerceAtLeast(0.0))
                val upd = CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(LatLng(loc.latitude, loc.longitude)).bearing(bearing).tilt(tilt)
                        .zoom(zoom.coerceIn(11.0, 19.0)).padding(pad[0], pad[1], pad[2], pad[3]).build())
                // Con la brújula girando el mapa, sin animación (si no, cada giro cortaría el desplazamiento)
                if (usingCompass()) m.moveCamera(upd) else m.animateCamera(upd, 900)
            }
        }
        drawCard(n)
        st.getSourceAs<GeoJsonSource>("riders")?.setGeoJson(FeatureCollection.fromFeatures(feats))
    }

    /** Tarjeta de giro de TrailSync (TbtHud del móvil): flecha naranja, distancia grande y la indicación. */
    private fun drawCard(n: ActiveNav?) {
        val iv = card ?: return
        val info = n?.info
        if (n == null || n.points.isEmpty() || info == null) { iv.visibility = android.view.View.GONE; return }
        val res = iv.context.resources
        val d = res.displayMetrics.density
        val wPx = (170 * d).toInt(); val hPx = (if (info.offRoute) 70 else 190) * d
        val bmp = android.graphics.Bitmap.createBitmap(wPx, hPx.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val rect = android.graphics.RectF(2 * d, 2 * d, wPx - 2 * d, hPx - 2 * d)
        val arrive = info.turn?.kind == TurnKind.ARRIVE
        p.color = if (info.offRoute) AColor.parseColor("#DC2626") else AColor.parseColor("#141917")
        c.drawRoundRect(rect, 18 * d, 18 * d, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3 * d
        p.color = AColor.parseColor(if (arrive) "#22C55E" else "#E8A33D")
        if (!info.offRoute) c.drawRoundRect(rect, 18 * d, 18 * d, p)
        p.style = android.graphics.Paint.Style.FILL
        p.textAlign = android.graphics.Paint.Align.CENTER
        p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        if (info.offRoute) {
            p.color = AColor.WHITE; p.textSize = 19 * d
            c.drawText("🧭 Desvío de ruta", wPx / 2f, hPx / 2f + 7 * d, p)
        } else {
            val icon = when (info.turn?.kind) {
                TurnKind.SLIGHT_LEFT -> R.drawable.ic_turn_slight_left
                TurnKind.LEFT, TurnKind.SHARP_LEFT -> R.drawable.ic_turn_sharp_left
                TurnKind.SLIGHT_RIGHT -> R.drawable.ic_turn_slight_right
                TurnKind.RIGHT, TurnKind.SHARP_RIGHT -> R.drawable.ic_turn_sharp_right
                TurnKind.UTURN -> R.drawable.ic_turn_uturn
                TurnKind.ARRIVE -> R.drawable.ic_turn_finish
                null -> R.drawable.ic_turn_straight
            }
            androidx.core.content.ContextCompat.getDrawable(iv.context, icon)?.mutate()?.let { dr ->
                dr.setTint(AColor.parseColor(if (arrive) "#22C55E" else "#FF6A3D"))
                val s = (80 * d).toInt(); val l = (wPx - s) / 2; val t = (10 * d).toInt()
                dr.setBounds(l, t, l + s, t + s); dr.draw(c)
            }
            val dist = Geo.formatDistance(info.toTurnM ?: info.remainingM)
            val num = dist.substringBeforeLast(' '); val unit = dist.substringAfterLast(' ', "")
            p.color = AColor.WHITE; p.textSize = 44 * d
            val numW = p.measureText(num)
            val unitP = android.graphics.Paint(p).apply { color = AColor.parseColor("#AEB4B1"); textSize = 18 * d }
            val total = numW + 4 * d + unitP.measureText(unit)
            p.textAlign = android.graphics.Paint.Align.LEFT; unitP.textAlign = android.graphics.Paint.Align.LEFT
            val x0 = (wPx - total) / 2f; val base = 138 * d
            c.drawText(num, x0, base, p)
            c.drawText(unit, x0 + numW + 4 * d, base, unitP)
            val txt = info.turn?.text?.replaceFirstChar { it.uppercase() } ?: "Sigue la ruta"
            val tp = android.graphics.Paint(p).apply { textSize = 15 * d; color = AColor.parseColor("#E5E7EB"); textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT }
            var line = txt
            while (tp.measureText(line) > wPx - 20 * d && line.length > 4) line = line.dropLast(2) + "…"
            c.drawText(line, wPx / 2f, 172 * d, tp)
        }
        iv.setImageBitmap(bmp)
        (iv.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
            lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
            lp.leftMargin = (12 * d).toInt(); lp.topMargin = (12 * d).toInt(); iv.layoutParams = lp
        }
        iv.visibility = android.view.View.VISIBLE
    }

    fun release() {
        stopCompass()
        runCatching { mapView?.onPause(); mapView?.onStop(); mapView?.onDestroy() }
        runCatching { presentation?.dismiss() }
        runCatching { display?.release() }
        mapView = null; map = null; style = null; presentation = null; display = null; card = null
    }
}

val RIDER_COLORS = listOf("#f59e0b", "#2563eb", "#16a34a", "#9333ea", "#e11d48", "#0891b2", "#d97706", "#4f46e5", "#059669")

/** La flecha de moto de la PWA (buildGoogleMapsMotoSvg, viewBox 64) en el color pedido. */
fun riderArrowBitmap(ctx: android.content.Context, hex: String, dp: Int = 42): android.graphics.Bitmap {
    val size = (dp * ctx.resources.displayMetrics.density).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(size.coerceAtLeast(16), size.coerceAtLeast(16), android.graphics.Bitmap.Config.ARGB_8888)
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

private val MOTO3D = mapOf(
    "self" to R.drawable.moto3d_self, "stale" to R.drawable.moto3d_stale, "sos" to R.drawable.moto3d_sos,
    "#f59e0b" to R.drawable.moto3d_f59e0b, "#2563eb" to R.drawable.moto3d_2563eb, "#16a34a" to R.drawable.moto3d_16a34a,
    "#9333ea" to R.drawable.moto3d_9333ea, "#e11d48" to R.drawable.moto3d_e11d48, "#0891b2" to R.drawable.moto3d_0891b2,
    "#d97706" to R.drawable.moto3d_d97706, "#4f46e5" to R.drawable.moto3d_4f46e5, "#059669" to R.drawable.moto3d_059669,
)

/** Motero en 3D (renders de referencia de Pablo) para tu posición y la de los compañeros. */
fun moto3dBitmap(ctx: android.content.Context, key: String, dp: Int = 64): android.graphics.Bitmap {
    val res = MOTO3D[key.lowercase()] ?: R.drawable.moto3d_self
    val src = android.graphics.BitmapFactory.decodeResource(ctx.resources, res, android.graphics.BitmapFactory.Options().apply { inScaled = false })
    val px = (dp * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(16)
    return android.graphics.Bitmap.createScaledBitmap(src, px, px, true).apply { density = ctx.resources.displayMetrics.densityDpi }
}

/** Rombo amarillo con una admiración, como las señales de obra. */
internal fun incidentBitmap(size: Int): android.graphics.Bitmap {
    val b = android.graphics.Bitmap.createBitmap(size.coerceAtLeast(16), size.coerceAtLeast(16), android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b); val s = size.toFloat(); val m = s * 0.06f
    val path = android.graphics.Path().apply { moveTo(s / 2, m); lineTo(s - m, s / 2); lineTo(s / 2, s - m); lineTo(m, s / 2); close() }
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = AColor.parseColor("#FFCC00") }
    c.drawPath(path, p)
    p.color = AColor.parseColor("#14181D"); p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = s * 0.07f; p.strokeJoin = android.graphics.Paint.Join.ROUND; p.strokeCap = android.graphics.Paint.Cap.ROUND
    c.drawPath(path, p)
    p.strokeWidth = s * 0.1f; c.drawLine(s / 2, s * 0.3f, s / 2, s * 0.52f, p); c.drawPoint(s / 2, s * 0.68f, p)
    return b
}
