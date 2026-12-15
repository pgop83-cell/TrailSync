package com.trailsync.nativo

import android.content.Context
import android.media.AudioManager
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

enum class VoiceMode(val wire: String) { OFF("off"), OPEN("open"), MUTED("muted") }

data class VoiceState(val mode: VoiceMode = VoiceMode.OFF, val connected: Set<String> = emptySet(), val peerModes: Map<String, String> = emptyMap())

/**
 * Intercomunicador del grupo con WebRTC, compatible con el de la PWA: señalización por los mensajes
 * VOICE_SIG del grupo (JOIN, READY, OFFER, ANSWER, ICE, STATE, LEAVE), malla entre todos (máx. 10)
 * y los mismos servidores STUN/TURN.
 */
object VoiceChat {
    private const val MAX_PARTICIPANTS = 10
    private val exec = Executors.newSingleThreadExecutor()
    private lateinit var appContext: Context
    private var factory: PeerConnectionFactory? = null
    private var audioSource: AudioSource? = null
    private var localTrack: AudioTrack? = null
    private val pcs = HashMap<String, PeerConnection>()
    private val pendingIce = HashMap<String, MutableList<IceCandidate>>()
    private val lastOfferAt = HashMap<String, Long>()
    private val seenSig = LinkedHashSet<String>()

    private val _state = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val ICE_SERVERS: List<PeerConnection.IceServer> by lazy {
        fun turn(urls: List<String>, user: String, pass: String) =
            PeerConnection.IceServer.builder(urls).setUsername(user).setPassword(pass).createIceServer()
        val metered = listOf("80", "80?transport=tcp", "443", "443?transport=tcp")
        listOf(
            turn(metered.map { "turn:openrelay.metered.ca:$it" } + "turns:openrelay.metered.ca:443?transport=tcp", "openrelayproject", "openrelayproject"),
            turn(metered.map { "turn:a.relay.metered.ca:$it" } + "turns:a.relay.metered.ca:443?transport=tcp", "e8dd65b92f5d1e5b27f41046", "r2h1+l6F3v2J6v9E"),
            turn(metered.map { "turn:standard.relay.metered.ca:$it" } + "turns:standard.relay.metered.ca:443?transport=tcp", "e8dd65b92f5d1e5b27f41046", "r2h1+l6F3v2J6v9E"),
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
        )
    }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
    }

    private fun ensureFactory() {
        if (factory != null) return
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions())
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        val f = PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory()
        factory = f
        val constraints = MediaConstraints().apply {
            mandatory += MediaConstraints.KeyValuePair("googEchoCancellation", "true")
            mandatory += MediaConstraints.KeyValuePair("googNoiseSuppression", "true")
            mandatory += MediaConstraints.KeyValuePair("googAutoGainControl", "true")
        }
        audioSource = f.createAudioSource(constraints)
        localTrack = f.createAudioTrack("ts-audio", audioSource)
    }

    private fun routeAudio(on: Boolean) {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (on) {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            // Con casco o auriculares Bluetooth el audio va por ellos; si no, por el altavoz
            @Suppress("DEPRECATION")
            if (am.isBluetoothScoAvailableOffCall && am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO }) {
                am.startBluetoothSco(); am.isBluetoothScoOn = true; am.isSpeakerphoneOn = false
            } else {
                am.isSpeakerphoneOn = true
            }
        } else {
            @Suppress("DEPRECATION")
            run { if (am.isBluetoothScoOn) { am.isBluetoothScoOn = false; am.stopBluetoothSco() }; am.isSpeakerphoneOn = false }
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    /** Cambia el modo: OPEN (hablar y escuchar), MUTED (solo escuchar) u OFF. Pide antes el permiso de micrófono. */
    fun setMode(mode: VoiceMode) = exec.execute {
        val prev = _state.value.mode
        if (mode == prev) return@execute
        AppLog.log("voz", "Modo ${prev.wire} -> ${mode.wire}")
        if (mode == VoiceMode.OFF) {
            send("*", "LEAVE", mode)
            pcs.keys.toList().forEach(::closePeer)
            routeAudio(false)
            _state.update { it.copy(mode = VoiceMode.OFF, connected = emptySet()) }
            return@execute
        }
        ensureFactory()
        localTrack?.setEnabled(mode == VoiceMode.OPEN)
        _state.update { it.copy(mode = mode) }
        if (prev == VoiceMode.OFF) {
            routeAudio(true)
            send("*", "JOIN", mode)
        } else {
            send("*", "STATE", mode)
        }
    }

    /** Un compañero nuevo en el grupo: se conecta la voz con él si está activa. */
    fun onPeerSeen(peerId: String) = exec.execute {
        if (_state.value.mode == VoiceMode.OFF || pcs.containsKey(peerId)) return@execute
        if (GroupManager.peerId > peerId) offer(peerId) else send(peerId, "READY", _state.value.mode)
    }

    private fun send(target: String, kind: String, mode: VoiceMode, extra: (JSONObject) -> Unit = {}) {
        GroupManager.sendVoiceSignal { o ->
            o.put("sigId", "vsig_${GroupManager.peerId}_${System.currentTimeMillis()}_${(10000..99999).random()}")
                .put("targetPeerId", target).put("signalKind", kind).put("voiceMode", mode.wire)
            extra(o)
        }
    }

    fun onSignal(msg: JSONObject) = exec.execute { runCatching { handle(msg) }.onFailure { AppLog.log("voz", "Error: ${it.message}") } }

    private fun handle(msg: JSONObject) {
        val from = msg.optString("peerId")
        if (from.isEmpty() || from == GroupManager.peerId) return
        val target = msg.optString("targetPeerId", "*")
        if (target != "*" && target != GroupManager.peerId) return
        val sigId = msg.optString("sigId")
        if (sigId.isNotEmpty()) {
            if (!seenSig.add(sigId)) return
            if (seenSig.size > 500) seenSig.remove(seenSig.first())
        }
        val kind = msg.optString("signalKind")
        msg.optString("voiceMode").takeIf { it.isNotEmpty() }?.let { m -> _state.update { it.copy(peerModes = it.peerModes + (from to m)) } }
        val mode = _state.value.mode
        when (kind) {
            "LEAVE" -> { _state.update { it.copy(peerModes = it.peerModes + (from to "off")) }; closePeer(from) }
            "JOIN", "STATE" -> if (mode != VoiceMode.OFF) {
                if (GroupManager.peerId > from) offer(from) else send(from, "READY", mode)
            }
            "READY" -> if (mode != VoiceMode.OFF) offer(from)
            "OFFER" -> if (mode != VoiceMode.OFF) msg.optJSONObject("sdp")?.let { onOffer(from, it) }
            "ANSWER" -> msg.optJSONObject("sdp")?.let { sdp ->
                val pc = pcs[from] ?: return
                if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                    pc.setRemoteDescription(sdpObserver("answer remota") { flushIce(from) }, toSdp(sdp))
                }
            }
            "ICE" -> msg.optJSONObject("candidate")?.let { c ->
                val cand = IceCandidate(c.optString("sdpMid", "0"), c.optInt("sdpMLineIndex", 0), c.optString("candidate"))
                val pc = pcs[from]
                if (pc != null && pc.remoteDescription != null) pc.addIceCandidate(cand)
                else pendingIce.getOrPut(from) { mutableListOf() } += cand
            }
        }
    }

    private fun toSdp(o: JSONObject) = SessionDescription(SessionDescription.Type.fromCanonicalForm(o.optString("type")), o.optString("sdp"))

    private fun sdpJson(d: SessionDescription) = JSONObject().put("type", d.type.canonicalForm()).put("sdp", d.description)

    private fun flushIce(peer: String) = exec.execute {
        val pc = pcs[peer] ?: return@execute
        pendingIce.remove(peer)?.forEach { pc.addIceCandidate(it) }
    }

    private fun connection(peer: String): PeerConnection? {
        pcs[peer]?.let { return it }
        if (pcs.size + 1 >= MAX_PARTICIPANTS) return null
        ensureFactory()
        val cfg = PeerConnection.RTCConfiguration(ICE_SERVERS).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = factory?.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                AppLog.log("voz", "$peer ICE $s")
                exec.execute {
                    when (s) {
                        PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED ->
                            _state.update { it.copy(connected = it.connected + peer) }
                        PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED ->
                            { _state.update { it.copy(connected = it.connected - peer) }; if (s == PeerConnection.IceConnectionState.FAILED) closePeer(peer) }
                        PeerConnection.IceConnectionState.DISCONNECTED -> _state.update { it.copy(connected = it.connected - peer) }
                        else -> {}
                    }
                }
            }
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(c: IceCandidate) {
                send(peer, "ICE", _state.value.mode) {
                    it.put("candidate", JSONObject().put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex))
                }
            }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onDataChannel(d: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
        }) ?: return null
        localTrack?.let { pc.addTrack(it, listOf("ts-stream")) }
        pcs[peer] = pc
        return pc
    }

    private fun offer(peer: String) {
        val now = System.currentTimeMillis()
        if (now - (lastOfferAt[peer] ?: 0) < 2200) return
        val pc = connection(peer) ?: return
        val ice = pc.iceConnectionState()
        if (ice == PeerConnection.IceConnectionState.CONNECTED || ice == PeerConnection.IceConnectionState.COMPLETED) return
        if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
            pc.localDescription?.let { d -> send(peer, "OFFER", _state.value.mode) { it.put("sdp", sdpJson(d)) } }
            return
        }
        if (pc.signalingState() != PeerConnection.SignalingState.STABLE) return
        lastOfferAt[peer] = now
        val constraints = MediaConstraints().apply { mandatory += MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true") }
        pc.createOffer(sdpObserver("crear oferta") { d ->
            d ?: return@sdpObserver
            pc.setLocalDescription(sdpObserver("oferta local") {
                send(peer, "OFFER", _state.value.mode) { it.put("sdp", sdpJson(d)) }
            }, d)
        }, constraints)
    }

    private fun onOffer(peer: String, sdp: JSONObject) {
        var pc = connection(peer) ?: return
        if (pc.remoteDescription?.description == sdp.optString("sdp")) return
        if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
            // Ofertas cruzadas: cede quien tenga el id menor, como en la PWA
            if (GroupManager.peerId > peer) return
            closePeer(peer)
            pc = connection(peer) ?: return
        }
        val target = pc
        target.setRemoteDescription(sdpObserver("oferta remota") {
            flushIce(peer)
            target.createAnswer(sdpObserver("crear respuesta") { d ->
                d ?: return@sdpObserver
                target.setLocalDescription(sdpObserver("respuesta local") {
                    send(peer, "ANSWER", _state.value.mode) { it.put("sdp", sdpJson(d)) }
                }, d)
            }, MediaConstraints())
        }, toSdp(sdp))
    }

    private fun closePeer(peer: String) {
        pendingIce.remove(peer)
        pcs.remove(peer)?.let { runCatching { it.close() }; runCatching { it.dispose() } }
        _state.update { it.copy(connected = it.connected - peer) }
    }

    /** SdpObserver que llama a [onOk] con la descripción creada (o null en los set). */
    private fun sdpObserver(what: String, onOk: (SessionDescription?) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) { exec.execute { onOk(sdp) } }
        override fun onSetSuccess() { exec.execute { onOk(null) } }
        override fun onCreateFailure(error: String?) { AppLog.log("voz", "Fallo al $what: $error") }
        override fun onSetFailure(error: String?) { AppLog.log("voz", "Fallo al $what: $error") }
    }
}
