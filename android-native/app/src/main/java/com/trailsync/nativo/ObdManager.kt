package com.trailsync.nativo

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ObdPhase { OFF, CONNECTING, NO_VEHICLE, LIVE, ERROR }

/** Lo que el usuario elige y se guarda en el móvil. */
data class ObdConfig(
    val enabled: Boolean = false,
    val address: String? = null,
    val name: String = "",
    val le: Boolean = false,
    val demo: Boolean = false,
    /** Datos del panel, en el orden en que se eligieron. */
    val shown: List<Int> = listOf(ObdPids.BATTERY, ObdPids.COOLANT),
    val maxRpm: Int = 10_000,
    /** Lo que admitía la moto la última vez, para poder elegir sin estar conectado. */
    val supported: Set<Int> = emptySet(),
)

data class ObdState(
    val phase: ObdPhase = ObdPhase.OFF,
    val message: String = "",
    val rpm: Double? = null,
    val speedKmh: Double? = null,
    val values: Map<Int, Double> = emptyMap(),
    val faults: ObdFaults? = null,
    val faultsMessage: String? = null,
    val faultsBusy: Boolean = false,
)

/** Mantiene la conexión con el lector mientras está activado y publica lo que da la moto. */
object ObdManager {
    const val MAX_SHOWN = 5
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _config = MutableStateFlow(ObdConfig())
    val config: StateFlow<ObdConfig> = _config.asStateFlow()
    private val _state = MutableStateFlow(ObdState())
    val state: StateFlow<ObdState> = _state.asStateFlow()

    @SuppressLint("StaticFieldLeak") // contexto de la aplicación
    private var app: Context? = null
    private var job: Job? = null
    private val tasks = ConcurrentLinkedQueue<(ObdSession) -> Unit>()
    @Volatile private var speedAt = 0L
    @Volatile private var link: ObdLink? = null
    private var resumed = false

    private fun prefs() = app!!.getSharedPreferences("obd", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        if (app != null) return
        app = ctx.applicationContext
        val p = prefs()
        fun ids(key: String) = p.getString(key, null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        val d = ObdConfig()
        _config.value = ObdConfig(p.getBoolean("activado", false), p.getString("direccion", null), p.getString("nombre", "") ?: "", p.getBoolean("le", false),
            p.getBoolean("demo", false), ids("datos") ?: d.shown, p.getInt("tope", d.maxRpm), ids("admitidos")?.toSet() ?: emptySet())
    }

    private fun change(f: (ObdConfig) -> ObdConfig) {
        _config.update(f)
        val c = _config.value
        prefs().edit().putBoolean("activado", c.enabled).putString("direccion", c.address).putString("nombre", c.name).putBoolean("le", c.le)
            .putBoolean("demo", c.demo).putString("datos", c.shown.joinToString(",")).putInt("tope", c.maxRpm)
            .putString("admitidos", c.supported.joinToString(",")).apply()
    }

    fun setEnabled(on: Boolean) { change { it.copy(enabled = on) }; restart() }
    fun choose(d: ObdDevice) { change { it.copy(address = d.address, name = d.name, le = d.le, demo = false, enabled = true, supported = emptySet()) }; restart() }
    fun setDemo(on: Boolean) { change { it.copy(demo = on, enabled = if (on) true else it.enabled && it.address != null, supported = emptySet()) }; restart() }
    fun setMaxRpm(v: Int) = change { it.copy(maxRpm = v.coerceIn(4000, 18_000)) }
    fun toggleShown(id: Int) = change { c ->
        c.copy(shown = if (id in c.shown) c.shown - id else if (c.shown.size < MAX_SHOWN) c.shown + id else c.shown)
    }

    /** La app está a la vista (o grabando): se conecta si está activado. */
    fun resume() { resumed = true; if (job?.isActive != true) restart() }
    fun pause() { resumed = false; stop() }

    private fun stop() {
        job?.cancel(); job = null
        // Cerrar el canal corta la lectura en curso, que si no esperaría a su plazo
        link?.let { l -> scope.launch { runCatching { l.close() } } }
        _state.value = ObdState()
    }

    private fun restart() {
        val previous = job
        stop()
        val c = _config.value
        if (!resumed || !c.enabled || (c.address == null && !c.demo)) return
        _state.value = ObdState(ObdPhase.CONNECTING, "Conectando…")
        job = scope.launch { previous?.join(); loop() }
    }

    private suspend fun loop() {
        var wait = 2_000L
        val job = kotlin.coroutines.coroutineContext[Job]!!
        while (job.isActive) {
            var session: ObdSession? = null
            try {
                val c = _config.value
                publish(job) { ObdState(it.phase.takeIf { p -> p != ObdPhase.LIVE } ?: ObdPhase.CONNECTING, it.message.ifEmpty { "Conectando…" }, faults = it.faults) }
                val l = open(c)
                link = l
                // Si se ha desactivado mientras se abría, stop() ya no ha visto este canal: se cierra en finally
                session = ObdSession(l) { AppLog.log("obd", it) }
                job.ensureActive()
                session.openAdapter()
                AppLog.log("obd", "Lector: ${session.adapter} (${if (c.demo) "simulado" else if (c.le) "LE" else "clásico"})")
                wait = 2_000L
                poll(session, job)
            } catch (e: Exception) {
                if (!job.isActive) break
                val text = when (e) {
                    is SecurityException -> "Falta el permiso de Bluetooth"
                    is ObdLinkLost, is java.io.IOException -> e.message ?: "Sin conexión con el lector"
                    else -> "Error del lector: ${e.message}"
                }
                AppLog.log("obd", text)
                publish(job) { ObdState(ObdPhase.ERROR, text, faults = it.faults) }
            } finally {
                failTasks()
                session?.close() ?: link?.close()
                link = null
            }
            delay(wait)
            wait = (wait * 2).coerceAtMost(30_000L)
        }
    }

    private fun open(c: ObdConfig): ObdLink {
        if (c.demo) return ObdSimLink()
        val ctx = app!!
        if (!ObdBluetooth.hasPermissions(ctx)) throw SecurityException()
        if (ObdBluetooth.adapter(ctx)?.isEnabled != true) throw java.io.IOException("El Bluetooth del móvil está apagado")
        return ObdBluetooth.connect(ctx, c.address!!, c.le)
    }

    private suspend fun poll(s: ObdSession, job: Job) {
        var attempt = 0
        while (true) {
            // Con el contacto quitado el lector contesta, pero la moto no
            while (true) {
                try { s.openVehicle(thorough = attempt++ % 3 == 1); break } catch (e: ObdNoVehicle) {
                    val v = s.read(ObdPids[ObdPids.BATTERY]!!)
                    publish(job) { ObdState(ObdPhase.NO_VEHICLE, "Lector conectado, pero la moto no responde. Da el contacto.",
                        values = v?.let { mapOf(ObdPids.BATTERY to it) } ?: emptyMap(), faults = it.faults) }
                    failTasks()
                    delay(5_000)
                }
            }
            job.ensureActive()
            // La marcha se añade sola la primera vez si esta moto la da de verdad
            val gear = ObdPids.GEAR in s.supported && ObdPids.GEAR !in _config.value.supported && s.read(ObdPids[ObdPids.GEAR]!!, quiet = false) != null
            change { it.copy(supported = s.supported, shown = if (gear && ObdPids.GEAR !in it.shown && it.shown.size < MAX_SHOWN) it.shown + ObdPids.GEAR else it.shown) }
            publish(job) { it.copy(phase = ObdPhase.LIVE, message = "Conectado") }
            live(s, job)
            publish(job) { ObdState(ObdPhase.NO_VEHICLE, "La moto ha dejado de responder", faults = it.faults) }
        }
    }

    /** Lee sin parar: revoluciones y velocidad en cada vuelta y uno de los demás datos por turno. Vuelve si la moto calla. */
    private fun live(s: ObdSession, job: Job) {
        val rpm = ObdPids[ObdPids.RPM]!!; val speed = ObdPids[ObdPids.SPEED]!!
        var turn = 0
        var misses = 0
        while (true) {
            job.ensureActive()
            val t = SystemClock.elapsedRealtime()
            tasks.poll()?.invoke(s)
            val r = if (rpm.id in s.supported) s.read(rpm) else null
            val v = if (speed.id in s.supported) s.read(speed) else null
            if (v != null) speedAt = SystemClock.elapsedRealtime()
            var answered = r != null || v != null
            // La batería siempre se puede leer; los demás, solo si la moto los admite
            val wanted = _config.value.shown.let { if (TrackRepository.state.value.recording) it.union(ObdPids.RECORDED).toList() else it }
            val others = wanted.filter { it == ObdPids.BATTERY || it in s.supported }
            val pid = if (others.isEmpty()) null else ObdPids[others[turn++ % others.size]]
            val x = pid?.let { s.read(it) }
            if (x != null && pid.id != ObdPids.BATTERY) answered = true
            // Una sola actualización por vuelta, para no redibujar de más
            publish(job) { st ->
                st.copy(rpm = r, speedKmh = v, values = if (pid == null) st.values else if (x != null) st.values + (pid.id to x) else st.values - pid.id)
            }
            misses = if (answered) 0 else misses + 1
            if (misses >= 6) return
            // Como mucho unas 8 vueltas por segundo
            val pause = 120 - (SystemClock.elapsedRealtime() - t)
            if (pause > 0) Thread.sleep(pause)
        }
    }

    private fun publish(job: Job, f: (ObdState) -> ObdState) { if (job.isActive) _state.update(f) }

    private fun failTasks() {
        if (tasks.isEmpty()) return
        tasks.clear()
        _state.update { it.copy(faultsBusy = false, faultsMessage = "La moto no está conectada") }
    }

    private fun faultTask(work: (ObdSession) -> ObdState) {
        if (_state.value.phase != ObdPhase.LIVE) { _state.update { it.copy(faultsMessage = "La moto no está conectada") }; return }
        if (_state.value.faultsBusy) return
        _state.update { it.copy(faultsBusy = true, faultsMessage = null) }
        tasks.add { s ->
            try { val r = work(s); _state.update { it.copy(faults = r.faults, faultsMessage = r.faultsMessage, faultsBusy = false) } }
            catch (e: Exception) { _state.update { it.copy(faultsMessage = e.message ?: "No se ha podido leer", faultsBusy = false) }; if (e is ObdLinkLost) throw e }
        }
    }

    fun readFaults() = faultTask { s -> ObdState(faults = s.faults()) }

    /** Borra los códigos de la moto. Solo con el motor parado, como piden los fabricantes. */
    fun clearFaults() = faultTask { s ->
        val rpm = s.read(ObdPids[ObdPids.RPM]!!) ?: 0.0
        when {
            rpm > 0 -> ObdState(faults = _state.value.faults, faultsMessage = "Para el motor y deja el contacto dado para borrar los errores")
            s.clearFaults() -> { val f = s.faults(); ObdState(faults = f, faultsMessage = if (f.codes.isEmpty()) "Errores borrados" else "Borrados, pero estos han vuelto a aparecer") }
            else -> ObdState(faults = _state.value.faults, faultsMessage = "La moto no ha aceptado el borrado")
        }
    }

    /** Velocidad de la moto en km/h si es reciente y creíble; null si hay que usar la del GPS. */
    fun bikeSpeed(gpsKmh: Float?): Double? {
        val c = _config.value; val s = _state.value
        if (!c.enabled || s.phase != ObdPhase.LIVE || SystemClock.elapsedRealtime() - speedAt > 3_000) return null
        val v = s.speedKmh ?: return null
        // Algunas motos dicen admitir la velocidad y contestan siempre 0
        if (v == 0.0 && (gpsKmh ?: 0f) > 12f) return null
        return v
    }

    /** Revoluciones, acelerador y marcha para el track; null sin moto o con la simulada. */
    fun trackValues(): ObdState? = _state.value.takeIf { _config.value.enabled && !_config.value.demo && it.phase == ObdPhase.LIVE }

    /** La misma velocidad para el track, el grupo y el zoom; la simulada no se mezcla con los datos reales. */
    fun trackSpeedMs(gpsMs: Float?): Float? = if (_config.value.demo) null else bikeSpeed(gpsMs?.times(3.6f))?.let { (it / 3.6).toFloat() }
}
