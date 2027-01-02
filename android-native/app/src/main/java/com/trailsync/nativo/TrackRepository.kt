package com.trailsync.nativo

import android.content.Context
import android.location.Location
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Punto marcado en marcha con el botón de incidencia. Qué ha pasado lo pregunta después PlanRutero; [kind] solo viene puesto si ya se sabe («cortado»). */
data class Mark(val lat: Double, val lon: Double, val time: Long, val kind: String? = null)

/** Estado de la grabación que comparten el servicio de GPS y la pantalla. */
data class TrackState(
    val location: Location? = null,
    val recording: Boolean = false,
    val startedAt: Long? = null,
    val points: List<TrackPoint> = emptyList(),
    val distanceM: Double = 0.0,
    val elevationGainM: Double = 0.0,
    val maxSpeedMs: Float = 0f,
    val marks: List<Mark> = emptyList(),
)

/**
 * Guarda el track en curso en memoria y en un fichero (current_track.csv), para que una grabación
 * sobreviva si Android cierra la app.
 */
object TrackRepository {
    private const val MIN_STEP_M = 3.0
    private const val MAX_ACCURACY_M = 35f

    private val _state = MutableStateFlow(TrackState())
    val state: StateFlow<TrackState> = _state.asStateFlow()

    private var file: File? = null

    /** Con la app a la vista no se para nunca sola. */
    @Volatile var visible = false
    private var auto = false
    private var farM = 0.0
    private const val IDLE_MS = 60 * 60_000L
    private const val IDLE_M = 300.0

    /** La grabación empezó sola al abrir la app y en una hora la moto no se ha movido del sitio: no es una salida. */
    fun idle(now: Long = System.currentTimeMillis()): Boolean = isIdle(auto, visible, _state.value, farM, now)

    internal fun isIdle(auto: Boolean, visible: Boolean, s: TrackState, farM: Double, now: Long) =
        auto && !visible && s.recording && farM < IDLE_M && now - (s.startedAt ?: now) > IDLE_MS

    /** Al cerrar la app (no al minimizarla) se olvida la grabación en curso: la próxima vez arranca de cero. */
    fun discard() {
        MotionRecorder.stop()
        file?.delete()
        _state.update { TrackState(location = it.location) }
    }

    fun init(context: Context) {
        if (file != null) return
        MotionRecorder.init(context)
        val f = File(context.filesDir, "current_track.csv")
        file = f
        // Si quedó una grabación de una sesión anterior (app cerrada o matada), se descarta
        if (f.exists()) f.delete()
    }

    fun startRecording(auto: Boolean = false) {
        this.auto = auto
        farM = 0.0
        val now = System.currentTimeMillis()
        file?.writeText("#$now\n")
        MotionRecorder.start()
        _state.update { it.copy(recording = true, startedAt = now, points = emptyList(), distanceM = 0.0, elevationGainM = 0.0, maxSpeedMs = 0f, marks = emptyList()) }
    }

    /** Para la grabación y devuelve los puntos grabados. */
    fun stopRecording(): List<TrackPoint> {
        MotionRecorder.stop()
        val pts = _state.value.points
        file?.delete()
        _state.update { it.copy(recording = false, startedAt = null) }
        return pts
    }

    fun clearTrack() {
        _state.update { it.copy(points = emptyList(), distanceM = 0.0, elevationGainM = 0.0, maxSpeedMs = 0f, marks = emptyList()) }
    }

    enum class Marked { YES, REPEATED, NO_GPS, NOT_RECORDING }

    private const val MARK_REPEAT_MS = 5_000L
    private const val MARK_STALE_MS = 15_000L

    /** Marca una incidencia donde está la moto, o en [at] si se sabe el sitio exacto. */
    fun mark(kind: String? = null, at: TrackPoint? = null, now: Long = System.currentTimeMillis()): Marked {
        val s = _state.value
        val loc = s.location
        val p = at ?: loc?.let { TrackPoint(it.latitude, it.longitude, accuracy = if (it.hasAccuracy()) it.accuracy else null, time = it.time) }
        val r = canMark(s, p, now)
        if (r == Marked.YES && p != null) {
            val m = Mark(p.lat, p.lon, now, kind)
            _state.update { it.copy(marks = it.marks + m) }
            GroupManager.sendIncident(m)
        }
        return r
    }

    internal fun canMark(s: TrackState, p: TrackPoint?, now: Long): Marked = when {
        !s.recording -> Marked.NOT_RECORDING
        p == null || (p.accuracy ?: 0f) > MAX_ACCURACY_M || now - (p.time ?: now) > MARK_STALE_MS -> Marked.NO_GPS
        // Con guantes es fácil pulsar dos veces
        now - (s.marks.lastOrNull()?.time ?: 0L) < MARK_REPEAT_MS -> Marked.REPEATED
        else -> Marked.YES
    }

    fun onLocation(fix: Location) {
        // Con el lector OBD2 en marcha, la velocidad es la de la moto en toda la app
        val loc = ObdManager.trackSpeedMs(if (fix.hasSpeed()) fix.speed else null)?.let { v -> Location(fix).apply { speed = v } } ?: fix
        MotionRecorder.onSpeed(if (loc.hasSpeed()) loc.speed else null)
        _state.update { s ->
            if (!s.recording) return@update s.copy(location = loc)
            if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return@update s.copy(location = loc)
            val p = TrackPoint(
                lat = loc.latitude,
                lon = loc.longitude,
                ele = if (loc.hasAltitude()) loc.altitude else null,
                time = loc.time,
                speed = if (loc.hasSpeed()) loc.speed else null,
                // Parado, el rumbo del GPS no dice nada
                course = if (loc.hasBearing() && loc.hasSpeed() && loc.speed > 1f) loc.bearing else null,
                accuracy = if (loc.hasAccuracy()) loc.accuracy else null,
            )
            val last = s.points.lastOrNull()
            val step = if (last == null) 0.0 else Geo.distanceM(last, p)
            if (last != null && step < MIN_STEP_M) return@update s.copy(location = loc)
            file?.appendText(toLine(p))
            s.points.firstOrNull()?.let { farM = maxOf(farM, Geo.distanceM(it, p)) }
            val pts = s.points + p.copy(moto = MotionRecorder.take())
            s.copy(
                location = loc,
                points = pts,
                distanceM = s.distanceM + step,
                elevationGainM = Geo.elevationGainM(pts),
                maxSpeedMs = maxOf(s.maxSpeedMs, p.speed ?: 0f),
            )
        }
    }

    private fun toLine(p: TrackPoint) = "${p.lat},${p.lon},${p.ele ?: ""},${p.time ?: ""},${p.speed ?: ""}\n"

    private fun parseLine(line: String): TrackPoint? {
        val c = line.split(',')
        if (c.size < 5) return null
        val lat = c[0].toDoubleOrNull() ?: return null
        val lon = c[1].toDoubleOrNull() ?: return null
        return TrackPoint(lat, lon, c[2].toDoubleOrNull(), c[3].toLongOrNull(), c[4].toFloatOrNull())
    }
}
