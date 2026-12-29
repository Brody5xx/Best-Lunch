package com.luisell.bestlunch

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AvisosTest {
    private val c: android.app.Application = ApplicationProvider.getApplicationContext()

    @Test fun planLargoSeMandaCuatroHorasYMediaAntes() {
        val comida = System.currentTimeMillis() + 9 * 3600_000L
        Avisos.guardarPlan(c, Avisos.Plan(comida, 30, 90))
        val am = shadowOf(c.getSystemService(AlarmManager::class.java))
        val proxima = am.peekNextScheduledAlarm()
        assertNotNull(proxima)
        val tiempos = am.scheduledAlarms.map { it.triggerAtTime }.sorted()
        assertEquals(listOf(comida - Avisos.VENTANA_MIN * 60_000L - 60_000L, comida - Avisos.VENTANA_MIN * 60_000L, comida - 5 * 60_000L, comida), tiempos)
        Avisos.borrarPlan(c)
        assertNull(Avisos.plan(c))
    }

    @Test fun notificaComidaListaUnaSolaVez() {
        shadowOf(c).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Avisos.esperarComida(c, System.currentTimeMillis() + 1000)
        Receptor().onReceive(c, Intent("com.luisell.bestlunch.lista"))
        Avisos.avisarComidaLista(c)
        val nm = shadowOf(c.getSystemService(NotificationManager::class.java))
        assertEquals(1, nm.allNotifications.size)
    }

    @Test fun horarioFijoBuscaElProximoDia() {
        val todos = 0b1111111
        val ahora = java.util.Calendar.getInstance()
        // una hora que ya pasó hoy -> debe quedar para mañana
        val pasada = ((ahora.get(java.util.Calendar.HOUR_OF_DAY) + 23) % 24) * 60
        Avisos.guardarDiario(c, Avisos.Diario(true, pasada, todos, 30, 90))
        val p = Avisos.plan(c)!!
        assertEquals(true, p.comidaMs > System.currentTimeMillis())
        assertEquals(true, p.comidaMs - System.currentTimeMillis() <= 24 * 3600_000L)
        assertEquals(true, Avisos.esDelDiario(c))
        // si se cancela esa comida, salta a la siguiente
        Avisos.saltarDiario(c, p.comidaMs)
        Avisos.borrarPlan(c); Avisos.olvidarComida(c)
        val p2 = Avisos.siguienteDiario(c)!!
        assertEquals(true, p2 > p.comidaMs)
        Avisos.guardarDiario(c, Avisos.Diario(false, pasada, todos, 30, 90))
    }

    @Test fun avisoCincoMinutosAntes() {
        val lista = System.currentTimeMillis() + 30 * 60_000L
        Avisos.iniciarTrabajo(c, Protocolo.MODO_CALENTAR, 30, lista)
        val am = shadowOf(c.getSystemService(AlarmManager::class.java))
        val tiempos = am.scheduledAlarms.map { it.triggerAtTime }
        assertEquals(true, tiempos.contains(lista - 5 * 60_000L))
        Avisos.olvidarComida(c)
    }
}
