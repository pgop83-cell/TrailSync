package com.trailsync.nativo

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Salidas grabadas que se mandan al servidor del grupo, donde el bot las analiza y PlanRutero las enseña.
 * Se guardan primero en el móvil (filesDir/salidas) y las envía el sistema cuando hay conexión, aunque la app esté cerrada.
 * El servidor es el de los mapas, en otro puerto, y se entra con la misma clave.
 */
object Rides {
    data class Rider(val id: String, val name: String)

    private const val JOB = 7301
    private const val CHANNEL = "salidas"
    private val lock = Any()

    @SuppressLint("StaticFieldLeak") // contexto de la aplicación
    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("salidas", Context.MODE_PRIVATE) }
    private val dir by lazy { File(app.filesDir, "salidas").apply { mkdirs() } }

    fun init(ctx: Context) { app = ctx.applicationContext }

    val configured: Boolean get() = MapServer.ridesUrl.isNotEmpty() && MapServer.hasKey

    // ---------- PlanRutero, si está en el móvil: analiza la salida aquí mismo y la manda él ----------
    private const val PLANRUTERO = "com.planrutero.app.salidas"

    private fun planrutero(method: String, arg: String?, extras: Bundle): Bundle? = runCatching {
        // «unstable»: si PlanRutero se cierra a mitad, TrailSync no se cae con él
        app.contentResolver.acquireUnstableContentProviderClient(PLANRUTERO)?.use { it.call(method, arg, extras) }
    }.onFailure { AppLog.log("salidas", "PlanRutero no contesta: ${it.javaClass.simpleName}") }.getOrNull()

    /** Quién es el dueño de este móvil según PlanRutero, o null si no está, es antiguo o aún no lo sabe. Bloquea. */
    fun planruteroOwner(): Rider? = planrutero("yo", null, Bundle())?.takeIf { it.getBoolean("ok") }?.let { Rider(it.getString("id") ?: "", it.getString("nombre") ?: "") }?.takeIf { it.name.isNotBlank() }

    /** Le entrega la salida. True si ya la tiene guardada y se encarga de analizarla y mandarla. */
    private fun handOver(id: String, name: String, file: File, mounted: Boolean): Boolean {
        val who = me ?: return false
        val r = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            planrutero("nueva", id, Bundle().apply {
                putParcelable("gpx", fd); putString("nombre", name); putString("quien", who.name); putString("yo", who.id); putBoolean("montado", mounted)
            })
        }
        AppLog.log("salidas", "PlanRutero: " + if (r == null) "no está o es antiguo" else if (r.getBoolean("ok")) "la analiza él" else "no la quiere (${r.getString("error")})")
        return r?.getBoolean("ok") == true
    }

    // ---------- carpeta común del móvil ----------
    const val FOLDER = "RutasMoto"

    /** Copia de la salida en Documentos/RutasMoto, la misma carpeta que usa Rodybook. Sin permisos: cada aplicación puede escribir ahí lo suyo desde Android 10. */
    fun toCommonFolder(fileName: String, gpx: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return runCatching {
            val cr = app.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream") // con otro tipo, Android le cambia la extensión
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: error("sin carpeta")
            try {
                (cr.openOutputStream(uri) ?: error("no se abre")).use { it.write(gpx.toByteArray()) }
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { cr.delete(uri, null, null); throw e }
        }.onFailure { AppLog.log("salidas", "Carpeta común: ${it.javaClass.simpleName} ${it.message}") }.isSuccess
    }

    /** Quién soy para el grupo. El id es el mismo en todas las apps: sale de elegir tu nombre de la lista. */
    val me: Rider? get() = prefs.getString("nombre", null)?.let { Rider(prefs.getString("id", "") ?: "", it) }
    var mounted: Boolean
        get() = prefs.getBoolean("montado", true)
        set(v) { prefs.edit().putBoolean("montado", v).apply() }

    fun setMe(name: String, known: List<Rider>) {
        val clean = name.trim().take(30)
        if (clean.isEmpty() || clean == me?.name) return
        val k = match(clean, known)
        prefs.edit().putString("nombre", k?.name ?: clean).putString("id", k?.id ?: newId()).putBoolean("provisional", k == null).apply()
    }

    fun match(name: String, known: List<Rider>): Rider? = known.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }

    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(8)

    fun newRideId() = UUID.randomUUID().toString()

    /** Entrega la salida a PlanRutero o, si no puede, la deja en la cola para mandarla al servidor. Devuelve si la tiene PlanRutero. Bloquea: fuera del hilo principal. */
    fun enqueue(id: String, name: String, gpx: String, mounted: Boolean): Boolean {
        val out = File(dir, "$id.gpx.gz")
        val tmp = File(dir, "$id.parte")
        tmp.writeBytes(gzip(gpx))
        check(tmp.renameTo(out)) { "no se pudo guardar" }
        if (handOver(id, name, out, mounted)) { out.delete(); return true }
        File(dir, "$id.json").writeText(JSONObject().put("nombre", name).put("montado", mounted).toString())
        AppLog.log("salidas", "En cola: ${out.length() / 1024} KB")
        schedule()
        return false
    }

    fun gzip(s: String): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(s.toByteArray()) } }.toByteArray()

    fun pending(): Int = dir.listFiles { f -> f.name.endsWith(".json") }?.size ?: 0

    fun schedule() {
        if (!configured || pending() == 0) return
        val js = app.getSystemService(JobScheduler::class.java) ?: return
        js.schedule(
            JobInfo.Builder(JOB, ComponentName(app, RideUploadJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPersisted(true).build()
        )
    }

    /** Dirección de una petición; todo lo que escribe la persona va codificado. */
    fun query(vararg p: Pair<String, String>) = p.joinToString("&", "?") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }

    private fun http(method: String, path: String, body: ByteArray? = null): Pair<Int, String> {
        val c = (URL(MapServer.ridesUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 8_000; readTimeout = 60_000; instanceFollowRedirects = false
            setRequestProperty(MapServer.HEADER, MapServer.key)
        }
        try {
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.setRequestProperty("Content-Type", "application/gzip")
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            return code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
        } finally { c.disconnect() }
    }

    /** Los del grupo, o lista vacía si no hay conexión. Bloquea. */
    fun riders(): List<Rider> = if (!configured) emptyList() else runCatching {
        val (code, b) = http("GET", "/api/moteros")
        if (code == 200) parseRiders(b) else emptyList()
    }.getOrDefault(emptyList())

    fun parseRiders(json: String): List<Rider> = JSONArray(json).let { a ->
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Rider(it.optString("id"), it.optString("name")) }.filter { it.id.isNotBlank() && it.name.isNotBlank() }
    }

    /** Manda lo que haya en la cola. Devuelve true si queda algo por mandar. */
    fun flush(stopped: () -> Boolean): Boolean = synchronized(lock) {
        val metas = dir.listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.lastModified() } ?: return false
        if (metas.isEmpty() || !configured) return false
        var who = me ?: return true
        // Nombre puesto sin conexión: si ya existe en el grupo, es la misma persona
        if (prefs.getBoolean("provisional", false)) {
            val (code, b) = runCatching { http("GET", "/api/moteros") }.getOrElse { return true }
            if (code != 200) return true
            match(who.name, parseRiders(b))?.let { prefs.edit().putString("id", it.id).apply(); who = who.copy(id = it.id) }
            prefs.edit().putBoolean("provisional", false).apply()
        }
        val sent = mutableListOf<String>()
        var left = false
        for (m in metas) {
            if (stopped()) return true
            val id = m.name.removeSuffix(".json")
            val f = File(dir, "$id.gpx.gz")
            val j = runCatching { JSONObject(m.readText()) }.getOrNull()
            if (j == null || !f.exists()) { m.delete(); f.delete(); continue }
            val q = query("yo" to who.id, "quien" to who.name, "app" to "trailsync", "montado" to if (j.optBoolean("montado")) "1" else "0", "nombre" to j.optString("nombre"))
            val code = runCatching { http("PUT", "/api/salidas/$id$q", f.readBytes()).first }.getOrDefault(0)
            AppLog.log("salidas", "Envío -> HTTP $code")
            when (code) {
                200 -> { sent += id; m.delete(); f.delete() }
                400, 413 -> { m.delete(); f.delete() } // el servidor no la quiere: el GPX sigue en «Track y GPX»
                else -> left = true
            }
        }
        sent.forEach { result(it, stopped) }
        left
    }

    /** Espera un poco a que el bot termine y avisa. Si tarda, la salida aparece igual en PlanRutero. */
    private fun result(id: String, stopped: () -> Boolean) {
        repeat(12) {
            if (stopped()) return
            Thread.sleep(3_000)
            val r = runCatching { http("GET", "/api/salidas/$id") }.getOrNull()?.takeIf { it.first == 200 }?.let { JSONObject(it.second) } ?: return@repeat
            when (r.optString("estado")) {
                "nueva" -> return@repeat
                "lista" -> notify(id, "Salida analizada: flow ${r.optInt("flow")}", medals(r.optJSONArray("med")))
            }
            return
        }
    }

    fun medals(m: JSONArray?): String {
        val n = listOf("oro", "plata", "bronce").mapIndexedNotNull { i, t -> m?.optInt(i)?.takeIf { it > 0 }?.let { "$it de $t" } }
        return if (n.isEmpty()) "Ábrela en PlanRutero para ver los tramos." else "Medallas: ${n.joinToString(", ")}. Está en PlanRutero."
    }

    private fun notify(id: String, title: String, text: String) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Salidas analizadas", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(id.hashCode(), android.app.Notification.Builder(app, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(text).setAutoCancel(true).build())
    }
}

/** Lo lanza el sistema cuando hay conexión; si algo falla, lo repite más tarde. */
class RideUploadJob : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        Rides.init(this)
        Thread {
            val again = runCatching { Rides.flush { stopped } }.getOrElse { AppLog.log("salidas", "Error: ${it.javaClass.simpleName}"); true }
            if (!stopped) jobFinished(params, again)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { stopped = true; return Rides.pending() > 0 }
}
