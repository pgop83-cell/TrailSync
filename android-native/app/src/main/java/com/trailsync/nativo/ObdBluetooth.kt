package com.trailsync.nativo

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

data class ObdDevice(val address: String, val name: String, val le: Boolean, val bonded: Boolean) {
    /** Nombres con los que suelen anunciarse los lectores; van primero en la lista. */
    val likely: Boolean get() = NAMES.any { it in name.uppercase() }
    private companion object { val NAMES = listOf("OBD", "ELM", "VGATE", "ICAR", "VLINK", "V-LINK", "VEEPEAK", "KONNWEI", "CARISTA", "VIECAR") }
}

/** Acumula lo recibido y lo entrega por respuestas completas (hasta el «>»). */
private class ReplyBuffer {
    private val queue = LinkedBlockingQueue<Any>()
    private val acc = StringBuilder()
    fun add(bytes: ByteArray) { queue.add(String(bytes, Charsets.ISO_8859_1)) }
    fun fail(e: Exception) { queue.add(e) }
    fun reset() { val broken = queue.firstOrNull { it is Exception }; queue.clear(); acc.setLength(0); broken?.let { queue.add(it) } }
    fun next(timeoutMs: Long): String? {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            val i = acc.indexOf(">")
            if (i >= 0) { val r = acc.substring(0, i); acc.delete(0, i + 1); return r }
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) return null
            when (val m = queue.poll(left, TimeUnit.MILLISECONDS)) {
                null -> return null
                is Exception -> { queue.add(m); throw m }
                else -> acc.append(m as String)
            }
        }
    }
}

@SuppressLint("MissingPermission")
object ObdBluetooth {
    val permissions: Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasPermissions(ctx: Context) = permissions.all { ContextCompat.checkSelfPermission(ctx, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

    fun adapter(ctx: Context): BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    /** Busca lectores (clásicos y LE) y avisa con [onFound]. Devuelve la función que para la búsqueda. */
    fun scan(ctx: Context, onFound: (ObdDevice) -> Unit): () -> Unit {
        val bt = adapter(ctx) ?: return {}
        bt.bondedDevices.orEmpty().forEach { d ->
            onFound(ObdDevice(d.address, d.name ?: d.address, d.type == BluetoothDevice.DEVICE_TYPE_LE, true))
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION")
                val d = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    else i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)) ?: return
                val name = d.name ?: i.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: return
                onFound(ObdDevice(d.address, name, d.type == BluetoothDevice.DEVICE_TYPE_LE, d.bondState == BluetoothDevice.BOND_BONDED))
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothDevice.ACTION_NAME_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
        val le = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val name = r.device.name ?: r.scanRecord?.deviceName ?: return
                onFound(ObdDevice(r.device.address, name, r.device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC && r.device.type != BluetoothDevice.DEVICE_TYPE_DUAL,
                    r.device.bondState == BluetoothDevice.BOND_BONDED))
            }
        }
        val scanner = bt.bluetoothLeScanner
        runCatching { scanner?.startScan(le) }
        runCatching { bt.startDiscovery() }
        var stopped = false
        return {
            if (!stopped) {
                stopped = true
                runCatching { ctx.unregisterReceiver(receiver) }
                runCatching { scanner?.stopScan(le) }
                runCatching { bt.cancelDiscovery() }
            }
        }
    }

    /** Abre la conexión. Bloquea; la primera vez Android pide el PIN de emparejamiento. */
    fun connect(ctx: Context, address: String, le: Boolean): ObdLink {
        val bt = adapter(ctx) ?: throw IOException("Este móvil no tiene Bluetooth")
        bt.cancelDiscovery()
        val device = bt.getRemoteDevice(address)
        return if (le) GattLink(ctx, device) else ClassicLink(device)
    }
}

/** Bluetooth clásico: puerto serie (SPP), el de la mayoría de lectores ELM327. */
@SuppressLint("MissingPermission")
private class ClassicLink(device: BluetoothDevice) : ObdLink {
    private val buffer = ReplyBuffer()
    @Volatile private var closed = false
    private val socket: BluetoothSocket = open(device)

    init {
        Thread({
            val b = ByteArray(1024)
            try {
                while (!closed) {
                    val n = socket.inputStream.read(b)
                    if (n < 0) throw IOException("fin de la conexión")
                    buffer.add(b.copyOf(n))
                }
            } catch (e: IOException) { buffer.fail(ObdLinkLost("Se ha perdido la conexión con el lector")) }
        }, "obd-lectura").apply { isDaemon = true }.start()
    }

    private fun open(d: BluetoothDevice): BluetoothSocket {
        val ways: List<() -> BluetoothSocket> = listOf(
            { d.createRfcommSocketToServiceRecord(SPP) },
            { d.createInsecureRfcommSocketToServiceRecord(SPP) },
            // Clones que no publican bien el servicio: canal 1 directo
            { d.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(d, 1) as BluetoothSocket },
        )
        var last: Exception? = null
        for (w in ways) {
            var s: BluetoothSocket? = null
            try { s = w(); s.connect(); return s } catch (e: Exception) {
                if (e is SecurityException) throw e
                last = e; runCatching { s?.close() }
            }
        }
        throw IOException("No se puede conectar con el lector (${last?.message})")
    }

    override fun send(command: String) {
        buffer.reset()
        try { socket.outputStream.write((command + "\r").toByteArray(Charsets.US_ASCII)); socket.outputStream.flush() }
        catch (e: IOException) { throw ObdLinkLost("Se ha perdido la conexión con el lector") }
    }
    override fun readReply(timeoutMs: Long) = buffer.next(timeoutMs)
    override fun close() { closed = true; runCatching { socket.close() } }

    private companion object { val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") }
}

/** Bluetooth LE: cada marca usa su servicio, así que se prueban los conocidos y después cualquiera que sirva. */
@SuppressLint("MissingPermission")
private class GattLink(ctx: Context, device: BluetoothDevice) : ObdLink {
    private val buffer = ReplyBuffer()
    private val events = LinkedBlockingQueue<String>()
    private lateinit var tx: BluetoothGattCharacteristic
    private val gatt: BluetoothGatt

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) events.add("connected")
            else if (state == BluetoothProfile.STATE_DISCONNECTED) { events.add("lost"); buffer.fail(ObdLinkLost("Se ha perdido la conexión con el lector")) }
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { events.add(if (status == BluetoothGatt.GATT_SUCCESS) "services" else "lost") }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { events.add("descriptor") }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { events.add("written") }
        @Deprecated("Android 12 y anteriores")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { c.value?.let { buffer.add(it.copyOf()) } }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { buffer.add(value) }
    }

    init {
        gatt = device.connectGatt(ctx.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE) ?: throw IOException("No se puede conectar con el lector")
        try {
            await("connected", 15_000)
            gatt.discoverServices()
            await("services", 10_000)
            val (rx, w) = pick() ?: throw IOException("Este aparato no parece un lector OBD2")
            tx = w
            gatt.setCharacteristicNotification(rx, true)
            rx.getDescriptor(CCCD)?.let { d ->
                val v = if (rx.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                if (Build.VERSION.SDK_INT >= 33) gatt.writeDescriptor(d, v)
                else @Suppress("DEPRECATION") { d.value = v; gatt.writeDescriptor(d) }
                await("descriptor", 5_000)
            }
        } catch (e: Exception) { close(); throw e }
    }

    private fun await(what: String, timeoutMs: Long) {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            val e = events.poll(((end - System.nanoTime()) / 1_000_000).coerceAtLeast(0), TimeUnit.MILLISECONDS) ?: throw IOException("El lector no responde")
            if (e == "lost") throw ObdLinkLost("Se ha perdido la conexión con el lector")
            if (e == what) return
        }
    }

    private fun pick(): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        fun BluetoothGattCharacteristic.has(p: Int) = properties and p != 0
        val notify = BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE
        val write = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
        val known = gatt.services.filter { s -> KNOWN.any { s.uuid.toString().startsWith(it) } }
        // Los servicios 1800, 1801 y 180A son los genéricos de Bluetooth, no el puerto del lector
        val others = gatt.services.filter { s -> s !in known && GENERIC.none { s.uuid.toString().startsWith(it) } }
        for (s in known + others) {
            val rx = s.characteristics.firstOrNull { it.has(notify) } ?: continue
            val w = s.characteristics.firstOrNull { it.has(write) && it != rx } ?: rx.takeIf { it.has(write) } ?: continue
            return rx to w
        }
        return null
    }

    override fun send(command: String) {
        buffer.reset(); events.removeAll { it == "written" }
        val noReply = tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0
        val type = if (noReply) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        for (part in (command + "\r").toByteArray(Charsets.US_ASCII).toList().chunked(20)) {
            val b = part.toByteArray()
            val ok = if (Build.VERSION.SDK_INT >= 33) gatt.writeCharacteristic(tx, b, type) == BluetoothStatusCodes.SUCCESS
                else @Suppress("DEPRECATION") { tx.writeType = type; tx.value = b; gatt.writeCharacteristic(tx) }
            if (!ok) throw ObdLinkLost("Se ha perdido la conexión con el lector")
            await("written", 3_000)
        }
    }
    override fun readReply(timeoutMs: Long) = buffer.next(timeoutMs)
    override fun close() { runCatching { gatt.disconnect() }; runCatching { gatt.close() } }

    private companion object {
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val KNOWN = listOf("0000fff0", "0000ffe0", "000018f0", "e7810a71")
        val GENERIC = listOf("00001800", "00001801", "0000180a")
    }
}
