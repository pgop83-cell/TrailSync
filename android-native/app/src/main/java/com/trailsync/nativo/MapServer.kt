package com.trailsync.nativo

import java.net.HttpURLConnection
import java.net.URL

/**
 * Servidor de mapas .pmtiles del grupo (el PC de Pablo, más adelante un servidor fijo).
 * La URL y la clave llegan en la compilación y no se muestran en la interfaz.
 */
object MapServer {
    const val HEADER = "X-TrailSync-Key"
    private val mask = "TrailSync-mapas-2026".toByteArray()

    private fun deobf(v: String): String = runCatching {
        val b = android.util.Base64.decode(v, android.util.Base64.DEFAULT)
        String(ByteArray(b.size) { i -> (b[i].toInt() xor mask[i % mask.size].toInt()).toByte() })
    }.getOrDefault("")

    private val builtIn: String by lazy { deobf(BuildConfig.MAPS_URL).trimEnd('/') }
    /** Dirección cambiada desde la app sin recompilar (oculta en la interfaz). */
    @Volatile var override: String = ""
        set(v) { field = normalize(v) }
    val baseUrl: String get() = override.ifEmpty { builtIn }
    val usingOverride: Boolean get() = override.isNotEmpty()

    /** Servidor de salidas del grupo: mismo ordenador, puerto 8443. Solo por https, porque lleva recorridos. */
    val ridesUrl: String by lazy { ridesFrom(builtIn) }
    fun ridesFrom(maps: String): String {
        val host = maps.removePrefix("https://").substringBefore('/').substringBefore(':')
        return if (maps.startsWith("https://") && '.' in host) "https://$host:8443" else ""
    }

    /** Limpia lo que se pegue a mano: espacios, falta de https://, barra final o un archivo al final. */
    fun normalize(v: String): String {
        var u = v.replace(Regex("\\s"), "")
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        u = u.trimEnd('/')
        u = u.replace(Regex("/(index\\.json|health|[a-z]{2}(-[nseoc])?\\.pmtiles)$"), "")
        return u.trimEnd('/')
    }
    val key: String by lazy { deobf(BuildConfig.MAPS_KEY) }
    val configured: Boolean get() = baseUrl.startsWith("http")
    val hasKey: Boolean get() = key.isNotEmpty()

    /** Pista para diagnosticar sin enseñar la dirección. */
    fun describe(): String {
        val host = baseUrl.substringAfter("://").substringBefore('/')
        return (if (usingOverride) "dirección escrita a mano" else "dirección de la app") + " · ${host.length} caracteres" + if ('.' !in host) " · ⚠️ incompleta" else ""
    }

    /** Países que ofrece el servidor, en orden: código -> nombre del archivo (sin .pmtiles). */
    val countries: List<Pair<String, String>> by lazy {
        BuildConfig.MAPS_FILES.split(',').mapNotNull { e ->
            val (cc, f) = e.split('=').map { it.trim() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            cc.uppercase() to f.removeSuffix(".pmtiles")
        }
    }

    fun fileName(file: String) = "$file.pmtiles"
    fun urlFor(file: String) = "$baseUrl/${fileName(file)}"
    fun headers(): Map<String, String> = if (key.isNotEmpty()) mapOf(HEADER to key) else emptyMap()

    /** index.json del servidor (código -> bytes), o null si el PC no responde. Bloquea. */
    /** Último código HTTP de index.json (0 si no hubo respuesta: PC apagado o sin red). */
    @Volatile var lastCode = 0
    /** Motivo del último fallo, sin la dirección: DNS, TIEMPO, CONEXION, TLS, HTTP o DATOS. */
    @Volatile var lastError = ""

    fun index(): Map<String, Long>? {
        lastCode = 0; lastError = ""
        if (!configured) return null
        return runCatching {
            val c = (URL("$baseUrl/index.json").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000; readTimeout = 8_000
                headers().forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                lastCode = c.responseCode
                if (lastCode !in 200..299) { lastError = "HTTP"; return@runCatching null }
                val j = org.json.JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
                val src = j.optJSONObject("files") ?: j
                buildMap<String, Long> {
                    src.keys().forEach { k: String ->
                        val v = src.opt(k)
                        val bytes: Long = when (v) {
                            is Number -> v.toLong()
                            is org.json.JSONObject -> v.optLong("bytes", v.optLong("size", 0))
                            else -> 0L
                        }
                        put(k.removeSuffix(".pmtiles").lowercase(), bytes)
                    }
                }
            } finally { c.disconnect() }
        }.getOrElse { e ->
            lastError = when (e) {
                is java.net.UnknownHostException -> "DNS"
                is java.net.SocketTimeoutException -> "TIEMPO"
                is javax.net.ssl.SSLException -> "TLS"
                is java.net.ConnectException, is java.net.NoRouteToHostException -> "CONEXION"
                is org.json.JSONException -> "DATOS"
                else -> e.javaClass.simpleName
            }
            null
        }
    }
}
