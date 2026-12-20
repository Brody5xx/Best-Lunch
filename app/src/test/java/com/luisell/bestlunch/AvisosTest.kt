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
        assertEquals(listOf(comida - Avisos.VENTANA_MIN * 60_000L, comida), tiempos)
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
}
