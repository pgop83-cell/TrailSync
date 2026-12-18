package com.trailsync.nativo

import android.content.Context
import android.location.Location
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Estado de la grabación que comparten el servicio de GPS y la pantalla. */
data class TrackState(
    val location: Location? = null,
    val recording: Boolean = false,
    val startedAt: Long? = null,
    val points: List<TrackPoint> = emptyList(),
    val distanceM: Double = 0.0,
    val elevationGainM: Double = 0.0,
    val maxSpeedMs: Float = 0f,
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

    /** La app se cerró con una ruta grabándose: al volver se pregunta si continuarla o guardarla. */
    @Volatile var interrupted = false

    fun markInterrupted() { if (_state.value.recording) interrupted = true }

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "current_track.csv")
        file = f
        if (f.exists()) {
            val lines = f.readLines()
            val started = lines.firstOrNull()?.removePrefix("#")?.toLongOrNull()
            val pts = lines.drop(1).mapNotNull(::parseLine)
            if (started != null) {
                interrupted = true
                _state.value = TrackState(
                    recording = true,
                    startedAt = started,
                    points = pts,
                    distanceM = Geo.lengthM(pts),
                    elevationGainM = Geo.elevationGainM(pts),
                    maxSpeedMs = pts.maxOfOrNull { it.speed ?: 0f } ?: 0f,
                )
            }
        }
    }

    fun startRecording() {
        val now = System.currentTimeMillis()
        file?.writeText("#$now\n")
        _state.update { it.copy(recording = true, startedAt = now, points = emptyList(), distanceM = 0.0, elevationGainM = 0.0, maxSpeedMs = 0f) }
    }

    /** Para la grabación y devuelve los puntos grabados. */
    fun stopRecording(): List<TrackPoint> {
        val pts = _state.value.points
        file?.delete()
        _state.update { it.copy(recording = false, startedAt = null) }
        return pts
    }

    fun clearTrack() {
        _state.update { it.copy(points = emptyList(), distanceM = 0.0, elevationGainM = 0.0, maxSpeedMs = 0f) }
    }

    fun onLocation(loc: Location) {
        _state.update { s ->
            if (!s.recording) return@update s.copy(location = loc)
            if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return@update s.copy(location = loc)
            val p = TrackPoint(
                lat = loc.latitude,
                lon = loc.longitude,
                ele = if (loc.hasAltitude()) loc.altitude else null,
                time = loc.time,
                speed = if (loc.hasSpeed()) loc.speed else null,
            )
            val last = s.points.lastOrNull()
            val step = if (last == null) 0.0 else Geo.distanceM(last, p)
            if (last != null && step < MIN_STEP_M) return@update s.copy(location = loc)
            file?.appendText(toLine(p))
            val pts = s.points + p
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
