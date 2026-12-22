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
        val p = Avisos.plan(this)
        val comida = p?.let { Avisos.horaTexto(this, it.comidaMs) } ?: ""
        val n = Notification.Builder(this, Avisos.CANAL_TRABAJO)
            .setSmallIcon(R.drawable.ic_noti)
            .setContentTitle(L.t("Esperando la lonchera", "Waiting for the lunch box"))
            .setContentText(L.t("Para la comida de las $comida. Acerca el teléfono a la lonchera.", "For the $comida meal. Bring the phone near the lunch box."))
            .setStyle(Notification.BigTextStyle().bigText(
                L.t("Para la comida de las $comida. En cuanto el teléfono esté cerca de la lonchera se la programo sola.",
                    "For the $comida meal. As soon as the phone is near the lunch box I'll set it up.")))
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(Avisos.ID_TRABAJO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(Avisos.ID_TRABAJO, n)
        } catch (e: Exception) {
            Registro.anotar(this, "[fondo] No se pudo poner en primer plano: ${e.javaClass.simpleName} ${e.message}")
            fallo(); return START_NOT_STICKY
        }
        enviar()
        // espera a la lonchera hasta el último momento en que todavía sirve
        val espera = ((p?.limiteMs ?: 0L) - System.currentTimeMillis()).coerceAtLeast(60_000L)
        Registro.anotar(this, "[fondo] Esperando a la lonchera hasta las " + Avisos.horaTexto(this, System.currentTimeMillis() + espera))
        main.postDelayed({ if (!terminado) fallo() }, espera)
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
        l.alResponder = { modo, ok -> if (modo >= 0 && !ok) { rechazado = true; Registro.anotar(this, "[fondo] La lonchera rechazó el modo $modo") } }
        l.alCambiarConexion = { estado ->
            if (estado == Lonchera.Conexion.CONECTADO && !terminado) {
                // si mientras tanto la app abierta ya lo mandó, no hace falta repetir
                val vigente = Avisos.plan(this)
                if (vigente == null) { terminado = true; Registro.anotar(this, "[fondo] Ya estaba programada"); terminar() } else {
                Registro.anotar(this, "[fondo] Lonchera encontrada, mandando")
                l.enviar(comando(vigente))
                // comprobar que de verdad lo guardó
                main.postDelayed({ l.enviar(Protocolo.pedirEstado()) }, 3500)
                main.postDelayed({
                    val st = l.ultimoEstado
                    val ok = st != null && (st.estado == Protocolo.Estado.PROGRAMADO || st.estado == Protocolo.Estado.CALENTANDO)
                    Registro.anotar(this, "[fondo] Comprobación: lonchera en ${st?.estado}" + if (ok) " (bien)" else " (NO lo tiene)")
                    if (!ok && !rechazado && intentosEnvio < 3) {
                        intentosEnvio++
                        Registro.anotar(this, "[fondo] Reintento $intentosEnvio")
                        l.enviar(comando(vigente))
                        main.postDelayed({ l.enviar(Protocolo.pedirEstado()) }, 3500)
                        main.postDelayed({ listo() }, 6000)
                    } else listo()
                }, 6000)
                }
            }
        }
        l.conectar(dir, esperarCerca = true)
    }

    private var rechazado = false
    private var intentosEnvio = 0

    private fun listo() {
        terminado = true
        val plan = Avisos.plan(this)
        if (rechazado && plan != null && !plan.encender && System.currentTimeMillis() < plan.comidaMs - plan.minutos * 60_000L - 60_000L) {
            // la lonchera no aceptó su minutero: la app la prende sola a la hora de empezar
            Avisos.guardarPlan(this, Avisos.Plan(plan.comidaMs, plan.minutos, plan.tempC, encender = true))
            Registro.anotar(this, "[fondo] Plan B: la app la prende a las " + Avisos.horaTexto(this, plan.comidaMs - plan.minutos * 60_000L))
            terminar()
            return
        }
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
        Registro.anotar(this, "[fondo] No encontré la lonchera a tiempo")
        val plan = Avisos.plan(this)
        val ahora = System.currentTimeMillis()
        if (plan != null && !plan.encender && ahora < plan.comidaMs - plan.minutos * 60_000L - 60_000L) {
            // plan B: a la hora de empezar, la app intenta prenderla con "Calentar"
            Avisos.guardarPlan(this, Avisos.Plan(plan.comidaMs, plan.minutos, plan.tempC, encender = true))
            val inicio = Avisos.horaTexto(this, plan.comidaMs - plan.minutos * 60_000L)
            Avisos.notificar(this, Avisos.ID_FALLO, L.t("No pude programar la lonchera", "Couldn't set up the lunch box"),
                L.t("El teléfono no estuvo cerca. Si está cerca a las $inicio, la app la prende sola. Si no, prográmala desde la lonchera.",
                    "The phone wasn't nearby. If it's near at $inicio, the app will turn it on. Otherwise set it on the lunch box."))
        } else {
            Avisos.notificar(this, Avisos.ID_FALLO, L.t("No se pudo calentar la comida", "Couldn't heat your meal"),
                L.t("El teléfono no estuvo cerca de la lonchera a tiempo.", "The phone wasn't near the lunch box in time."))
            Avisos.borrarPlan(this)
            Avisos.olvidarComida(this)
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
