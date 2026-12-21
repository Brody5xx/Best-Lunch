package com.luisell.bestlunch

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtocoloTest {
    private fun h(b: ByteArray) = Protocolo.hex(b)

    @Test fun temperaturaSiempreEnCelsius() {
        Protocolo.fahrenheit = true
        try {
            // aunque la lonchera esté en °F, se manda en °C
            assertEquals("02 40 00 02 3C 1E 00 00 00 C6 03", h(Protocolo.calentar(30, 60)))
            assertEquals("02 40 00 01 3C 78 00 00 00 AF 03", h(Protocolo.mantenerCaliente()))
        } finally { Protocolo.fahrenheit = false }
    }

    @Test fun estadoRealDeLaLonchera() {
        // copiado del diagnóstico: lista, 71 °F, comida 14:54, batería 4 rayitas, °F + bloqueada, 30 min
        val b = "02 51 00 18 00 47 7E 03 04 00 03 1E 00 0C 03".split(" ").map { it.toInt(16).toByte() }.toByteArray()
        val s = Protocolo.leer(b)!!
        assertEquals(Protocolo.Estado.LISTO, s.estado)
        assertEquals(14 * 60 + 54, s.horaComidaMin)
        assertEquals(100, s.bateria)
        assertEquals(true, s.enFahrenheit)
        assertEquals(true, s.bloqueada)
        assertEquals(30, s.minutosProgramados)
        assertEquals(22, s.temperaturaC)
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
        val b = byteArrayOf(0x02, 0x51, 0x02, 0x0F, 0x00, 0x50, 0xEE.toByte(), 0x02, 0x55, 0x01, 0x00, 0x1E, 0x00, 0x00, 0x03)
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

    @Test fun reglaDeLaLonchera() {
        val ahora = 1_000_000_000L
        val m = 60_000L
        // a las 3:23: 4:25 (62 min) si, 4:20 (57 min) no; comida a 50 min no
        assertEquals(true, Avisos.laGuarda(ahora + 62 * m, 30, ahora))
        assertEquals(false, Avisos.laGuarda(ahora + 57 * m, 30, ahora))
        assertEquals(false, Avisos.laGuarda(ahora + 50 * m, 30, ahora))
        assertEquals(true, Avisos.laGuarda(ahora + 120 * m, 30, ahora))
    }
}
