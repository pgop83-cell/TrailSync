package com.trailsync.nativo

import java.util.Locale

/** Canal de texto con el lector (Bluetooth clásico, Bluetooth LE o simulado). */
interface ObdLink {
    fun send(command: String)
    /** Texto recibido hasta el «>» del lector, o null si no llega a tiempo. */
    fun readReply(timeoutMs: Long): String?
    fun close()
}

/** Un dato que puede dar la moto (servicio 01 de OBD2) o el propio lector. */
class ObdPid(
    val id: Int,
    val label: String,
    val short: String,
    val unit: String,
    val bytes: Int,
    val decimals: Int = 0,
    val decode: (IntArray) -> Double?,
) {
    fun format(v: Double): String {
        val n = if (id == ObdPids.GEAR && v == 0.0) "N" else String.format(Locale.ROOT, "%.${decimals}f", v)
        return if (unit.isEmpty()) n else "$n $unit"
    }
}

object ObdPids {
    /** El voltaje lo mide el lector (ATRV), no la moto. */
    const val BATTERY = -1
    const val COOLANT = 0x05
    const val RPM = 0x0C
    const val SPEED = 0x0D
    const val GEAR = 0xA4
    const val THROTTLE = 0x11
    /** Lo que se lee siempre al grabar, aunque no esté en el panel. */
    val RECORDED = listOf(THROTTLE, GEAR)

    private fun word(b: IntArray) = b[0] * 256 + b[1]
    private fun percent(b: IntArray): Double = b[0] * 100 / 255.0
    private fun trim(b: IntArray): Double = b[0] / 1.28 - 100
    private fun temp(b: IntArray): Double = b[0] - 40.0

    val all: List<ObdPid> = listOf(
        ObdPid(BATTERY, "Voltaje de la batería", "Bat.", "V", 0, 1) { null },
        ObdPid(COOLANT, "Temperatura del motor", "Motor", "°C", 1) { temp(it) },
        ObdPid(RPM, "Revoluciones", "RPM", "rpm", 2) { word(it) / 4.0 },
        ObdPid(SPEED, "Velocidad", "Vel.", "km/h", 1) { it[0].toDouble() },
        ObdPid(0x04, "Carga del motor", "Carga", "%", 1) { percent(it) },
        ObdPid(THROTTLE, "Posición del acelerador", "Gas", "%", 1) { percent(it) },
        // Byte A: qué partes son válidas. La marcha va en los 4 bits altos del byte B
        ObdPid(GEAR, "Marcha", "Marcha", "", 4) { b -> if (b[0] and 0x01 != 0) (b[1] shr 4).toDouble() else null },
        ObdPid(0x5C, "Temperatura del aceite", "Aceite", "°C", 1) { temp(it) },
        ObdPid(0x0F, "Temperatura del aire de admisión", "Admis.", "°C", 1) { temp(it) },
        ObdPid(0x46, "Temperatura ambiente", "Aire", "°C", 1) { temp(it) },
        ObdPid(0x2F, "Nivel de gasolina", "Gasol.", "%", 1) { percent(it) },
        ObdPid(0x5E, "Consumo", "Cons.", "L/h", 2, 1) { word(it) / 20.0 },
        ObdPid(0x0B, "Presión de admisión", "MAP", "kPa", 1) { it[0].toDouble() },
        ObdPid(0x33, "Presión atmosférica", "Atm.", "kPa", 1) { it[0].toDouble() },
        ObdPid(0x10, "Caudal de aire", "MAF", "g/s", 2, 1) { word(it) / 100.0 },
        ObdPid(0x0E, "Avance del encendido", "Avance", "°", 1, 1) { it[0] / 2.0 - 64 },
        ObdPid(0x14, "Sonda lambda 1", "Sonda1", "V", 2, 2) { it[0] / 200.0 },
        ObdPid(0x15, "Sonda lambda 2", "Sonda2", "V", 2, 2) { it[0] / 200.0 },
        ObdPid(0x44, "Mezcla pedida (lambda)", "Lambda", "", 2, 2) { word(it) / 32768.0 },
        ObdPid(0x06, "Corrección de mezcla corta", "Corr. C", "%", 1, 1) { trim(it) },
        ObdPid(0x07, "Corrección de mezcla larga", "Corr. L", "%", 1, 1) { trim(it) },
        ObdPid(0x0A, "Presión de gasolina", "P. gas.", "kPa", 1) { it[0] * 3.0 },
        ObdPid(0x42, "Voltaje de la centralita", "ECU", "V", 2, 1) { word(it) / 1000.0 },
        ObdPid(0x45, "Acelerador relativo", "Gas rel.", "%", 1) { percent(it) },
        ObdPid(0x49, "Posición del puño", "Puño", "%", 1) { percent(it) },
        ObdPid(0x4C, "Mariposa pedida", "Marip.", "%", 1) { percent(it) },
        ObdPid(0x1F, "Tiempo con el motor en marcha", "Motor", "min", 2) { word(it) / 60.0 },
        ObdPid(0x21, "Kilómetros con el testigo encendido", "Km MIL", "km", 2) { word(it).toDouble() },
        ObdPid(0x31, "Kilómetros desde el último borrado", "Km borr.", "km", 2) { word(it).toDouble() },
        ObdPid(0xA6, "Cuentakilómetros", "Total", "km", 4) { b -> (b[0].toLong() * 16777216 + b[1] * 65536L + b[2] * 256L + b[3]) / 10.0 },
    )
    private val byId = all.associateBy { it.id }
    operator fun get(id: Int): ObdPid? = byId[id]

    /** Revoluciones y velocidad tienen su sitio propio; el resto se puede elegir para el panel. */
    fun selectable(supported: Set<Int>): List<ObdPid> =
        all.filter { it.id != RPM && it.id != SPEED && (it.id == BATTERY || it.id in supported) }
}

data class ObdCode(val code: String, val pending: Boolean) {
    val text: String get() = ObdCodes.describe(code)
}

data class ObdFaults(val milOn: Boolean?, val codes: List<ObdCode>)

/** La moto no contesta: contacto quitado o protocolo no compatible. */
class ObdNoVehicle(message: String) : Exception(message)
/** El lector ha dejado de contestar. */
class ObdLinkLost(message: String) : Exception(message)

object ObdParser {
    private val HEX = Regex("[0-9A-F]+")

    /**
     * Respuestas de la moto en hexadecimal seguido, una por centralita. Junta las que el lector
     * parte en varias líneas («014», «0:4304…», «1:…»).
     */
    fun payloads(reply: String): List<String> {
        val out = mutableListOf<String>()
        var length = 0
        var joined: StringBuilder? = null
        fun flush() {
            joined?.let { out += if (length in 1..it.length / 2) it.substring(0, length * 2) else it.toString() }
            joined = null; length = 0
        }
        for (raw in reply.uppercase(Locale.ROOT).split('\r', '\n')) {
            val line = raw.replace(" ", "").removePrefix("SEARCHING...").removePrefix("BUSINIT:...OK").removePrefix("BUSINIT:OK")
            val colon = line.indexOf(':')
            when {
                colon == 1 && line.substring(2).matches(HEX) -> {
                    if (line[0] == '0') { val l = length; flush(); length = l; joined = StringBuilder() }
                    joined?.append(line.substring(2))
                }
                line.length == 3 && line.matches(HEX) -> { flush(); length = line.toInt(16) }
                line.length >= 4 && line.length % 2 == 0 && line.matches(HEX) -> { flush(); out += line }
            }
        }
        flush()
        return out
    }

    /** Bytes de datos de cada respuesta a [mode] (y [pid] si lo lleva). */
    fun data(reply: String, mode: Int, pid: Int? = null): List<IntArray> {
        val head = String.format(Locale.ROOT, "%02X", mode + 0x40) + (pid?.let { String.format(Locale.ROOT, "%02X", it) } ?: "")
        return payloads(reply).filter { it.startsWith(head) }.map { p -> bytes(p.substring(head.length)) }
    }

    private fun bytes(hex: String) = IntArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16) }

    /** PID admitidos según la máscara de 4 bytes que devuelven 0100, 0120, 0140… */
    fun supported(reply: String, base: Int): Set<Int> {
        val out = mutableSetOf<Int>()
        for (d in data(reply, 1, base)) {
            for (i in 0 until minOf(32, d.size * 8)) if (d[i / 8] and (0x80 shr (i % 8)) != 0) out += base + i + 1
        }
        return out
    }

    /** Valor de un PID; null si la respuesta no es válida o viene corta. */
    fun value(reply: String, pid: ObdPid): Double? =
        data(reply, 1, pid.id).firstOrNull { it.size >= pid.bytes }?.let { pid.decode(it) }

    fun voltage(reply: String): Double? = Regex("(\\d{1,2}\\.\\d)\\d*\\s*V?").find(reply.trim())?.groupValues?.get(1)?.toDoubleOrNull()

    /** Códigos del servicio 03 o 07. En CAN el primer byte dice cuántos hay; en los protocolos antiguos no viene. */
    fun codes(reply: String, mode: Int, can: Boolean): List<String> {
        val out = LinkedHashSet<String>()
        for (d in data(reply, mode)) {
            val b = if (can && d.isNotEmpty()) d.copyOfRange(1, minOf(d.size, 1 + d[0] * 2)) else d
            for (i in 0 until b.size / 2) {
                val hi = b[i * 2]; val lo = b[i * 2 + 1]
                if (hi == 0 && lo == 0) continue
                out += "PCBU"[hi shr 6].toString() + ((hi shr 4) and 3) + String.format(Locale.ROOT, "%X%02X", hi and 15, lo)
            }
        }
        return out.toList()
    }
}

/** Conversación con un lector compatible con ELM327. Todas las llamadas bloquean: usar fuera del hilo principal. */
class ObdSession(private val link: ObdLink, private val log: (String) -> Unit = {}) {
    var adapter = ""; private set
    var protocol = ""; private set
    var supported: Set<Int> = emptySet(); private set
    /** Los protocolos 6 en adelante del ELM327 son CAN. */
    val isCan: Boolean get() = (protocol.lastOrNull()?.digitToIntOrNull(16) ?: 6) >= 6
    private var silent = 0

    fun command(cmd: String, timeoutMs: Long = 2000, quiet: Boolean = false): String {
        // Si la anterior no llegó a tiempo, se le da un momento para que no se tome por la de ahora
        if (silent > 0) link.readReply(400)
        link.send(cmd)
        val r = link.readReply(timeoutMs)
        if (r == null) {
            log("$cmd → (sin respuesta)")
            if (++silent >= 4) throw ObdLinkLost("El lector ha dejado de responder")
            return ""
        }
        silent = 0
        val clean = r.replace("\u0000", "").trim().removePrefix(cmd).trim()
        if (!quiet) log("$cmd → ${clean.replace(Regex("[\r\n]+"), " | ")}")
        return clean
    }

    /** Prepara el lector. Falla si lo que hay al otro lado no contesta como un ELM327. */
    fun openAdapter() {
        val id = command("ATZ", 4000)
        command("ATE0"); command("ATL0"); command("ATS0"); command("ATH0"); command("ATAT1")
        adapter = Regex("(ELM|OBD|STN)[^\r\n>]*", RegexOption.IGNORE_CASE).find(id + "\r" + command("ATI"))?.value?.trim() ?: ""
        if (adapter.isEmpty()) throw ObdLinkLost("Este aparato no contesta como un lector OBD2")
    }

    /** Busca el protocolo de la moto y pregunta qué datos admite. [thorough]: además del automático, los prueba uno a uno (tarda). */
    fun openVehicle(thorough: Boolean = false) {
        var first = ""
        // Automático primero; algunos clones solo aciertan si se les dice el protocolo
        for (p in if (thorough) listOf("0", "6", "8", "7", "9", "5", "4", "3") else listOf("0")) {
            command("ATSP$p")
            first = command("0100", if (p == "0") 20_000 else 9_000)
            if (ObdParser.data(first, 1, 0).isNotEmpty()) break
        }
        if (ObdParser.data(first, 1, 0).isEmpty()) throw ObdNoVehicle("La moto no responde")
        protocol = command("ATDPN").trim()
        val all = ObdParser.supported(first, 0).toMutableSet()
        var base = 0x20
        while (base <= 0xC0 && base in all) { all += ObdParser.supported(command("01%02X".format(Locale.ROOT, base)), base); base += 0x20 }
        supported = all
        log("Protocolo $protocol · datos admitidos: " + all.sorted().joinToString(" ") { "%02X".format(Locale.ROOT, it) })
    }

    /** Valor leído, o null si la moto no lo da ahora. */
    fun read(pid: ObdPid, quiet: Boolean = true): Double? =
        if (pid.id == ObdPids.BATTERY) ObdParser.voltage(command("ATRV", quiet = quiet))
        else ObdParser.value(command("01%02X".format(Locale.ROOT, pid.id), quiet = quiet), pid)

    fun faults(): ObdFaults {
        val status = ObdParser.data(command("0101"), 1, 1).filter { it.isNotEmpty() }
        val storedReply = command("03", 5000)
        // «NO DATA» es la forma de decir que no hay códigos; sin respuesta o con otro error no se puede afirmar
        if (ObdParser.data(storedReply, 3).isEmpty() && "NO DATA" !in storedReply) throw ObdNoVehicle("La moto no ha contestado a la lectura de errores")
        val stored = ObdParser.codes(storedReply, 3, isCan)
        val pending = ObdParser.codes(command("07", 5000), 7, isCan).filter { it !in stored }
        return ObdFaults(if (status.isEmpty()) null else status.any { it[0] and 0x80 != 0 }, stored.map { ObdCode(it, false) } + pending.map { ObdCode(it, true) })
    }

    fun clearFaults(): Boolean = command("04", 6000).lines().any { it.replace(" ", "").startsWith("44") }

    fun close() = link.close()
}

/** Moto simulada: contesta como un ELM327, para ver la pantalla sin lector y para las pruebas. */
class ObdSimLink(private val clock: () -> Long = { System.currentTimeMillis() }) : ObdLink {
    private val t0 = clock()
    private var last = ""
    private var cleared = false

    override fun send(command: String) { last = command.uppercase(Locale.ROOT) }
    override fun close() {}
    override fun readReply(timeoutMs: Long): String? {
        val t = (clock() - t0) / 1000.0
        // Subidas y bajadas de 12 s entre ralentí y cerca del corte
        val wave = (1 - Math.cos(t * 2 * Math.PI / 12)) / 2
        val rpm = (1400 + 7900 * wave).toInt()
        fun hex(vararg v: Int) = v.joinToString("") { "%02X".format(Locale.ROOT, it) }
        return when (last) {
            "ATZ", "ATI" -> "ELM327 v1.5"
            "ATDPN" -> "A6"
            "ATRV" -> "14.2V"
            "0100" -> "SEARCHING...\r4100983A8001"
            "0120" -> "412000020001"
            "0140" -> "414044000000"
            "0101" -> "4101" + if (cleared) "00000000" else "81000000"
            "03" -> if (cleared) "4300" else "43010113"
            "07" -> if (cleared) "4700" else "47010562"
            "04" -> { cleared = true; "44" }
            "0104" -> "4104" + hex((40 + 150 * wave).toInt())
            "0105" -> "4105" + hex((88 + 40 + 4 * wave).toInt())
            "010B" -> "410B" + hex((35 + 60 * wave).toInt())
            "010C" -> "410C" + hex(rpm * 4 / 256, rpm * 4 % 256)
            "010D" -> "410D" + hex((18 + 70 * wave).toInt())
            "010F" -> "410F" + hex(40 + 24)
            "0111" -> "4111" + hex((30 + 170 * wave).toInt())
            "012F" -> "412F" + hex(160)
            "0142" -> "4142" + hex(14100 / 256, 14100 % 256)
            "0146" -> "4146" + hex(40 + 19)
            else -> if (last.startsWith("AT")) "OK" else "NO DATA"
        }
    }
}
