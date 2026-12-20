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

    const val TIPO_LISTA = "lista"
    const val TIPO_ENVIAR = "enviar"

    /** La lonchera solo acepta minuteros de hasta 5 horas; la app manda los más lejanos 4 h 30 antes */
    const val VENTANA_MIN = 4 * 60 + 30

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

    fun avisarComidaLista(c: Context) {
        val p = prefs(c)
        // no avisar dos veces por la misma comida
        val meta = p.getLong("lista_a_las", 0L)
        if (meta != 0L && p.getLong("avisado_para", -1L) == meta) return
        p.edit().putLong("avisado_para", meta).apply()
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
        for (tipo in listOf(TIPO_LISTA, TIPO_ENVIAR)) {
            val t = p.getLong("alarma_$tipo", 0L)
            if (t > ahora) programar(c, tipo, t)
            else if (t != 0L && tipo == TIPO_ENVIAR) programar(c, tipo, ahora + 5000)
        }
    }

    // ---------- Comida lista ----------

    /** Guarda a qué hora debe estar lista la comida y pone la alarma */
    fun esperarComida(c: Context, listaMs: Long) {
        prefs(c).edit().putLong("lista_a_las", listaMs).apply()
        programar(c, TIPO_LISTA, listaMs)
    }

    fun olvidarComida(c: Context) {
        prefs(c).edit().remove("lista_a_las").apply()
        cancelar(c, TIPO_LISTA)
    }

    // ---------- Minutero guardado (más de 5 horas) ----------

    data class Plan(val comidaMs: Long, val minutos: Int, val tempC: Int)

    fun guardarPlan(c: Context, plan: Plan) {
        prefs(c).edit()
            .putLong("plan_comida", plan.comidaMs)
            .putInt("plan_min", plan.minutos)
            .putInt("plan_temp", plan.tempC)
            .apply()
        programar(c, TIPO_ENVIAR, plan.comidaMs - VENTANA_MIN * 60_000L)
        esperarComida(c, plan.comidaMs)
    }

    fun plan(c: Context): Plan? {
        val p = prefs(c)
        val t = p.getLong("plan_comida", 0L)
        if (t == 0L) return null
        return Plan(t, p.getInt("plan_min", 30), p.getInt("plan_temp", Protocolo.TEMP_DEFECTO_C))
    }

    fun borrarPlan(c: Context) {
        prefs(c).edit().remove("plan_comida").remove("plan_min").remove("plan_temp").apply()
        cancelar(c, TIPO_ENVIAR)
    }
}
