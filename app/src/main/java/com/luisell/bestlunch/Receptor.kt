package com.luisell.bestlunch

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Calendar

/** Una sola conexión con la lonchera para toda la app (pantalla y fondo) */
object Compartido {
    @Volatile private var instancia: Lonchera? = null
    @Volatile var enPrueba = false

    @Synchronized
    fun lonchera(c: Context): Lonchera = instancia ?: Lonchera(c.applicationContext).also {
        it.fahrenheit = c.getSharedPreferences("best_lunch", Context.MODE_PRIVATE).getBoolean("fahrenheit", false)
        instancia = it
    }
}

/** Recibe las alarmas y el reinicio del teléfono */
class Receptor : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Registro.anotar(c, "Alarma recibida: ${i.action?.substringAfterLast('.')}")
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED, "android.intent.action.MY_PACKAGE_REPLACED" -> { Avisos.reponer(c); Vigilante.iniciar(c) }
            "com.luisell.bestlunch.${Avisos.TIPO_LISTA}" -> {
                Avisos.avisarComidaLista(c)
                // 2 horas después deja lista la próxima comida del horario fijo
                Avisos.programar(c, "siguiente", System.currentTimeMillis() + 2 * 3600_000L)
            }
            "com.luisell.bestlunch.siguiente" -> Avisos.siguienteDiario(c)
            "com.luisell.bestlunch.${Avisos.TIPO_CASI}" -> Avisos.avisarCasiLista(c)
            // la conexión automática se encarga de mandarlo en cuanto la lonchera esté cerca
            "com.luisell.bestlunch.${Avisos.TIPO_ENVIAR}" -> Vigilante.iniciar(c)
            "com.luisell.bestlunch.${Avisos.TIPO_PRENDER}" -> Vigilante.iniciar(c)
        }
    }
}
