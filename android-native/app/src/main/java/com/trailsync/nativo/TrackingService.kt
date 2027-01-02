package com.trailsync.nativo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Servicio en primer plano que mantiene el GPS activo aunque la pantalla esté apagada
 * o la app en segundo plano. Android muestra una notificación fija mientras funciona.
 */
class TrackingService : Service(), LocationListener {

    private lateinit var lm: LocationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TrackRepository.init(this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        } catch (e: Exception) {
            // Sin permiso de ubicación Android no deja arrancar un servicio de este tipo
            stopSelf()
            return START_NOT_STICKY
        }
        requestUpdates()
        AppLog.log("gps", "Servicio de GPS en marcha (proveedores: ${lm.getProviders(true)})")
        // Si Android cierra la app, no se vuelve a arrancar solo con el aviso de "grabando"
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates() {
        lm.removeUpdates(this)
        val providers = lm.getProviders(true)
        if (LocationManager.GPS_PROVIDER in providers) {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        }
        if (LocationManager.NETWORK_PROVIDER in providers) {
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, this, Looper.getMainLooper())
        }
        (lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))
            ?.let { if (TrackRepository.state.value.location == null) TrackRepository.onLocation(it) }
    }

    private var lastGpsFix = 0L

    override fun onLocationChanged(location: Location) {
        // Si hay GPS reciente, se ignoran las posiciones de red (menos precisas)
        if (location.provider == LocationManager.GPS_PROVIDER) {
            lastGpsFix = System.currentTimeMillis()
        } else if (System.currentTimeMillis() - lastGpsFix < 10_000) {
            return
        }
        TrackRepository.onLocation(location)
        // Abrir la app un momento en casa también graba: si al final no se sale, se suelta el GPS
        if (TrackRepository.idle() && GroupManager.state.value.code == null && NavState.state.value.points.isEmpty()) {
            AppLog.log("gps", "Una hora sin moverse: se deja de grabar")
            TrackRepository.discard()
            lm.removeUpdates(this)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    @Deprecated("Requerido en API < 29")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    /** Han cerrado la app (deslizada en recientes): se suelta el GPS, se quita el aviso
     *  y se olvidan la grabación y la ruta abierta, como si se arrancara de cero. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        AppLog.log("gps", "App cerrada: se suelta el GPS")
        TrackRepository.discard()
        ObdManager.pause()
        NavState.stop()
        lm.removeUpdates(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        lm.removeUpdates(this)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, getString(R.string.channel_tracking), NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val recording = TrackRepository.state.value.recording
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_trailsync)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(if (recording) R.string.notif_recording else R.string.notif_gps_on))
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "tracking"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.trailsync.nativo.STOP"

        fun start(context: Context) {
            val i = Intent(context, TrackingService::class.java)
            // Con la app a la vista basta startService, que no tiene plazo: con startForegroundService Android
            // cierra la app si el móvil va lento y tarda en arrancar el servicio, o si se para antes de arrancar
            try { context.startService(i) } catch (e: IllegalStateException) { ContextCompat.startForegroundService(context, i) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TrackingService::class.java))
        }
    }
}
