package com.luisell.bestlunch

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build

/**
 * Notificaciones y alarmas de la app.
 *  - "lista": avisa que la comida ya está caliente (funciona con la app cerrada)
 *  - "enviar": manda a la lonchera un minutero que estaba guardado (para horas de más de 5 horas)
 */
object Avisos {
    const val CANAL_LISTA = "comida_lista"
    const val CANAL_TRABAJO = "trabajo"
    const val ID_LISTA = 1
    const val ID_TRABAJO = 2
    const val ID_FALLO = 3
    const val ID_CUENTA = 4

    const val TIPO_LISTA = "lista"
    const val TIPO_ENVIAR = "enviar"
    const val TIPO_CASI = "casi"
    const val TIPO_PRENDER = "prender"
    const val ID_CASI = 5
    const val MINUTOS_ANTES = 5

    /** La lonchera solo acepta minuteros de hasta 5 horas; la app empieza a intentar 4 h 55 antes */
    const val VENTANA_MIN = 4 * 60 + 55

    private fun prefs(c: Context) = c.getSharedPreferences("best_lunch", Context.MODE_PRIVATE)

    fun crearCanales(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL_LISTA, L.t("Comida lista", "Meal ready"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = L.t("Avisa cuando la comida ya está caliente", "Tells you when your meal is hot")
            enableLights(true)
            lightColor = Color.parseColor("#FF6A25")
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 150, 300)
        })
        nm.createNotificationChannel(NotificationChannel(CANAL_TRABAJO, L.t("Conexión con la lonchera", "Lunch box connection"), NotificationManager.IMPORTANCE_LOW))
    }

    private fun abrirApp(c: Context) = PendingIntent.getActivity(c, 0,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun notificar(c: Context, id: Int, titulo: String, texto: String, canal: String = CANAL_LISTA) {
        crearCanales(c)
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val n = android.app.Notification.Builder(c, canal)
            .setSmallIcon(R.drawable.ic_noti)
            .setColor(Color.parseColor("#FF6A25"))
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(android.app.Notification.BigTextStyle().bigText(texto))
            .setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_REMINDER)
            .setContentIntent(abrirApp(c))
            .build()
        c.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun avisarPrendida(c: Context, minutos: Int) {
        notificar(c, ID_CASI + 1, L.t("La app prendió tu lonchera", "The app turned on your lunch box"),
            L.t("Calentando $minutos minutos.", "Heating for $minutos minutes."), CANAL_TRABAJO)
    }

    fun avisarComidaLista(c: Context) {
        val p = prefs(c)
        // no avisar dos veces por la misma comida
        val meta = p.getLong("lista_a_las", 0L)
        if (meta != 0L && p.getLong("avisado_para", -1L) == meta) return
        p.edit().putLong("avisado_para", meta).apply()
        c.getSystemService(NotificationManager::class.java).cancel(ID_CUENTA)
        c.getSystemService(NotificationManager::class.java).cancel(ID_CASI)
        notificar(c, ID_LISTA, L.t("Tu comida está lista", "Your meal is ready"),
            L.t("La lonchera terminó de calentar. ¡Buen provecho!", "The lunch box finished heating. Enjoy!"))
        cancelar(c, TIPO_LISTA)
    }

    // ---------- Alarmas ----------

    private fun intento(c: Context, tipo: String) = PendingIntent.getBroadcast(c, tipo.hashCode(),
        Intent(c, Receptor::class.java).setAction("com.luisell.bestlunch.$tipo"),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun puedeExacta(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun programar(c: Context, tipo: String, cuandoMs: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = intento(c, tipo)
        Registro.anotar(c, "Alarma '$tipo' puesta para las ${horaTexto(c, cuandoMs)}" + if (puedeExacta(c)) "" else " (NO exacta: Android puede atrasarla)")
        if (puedeExacta(c)) {
            // setAlarmClock es exacta y despierta al teléfono aunque esté en ahorro de batería
            am.setAlarmClock(AlarmManager.AlarmClockInfo(cuandoMs, abrirApp(c)), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuandoMs, pi)
        }
        prefs(c).edit().putLong("alarma_$tipo", cuandoMs).apply()
    }

    fun cancelar(c: Context, tipo: String) {
        c.getSystemService(AlarmManager::class.java).cancel(intento(c, tipo))
        prefs(c).edit().remove("alarma_$tipo").apply()
    }

    /** Después de reiniciar el teléfono las alarmas se borran: se vuelven a poner */
    fun reponer(c: Context) {
        val p = prefs(c)
        val ahora = System.currentTimeMillis()
        for (tipo in listOf(TIPO_LISTA, TIPO_ENVIAR, TIPO_CASI, TIPO_PRENDER)) {
            val t = p.getLong("alarma_$tipo", 0L)
            if (t > ahora) programar(c, tipo, t)
            else if (t != 0L && tipo == TIPO_ENVIAR) programar(c, tipo, ahora + 5000)
        }
        cuenta(c)
        siguienteDiario(c)
    }

    // ---------- Trabajo actual (la app lo recuerda aunque no esté conectada) ----------

    data class Trabajo(val modo: Int, val minutos: Int, val listaMs: Long) {
        val inicioCalorMs get() = listaMs - minutos * 60_000L
    }

    fun trabajo(c: Context): Trabajo? {
        val p = prefs(c)
        val t = p.getLong("lista_a_las", 0L)
        if (t == 0L) return null
        // se olvida solo 4 horas después de estar lista
        if (System.currentTimeMillis() > t + 4 * 3600_000L) { olvidarComida(c); return null }
        return Trabajo(p.getInt("trabajo_modo", Protocolo.MODO_CALENTAR), p.getInt("trabajo_min", 30), t)
    }

    /** Guarda el trabajo, pone la alarma de "lista" y la notificación con la cuenta regresiva */
    fun iniciarTrabajo(c: Context, modo: Int, minutos: Int, listaMs: Long) {
        prefs(c).edit()
            .putInt("trabajo_modo", modo)
            .putInt("trabajo_min", minutos)
            .putLong("lista_a_las", listaMs)
            .putLong("trabajo_guardado", System.currentTimeMillis())
            .apply()
        programar(c, TIPO_LISTA, listaMs)
        ponerCasi(c, listaMs)
        cuenta(c)
    }

    /** Aviso unos minutos antes (si está activado en Ajustes) */
    private fun ponerCasi(c: Context, listaMs: Long) {
        val t = listaMs - MINUTOS_ANTES * 60_000L
        if (prefs(c).getBoolean("aviso_antes", true) && t > System.currentTimeMillis() + 30_000L) programar(c, TIPO_CASI, t)
        else cancelar(c, TIPO_CASI)
    }

    fun avisarCasiLista(c: Context) {
        val tr = trabajo(c) ?: return
        if (tr.listaMs - System.currentTimeMillis() > (MINUTOS_ANTES + 2) * 60_000L) return
        notificar(c, ID_CASI, L.t("Tu comida casi está lista", "Your meal is almost ready"),
            L.t("Estará caliente en $MINUTOS_ANTES minutos, a las ${horaTexto(c, tr.listaMs)}.",
                "It will be hot in $MINUTOS_ANTES minutes, at ${horaTexto(c, tr.listaMs)}."))
    }

    /** Solo mueve la hora de "lista" (cuando la lonchera dice cuánto falta de verdad) */
    fun esperarComida(c: Context, listaMs: Long) {
        prefs(c).edit().putLong("lista_a_las", listaMs).apply()
        programar(c, TIPO_LISTA, listaMs)
        ponerCasi(c, listaMs)
        cuenta(c)
    }

    fun olvidarComida(c: Context) {
        prefs(c).edit().remove("lista_a_las").remove("trabajo_modo").remove("trabajo_min").remove("trabajo_guardado").apply()
        cancelar(c, TIPO_LISTA)
        cancelar(c, TIPO_CASI)
        c.getSystemService(NotificationManager::class.java).cancel(ID_CUENTA)
        c.getSystemService(NotificationManager::class.java).cancel(ID_CASI)
    }

    fun horaTexto(c: Context, ms: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val m = cal.get(java.util.Calendar.MINUTE)
        val es24 = prefs(c).getBoolean("formato24", android.text.format.DateFormat.is24HourFormat(c))
        if (es24) return "%d:%02d".format(h, m)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
    }

    /** Notificación fija con cuenta regresiva en vivo (se ve sin abrir la app) */
    fun cuenta(c: Context) {
        val tr = trabajo(c) ?: return
        val ahora = System.currentTimeMillis()
        if (ahora >= tr.listaMs) return
        crearCanales(c)
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val lista = horaTexto(c, tr.listaMs)
        val (titulo, texto) = if (ahora < tr.inicioCalorMs)
            L.t("Comida programada para las $lista", "Meal scheduled for $lista") to
                L.t("Empieza a calentar a las ${horaTexto(c, tr.inicioCalorMs)}", "Starts heating at ${horaTexto(c, tr.inicioCalorMs)}")
        else
            L.t("Calentando tu comida", "Heating your meal") to L.t("Lista a las $lista", "Ready at $lista")
        val n = android.app.Notification.Builder(c, CANAL_TRABAJO)
            .setSmallIcon(R.drawable.ic_noti)
            .setColor(Color.parseColor("#FF6A25"))
            .setContentTitle(titulo)
            .setContentText(texto)
            .setWhen(tr.listaMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrirApp(c))
        if (Build.VERSION.SDK_INT >= 24) n.setChronometerCountDown(true)
        c.getSystemService(NotificationManager::class.java).notify(ID_CUENTA, n.build())
    }

    // ---------- Minutero guardado (más de 5 horas) ----------

    /**
     * Plan guardado que la app manda sola más tarde.
     *  - encender = false: a las (comida - 4 h 30) le manda el Minutero a la lonchera.
     *  - encender = true: a la hora de empezar le manda "Calentar" (la lonchera no acepta
     *    Minuteros con la comida a menos de ~2 horas; comprobado con la prueba).
     */
    data class Plan(val comidaMs: Long, val minutos: Int, val tempC: Int, val encender: Boolean = false) {
        val envioMs get() = if (encender) comidaMs - minutos * 60_000L else comidaMs - VENTANA_MIN * 60_000L
        /** Hasta cuándo se puede seguir esperando a la lonchera */
        val limiteMs get() = if (encender) comidaMs - 5 * 60_000L else comidaMs - (minutos + 2) * 60_000L
    }

    /**
     * Pruebas reales: comida en 50 min rechazado; 75, 95 y 120 min aceptado.
     * Igual siempre se intenta primero en la lonchera; si lo rechaza, la app usa el plan B.
     */
    const val MINUTERO_MIN_MIN = 60

    /**
     * Regla real de la lonchera (comprobada): acepta su minutero si la comida es por lo menos
     * 1 hora después (a las 3:23 aceptó 4:25; rechazó comida a 50 min). Por si depende de la hora
     * de empezar, también se pide que empiece a calentar por lo menos 30 min después.
     */
    const val MINUTERO_SEGURO_MIN = 60
    const val INICIO_SEGURO_MIN = 30

    fun laGuarda(comidaMs: Long, minutos: Int, ahora: Long = System.currentTimeMillis()) =
        comidaMs - ahora >= MINUTERO_SEGURO_MIN * 60_000L &&
            comidaMs - minutos * 60_000L - ahora >= INICIO_SEGURO_MIN * 60_000L

    fun guardarPlan(c: Context, plan: Plan) {
        prefs(c).edit()
            .putBoolean("plan_diario", false)
            .putLong("plan_comida", plan.comidaMs)
            .putInt("plan_min", plan.minutos)
            .putInt("plan_temp", plan.tempC)
            .putBoolean("plan_encender", plan.encender)
            .apply()
        programar(c, TIPO_ENVIAR, plan.envioMs)
        // 1 minuto antes se despierta la lonchera (en standby no acepta el horario)
        if (plan.envioMs - 60_000L > System.currentTimeMillis() + 5_000L) programar(c, TIPO_PRENDER, plan.envioMs - 60_000L)
        else cancelar(c, TIPO_PRENDER)
        iniciarTrabajo(c, Protocolo.MODO_PROGRAMADO, plan.minutos, plan.comidaMs)
    }

    fun plan(c: Context): Plan? {
        val p = prefs(c)
        val t = p.getLong("plan_comida", 0L)
        if (t == 0L) return null
        return Plan(t, p.getInt("plan_min", 30), p.getInt("plan_temp", Protocolo.TEMP_DEFECTO_C), p.getBoolean("plan_encender", false))
    }

    fun borrarPlan(c: Context) {
        prefs(c).edit().remove("plan_comida").remove("plan_min").remove("plan_temp").remove("plan_encender").apply()
        cancelar(c, TIPO_ENVIAR)
        cancelar(c, TIPO_PRENDER)
    }

    // ---------- Horario fijo (todos los días que elijas) ----------

    data class Diario(val activo: Boolean, val comidaMin: Int, val dias: Int, val minutos: Int, val tempC: Int) {
        /** dia: 0 = domingo ... 6 = sábado */
        fun tiene(dia: Int) = dias and (1 shl dia) != 0
    }

    fun diario(c: Context): Diario {
        val p = prefs(c)
        return Diario(
            p.getBoolean("diario_on", false),
            p.getInt("diario_comida", 12 * 60 + 30),
            p.getInt("diario_dias", 0b0111110), // lunes a viernes
            p.getInt("diario_min", 30),
            p.getInt("diario_temp", Protocolo.TEMP_DEFECTO_C)
        )
    }

    fun guardarDiario(c: Context, d: Diario) {
        prefs(c).edit()
            .putBoolean("diario_on", d.activo)
            .putInt("diario_comida", d.comidaMin)
            .putInt("diario_dias", d.dias)
            .putInt("diario_min", d.minutos)
            .putInt("diario_temp", d.tempC)
            .remove("diario_saltar")
            .apply()
        // si el plan pendiente era del horario, se rehace con los datos nuevos
        if (prefs(c).getBoolean("plan_diario", false) && plan(c) != null) {
            borrarPlan(c); olvidarComida(c)
        }
        if (d.activo) siguienteDiario(c)
    }

    /** Si el usuario canceló la comida de hoy del horario, se brinca hasta la próxima */
    fun saltarDiario(c: Context, hastaMs: Long) {
        prefs(c).edit().putLong("diario_saltar", hastaMs).apply()
    }

    fun esDelDiario(c: Context) = prefs(c).getBoolean("plan_diario", false)

    /** Busca la próxima comida del horario y la deja guardada para que la app la mande sola */
    fun siguienteDiario(c: Context): Long? {
        val d = diario(c)
        if (!d.activo || d.dias == 0) return null
        if (plan(c) != null) return null
        val ahora = System.currentTimeMillis()
        val tr = trabajo(c)
        if (tr != null && tr.listaMs > ahora) return null
        val saltar = prefs(c).getLong("diario_saltar", 0L)
        val cal = java.util.Calendar.getInstance()
        for (k in 0..7) {
            val x = (cal.clone() as java.util.Calendar).apply {
                add(java.util.Calendar.DAY_OF_YEAR, k)
                set(java.util.Calendar.HOUR_OF_DAY, d.comidaMin / 60)
                set(java.util.Calendar.MINUTE, d.comidaMin % 60)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val dia = x.get(java.util.Calendar.DAY_OF_WEEK) - 1
            val ms = x.timeInMillis
            if (d.tiene(dia) && ms - d.minutos * 60_000L > ahora + 60_000L && ms > saltar) {
                // si ya falta poco, la lonchera no acepta su minutero: la app la prende sola
                guardarPlan(c, Plan(ms, d.minutos, d.tempC))
                prefs(c).edit().putBoolean("plan_diario", true).apply()
                return ms
            }
        }
        return null
    }
}
