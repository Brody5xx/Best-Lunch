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

/** La conexión que tenga abierta la pantalla (para no abrir dos a la vez) */
object Compartido {
    var lonchera: Lonchera? = null
}

/** Recibe las alarmas y el reinicio del teléfono */
class Receptor : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Registro.anotar(c, "Alarma recibida: ${i.action?.substringAfterLast('.')}")
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED, "android.intent.action.MY_PACKAGE_REPLACED" -> Avisos.reponer(c)
            "com.luisell.bestlunch.${Avisos.TIPO_LISTA}" -> {
                Avisos.avisarComidaLista(c)
                // 2 horas después deja lista la próxima comida del horario fijo
                Avisos.programar(c, "siguiente", System.currentTimeMillis() + 2 * 3600_000L)
            }
            "com.luisell.bestlunch.siguiente" -> Avisos.siguienteDiario(c)
            "com.luisell.bestlunch.${Avisos.TIPO_CASI}" -> Avisos.avisarCasiLista(c)
            "com.luisell.bestlunch.${Avisos.TIPO_ENVIAR}" -> {
                val s = Intent(c, ServicioEnvio::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s) else c.startService(s)
                } catch (e: Exception) {
                    Registro.anotar(c, "No se pudo iniciar el servicio: ${e.javaClass.simpleName}")
                    Avisos.notificar(c, Avisos.ID_FALLO, L.t("Abre Best-Lunch", "Open Best-Lunch"),
                        L.t("Toca aquí para mandar el minutero a la lonchera.", "Tap here to send the timer to the lunch box."))
                }
            }
        }
    }
}

/** Se conecta un momento a la lonchera para mandarle el minutero guardado */
class ServicioEnvio : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var propia: Lonchera? = null
    private var terminado = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Registro.anotar(this, "[fondo] Servicio iniciado")
        Avisos.crearCanales(this)
        val n = Notification.Builder(this, Avisos.CANAL_TRABAJO)
            .setSmallIcon(R.drawable.ic_noti)
            .setContentTitle(L.t("Programando la lonchera", "Setting up the lunch box"))
            .setContentText(L.t("Mandando el minutero...", "Sending the timer..."))
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(Avisos.ID_TRABAJO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(Avisos.ID_TRABAJO, n)
        } catch (e: Exception) {
            Registro.anotar(this, "[fondo] No se pudo poner en primer plano: ${e.javaClass.simpleName} ${e.message}")
            fallo(); return START_NOT_STICKY
        }
        enviar()
        main.postDelayed({ if (!terminado) fallo() }, 60_000)
        return START_NOT_STICKY
    }

    private fun comando(plan: Avisos.Plan): ByteArray {
        val c = Calendar.getInstance().apply { timeInMillis = plan.comidaMs }
        val comida = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return if (plan.encender) Protocolo.calentar(plan.minutos, plan.tempC)
        else Protocolo.programado(plan.minutos, plan.tempC, comida)
    }

    private fun enviar() {
        val plan = Avisos.plan(this)
        if (plan == null) { Registro.anotar(this, "[fondo] No hay plan guardado"); terminar(); return }
        Registro.anotar(this, "[fondo] Plan: " + (if (plan.encender) "Calentar" else "Minutero") + " ${plan.minutos} min, comida ${Avisos.horaTexto(this, plan.comidaMs)}")
        val fahrenheit = getSharedPreferences("best_lunch", MODE_PRIVATE).getBoolean("fahrenheit", false)

        // si la pantalla ya está conectada, se usa esa conexión
        val abierta = Compartido.lonchera
        if (abierta != null && abierta.conexion == Lonchera.Conexion.CONECTADO) {
            abierta.sincronizarHora()
            abierta.enviar(comando(plan))
            Registro.anotar(this, "[fondo] Mandado por la conexión abierta")
            listo()
            return
        }

        val dir = getSharedPreferences("best_lunch", MODE_PRIVATE).getString("direccion", null)
        if (dir == null) { fallo(); return }
        val l = Lonchera(applicationContext)
        l.fahrenheit = fahrenheit
        l.alRegistro = { Registro.anotar(this, "[fondo] $it") }
        propia = l
        l.alCambiarConexion = { estado ->
            if (estado == Lonchera.Conexion.CONECTADO && !terminado) {
                l.enviar(comando(plan))
                main.postDelayed({ listo() }, 2500)
            }
        }
        l.conectar(dir)
    }

    private fun listo() {
        terminado = true
        val plan = Avisos.plan(this)
        Registro.anotar(this, "[fondo] Listo")
        if (plan?.encender == true) Avisos.avisarPrendida(this, plan.minutos)
        Avisos.borrarPlan(this)
        if (plan != null) {
            if (plan.encender) Avisos.iniciarTrabajo(this, Protocolo.MODO_CALENTAR, plan.minutos, System.currentTimeMillis() + plan.minutos * 60_000L)
            else Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, plan.minutos, plan.comidaMs)
        }
        terminar()
    }

    private fun fallo() {
        if (terminado) return
        terminado = true
        Registro.anotar(this, "[fondo] FALLÓ: no se pudo conectar con la lonchera")
        val plan = Avisos.plan(this)
        // reintentar en 5 minutos mientras todavía dé tiempo de calentar
        val reintento = if (plan?.encender == true) 2 * 60_000L else 5 * 60_000L
        val limite = if (plan?.encender == true) plan.comidaMs - 5 * 60_000L else (plan?.let { it.comidaMs - it.minutos * 60_000L } ?: 0L)
        if (plan != null && System.currentTimeMillis() + reintento < limite) {
            Avisos.programar(this, Avisos.TIPO_ENVIAR, System.currentTimeMillis() + reintento)
        } else {
            Avisos.notificar(this, Avisos.ID_FALLO, L.t("No se pudo programar la lonchera", "Couldn't set up the lunch box"),
                L.t("Abre Best-Lunch cerca de la lonchera para mandar el minutero.", "Open Best-Lunch near the lunch box to send the timer."))
        }
        terminar()
    }

    private fun terminar() {
        propia?.cerrar()
        propia = null
        main.removeCallbacksAndMessages(null)
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }
}
