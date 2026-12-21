package com.luisell.bestlunch

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtocoloTest {
    private fun h(b: ByteArray) = Protocolo.hex(b)

    @Test fun fahrenheit() {
        Protocolo.fahrenheit = true
        try {
            // 90 °C = 194 °F (0xC2); mantener caliente 60 °C = 140 °F (0x8C)
            assertEquals("02 40 00 02 C2 1E 00 00 00 78 03", h(Protocolo.calentar(30, 90)))
            assertEquals("02 40 00 01 8C 78 00 00 00 1F 03", h(Protocolo.mantenerCaliente()))
            assertEquals("02 40 00 00 00 00 00 00 00 1A 03", h(Protocolo.parar()))
        } finally { Protocolo.fahrenheit = false }
    }

    @Test fun comandos() {
        assertEquals("02 51 0B 03", h(Protocolo.pedirEstado()))
        assertEquals("02 53 04 0D 03", h(Protocolo.encender()))
        assertEquals("02 53 03 0C 03", h(Protocolo.apagar()))
        assertEquals("02 40 00 01 3C 78 00 00 00 AF 03", h(Protocolo.mantenerCaliente()))
        assertEquals("02 40 00 02 3C 1E 00 00 00 C6 03", h(Protocolo.calentar(30, 60)))
        assertEquals("02 40 00 03 3C 1E 00 EE 02 D7 03", h(Protocolo.programado(30, 60, 12 * 60 + 30)))
        assertEquals("02 40 00 00 00 00 00 00 00 1A 03", h(Protocolo.parar()))
    }

    @Test fun limites() {
        // nunca manda menos de 20 ni más de 50 minutos
        assertEquals(h(Protocolo.calentar(20, 90)), h(Protocolo.calentar(5, 90)))
        assertEquals(h(Protocolo.calentar(50, 90)), h(Protocolo.calentar(999, 90)))
    }

    @Test fun leerEstado() {
        val b = byteArrayOf(0x02, 0x51, 0x02, 0x0F, 0x00, 0x50, 0xEE.toByte(), 0x02, 0x55, 0x01, 0x00, 0x00, 0x1E, 0x00, 0x03)
        val s = Protocolo.leer(b)!!
        assertEquals(Protocolo.Estado.CALENTANDO, s.estado)
        assertEquals(15, s.minutosRestantes)
        assertEquals(80, s.temperatura)
        assertEquals(750, s.horaComidaMin)
        assertEquals(85, s.bateria)
        assertEquals(80, s.temperaturaC)
        assertEquals(true, s.cargando)
        assertEquals(30, s.minutosProgramados)
    }

    @Test fun bateria() {
        assertEquals(50, Protocolo.bateriaPorciento(2))
        assertEquals(100, Protocolo.bateriaPorciento(4))
        assertEquals(25, Protocolo.bateriaPorciento(1))
        assertEquals(0, Protocolo.bateriaPorciento(0))
        assertEquals(85, Protocolo.bateriaPorciento(85))
    }
}
