package com.trailsync.nativo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Estado de la descarga de mapas, compartido con la pantalla de Mapas. */
object MapDownloads {
    internal val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    internal val _active = MutableStateFlow<String?>(null) // archivo que se está bajando
    val active: StateFlow<String?> = _active
    val finished = MutableStateFlow(0) // sube cada vez que termina un mapa
    @Volatile internal var cancel = false

    fun start(ctx: Context, file: String, label: String) {
        cancel = false
        val i = Intent(ctx, MapDownloadService::class.java).putExtra("file", file).putExtra("label", label)
        ContextCompat.startForegroundService(ctx, i)
    }

    fun pause() { cancel = true }
}

/**
 * Descarga un país del servidor de mapas del grupo en segundo plano (sigue con la pantalla
 * apagada o la app cerrada) y reanuda sola si se corta la conexión. Nunca muestra ni registra
 * la dirección del servidor.
 */
class MapDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val file = intent?.getStringExtra("file") ?: return START_NOT_STICKY
        val label = intent.getStringExtra("label") ?: file
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Descarga de mapas", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, NOTIF, notif(label, "Preparando…", 0, 0), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        if (job?.isActive == true) { MapDownloads._status.value = "Ya hay un mapa descargándose: espera a que termine."; return START_NOT_STICKY }
        job = scope.launch { run(file, label) }
        return START_NOT_STICKY
    }

    private suspend fun run(file: String, label: String) {
        MapDownloads._active.value = file
        var attempt = 0
        var lastDone = -1L
        while (true) {
            if (MapDownloads.cancel) { MapDownloads._status.value = "Descarga de $label en pausa. Pulsa Descargar para continuar."; break }
            val r = runCatching {
                OfflineMaps.downloadPmtiles(this, MapServer.urlFor(file), { done, total ->
                    if (done > lastDone) { lastDone = done; attempt = 0 }
                    val mb = done / 1_048_576; val tot = total / 1_048_576
                    MapDownloads._status.value = "Descargando $label: $mb MB" + if (total > 0) " de $tot MB (${done * 100 / total} %)" else ""
                    nm.notify(NOTIF, notif(label, if (total > 0) "$mb de $tot MB" else "$mb MB", done, total))
                }, { MapDownloads.cancel }, MapServer.headers())
            }
            if (r.isSuccess) {
                MapDownloads._status.value = "✅ Mapa de $label descargado. Ya puedes usarlo sin conexión."
                MapDownloads.finished.value++
                break
            }
            val e = r.exceptionOrNull()
            val msg = e?.message.orEmpty()
            if (MapDownloads.cancel) continue
            if (msg.startsWith("HTTP 404")) { MapDownloads._status.value = "El servidor no da el mapa de $label (no existe o la clave de la app no coincide)."; break }
            // Corte de red o PC apagado: reintenta con espera creciente; lo descargado se conserva
            attempt++
            if (attempt > 30) { MapDownloads._status.value = "El ordenador de mapas no responde. Lo descargado se guarda: pulsa Descargar para continuar."; break }
            val wait = minOf(60L, 5L * attempt)
            MapDownloads._status.value = "Conexión cortada con el ordenador de mapas. Reintento en $wait s (lo descargado se conserva)."
            nm.notify(NOTIF, notif(label, "Esperando conexión…", 0, 0))
            delay(wait * 1000)
        }
        MapDownloads._active.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notif(label: String, text: String, done: Long, total: Long): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Mapa de $label")
            .setContentText(text)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .apply { if (total > 0) setProgress(1000, (done * 1000 / total).toInt(), false) else setProgress(0, 0, true) }
            .build()
    }

    override fun onDestroy() { scope.coroutineContext[Job]?.cancel(); super.onDestroy() }

    companion object {
        private const val CH = "mapas"
        private const val NOTIF = 4207
    }
}
