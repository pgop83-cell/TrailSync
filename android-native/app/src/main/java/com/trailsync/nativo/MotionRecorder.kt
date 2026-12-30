package com.trailsync.nativo

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock

/** Lee los sensores del móvil mientras se graba y los resume en cada punto del track. */
object MotionRecorder : SensorEventListener {
    private const val PERIOD_US = 20_000 // 50 veces por segundo
    /** Tope por si algo dejara la grabación abierta: no se queda el móvil despierto para siempre. */
    private const val MAX_AWAKE_MS = 14 * 3_600_000L

    @SuppressLint("StaticFieldLeak") // contexto de la aplicación
    private var app: Context? = null
    private var thread: HandlerThread? = null
    private var wake: PowerManager.WakeLock? = null
    @Volatile private var tracker: MotionTracker? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun start() {
        stop()
        val ctx = app ?: return
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        AppLog.log("sensores", "Telemetría: acelerómetro ${if (accel != null) "sí" else "no"}, giroscopio ${if (gyro != null) "sí" else "no"}")
        if (accel == null) return
        tracker = MotionTracker()
        val th = HandlerThread("sensores").apply { start() }
        thread = th
        val h = Handler(th.looper)
        sm.registerListener(this, accel, PERIOD_US, h)
        if (gyro != null) sm.registerListener(this, gyro, PERIOD_US, h)
        // Con la pantalla apagada el procesador se duerme y los sensores dejarían de llegar
        wake = ctx.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TrailSync:telemetria")
            ?.apply { setReferenceCounted(false); runCatching { acquire(MAX_AWAKE_MS) } }
    }

    fun stop() {
        app?.getSystemService(SensorManager::class.java)?.unregisterListener(this)
        thread?.quitSafely(); thread = null
        tracker = null
        wake?.let { w -> runCatching { if (w.isHeld) w.release() } }
        wake = null
    }

    fun onSpeed(ms: Float?) { tracker?.speed(ms?.toDouble(), SystemClock.elapsedRealtimeNanos()) }

    /** Lo medido desde el punto anterior; null si no hay sensores ni lector. */
    fun take(): MotoData? {
        val motion = tracker?.take()
        val obd = ObdManager.trackValues()
        if (motion == null && obd == null) return null
        return MotoData(motion ?: MotionSample(), obd?.rpm, obd?.values?.get(ObdPids.THROTTLE), obd?.values?.get(ObdPids.GEAR)?.toInt())
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = tracker ?: return
        val v = e.values
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> t.accel(v[0], v[1], v[2], e.timestamp)
            Sensor.TYPE_GYROSCOPE -> t.gyro(v[0], v[1], v[2], e.timestamp)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/** Lo más llamativo de lo grabado, para la ventana de telemetría. */
data class MotoSummary(val sensors: Boolean, val left: Double?, val right: Double?, val jumps: Int, val maxG: Double) {
    companion object {
        fun of(points: List<TrackPoint>): MotoSummary {
            val m = points.mapNotNull { it.moto?.motion }
            val leans = m.mapNotNull { it.leanMaxDeg }
            return MotoSummary(
                sensors = m.any { it.gMax != null },
                left = if (leans.isEmpty()) null else -(leans.min().coerceAtMost(0.0)),
                right = if (leans.isEmpty()) null else leans.max().coerceAtLeast(0.0),
                jumps = m.sumOf { it.jumps.size },
                maxG = m.maxOfOrNull { it.gMax ?: 0.0 } ?: 0.0,
            )
        }
    }
}
