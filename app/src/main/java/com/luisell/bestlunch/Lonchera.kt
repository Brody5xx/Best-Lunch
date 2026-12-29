package com.luisell.bestlunch

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.Calendar
import java.util.UUID

/** Todo lo de Bluetooth: buscar, conectar, mandar comandos y recibir el estado */
@SuppressLint("MissingPermission")
class Lonchera(private val ctx: Context) {

    companion object {
        val SERVICIO: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val NOTIFICA: UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
        val ESCRIBE: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val LATIDO_MS = 3000L
    }

    enum class Conexion { DESCONECTADO, BUSCANDO, CONECTANDO, CONECTADO }

    data class Encontrado(val device: BluetoothDevice, val nombre: String, val senal: Int, val esLonchera: Boolean)

    var alCambiarConexion: ((Conexion) -> Unit)? = null
    var alRecibirEstado: ((Protocolo.Status) -> Unit)? = null
    var alEncontrar: ((Encontrado) -> Unit)? = null
    var alRegistro: ((String) -> Unit)? = null
    // los mismos avisos para el servicio de fondo (la pantalla usa los de arriba)
    var fondoConexion: ((Conexion) -> Unit)? = null
    var fondoEstado: ((Protocolo.Status) -> Unit)? = null
    var fondoResponder: ((Int, Boolean) -> Unit)? = null
    var alFallarBusqueda: (() -> Unit)? = null
    /** (modo, aceptado): respuesta a un comando de trabajo. modo -1 = era la hora */
    var alResponder: ((Int, Boolean) -> Unit)? = null
    /** comandos 0x40 enviados que esperan respuesta, en orden (modo, o -1 si era la hora) */
    private val pendientes = ArrayDeque<Int>()

    var conexion = Conexion.DESCONECTADO
        private set
    var fahrenheit: Boolean
        get() = Protocolo.fahrenheit
        set(v) { Protocolo.fahrenheit = v }
    var ultimoEstado: Protocolo.Status? = null
        private set

    val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var chEscribe: BluetoothGattCharacteristic? = null
    private val cola = ArrayDeque<ByteArray>()
    private var escribiendo = false
    private var turno = 0
    private var buscando = false
    private var quiereConectado = false
    private var direccion: String? = null
    private var intentos = 0

    val bluetoothEncendido get() = adapter?.isEnabled == true

    private fun cambiar(c: Conexion) {
        conexion = c
        main.post { fondoConexion?.invoke(c); alCambiarConexion?.invoke(c) }
    }

    private fun log(t: String) { Registro.anotar(ctx, t); main.post { alRegistro?.invoke(t) } }

    // ---------- Buscar ----------

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, r: ScanResult) {
            val nombre = r.scanRecord?.deviceName ?: r.device.name ?: return
            val uuids = r.scanRecord?.serviceUuids ?: emptyList()
            val esLonchera = uuids.contains(ParcelUuid(SERVICIO)) ||
                nombre.startsWith("QIMI", ignoreCase = true) ||
                nombre.contains("lunch", ignoreCase = true)
            main.post { alEncontrar?.invoke(Encontrado(r.device, nombre, r.rssi, esLonchera)) }
        }

        override fun onScanFailed(errorCode: Int) {
            log("La búsqueda falló (código $errorCode)")
            buscando = false
            main.post { alFallarBusqueda?.invoke() }
        }
    }

    fun buscar() {
        val sc = adapter?.bluetoothLeScanner ?: return
        if (buscando) return
        buscando = true
        if (conexion == Conexion.DESCONECTADO) cambiar(Conexion.BUSCANDO)
        val ajustes = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try { sc.startScan(null, ajustes, scanCb) } catch (_: Exception) { buscando = false }
        main.removeCallbacks(finBusqueda)
        main.postDelayed(finBusqueda, 20000)
    }

    private val finBusqueda = Runnable { pararBusqueda() }

    /** Equipos que ya están conectados al teléfono (esos no se anuncian, así que la búsqueda no los ve) */
    fun yaConectados(): List<BluetoothDevice> = try {
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).getConnectedDevices(BluetoothProfile.GATT)
    } catch (_: Exception) { emptyList() }

    fun pararBusqueda() {
        main.removeCallbacks(finBusqueda)
        if (!buscando) return
        buscando = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
        if (conexion == Conexion.BUSCANDO) cambiar(Conexion.DESCONECTADO)
    }

    // ---------- Conectar ----------

    /** esperar = true: Android se conecta solo en cuanto la lonchera esté cerca (sin límite de tiempo) */
    private var esperar = false

    fun conectar(dir: String, esperarCerca: Boolean = false) {
        esperar = esperarCerca
        pararBusqueda()
        val dev = try { adapter?.getRemoteDevice(dir) } catch (_: Exception) { null } ?: return
        direccion = dir
        quiereConectado = true
        intentos = 0
        abrir(dev)
    }

    private fun abrir(dev: BluetoothDevice) {
        cerrarGatt()
        cambiar(Conexion.CONECTANDO)
        log("Conectando a ${dev.address}")
        gatt = if (Build.VERSION.SDK_INT >= 23)
            dev.connectGatt(ctx, esperar, gattCb, BluetoothDevice.TRANSPORT_LE)
        else dev.connectGatt(ctx, esperar, gattCb)
    }

    fun desconectar() {
        quiereConectado = false
        main.removeCallbacks(latido)
        cerrarGatt()
        cambiar(Conexion.DESCONECTADO)
    }

    private fun cerrarGatt() {
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null
        chEscribe = null
        synchronized(cola) { cola.clear(); escribiendo = false }
        synchronized(pendientes) { pendientes.clear() }
    }

    private fun reintentar() {
        val dir = direccion ?: return
        if (!quiereConectado) return
        intentos++
        // después de perderla, se queda esperando a que la lonchera vuelva a estar cerca (sin gastar batería)
        esperar = true
        val espera = (2000L * intentos).coerceAtMost(15000L)
        log("Reintentando en ${espera / 1000} s")
        main.postDelayed({
            if (quiereConectado && conexion != Conexion.CONECTADO) {
                val dev = try { adapter?.getRemoteDevice(dir) } catch (_: Exception) { null }
                if (dev != null) abrir(dev)
            }
        }, espera)
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g != gatt) return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("Conectado, buscando servicios")
                main.postDelayed({ try { g.discoverServices() } catch (_: Exception) {} }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("Desconectado (código $status)")
                main.removeCallbacks(latido)
                cerrarGatt()
                cambiar(Conexion.DESCONECTADO)
                reintentar()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val s = g.getService(SERVICIO)
            val w = s?.getCharacteristic(ESCRIBE)
            val n = s?.getCharacteristic(NOTIFICA)
            if (w == null || n == null) {
                log("No se encontró el servicio FFF0")
                desconectar()
                return
            }
            chEscribe = w
            g.setCharacteristicNotification(n, true)
            val d = n.getDescriptor(CCCD)
            if (d != null) {
                if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                else {
                    @Suppress("DEPRECATION")
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(d)
                }
            } else listo()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            listo()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            synchronized(cola) { escribiendo = false }
            main.post { siguiente() }
        }

        @Deprecated("Android 12 y anteriores")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            recibido(c.value ?: return)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            recibido(value)
        }
    }

    private fun listo() {
        intentos = 0
        cambiar(Conexion.CONECTADO)
        log("Notificaciones activas")
        enviar(Protocolo.pedirUuid)
        sincronizarHora()
        enviar(Protocolo.pedirEstado())
        main.removeCallbacks(latido)
        main.postDelayed(latido, LATIDO_MS)
    }

    private val latido = object : Runnable {
        override fun run() {
            if (conexion == Conexion.CONECTADO) {
                enviar(Protocolo.pedirEstado())
                main.postDelayed(this, LATIDO_MS)
            }
        }
    }

    private var ultimoRecibido: ByteArray? = null
    private var ultimoRecibidoMs = 0L

    private fun recibido(v: ByteArray) {
        // la lonchera manda cada mensaje dos veces seguidas: se ignora la copia
        val ahora = android.os.SystemClock.elapsedRealtime()
        if (ultimoRecibido?.contentEquals(v) == true && ahora - ultimoRecibidoMs < 1200) return
        ultimoRecibido = v.copyOf()
        ultimoRecibidoMs = ahora
        log("<- " + Protocolo.hex(v))
        Protocolo.respuesta40(v)?.let { ok ->
            val modo = synchronized(pendientes) { pendientes.removeFirstOrNull() } ?: -1
            if (!ok) log("   (la lonchera RECHAZÓ el comando" + (if (modo >= 0) " de trabajo, modo $modo)" else ")"))
            main.post { fondoResponder?.invoke(modo, ok); alResponder?.invoke(modo, ok) }
            return
        }
        val st = Protocolo.leer(v) ?: return
        ultimoEstado = st
        main.post { fondoEstado?.invoke(st); alRecibirEstado?.invoke(st) }
    }

    // ---------- Enviar ----------

    fun sincronizarHora() = enviar(Protocolo.sincronizarHora(Calendar.getInstance(), fahrenheit))

    /**
     * Manda un trabajo asegurándose de que la lonchera esté despierta.
     * En standby la lonchera NO acepta horarios, así que primero se presiona "encender",
     * se espera un momento y después se manda (con la hora sincronizada si es un Minutero).
     * Si ya está trabajando (calentando, manteniendo, con Minutero) se manda directo.
     */
    fun enviarEncendida(b: ByteArray): Boolean {
        if (chEscribe == null) return false
        val e = ultimoEstado?.estado
        val activa = e == Protocolo.Estado.CALENTANDO || e == Protocolo.Estado.MANTENER ||
            e == Protocolo.Estado.PROGRAMADO || e == Protocolo.Estado.PAUSA
        if (activa) return enviar(b)
        log("Presiono encender antes de mandar el trabajo")
        enviar(Protocolo.encender())
        val esMinutero = b.size > 3 && b[1] == 0x40.toByte() && b[2] == 0x00.toByte() && b[3] == Protocolo.MODO_PROGRAMADO.toByte()
        main.postDelayed({
            if (esMinutero) sincronizarHora()
            enviar(b)
        }, 2500)
        return true
    }

    /** Devuelve false si no está conectada */
    fun enviar(b: ByteArray): Boolean {
        if (chEscribe == null) return false
        synchronized(cola) { cola.addLast(b) }
        main.post { siguiente() }
        return true
    }

    /** Cuándo se mandó el último comando 0x40 (hora o trabajo) */
    private var ultimo40 = 0L
    private var esperaPuesta = false

    private fun siguiente() {
        val g = gatt ?: return
        val c = chEscribe ?: return
        val b: ByteArray
        synchronized(cola) {
            if (escribiendo || cola.isEmpty()) return
            // comprobado con el diagnóstico: si un trabajo llega pegado a la hora, la lonchera lo rechaza.
            // Entre dos comandos 0x40 se deja una pausa de 1.5 segundos.
            val prox = cola.first()
            if (prox.size > 1 && prox[1] == 0x40.toByte()) {
                val falta = 1500L - (android.os.SystemClock.elapsedRealtime() - ultimo40)
                if (falta > 0) {
                    if (!esperaPuesta) { esperaPuesta = true; main.postDelayed({ esperaPuesta = false; siguiente() }, falta) }
                    return
                }
                ultimo40 = android.os.SystemClock.elapsedRealtime()
            }
            b = cola.removeFirst()
            escribiendo = true
        }
        log("-> " + Protocolo.hex(b))
        if (b.size > 3 && b[1] == 0x40.toByte())
            synchronized(pendientes) { pendientes.addLast(if (b[2] == 0x00.toByte()) b[3].toInt() else -1) }
        val ok = try {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, b, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                c.value = b
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        } catch (_: Exception) { false }
        if (!ok) {
            synchronized(cola) { escribiendo = false }
            main.postDelayed({ siguiente() }, 200)
        } else {
            // por si la lonchera no contesta la escritura
            val miTurno = ++turno
            main.postDelayed({
                synchronized(cola) { if (escribiendo && turno == miTurno) escribiendo = false }
                siguiente()
            }, 1500)
        }
    }

    fun cerrar() {
        pararBusqueda()
        desconectar()
    }
}
