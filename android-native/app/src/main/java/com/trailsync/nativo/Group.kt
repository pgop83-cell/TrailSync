package com.trailsync.nativo

import android.content.Context
import android.location.Location
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONArray
import org.json.JSONObject

data class Peer(
    val peerId: String,
    val nick: String,
    val lat: Double,
    val lon: Double,
    val heading: Int,
    val speedKmh: Int,
    val lastSeen: Long,
    val status: String,
    val sos: Boolean,
)

data class GroupWaypoint(val id: String, val label: String, val author: String, val lat: Double, val lon: Double, val ts: Long, val incident: Boolean = false)

data class SharedRoute(val id: String, val title: String, val author: String, val color: String, val distanceKm: Double, val points: List<TrackPoint>, val ts: Long)

data class GroupState(
    val code: String? = null,
    val name: String = "",
    val nick: String = "",
    val ready: Boolean = false,
    val brokersOnline: Int = 0,
    val peers: Map<String, Peer> = emptyMap(),
    val waypoints: List<GroupWaypoint> = emptyList(),
    val route: SharedRoute? = null,
    val stopAlert: String? = null,
    val stopIsMine: Boolean = false,
    val sosFrom: String? = null,
    val incidentAlert: IncidentAlert? = null,
    val pendingQueue: Int = 0,
)

/** Aviso para la pantalla: se muestra y, si [speak], se lee en voz alta. */
data class GroupEvent(val text: String, val speak: Boolean = true)

/**
 * Grupo en tiempo real, compatible con la PWA: los mismos brokers MQTT públicos, los mismos topics
 * y el mismo cifrado (ver [GroupCrypto]). La web usa WebSocket y la app TLS (8883): el broker
 * comparte los mensajes entre ambos.
 */
object GroupManager {
    const val PUBLIC_URL = "https://pgop83-cell.github.io/TrailSync/"
    private val BROKERS = listOf("ssl://broker.emqx.io:8883", "ssl://broker.hivemq.com:8883")
    private const val POS_INTERVAL_MS = 2000L
    private const val MAX_QUEUE = 60

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(GroupState())
    val state: StateFlow<GroupState> = _state.asStateFlow()
    private val _events = MutableSharedFlow<GroupEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<GroupEvent> = _events.asSharedFlow()

    private lateinit var appContext: Context
    private var crypto: GroupCrypto? = null
    private val clients = mutableListOf<MqttAsyncClient>()
    private val online = ConcurrentHashMap.newKeySet<String>()
    private val seen = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 400
    }
    private val queue = ArrayDeque<Pair<String, String>>() // topic, payload cifrado
    private var lastPosSent = 0L
    private var lastLocation: Location? = null
    private val watch = IncidentWatch()
    private val sent = ConcurrentHashMap.newKeySet<String>()
    var peerId: String = "peer_local"
        private set

    private val prefs by lazy { appContext.getSharedPreferences("grupo", Context.MODE_PRIVATE) }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        peerId = prefs.getString("peerId", null) ?: ("peer_" + GroupCrypto.newCode(8).lowercase()).also {
            prefs.edit().putString("peerId", it).apply()
        }
        val nick = prefs.getString("nick", "") ?: ""
        _state.update { it.copy(nick = nick) }
        val code = prefs.getString("code", null)
        if (code != null && GroupCrypto.isValidCode(code)) join(code, prefs.getString("name", "") ?: "", nick)
    }

    fun savedNick(): String = _state.value.nick

    fun setNick(nick: String) {
        prefs.edit().putString("nick", nick).apply()
        _state.update { it.copy(nick = nick) }
        publishState("POS")
    }

    fun join(code: String, name: String, nick: String) {
        val clean = code.trim().uppercase()
        require(GroupCrypto.isValidCode(clean)) { "Código no válido" }
        leaveInternal(sendNotice = false)
        prefs.edit().putString("code", clean).putString("name", name).putString("nick", nick).apply()
        _state.value = GroupState(code = clean, name = name, nick = nick)
        val c = GroupCrypto(clean)
        crypto = c
        scope.launch {
            c.key // derivación lenta (PBKDF2): aquí, fuera del hilo principal
            if (crypto !== c) return@launch
            _state.update { it.copy(ready = true) }
            connect(c)
        }
    }

    fun create(name: String, nick: String): String {
        val code = GroupCrypto.newCode()
        join(code, name.ifBlank { "Grupo de $nick" }, nick)
        return code
    }

    fun leave() = leaveInternal(sendNotice = true)

    private fun leaveInternal(sendNotice: Boolean) {
        val c = crypto
        val oldClients = clients.toList()
        clients.clear()
        online.clear()
        crypto = null
        if (c != null) {
            scope.launch {
                if (sendNotice) {
                    val payload = c.encrypt(baseMessage("LEAVE_GROUP"))
                    oldClients.forEach { cl ->
                        runCatching { cl.publish("${c.topicBase}/leave_$peerId", payload.toByteArray(), 1, true) }
                        runCatching { cl.publish("${c.topicBase}/$peerId", payload.toByteArray(), 1, true) }
                    }
                    Thread.sleep(800)
                }
                oldClients.forEach { cl -> runCatching { cl.disconnectForcibly(500, 500) }; runCatching { cl.close() } }
            }
        }
        queue.clear()
        synchronized(watch) { watch.reset() }
        if (sendNotice) prefs.edit().remove("code").remove("name").apply()
        _state.update { GroupState(nick = it.nick) }
    }

    private fun connect(c: GroupCrypto) {
        BROKERS.forEachIndexed { idx, uri ->
            try {
                val client = MqttAsyncClient(uri, "tsn_${peerId}_${idx}_${(0..999).random()}", MemoryPersistence())
                client.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String) {
                        if (crypto !== c) return
                        online += serverURI
                        AppLog.log("grupo", "Conectado a $serverURI (reconexión=$reconnect)")
                        _state.update { it.copy(brokersOnline = online.size) }
                        runCatching { client.subscribe("${c.topicBase}/#", 0) }
                        flushQueue()
                        publishState("HELLO")
                        _state.value.route?.takeIf { it.author == _state.value.nick }?.let { publishRoute(it) }
                    }

                    override fun connectionLost(cause: Throwable?) {
                        online -= uri
                        AppLog.log("grupo", "Conexión perdida con $uri: ${cause?.message}")
                        _state.update { it.copy(brokersOnline = online.size) }
                    }

                    override fun messageArrived(topic: String, message: MqttMessage) {
                        if (crypto !== c) return
                        val raw = String(message.payload, Charsets.UTF_8)
                        if (raw.isEmpty()) return
                        val msg = runCatching { c.decrypt(raw) }.getOrNull() ?: return
                        runCatching { handle(msg) }
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                })
                val opts = MqttConnectOptions().apply {
                    isAutomaticReconnect = true
                    isCleanSession = true
                    connectionTimeout = 10
                    keepAliveInterval = 30
                    maxInflight = 50
                }
                client.connect(opts)
                clients += client
            } catch (_: Exception) {
            }
        }
    }

    // ---------- Envío ----------

    private fun baseMessage(kind: String): JSONObject {
        val loc = lastLocation
        return JSONObject()
            .put("peerId", peerId)
            .put("nick", _state.value.nick)
            .put("kind", kind)
            .put("lat", loc?.latitude ?: 0.0)
            .put("lon", loc?.longitude ?: 0.0)
            .put("gpsSource", "gps")
            .put("hasFix", loc != null)
            .put("rideStarted", loc != null)
            .put("heading", (loc?.takeIf { it.hasBearing() }?.bearing ?: 0f).toInt())
            .put("speedKmh", ((loc?.takeIf { it.hasSpeed() }?.speed ?: 0f) * 3.6f).toInt())
            .put("ts", System.currentTimeMillis())
    }

    private fun toJson(wp: GroupWaypoint) = JSONObject().put("id", wp.id).put("label", wp.label).put("author", wp.author).put("lat", wp.lat).put("lon", wp.lon).put("ts", wp.ts)
        .also { if (wp.incident) it.put("incident", true) }

    private fun publish(topic: String, payload: String, qos: Int, retain: Boolean, queueIfOffline: Boolean) {
        val connected = clients.filter { it.isConnected }
        if (connected.isEmpty()) {
            if (queueIfOffline) synchronized(queue) {
                queue.addLast(topic to payload)
                while (queue.size > MAX_QUEUE) queue.removeFirst()
                _state.update { it.copy(pendingQueue = queue.size) }
            }
            return
        }
        connected.forEach { cl -> runCatching { cl.publish(topic, payload.toByteArray(Charsets.UTF_8), qos, retain) } }
    }

    private fun flushQueue() {
        val items = synchronized(queue) { queue.toList().also { queue.clear() } }
        _state.update { it.copy(pendingQueue = 0) }
        items.forEach { (t, p) -> publish(t, p, 1, false, queueIfOffline = true) }
    }

    private fun publishState(kind: String, extra: (JSONObject) -> Unit = {}) {
        val c = crypto ?: return
        if (!_state.value.ready) return
        if (lastLocation == null && kind !in setOf("STOP", "STOP_CLEAR", "LEAVE_GROUP", "VOICE_SIG")) return
        val msg = baseMessage(kind).also(extra)
        // Mis incidencias de la última hora van también con la posición: así le llegan a quien estaba sin cobertura al marcarlas
        if (kind == "POS" || kind == "HELLO") {
            val mine = _state.value.waypoints.filter { it.incident && it.id in sent && System.currentTimeMillis() - it.ts < 3600_000L }.takeLast(5)
            if (mine.isNotEmpty()) msg.put("incidents", JSONArray().also { a -> mine.forEach { a.put(toJson(it)) } })
        }
        scope.launch {
            val enc = c.encrypt(msg)
            val important = kind == "STOP" || kind == "STOP_CLEAR" || kind == "SOS"
            if (kind == "POS" || kind == "HELLO") {
                // Solo se guarda la última posición si no hay conexión
                synchronized(queue) { queue.removeAll { it.first == "${c.topicBase}/$peerId" } }
            }
            publish("${c.topicBase}/$peerId", enc, if (important) 1 else 0, true, queueIfOffline = true)
            if (kind == "STOP" || kind == "STOP_CLEAR") publish("${c.topicBase}/stop_$peerId", enc, 1, false, queueIfOffline = false)
        }
    }

    fun onLocation(loc: Location) {
        lastLocation = loc
        val now = System.currentTimeMillis()
        watchIncidents(loc, now)
        if (crypto != null && now - lastPosSent >= POS_INTERVAL_MS) {
            lastPosSent = now
            publishState("POS")
        }
        // Compañeros sin noticias desde hace 15 min: fuera del mapa
        val s = _state.value
        if (s.peers.values.any { now - it.lastSeen > 15 * 60_000 }) {
            _state.update { st -> st.copy(peers = st.peers.filterValues { now - it.lastSeen <= 15 * 60_000 }) }
        }
    }

    /** Igual que registerStop/requestDirectStop de la PWA: "X ha pedido parar (motivo)". */
    fun requestStop(reason: String = ""): String {
        val nick = _state.value.nick.ifBlank { "Un compañero" }
        val text = if (reason.isNotBlank() && !reason.contains("ha pedido parar")) "$nick ha pedido parar ($reason)" else "$nick ha pedido parar"
        _state.update { it.copy(stopAlert = text, stopIsMine = true) }
        publishState("STOP") { it.put("reason", text).put("requester", nick).put("directStop", true) }
        return text
    }

    fun clearStop(broadcast: Boolean) {
        _state.update { it.copy(stopAlert = null, stopIsMine = false) }
        if (broadcast) publishState("STOP_CLEAR")
    }

    fun sendSos() = publishState("SOS")

    /** Señalización del intercomunicador (mensajes VOICE_SIG, igual que la PWA). */
    fun sendVoiceSignal(extra: (JSONObject) -> Unit) = publishState("VOICE_SIG", extra)

    fun sendZoneAlert(reason: String) = publishState("ZONE_ALERT") { it.put("zoneLevel", "red").put("zoneReason", reason) }

    fun dismissSos() = _state.update { it.copy(sosFrom = null) }

    fun sendWaypoint(label: String) {
        val loc = lastLocation ?: return
        val wp = GroupWaypoint("wp_${System.currentTimeMillis()}_${(1000..9999).random()}", label, _state.value.nick, loc.latitude, loc.longitude, System.currentTimeMillis())
        addWaypoint(wp)
        publishState("WAYPOINT") { it.put("waypoint", toJson(wp)) }
    }

    /** Avisa al grupo de una incidencia recién marcada. Para la web y las versiones de antes es un punto marcado más. */
    fun sendIncident(mark: Mark) {
        if (crypto == null) return
        val label = if (mark.kind == "cortado") "⚠️ Tramo cortado" else "⚠️ Incidencia"
        val wp = GroupWaypoint("inc_${peerId}_${mark.time}", label, _state.value.nick.ifBlank { "Un compañero" }, mark.lat, mark.lon, mark.time, incident = true)
        sent += wp.id
        rememberSeen("wp:${wp.id}")
        addWaypoint(wp)
        publishState("WAYPOINT") { it.put("waypoint", toJson(wp)) }
    }

    fun dismissIncident() = _state.update { it.copy(incidentAlert = null) }

    private fun watchIncidents(loc: Location, now: Long) {
        val s = _state.value
        val others = s.waypoints.filter { it.incident && it.id !in sent }
        if (others.isEmpty()) return
        val (alert, speak) = synchronized(watch) { watch.step(others, s.incidentAlert, loc.latitude, loc.longitude, now) }
        if (alert != s.incidentAlert) _state.update { it.copy(incidentAlert = alert) }
        if (speak && alert != null) emit(IncidentWatch.spoken(alert))
    }

    private fun receiveWaypoint(w: JSONObject, ts: Long, mine: Boolean, now: Long) {
        val lat = w.optDouble("lat"); val lon = w.optDouble("lon")
        if (!validCoord(lat, lon)) return
        val label = w.optString("label").take(60)
        val wp = GroupWaypoint(w.optString("id").take(64), label, w.optString("author").take(40), lat, lon, w.optLong("ts", ts), w.optBoolean("incident") || label.startsWith("⚠️"))
        if (wp.incident && now - wp.ts > IncidentWatch.MAX_AGE_MS) return
        if (!rememberSeen("wp:${wp.id}")) return
        addWaypoint(wp)
        if (mine) return
        if (!wp.incident) { emit("${wp.author} marcó ${wp.label}"); return }
        val d = lastLocation?.let { Geo.distanceM(it.latitude, it.longitude, lat, lon) }
        val alert = synchronized(watch) { watch.arrives(wp, d, now) } ?: return
        _state.update { it.copy(incidentAlert = alert) }
        emit(IncidentWatch.spoken(alert))
    }

    fun shareRoute(points: List<TrackPoint>, title: String, color: String) {
        val r = SharedRoute(
            "rt_${System.currentTimeMillis()}_${(1000..9999).random()}", title, _state.value.nick, color,
            Geo.lengthM(points) / 1000.0, simplify(points, 4500), System.currentTimeMillis(),
        )
        _state.update { it.copy(route = r) }
        rememberSeen("route:${r.id}")
        publishRoute(r)
    }

    fun clearRoute() = _state.update { it.copy(route = null) }

    private fun publishRoute(r: SharedRoute) {
        val c = crypto ?: return
        val coords = JSONArray().also { a -> r.points.forEach { p -> a.put(JSONArray().put(p.lat).put(p.lon)) } }
        val msg = JSONObject().put("peerId", peerId).put("nick", _state.value.nick).put("kind", "SHARED_ROUTE").put("ts", r.ts)
            .put("route", JSONObject().put("id", r.id).put("title", r.title).put("author", r.author).put("color", r.color)
                .put("distanceKm", Math.round(r.distanceKm * 100) / 100.0).put("coords", coords).put("ts", r.ts))
        scope.launch { publish("${c.topicBase}/shared_route", c.encrypt(msg), 0, true, queueIfOffline = true) }
    }

    // ---------- Recepción ----------

    private fun rememberSeen(key: String): Boolean = synchronized(seen) { seen.put(key, true) == null }

    private fun emit(text: String, speak: Boolean = true) { _events.tryEmit(GroupEvent(text, speak)) }

    private fun addWaypoint(wp: GroupWaypoint) {
        _state.update { s -> if (s.waypoints.any { it.id == wp.id }) s else s.copy(waypoints = (s.waypoints + wp).takeLast(100)) }
    }

    internal fun handle(msg: JSONObject) {
        val now = System.currentTimeMillis()
        val ts = msg.optLong("ts", now)
        if (now - ts > 12 * 3600_000L) return
        val kind = msg.optString("kind")
        val from = msg.optString("peerId").take(64)
        val mine = from == peerId
        val nick = msg.optString("nick", "Amigo").take(40).ifBlank { "Amigo" }

        when (kind) {
            "STOP" -> if (!mine && rememberSeen("stop:$from:$ts")) {
                val text = msg.optString("reason").take(120).ifBlank { "$nick ha pedido parar" }
                _state.update { it.copy(stopAlert = text, stopIsMine = false) }
                emit(text)
            }
            "STOP_CLEAR" -> if (!mine && !_state.value.stopIsMine) _state.update { it.copy(stopAlert = null) }
            "SHARED_ROUTE" -> {
                val r = parseRoute(msg.optJSONObject("route")) ?: return
                if (!rememberSeen("route:${r.id}")) return
                _state.update { it.copy(route = r) }
                if (!mine) emit("${r.author} ha compartido una ruta: ${r.title}")
                return
            }
            "WAYPOINT" -> {
                receiveWaypoint(msg.optJSONObject("waypoint") ?: return, ts, mine, now)
                return
            }
            "VOICE_SIG" -> { VoiceChat.onSignal(msg); return }
        }
        if (mine || msg.optBoolean("spectatorOnly")) return
        msg.optJSONArray("incidents")?.let { a -> for (i in 0 until minOf(a.length(), 5)) a.optJSONObject(i)?.let { receiveWaypoint(it, ts, false, now) } }

        if (kind == "LEAVE_GROUP") {
            if (now - ts > 60_000) return
            val had = _state.value.peers.containsKey(from)
            _state.update { it.copy(peers = it.peers - from) }
            if (had && rememberSeen("leave:$from:$ts")) emit("$nick ha abandonado el grupo")
            return
        }

        val lat = msg.optDouble("lat"); val lon = msg.optDouble("lon")
        if (!validCoord(lat, lon)) return
        if (msg.has("hasFix") && !msg.optBoolean("hasFix") && lat == 0.0 && lon == 0.0) return
        val isNew = !_state.value.peers.containsKey(from)
        val status = when (kind) {
            "SOS" -> "S.O.S."
            "STOP" -> msg.optString("reason").take(80)
            "ZONE_ALERT" -> "Zona restringida: ${msg.optString("zoneReason").take(60)}"
            else -> "En ruta"
        }
        val peer = Peer(from, nick, lat, lon, msg.optInt("heading", 0), msg.optInt("speedKmh", 0), now, status, kind == "SOS")
        _state.update { it.copy(peers = it.peers + (from to peer)) }

        if (kind == "SOS" && rememberSeen("sos:$from:$ts")) {
            _state.update { it.copy(sosFrom = nick) }
            emit("Atención, alerta S O S de $nick")
        } else if (kind == "ZONE_ALERT" && rememberSeen("zone:$from:$ts")) {
            emit("Atención, $nick ha entrado en zona restringida: ${msg.optString("zoneReason")}")
        }
        if (isNew) {
            VoiceChat.onPeerSeen(from)
            emit("$nick ha entrado al grupo")
            publishState("POS")
            _state.value.route?.takeIf { it.author == _state.value.nick }?.let { publishRoute(it) }
        }
    }

    private fun parseRoute(o: JSONObject?): SharedRoute? {
        o ?: return null
        val coords = o.optJSONArray("coords") ?: return null
        val pts = ArrayList<TrackPoint>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.optJSONArray(i) ?: continue
            val lat = c.optDouble(0); val lon = c.optDouble(1)
            if (validCoord(lat, lon)) pts += TrackPoint(lat, lon)
        }
        if (pts.size < 2) return null
        val color = o.optString("color").takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) } ?: "#8B5CF6"
        return SharedRoute(
            o.optString("id").take(64), o.optString("title").take(80).ifBlank { "Ruta del grupo" },
            o.optString("author").take(40), color, o.optDouble("distanceKm", Geo.lengthM(pts) / 1000), pts, o.optLong("ts"),
        )
    }

    private fun validCoord(lat: Double, lon: Double) = !lat.isNaN() && !lon.isNaN() && kotlin.math.abs(lat) <= 90 && kotlin.math.abs(lon) <= 180

    /** Reduce una ruta a [max] puntos como mucho, quitando puntos intermedios de forma uniforme. */
    fun simplify(points: List<TrackPoint>, max: Int): List<TrackPoint> {
        if (points.size <= max) return points
        val step = points.size.toDouble() / max
        return (0 until max).map { points[(it * step).toInt()] } + points.last()
    }

    fun inviteUrl(): String? {
        val s = _state.value
        val code = s.code ?: return null
        return PUBLIC_URL + "?grupo=" + code + "&nombre=" + java.net.URLEncoder.encode(s.name, "UTF-8").replace("+", "%20")
    }

    fun familyUrl(hours: Int): String? {
        val s = _state.value
        val code = s.code ?: return null
        val exp = System.currentTimeMillis() + hours * 3600_000L
        return PUBLIC_URL + "?familia=" + code + "&exp=" + exp + "&rider=" + java.net.URLEncoder.encode(s.nick, "UTF-8").replace("+", "%20")
    }

    /** Extrae el código de grupo de un enlace de invitación o de un código escrito a mano. */
    fun parseInvite(text: String): Pair<String, String>? {
        val t = text.trim()
        val code = Regex("[?&]grupo=([A-Za-z0-9]{8,64})").find(t)?.groupValues?.get(1)
            ?: t.uppercase().takeIf { GroupCrypto.isValidCode(it) } ?: return null
        val name = Regex("[?&]nombre=([^&#]*)").find(t)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: ""
        return code.uppercase() to name
    }
}
