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
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.util.TimeZone
import kotlinx.coroutines.flow.combine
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

    private fun icon(res: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    private fun distance(m: Double): Distance =
        if (m >= 1000) Distance.create(m / 1000.0, Distance.UNIT_KILOMETERS) else Distance.create((Math.round(m / 10.0) * 10).toDouble(), Distance.UNIT_METERS)

    override fun onGetTemplate(): Template {
        val n = NavState.state.value
        val strip = ActionStrip.Builder()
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
            info == null -> b.setNavigationInfo(RoutingInfo.Builder().setLoading(true).build())
            info.offRoute -> b.setNavigationInfo(MessageInfo.Builder("Desvío de ruta").setText("Vuelve al track").setImage(icon(R.drawable.ic_turn_uturn)).build())
            else -> {
                val (type, res) = when (info.turn?.kind) {
                    TurnKind.SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT to R.drawable.ic_turn_slight_left
                    TurnKind.LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT to R.drawable.ic_turn_sharp_left
                    TurnKind.SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT to R.drawable.ic_turn_sharp_left
                    TurnKind.SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT to R.drawable.ic_turn_slight_right
                    TurnKind.RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT to R.drawable.ic_turn_sharp_right
                    TurnKind.SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT to R.drawable.ic_turn_sharp_right
                    TurnKind.UTURN -> Maneuver.TYPE_U_TURN_LEFT to R.drawable.ic_turn_uturn
                    TurnKind.ARRIVE -> Maneuver.TYPE_DESTINATION to R.drawable.ic_turn_finish
                    null -> Maneuver.TYPE_STRAIGHT to R.drawable.ic_turn_straight
                }
                val step = Step.Builder(info.turn?.text?.replaceFirstChar { it.uppercase() } ?: "Sigue la ruta")
                    .setManeuver(Maneuver.Builder(type).setIcon(icon(res)).build())
                    .setCue(n.title)
                    .build()
                b.setNavigationInfo(RoutingInfo.Builder().setCurrentStep(step, distance(info.toTurnM ?: info.remainingM)).build())
                val kmh = (TrackRepository.state.value.location?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f
                val secs = (info.remainingM / (if (kmh > 10) kmh / 3.6 else 12.0)).toLong()
                b.setDestinationTravelEstimate(
                    TravelEstimate.Builder(distance(info.remainingM), DateTimeWithZone.create(System.currentTimeMillis() + secs * 1000, TimeZone.getDefault()))
                        .setRemainingTimeSeconds(secs).build()
                )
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

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        val surface = c.surface ?: return
        release()
        MapLibre.getInstance(ctx)
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay("TrailSyncAuto", c.width, c.height, c.dpi, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        display = vd
        val p = Presentation(ctx, vd.display)
        val mv = MapView(p.context)
        p.setContentView(mv)
        p.show()
        presentation = p
        mapView = mv
        mv.onCreate(null); mv.onStart(); mv.onResume()
        mv.getMapAsync { m ->
            map = m
            m.uiSettings.isAttributionEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.cameraPosition = CameraPosition.Builder().target(LatLng(40.4168, -3.7038)).zoom(15.5).build()
            m.setStyle(Style.Builder().fromUri(BaseLayer.VECTOR.styleUrl()!!)) { st ->
                style = st
                st.addImage("ts-self", moto3dBitmap(ctx, "self", 72))
                RIDER_COLORS.forEach { st.addImage("rider-$it", moto3dBitmap(ctx, it, 58)) }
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
        map?.let { m -> m.moveCamera(CameraUpdateFactory.zoomBy(Math.log(scaleFactor.toDouble()) / Math.log(2.0))) }
    }

    fun zoom(delta: Double) { map?.animateCamera(CameraUpdateFactory.zoomBy(delta), 300) }

    fun recenter() { follow = true; redraw() }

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
        val loc = t?.location
        if (loc != null) {
            feats += Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)).apply {
                addStringProperty("icon", "ts-self"); addNumberProperty("heading", if (loc.hasBearing()) loc.bearing else 0f)
                addStringProperty("label", "")
            }
            if (!follow && System.currentTimeMillis() - lastFollowOff > 12_000) follow = true
            if (follow) {
                val bearing = if (loc.hasBearing() && loc.hasSpeed() && loc.speed > 1.5f) loc.bearing.toDouble() else m.cameraPosition.bearing
                m.animateCamera(CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(LatLng(loc.latitude, loc.longitude)).bearing(bearing).tilt(30.0)
                        .zoom(m.cameraPosition.zoom.coerceIn(12.0, 18.0)).padding(0.0, 200.0, 0.0, 0.0).build()), 900)
            }
        }
        st.getSourceAs<GeoJsonSource>("riders")?.setGeoJson(FeatureCollection.fromFeatures(feats))
    }

    fun release() {
        runCatching { mapView?.onPause(); mapView?.onStop(); mapView?.onDestroy() }
        runCatching { presentation?.dismiss() }
        runCatching { display?.release() }
        mapView = null; map = null; style = null; presentation = null; display = null
    }
}

val RIDER_COLORS = listOf("#f59e0b", "#2563eb", "#16a34a", "#9333ea", "#e11d48", "#0891b2", "#d97706", "#4f46e5", "#059669")

/** La flecha de moto de la PWA (buildGoogleMapsMotoSvg, viewBox 64) en el color pedido. */
fun riderArrowBitmap(ctx: android.content.Context, hex: String, dp: Int = 42): android.graphics.Bitmap {
    val size = (dp * ctx.resources.displayMetrics.density).toInt()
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
