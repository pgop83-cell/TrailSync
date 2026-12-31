package com.trailsync.nativo

import android.content.Context
import android.content.Intent
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Versión publicada de la app. */
data class AppRelease(val code: Int, val name: String, val url: String, val sha256: String, val notes: String)

/** Versión publicada del mapa legal. */
data class LegalRelease(val version: String, val url: String, val bytes: Long, val sha256: String)

/**
 * Lo que se renueva sin instalar una APK a mano: el mapa legal, las normas de cada comunidad y la propia app.
 * Todo sale del servidor de mapas propio, con su clave; actualizaciones/estado.json dice qué hay publicado.
 */
object Updates {
    private val BASE get() = MapServer.baseUrl + "/actualizaciones"
    private const val HOUR = 3_600_000L

    val app = MutableStateFlow<AppRelease?>(null)
    val legal = MutableStateFlow<LegalRelease?>(null)
    /** Descarga en marcha (texto con el avance) o el último fallo. */
    val legalStatus = MutableStateFlow<String?>(null)
    val appStatus = MutableStateFlow<String?>(null)
    /** Sube cuando cambia el mapa legal o las normas guardadas. */
    val legalChanged = MutableStateFlow(0)
    @Volatile private var busyLegal = false
    @Volatile private var busyApp = false
    private var map: LegalMap? = null
    private var rules: LegalRules? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("actualizaciones", Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.filesDir, "legal").apply { mkdirs() }
    fun legalFile(ctx: Context): File? = File(dir(ctx), "legal-${legalVersion(ctx)}.pmtiles").takeIf { it.exists() }
    fun legalVersion(ctx: Context): String = prefs(ctx).getString("mapa", "") ?: ""
    fun legalOutdated(ctx: Context) = legal.value?.let { legalFile(ctx) != null && it.version != legalVersion(ctx) } ?: false

    @Synchronized
    fun map(ctx: Context): LegalMap? = map ?: legalFile(ctx)?.let { f ->
        runCatching { LegalMap(f) }.onFailure { AppLog.log("legal", "Mapa legal ilegible: ${it.message}") }.getOrNull()
    }.also { map = it }

    /** Las normas más nuevas entre las que trae la app y las descargadas. */
    @Synchronized
    fun rules(ctx: Context): LegalRules = rules ?: run {
        val own = LegalRules(ctx.assets.open("normas.json").use { it.readBytes().toString(Charsets.UTF_8) })
        val got = File(dir(ctx), "normas.json").takeIf { it.exists() }?.let { f -> runCatching { LegalRules(f.readText()) }.getOrNull() }
        (if (got != null && got.version > own.version) got else own).also { rules = it }
    }

    /** Mira qué hay publicado, como mucho cada 6 horas salvo que se pida con [force]. Bloquea. */
    fun check(ctx: Context, force: Boolean = false): Boolean {
        val p = prefs(ctx)
        if (!force && legal.value != null && System.currentTimeMillis() - p.getLong("mirado", 0) < 6 * HOUR) return true
        if (!MapServer.configured) return false
        return try {
            val o = JSONObject(text("$BASE/estado.json"))
            o.optJSONObject("mapa")?.let { legal.value = LegalRelease(it.getString("version"), "$BASE/${it.getString("archivo")}", it.getLong("bytes"), it.getString("sha256")) }
            app.value = o.optJSONObject("app")?.let { AppRelease(it.getInt("codigo"), it.getString("version"), "$BASE/${it.getString("archivo")}", it.getString("sha256"), it.optString("novedades")) }
                ?.takeIf { it.code > BuildConfig.VERSION_CODE }
            if (o.optInt("normas") > rules(ctx).version) {
                val t = text("$BASE/normas.json")
                val r = LegalRules(t) // valida antes de guardar
                File(dir(ctx), "normas.json").writeText(t)
                synchronized(this) { rules = r }
                legalChanged.value++
                AppLog.log("legal", "Normas actualizadas a la versión ${r.version}")
            }
            p.edit().putLong("mirado", System.currentTimeMillis()).apply()
            true
        } catch (e: Exception) { AppLog.log("app", "Sin comprobar actualizaciones: ${e.message}"); false }
    }

    /** Descarga el mapa legal publicado y lo pone en uso. Bloquea. */
    fun downloadLegal(ctx: Context) {
        if (busyLegal) return
        busyLegal = true
        try {
            legalStatus.value = "Descargando el mapa legal…"
            if (legal.value == null) check(ctx, force = true)
            val r = legal.value ?: error("no hay conexión")
            val f = File(dir(ctx), "legal-${r.version}.pmtiles")
            fetch(r.url, f, r.sha256) { done, total -> legalStatus.value = "Descargando el mapa legal: ${done / 1_048_576} de ${total.coerceAtLeast(r.bytes) / 1_048_576} MB" }
            LegalMap(f).close() // si no se puede leer, no se pone en uso
            prefs(ctx).edit().putString("mapa", r.version).commit()
            synchronized(this) { map = null } // el anterior se cierra solo cuando deja de usarse
            dir(ctx).listFiles()?.filter { it.name.startsWith("legal-") && it != f }?.forEach { it.delete() }
            legalStatus.value = null
            legalChanged.value++
        } catch (e: Exception) {
            AppLog.log("legal", "Descarga del mapa legal: ${e.message}")
            legalStatus.value = "⚠️ No se ha podido descargar el mapa legal. Vuelve a pulsar para continuar donde se quedó."
        } finally { busyLegal = false }
    }

    /** Descarga la versión nueva y abre la pantalla de Android que pide confirmar la instalación. Bloquea. */
    fun installApp(ctx: Context) {
        val r = app.value ?: return
        if (busyApp) return
        busyApp = true
        try {
            appStatus.value = "Descargando la versión ${r.name}…"
            // La clave de firma es pública (ver ANDROID.md): lo que protege la descarga es el https del servidor
            if (!BASE.startsWith("https://")) error("hace falta https para actualizar")
            val f = File(ctx.cacheDir, "TrailSync-${r.code}.apk")
            ctx.cacheDir.listFiles()?.filter { it.name.startsWith("TrailSync-") && !it.name.startsWith(f.name) }?.forEach { it.delete() }
            if (!f.exists() || sha(f) != r.sha256) fetch(r.url, f, r.sha256) { done, total -> appStatus.value = "Descargando la versión ${r.name}: ${if (total > 0) done * 100 / total else 0} %" }
            val p = ctx.packageManager.getPackageArchiveInfo(f.path, 0)
            if (p?.packageName != ctx.packageName) { f.delete(); error("el archivo publicado no es TrailSync") }
            appStatus.value = null
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            AppLog.log("app", "Actualización: ${e.message}")
            appStatus.value = "⚠️ No se ha podido descargar la versión nueva. Vuelve a intentarlo."
        } finally { busyApp = false }
    }

    private fun open(url: String, from: Long = 0) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; useCaches = false
        setRequestProperty("User-Agent", "TrailSync-Android")
        if (url.startsWith(MapServer.baseUrl)) MapServer.headers().forEach { (k, v) -> setRequestProperty(k, v) }
        if (from > 0) setRequestProperty("Range", "bytes=$from-")
    }

    private fun text(url: String): String {
        val c = open(url)
        try { if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}"); return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } } finally { c.disconnect() }
    }

    /** Descarga reanudable: lo bajado se guarda en «.part» y solo se da por bueno si coincide la huella. */
    private fun fetch(url: String, dest: File, sha256: String, onProgress: (Long, Long) -> Unit) {
        val part = File(dest.path + "." + sha256.take(8) + ".part")
        for (attempt in 1..4) {
            try {
                val have = part.length()
                val c = open(url, have)
                try {
                    if (c.responseCode == 416) { part.delete(); error("se empieza de nuevo") }
                    if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
                    val append = c.responseCode == 206
                    var done = if (append) have else 0L
                    val total = done + c.contentLengthLong.coerceAtLeast(0)
                    var shown = 0L
                    java.io.FileOutputStream(part, append).use { out ->
                        c.inputStream.use { input ->
                            val buf = ByteArray(128 * 1024)
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                out.write(buf, 0, n); done += n
                                if (done - shown > 1_000_000) { shown = done; onProgress(done, total) }
                            }
                        }
                    }
                    if (done < total) error("descarga cortada")
                } finally { c.disconnect() }
                if (sha(part) != sha256) { part.delete(); error("el archivo no coincide con el publicado") }
                if (dest.exists()) dest.delete()
                check(part.renameTo(dest)) { "no se pudo guardar" }
                return
            } catch (e: Exception) {
                if (attempt == 4) throw e
                Thread.sleep(2_000L * attempt)
            }
        }
    }

    private fun sha(f: File): String {
        val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(256 * 1024)
        f.inputStream().use { s -> while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
