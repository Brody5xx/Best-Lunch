package com.luisell.bestlunch

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Calendar

/**
 * Lo que hay que hacer con la lonchera, esté la app abierta o cerrada.
 * Lo usa el Vigilante (en el fondo); así nunca se manda nada dos veces.
 */
object Tareas {
    private fun prefs(c: Context) = c.getSharedPreferences("best_lunch", Context.MODE_PRIVATE)
    private fun horaMs(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    private var estadoAntes: Protocolo.Estado? = null
    private var ultimoReenvio = 0L

    /** Al conectarse: mandar lo que esté pendiente */
    fun alConectar(c: Context, l: Lonchera) {
        Registro.anotar(c, "[fondo] Conectada con la lonchera")
        planSiToca(c, l)
    }

    /** Un plan guardado que ya toca mandar */
    fun planSiToca(c: Context, l: Lonchera) {
        if (l.conexion != Lonchera.Conexion.CONECTADO) return
        val p = Avisos.plan(c) ?: return
        val ahora = System.currentTimeMillis()
        // 1 minuto antes: se presiona encender para despertarla del standby
        if (ahora < p.envioMs) {
            if (p.envioMs - ahora <= 75_000L && prendidoPara != p.envioMs) {
                prendidoPara = p.envioMs
                Registro.anotar(c, "[fondo] 1 minuto antes del horario: presiono encender")
                l.enviar(Protocolo.encender())
                l.enviar(Protocolo.pedirEstado())
            }
            return
        }
        if (p.encender) {
            if (ahora > p.comidaMs - 3 * 60_000L) { Avisos.borrarPlan(c); return }
            l.enviarEncendida(Protocolo.calentar(p.minutos, p.tempC))
            Avisos.borrarPlan(c)
            Avisos.iniciarTrabajo(c, Protocolo.MODO_CALENTAR, p.minutos, ahora + p.minutos * 60_000L)
            Avisos.avisarPrendida(c, p.minutos)
            Registro.anotar(c, "[fondo] La app prendió la lonchera (Calentar ${p.minutos} min)")
            return
        }
        if (ahora > p.comidaMs - p.minutos * 60_000L) { Avisos.borrarPlan(c); return }
        l.enviarEncendida(Protocolo.programado(p.minutos, p.tempC, horaMs(p.comidaMs)))
        Avisos.borrarPlan(c)
        Avisos.iniciarTrabajo(c, Protocolo.MODO_PROGRAMADO, p.minutos, p.comidaMs)
        Registro.anotar(c, "[fondo] Minutero mandado: comida ${Avisos.horaTexto(c, p.comidaMs)}, ${p.minutos} min")
    }

    /** Cada estado que manda la lonchera */
    private var ultimoEncendido = 0L
    private var prendidoPara = 0L
    private var ultimoReintento = 0L

    fun alEstado(c: Context, l: Lonchera, s: Protocolo.Status) {
        guardarFoto(c, s)
        if (s.estado == Protocolo.Estado.APAGADA) prenderSiHaceFalta(c, l)
        val antes = estadoAntes
        estadoAntes = s.estado
        if ((antes == Protocolo.Estado.CALENTANDO || antes == Protocolo.Estado.PROGRAMADO) &&
            (s.estado == Protocolo.Estado.MANTENER || s.estado == Protocolo.Estado.LISTO)) Avisos.avisarComidaLista(c)
        sincronizar(c, l, s)
        planSiToca(c, l)
    }

    /**
     * Si la lonchera está apagada y hay algo que hacer pronto (mandar el horario en 1 minuto o menos,
     * o una comida programada que todavía no está lista), la app la prende sola.
     */
    fun prenderSiHaceFalta(c: Context, l: Lonchera) {
        if (Compartido.enPrueba || l.conexion != Lonchera.Conexion.CONECTADO) return
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoEncendido < 30_000L) return
        val p = Avisos.plan(c)
        val tr = Avisos.trabajo(c)
        val planPronto = p != null && p.envioMs - ahora <= 60_000L
        val comidaPendiente = tr != null && tr.listaMs > ahora && p == null
        if (planPronto || comidaPendiente) {
            ultimoEncendido = ahora
            Registro.anotar(c, "[fondo] La lonchera está apagada" + (if (planPronto) " y en 1 minuto toca el horario" else " y hay una comida pendiente") + ": la prendo")
            l.enviar(Protocolo.encender())
            l.enviar(Protocolo.pedirEstado())
        }
    }

    /** La lonchera rechazó un comando de trabajo */
    fun alResponder(c: Context, modo: Int, ok: Boolean) {
        if (ok || Compartido.enPrueba || modo != Protocolo.MODO_PROGRAMADO) return
        val tr = Avisos.trabajo(c) ?: return
        val ahora = System.currentTimeMillis()
        // primer rechazo: puede que estuviera en standby; se presiona encender y se manda otra vez
        if (ahora - ultimoReintento > 120_000L && Avisos.laGuarda(tr.listaMs, tr.minutos, ahora)) {
            ultimoReintento = ahora
            Registro.anotar(c, "[fondo] Rechazado: presiono encender y lo mando otra vez")
            val l = Compartido.lonchera(c)
            l.main.postDelayed({ l.enviarEncendida(Protocolo.programado(tr.minutos, temperatura(c), horaMs(tr.listaMs))) }, 1500)
            return
        }
        if (tr.listaMs - ahora > (tr.minutos + 3) * 60_000L && Avisos.plan(c) == null) {
            val temp = temperatura(c)
            Avisos.guardarPlan(c, Avisos.Plan(tr.listaMs, tr.minutos, temp, encender = true))
            Registro.anotar(c, "[fondo] Rechazado: plan B, la app la prende a las " + Avisos.horaTexto(c, tr.inicioCalorMs))
        }
    }

    private fun temperatura(c: Context) =
        if (Avisos.esDelDiario(c)) Avisos.diario(c).tempC else prefs(c).getInt("temp", Protocolo.TEMP_DEFECTO_C)

    /** Lo que dice la lonchera corrige lo que la app cree (y arregla el Minutero si se perdió) */
    fun sincronizar(c: Context, l: Lonchera, s: Protocolo.Status) {
        val p = prefs(c)
        val ahora = System.currentTimeMillis()
        val tr = Avisos.trabajo(c)
        val recien = ahora - p.getLong("trabajo_guardado", 0L) < 15_000L
        when (s.estado) {
            Protocolo.Estado.CALENTANDO -> if (s.minutosRestantes > 0) {
                val lista = ahora + s.minutosRestantes * 60_000L
                val total = if (s.minutosProgramados > 0) s.minutosProgramados else s.minutosRestantes
                if (tr == null) Avisos.iniciarTrabajo(c, Protocolo.MODO_CALENTAR, total, lista)
                else if (kotlin.math.abs(tr.listaMs - lista) > 90_000L && !recien) Avisos.esperarComida(c, lista)
            }
            Protocolo.Estado.PROGRAMADO -> if (s.horaComidaMin > 0 && !recien) {
                val cal = Calendar.getInstance()
                val ahoraMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val faltan = (s.horaComidaMin - ahoraMin + 1440) % 1440
                val lista = ahora - (cal.get(Calendar.SECOND) * 1000L + cal.get(Calendar.MILLISECOND)) + faltan * 60_000L
                val min = if (s.minutosProgramados > 0) s.minutosProgramados else (tr?.minutos ?: 30)
                if (tr == null || kotlin.math.abs(tr.listaMs - lista) >= 60_000L || tr.minutos != min) {
                    Registro.anotar(c, "Hora de la lonchera: ${Avisos.horaTexto(c, lista)}, $min min")
                    Avisos.iniciarTrabajo(c, Protocolo.MODO_PROGRAMADO, min, lista)
                }
            }
            Protocolo.Estado.LISTO -> {
                if (tr != null && !recien && Avisos.plan(c) == null && ahora in tr.inicioCalorMs..(tr.listaMs - 120_000L)) {
                    Avisos.olvidarComida(c)
                } else if (tr != null && tr.modo == Protocolo.MODO_PROGRAMADO && Avisos.plan(c) == null && !recien &&
                    ahora < tr.inicioCalorMs - 60_000L && ahora - ultimoReenvio > 60_000L && !Compartido.enPrueba) {
                    ultimoReenvio = ahora
                    val temp = temperatura(c)
                    if (Avisos.laGuarda(tr.listaMs, tr.minutos, ahora) && tr.listaMs - ahora <= Protocolo.MAX_PROGRAMADO_MIN * 60_000L) {
                        Registro.anotar(c, "La lonchera no tiene el Minutero de las ${Avisos.horaTexto(c, tr.listaMs)}: se lo vuelvo a mandar")
                        l.enviarEncendida(Protocolo.programado(tr.minutos, temp, horaMs(tr.listaMs)))
                        p.edit().putLong("trabajo_guardado", ahora).apply()
                    } else if (!Avisos.laGuarda(tr.listaMs, tr.minutos, ahora)) {
                        Registro.anotar(c, "Minutero perdido y ya muy cerca: plan B")
                        Avisos.guardarPlan(c, Avisos.Plan(tr.listaMs, tr.minutos, temp, encender = true))
                    }
                }
            }
            else -> {}
        }
    }

    /** Última foto de la pantalla de la lonchera */
    fun guardarFoto(c: Context, st: Protocolo.Status) {
        val v = listOf(st.codigo, st.minutosRestantes, st.temperatura, st.horaComidaMin, st.bateria, if (st.cargando) 1 else 0,
            st.banderas, st.minutosProgramados, st.bateriaCruda).joinToString(",")
        prefs(c).edit().putString("foto_pantalla", v).putLong("foto_cuando", System.currentTimeMillis()).apply()
    }

    /** Cada minuto: si el teléfono no encontró la lonchera a tiempo, plan B o aviso */
    fun revisarTiempo(c: Context, l: Lonchera) {
        val p = Avisos.plan(c) ?: return
        val ahora = System.currentTimeMillis()
        if (l.conexion == Lonchera.Conexion.CONECTADO) {
            if (l.ultimoEstado?.estado == Protocolo.Estado.APAGADA) prenderSiHaceFalta(c, l)
            planSiToca(c, l)
            return
        }
        if (!p.encender && ahora > p.limiteMs) {
            if (ahora < p.comidaMs - p.minutos * 60_000L - 60_000L) {
                Avisos.guardarPlan(c, Avisos.Plan(p.comidaMs, p.minutos, p.tempC, encender = true))
                val inicio = Avisos.horaTexto(c, p.comidaMs - p.minutos * 60_000L)
                Registro.anotar(c, "[fondo] No encontré la lonchera para su Minutero: plan B a las $inicio")
                Avisos.notificar(c, Avisos.ID_FALLO, L.t("No pude programar la lonchera", "Couldn't set up the lunch box"),
                    L.t("El teléfono no estuvo cerca. Si está cerca a las $inicio, la app la prende sola.",
                        "The phone wasn't nearby. If it's near at $inicio, the app will turn it on."))
            }
        } else if (p.encender && ahora > p.comidaMs - 5 * 60_000L) {
            Registro.anotar(c, "[fondo] No encontré la lonchera para prenderla")
            Avisos.notificar(c, Avisos.ID_FALLO, L.t("No se pudo calentar la comida", "Couldn't heat your meal"),
                L.t("El teléfono no estuvo cerca de la lonchera a tiempo.", "The phone wasn't near the lunch box in time."))
            Avisos.borrarPlan(c)
            Avisos.olvidarComida(c)
        }
    }
}

/**
 * Servicio que vive aunque la app esté cerrada: se conecta solo cada vez que el teléfono
 * está cerca de la lonchera y hace las Tareas. Android exige mostrar una notificación fija.
 */
class Vigilante : Service() {

    companion object {
        const val ID = 7
        fun iniciar(c: Context) {
            val dir = c.getSharedPreferences("best_lunch", Context.MODE_PRIVATE).getString("direccion", null) ?: return
            if (c.getSharedPreferences("best_lunch", Context.MODE_PRIVATE).getBoolean("auto_pausado", false)) return
            if (dir.isEmpty()) return
            try {
                val i = Intent(c, Vigilante::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) {
                Registro.anotar(c, "No se pudo iniciar la conexión automática: ${e.javaClass.simpleName}")
            }
        }
        fun parar(c: Context) { c.stopService(Intent(c, Vigilante::class.java)) }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var l: Lonchera

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notificacion(texto: String): Notification {
        Avisos.crearCanales(this)
        val abrir = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, Avisos.CANAL_TRABAJO)
            .setSmallIcon(R.drawable.ic_noti)
            .setContentTitle(L.t("Pendiente de tu lonchera", "Watching your lunch box"))
            .setContentText(texto)
            .setOngoing(true)
            .setContentIntent(abrir)
            .build()
    }

    private fun actualizar(texto: String) {
        try { getSystemService(NotificationManager::class.java).notify(ID, notificacion(texto)) } catch (_: Exception) {}
    }

    override fun onCreate() {
        super.onCreate()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notificacion(L.t("Buscando la lonchera...", "Looking for the lunch box...")), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(ID, notificacion(L.t("Buscando la lonchera...", "Looking for the lunch box...")))
        } catch (e: Exception) {
            Registro.anotar(this, "[fondo] No se pudo poner en primer plano: ${e.javaClass.simpleName}")
            stopSelf(); return
        }
        Registro.anotar(this, "[fondo] Conexión automática encendida")
        l = Compartido.lonchera(this)
        l.fondoConexion = { estado ->
            when (estado) {
                Lonchera.Conexion.CONECTADO -> { actualizar(L.t("Conectada", "Connected")); Tareas.alConectar(this, l) }
                Lonchera.Conexion.DESCONECTADO -> actualizar(L.t("Esperando a que estés cerca de la lonchera", "Waiting until you're near the lunch box"))
                else -> {}
            }
        }
        l.fondoEstado = { st ->
            Tareas.alEstado(this, l, st)
            val bat = if (st.bateria in 1..100) " · " + L.t("batería ", "battery ") + "${st.bateria}%" else ""
            actualizar(L.t("Conectada", "Connected") + bat)
        }
        l.fondoResponder = { modo, ok -> Tareas.alResponder(this, modo, ok) }
        main.post(revisar)
    }

    /** Cada minuto: reconectar si hace falta y revisar los tiempos */
    private val revisar = object : Runnable {
        override fun run() {
            val dir = getSharedPreferences("best_lunch", MODE_PRIVATE).getString("direccion", null)
            if (dir == null) { stopSelf(); return }
            if (l.conexion == Lonchera.Conexion.DESCONECTADO && l.bluetoothEncendido) l.conectar(dir, esperarCerca = true)
            Tareas.revisarTiempo(this@Vigilante, l)
            main.postDelayed(this, 20_000)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (::l.isInitialized) { main.removeCallbacks(revisar); main.post(revisar) }
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::l.isInitialized) {
            l.fondoConexion = null; l.fondoEstado = null; l.fondoResponder = null
            l.desconectar()
        }
        Registro.anotar(this, "[fondo] Conexión automática apagada")
        super.onDestroy()
    }
}
