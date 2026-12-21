package com.luisell.bestlunch

import java.util.Calendar

/**
 * El "idioma" Bluetooth de la lonchera.
 * Cada mensaje: 02  CMD  (DATOS)  CHK  03
 * CHK = (CMD + suma de DATOS) XOR 0x5A
 */
object Protocolo {

    // Modos de trabajo
    const val MODO_PARAR = 0
    const val MODO_MANTENER = 1
    const val MODO_CALENTAR = 2
    const val MODO_PROGRAMADO = 3

    // Límites de seguridad (los mismos de la app original)
    const val MIN_CALENTAR = 20
    const val MAX_CALENTAR = 50
    const val MAX_PROGRAMADO_MIN = 5 * 60
    const val TEMP_MIN_C = 75
    const val TEMP_MAX_C = 100
    const val TEMP_DEFECTO_C = 90
    const val MANTENER_MIN = 120
    const val MANTENER_TEMP_C = 60

    fun paquete(cmd: Int, datos: IntArray = IntArray(0)): ByteArray {
        var suma = cmd
        for (d in datos) suma += d
        val chk = (suma xor 0x5A) and 0xFF
        val out = ByteArray(datos.size + 4)
        out[0] = 0x02
        out[1] = cmd.toByte()
        for (i in datos.indices) out[i + 2] = (datos[i] and 0xFF).toByte()
        out[out.size - 2] = chk.toByte()
        out[out.size - 1] = 0x03
        return out
    }

    private fun bajo(v: Int) = v and 0xFF
    private fun alto(v: Int) = (v shr 8) and 0xFF

    /** Pide el número único del equipo (se manda al conectar) */
    val pedirUuid = byteArrayOf(0x02, 0x50, 0x02, 0x00, 0x03)

    fun pedirEstado() = paquete(0x51)
    fun encender() = paquete(0x53, intArrayOf(0x04))
    fun apagar() = paquete(0x53, intArrayOf(0x03))

    /** Pone la hora del teléfono en la lonchera */
    fun sincronizarHora(c: Calendar, fahrenheit: Boolean): ByteArray {
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val s = c.get(Calendar.SECOND)
        return paquete(0x40, intArrayOf(0x01, bajo(m), alto(m), s, if (fahrenheit) 1 else 0, 0, 0))
    }

    /**
     * true si la lonchera está en °F (solo cambia cómo se ve en la pantalla de la lonchera).
     * Comprobado con el diagnóstico: la temperatura del trabajo SIEMPRE va en °C (75..100).
     * Si se manda en °F (por ejemplo 212) la lonchera contesta 00 y no acepta el trabajo.
     */
    @Volatile var fahrenheit = false

    fun aUnidad(tempC: Int) = tempC.coerceIn(0, TEMP_MAX_C)

    /** Programa un trabajo: modo, temperatura (en °C; se convierte sola), duración y hora de comida (minutos del día) */
    fun trabajo(modo: Int, tempC: Int, duracionMin: Int, horaComidaMin: Int): ByteArray =
        paquete(0x40, intArrayOf(0x00, modo, aUnidad(tempC) and 0xFF, bajo(duracionMin), alto(duracionMin), bajo(horaComidaMin), alto(horaComidaMin)))

    fun mantenerCaliente() = trabajo(MODO_MANTENER, MANTENER_TEMP_C, MANTENER_MIN, 0)
    fun calentar(min: Int, tempC: Int) = trabajo(MODO_CALENTAR, tempC, min.coerceIn(MIN_CALENTAR, MAX_CALENTAR), 0)
    fun programado(min: Int, tempC: Int, horaComidaMin: Int) =
        trabajo(MODO_PROGRAMADO, tempC, min.coerceIn(MIN_CALENTAR, MAX_CALENTAR), horaComidaMin)
    fun parar() = trabajo(MODO_PARAR, 0, 0, 0)

    enum class Estado { LISTO, MANTENER, CALENTANDO, PROGRAMADO, PAUSA, FALLA, APAGADA, DESCONOCIDO }

    data class Status(
        val estado: Estado,
        val codigo: Int,
        val minutosRestantes: Int,
        val temperatura: Int,
        val horaComidaMin: Int,
        val bateria: Int,          // ya en porciento 0..100
        val cargando: Boolean,
        val banderas: Int,
        val minutosProgramados: Int,
        val bateriaCruda: Int = bateria
    ) {
        val bloqueada get() = banderas and 0x01 != 0
        val enFahrenheit get() = banderas and 0x02 != 0
        /** Temperatura siempre en °C (la lonchera la manda en °F si está en modo °F) */
        val temperaturaC get() = if (enFahrenheit) Math.round((temperatura - 32) * 5f / 9f) else temperatura
    }

    /** La lonchera manda 1..4 rayitas (cada una 25%) o un porciento directo */
    fun bateriaPorciento(v: Int) = if (v in 1..4) v * 25 else v.coerceIn(0, 100)

    /** Igual que la app original: 0 lista, 1 mantener, 2 calentando, 3 programada, 5 falla, 6 apagada, 10 pausa */
    fun estadoDe(c: Int) = when (c) {
        0, 4 -> Estado.LISTO
        1 -> Estado.MANTENER
        2 -> Estado.CALENTANDO
        3 -> Estado.PROGRAMADO
        5 -> Estado.FALLA
        6 -> Estado.APAGADA
        10 -> Estado.PAUSA
        else -> Estado.LISTO
    }

    /** Respuesta corta a un comando 0x40: 02 40 00 RR CHK 03 -> RR 01 = aceptado, 00 = rechazado */
    fun respuesta40(b: ByteArray): Boolean? {
        if (b.size != 6 || b[0] != 0x02.toByte() || b[1] != 0x40.toByte() || b[5] != 0x03.toByte()) return null
        return b[3].toInt() != 0
    }

    /** Lee la respuesta de estado de la lonchera (15 bytes) */
    fun leer(b: ByteArray): Status? {
        if (b.size < 4) return null
        val u = IntArray(b.size) { b[it].toInt() and 0xFF }
        if (u[0] != 0x02 || u[u.size - 1] != 0x03) return null
        if (u.size == 15) {
            return Status(
                estado = estadoDe(u[2]),
                codigo = u[2],
                minutosRestantes = u[3] or (u[4] shl 8),
                temperatura = u[5],
                horaComidaMin = u[6] or (u[7] shl 8),
                bateria = bateriaPorciento(u[8]),
                bateriaCruda = u[8],
                cargando = u[9] != 0,
                banderas = u[10],
                // comprobado con la lonchera real: "1E 00" = 30 minutos (byte bajo primero)
                minutosProgramados = u[11] or (u[12] shl 8)
            )
        }
        return null
    }

    fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
