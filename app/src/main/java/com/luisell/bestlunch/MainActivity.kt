package com.luisell.bestlunch

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.TimePicker
import android.graphics.Color
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var t: Tema
    private lateinit var prefs: SharedPreferences
    private lateinit var lonchera: Lonchera

    private lateinit var punto: View
    private lateinit var txtNombre: TextView
    private lateinit var txtInfo: TextView
    private lateinit var bateria: Bateria
    private lateinit var txtBateria: TextView
    private lateinit var filaBateria: LinearLayout
    private lateinit var btnConectar: TextView
    private lateinit var btnEncender: ImageView
    private lateinit var anillo: Anillo
    private lateinit var btnDetener: TextView
    private val tarjetas = HashMap<Int, LinearLayout>()

    private var pulso: ObjectAnimator? = null
    private var modoActivo = -1
    private val registro = ArrayList<String>()
    private var luegoDePermisos: (() -> Unit)? = null
    private var listaBusqueda: LinearLayout? = null
    private val vistos = HashSet<String>()

    private val fahrenheit get() = prefs.getBoolean("fahrenheit", false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Tema(this)
        prefs = getSharedPreferences("best_lunch", Context.MODE_PRIVATE)
        lonchera = Lonchera(this)
        lonchera.fahrenheit = fahrenheit
        Compartido.lonchera = lonchera
        Avisos.crearCanales(this)
        setContentView(construir())

        lonchera.alCambiarConexion = { mostrarConexion(it) }
        lonchera.alRecibirEstado = { mostrarEstado(it) }
        lonchera.alRegistro = { anotar(it) }
        lonchera.alEncontrar = { agregarEncontrado(it) }

        mostrarConexion(Lonchera.Conexion.DESCONECTADO)
        val dir = prefs.getString("direccion", null)
        if (dir != null && tienePermisos() && lonchera.bluetoothEncendido) lonchera.conectar(dir)
    }

    override fun onDestroy() {
        if (Compartido.lonchera === lonchera) Compartido.lonchera = null
        lonchera.cerrar()
        super.onDestroy()
    }

    // ================= Pantalla =================

    private fun construir(): View {
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; setBackgroundColor(t.fondo) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(32))
        }
        scroll.addView(col)

        // --- Encabezado ---
        val cab = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titulos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titulos.addView(TextView(this).apply {
            text = "Best-Lunch"
            textSize = 32f
            setTextColor(t.texto)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        })
        titulos.addView(TextView(this).apply {
            text = L.t("Tu comida caliente, a tiempo", "Your hot meal, right on time")
            textSize = 15f
            setTextColor(t.suave)
        })
        cab.addView(titulos, LinearLayout.LayoutParams(0, -2, 1f))
        cab.addView(iconoBoton(R.drawable.ic_ajustes) { ajustes() })
        col.addView(cab)

        // --- Tarjeta de la lonchera ---
        val tarjeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = redondo(t.tarjeta, dp(24).toFloat(), dp(1), t.borde)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            elevation = dp(2).toFloat()
        }
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        punto = View(this).apply { background = redondo(t.gris, dp(8).toFloat()) }
        fila.addView(punto, LinearLayout.LayoutParams(dp(14), dp(14)).apply { rightMargin = dp(12) })
        txtNombre = TextView(this).apply {
            text = prefs.getString("nombre", null) ?: L.t("Mi lonchera", "My lunch box")
            textSize = 20f
            setTextColor(t.texto)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        fila.addView(txtNombre, LinearLayout.LayoutParams(0, -2, 1f))
        fila.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_lapiz)
            imageTintList = ColorStateList.valueOf(t.suave)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { renombrar() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        btnEncender = ImageView(this).apply {
            setImageResource(R.drawable.ic_encender)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            background = redondo(t.anilloFondo, dp(20).toFloat())
            imageTintList = ColorStateList.valueOf(t.suave)
            setOnClickListener { encenderApagar() }
            rebote()
        }
        fila.addView(btnEncender, LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(4) })
        tarjeta.addView(fila)
        val filaInfo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(26), dp(4), 0, dp(12))
        }
        txtInfo = TextView(this).apply {
            textSize = 14f
            setTextColor(t.suave)
        }
        filaInfo.addView(txtInfo)
        filaBateria = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = redondo(t.anilloFondo, dp(14).toFloat())
        }
        bateria = Bateria(this).apply { colorBorde = t.suave }
        filaBateria.addView(bateria)
        txtBateria = TextView(this).apply {
            textSize = 14f
            setTextColor(t.texto)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8), 0, 0, 0)
        }
        filaBateria.addView(txtBateria)
        filaInfo.addView(filaBateria, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(10) })
        tarjeta.addView(filaInfo)
        btnConectar = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { botonConectar() }
            rebote()
        }
        tarjeta.addView(btnConectar, LinearLayout.LayoutParams(-1, -2))
        col.addView(tarjeta, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })

        // --- Anillo ---
        anillo = Anillo(this).apply {
            colorFondo = t.anilloFondo
            colorTexto = t.texto
            colorSuave = t.suave
        }
        col.addView(anillo, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })

        // --- Funciones ---
        val funciones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        funciones.addView(tarjetaModo(Protocolo.MODO_MANTENER, R.drawable.ic_vapor, L.t("Mantener caliente", "Keep warm")) { mantener() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { rightMargin = dp(6) })
        funciones.addView(tarjetaModo(Protocolo.MODO_CALENTAR, R.drawable.ic_fuego, L.t("Calentar", "Heat")) { dialogoCalentar() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { leftMargin = dp(6); rightMargin = dp(6) })
        funciones.addView(tarjetaModo(Protocolo.MODO_PROGRAMADO, R.drawable.ic_reloj, L.t("Minutero", "Timer")) { dialogoProgramar() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { leftMargin = dp(6) })
        col.addView(funciones, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })

        btnDetener = TextView(this).apply {
            text = L.t("Detener", "Stop")
            gravity = Gravity.CENTER
            textSize = 17f
            setTextColor(t.rojo)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.rojo)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            visibility = View.GONE
            setOnClickListener { detener() }
            rebote()
        }
        col.addView(btnDetener, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })

        // entrada animada de todo
        for (i in 0 until col.childCount) col.getChildAt(i).entrar(80L * i)

        // aviso bonito que aparece abajo
        val raiz = FrameLayout(this)
        raiz.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        txtAviso = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            background = redondo(if (t.oscuro) Color.parseColor("#3A342F") else Color.parseColor("#2A2521"), dp(26).toFloat())
            setPadding(dp(22), dp(14), dp(22), dp(14))
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }
        raiz.addView(txtAviso, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(36); leftMargin = dp(24); rightMargin = dp(24)
        })
        return raiz
    }

    private fun iconoBoton(icono: Int, accion: () -> Unit) = ImageView(this).apply {
        setImageResource(icono)
        imageTintList = ColorStateList.valueOf(t.texto)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = redondo(t.tarjeta, dp(24).toFloat(), dp(1), t.borde)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener {
            it.animate().rotationBy(90f).setDuration(350).start()
            accion()
        }
    }

    private fun tarjetaModo(modo: Int, icono: Int, nombre: String, accion: () -> Unit): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                accion()
            }
            rebote()
        }
        c.addView(ImageView(this).apply { setImageResource(icono); tag = "icono" }, LinearLayout.LayoutParams(dp(44), dp(44)))
        c.addView(TextView(this).apply {
            text = nombre
            tag = "texto"
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(10), 0, 0)
        })
        tarjetas[modo] = c
        pintarTarjeta(modo, false)
        return c
    }

    private fun pintarTarjeta(modo: Int, activa: Boolean) {
        val c = tarjetas[modo] ?: return
        val radio = dp(75).toFloat()
        c.background = if (activa) degradado(t.naranjaClaro, t.naranja, radio) else redondo(t.tarjeta, radio, dp(2), t.borde)
        c.elevation = if (activa) dp(6).toFloat() else 0f
        val color = if (activa) android.graphics.Color.WHITE else t.suave
        (c.findViewWithTag<ImageView>("icono")).imageTintList = ColorStateList.valueOf(color)
        (c.findViewWithTag<TextView>("texto")).setTextColor(if (activa) android.graphics.Color.WHITE else t.texto)
    }

    private fun marcarModo(modo: Int) {
        if (modo == modoActivo) return
        modoActivo = modo
        for (m in tarjetas.keys) pintarTarjeta(m, m == modo)
        tarjetas[modo]?.let { it.animate().scaleX(1.06f).scaleY(1.06f).setDuration(150).withEndAction { it.animate().scaleX(1f).scaleY(1f).setDuration(200).start() }.start() }
        val activo = modo > 0
        if (activo && btnDetener.visibility != View.VISIBLE) {
            btnDetener.visibility = View.VISIBLE
            btnDetener.alpha = 0f
            btnDetener.translationY = dp(20).toFloat()
            btnDetener.animate().alpha(1f).translationY(0f).setDuration(300).start()
        } else if (!activo && btnDetener.visibility == View.VISIBLE) {
            btnDetener.animate().alpha(0f).setDuration(200).withEndAction { btnDetener.visibility = View.GONE }.start()
        }
    }

    // ================= Estado =================

    private fun mostrarConexion(c: Lonchera.Conexion) {
        val (color, info) = when (c) {
            Lonchera.Conexion.CONECTADO -> t.verde to L.t("Conectada", "Connected")
            Lonchera.Conexion.CONECTANDO -> t.naranjaClaro to L.t("Conectando...", "Connecting...")
            Lonchera.Conexion.BUSCANDO -> t.naranjaClaro to L.t("Buscando...", "Searching...")
            Lonchera.Conexion.DESCONECTADO -> t.gris to L.t("Sin conexión", "Not connected")
        }
        punto.background = redondo(color, dp(8).toFloat())
        pulso?.cancel()
        punto.scaleX = 1f; punto.scaleY = 1f
        if (c == Lonchera.Conexion.CONECTANDO || c == Lonchera.Conexion.BUSCANDO || c == Lonchera.Conexion.CONECTADO) {
            pulso = ObjectAnimator.ofFloat(punto, View.ALPHA, 1f, 0.35f).apply {
                duration = if (c == Lonchera.Conexion.CONECTADO) 1400 else 600
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        } else punto.alpha = 1f

        val conectado = c == Lonchera.Conexion.CONECTADO
        val ocupado = c == Lonchera.Conexion.CONECTANDO
        btnConectar.text = when {
            conectado -> L.t("Desconectar", "Disconnect")
            ocupado -> L.t("Cancelar", "Cancel")
            else -> L.t("Conectar lonchera", "Connect lunch box")
        }
        btnConectar.background = if (conectado || ocupado) redondo(t.tarjeta, dp(26).toFloat(), dp(2), t.borde) else degradado(t.naranjaClaro, t.naranja, dp(26).toFloat())
        btnConectar.setTextColor(if (conectado || ocupado) t.texto else android.graphics.Color.WHITE)
        btnEncender.imageTintList = ColorStateList.valueOf(if (conectado) t.naranja else t.suave)
        for (v in tarjetas.values) v.animate().alpha(if (conectado) 1f else 0.55f).setDuration(250).start()

        if (!conectado) {
            txtInfo.text = info
            if (filaBateria.visibility == View.VISIBLE)
                filaBateria.animate().alpha(0f).setDuration(200).withEndAction { filaBateria.visibility = View.GONE }.start()
            bateriaAntes = -1
            anillo.titulo = "--"
            anillo.sufijo = ""
            anillo.subtitulo = info
            anillo.activo = false
            anillo.ponerProgreso(0f)
            marcarModo(0)
            colores(false)
            pintarTrabajo()
        } else {
            enviarPlanSiToca()
            val st = lonchera.ultimoEstado
            if (st != null) mostrarEstado(st) else txtInfo.text = info
        }
    }

    private fun grados(c: Int) = if (fahrenheit) "${c * 9 / 5 + 32}°F" else "$c°C"

    /** 24 h o 12 h (al principio usa el formato del teléfono) */
    private val formato24 get() = prefs.getBoolean("formato24", android.text.format.DateFormat.is24HourFormat(this))

    /** Hora y, en formato 12 h, "AM"/"PM" aparte */
    private fun horaPartes(min: Int): Pair<String, String> {
        val h = (min / 60) % 24
        val m = min % 60
        if (formato24) return "%d:%02d".format(h, m) to ""
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d".format(h12, m) to (if (h < 12) "AM" else "PM")
    }

    private fun hora(min: Int): String {
        val (t, suf) = horaPartes(min)
        return if (suf.isEmpty()) t else "$t $suf"
    }

    private fun tituloHora(min: Int) {
        val (t, suf) = horaPartes(min)
        anillo.titulo = t
        anillo.sufijo = suf
    }

    private var estadoAntes: Protocolo.Estado? = null

    private fun horaMs(ms: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** "1 h 20 min", "45 min" */
    private fun duracion(ms: Long): String {
        val min = ((ms + 59_999) / 60_000).toInt()
        val h = min / 60
        val m = min % 60
        return if (h > 0) (if (m > 0) "$h h $m min" else "$h h") else "$m min"
    }

    private fun colores(listo: Boolean) {
        if (listo) { anillo.colorA = Color.parseColor("#5BE39A"); anillo.colorB = t.verde }
        else { anillo.colorA = t.naranjaClaro; anillo.colorB = t.naranja }
    }

    /**
     * Pinta el trabajo guardado calculando el tiempo en vivo con el reloj del teléfono.
     * Funciona aunque la lonchera no esté conectada. Devuelve false si no hay trabajo.
     */
    private fun pintarTrabajo(): Boolean {
        val tr = Avisos.trabajo(this) ?: run { colores(false); return false }
        val ahora = System.currentTimeMillis()
        val conectado = lonchera.conexion == Lonchera.Conexion.CONECTADO
        val sinConexion = if (conectado) "" else L.t(" · sin conexión", " · offline")
        when {
            ahora >= tr.listaMs -> {
                colores(true)
                anillo.titulo = L.t("Lista", "Ready")
                anillo.sufijo = ""
                anillo.subtitulo = L.t("Caliente desde las ", "Hot since ") + hora(horaMs(tr.listaMs))
                anillo.activo = true
                anillo.ponerProgreso(1f)
                marcarModo(0)
                btnDetener.text = L.t("Ya comí", "Done eating")
                btnDetener.setTextColor(t.verde)
                btnDetener.background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.verde)
                if (btnDetener.visibility != View.VISIBLE) { btnDetener.visibility = View.VISIBLE; btnDetener.entrar(0) }
            }
            ahora < tr.inicioCalorMs -> {
                colores(false)
                tituloHora(horaMs(tr.listaMs))
                val plan = Avisos.plan(this)
                anillo.subtitulo = if (plan != null)
                    L.t("Se programa sola a las ", "Auto-sends at ") + hora(horaMs(plan.comidaMs - Avisos.VENTANA_MIN * 60_000L))
                else L.t("Calienta en ", "Heats in ") + duracion(tr.inicioCalorMs - ahora) + sinConexion
                anillo.activo = true
                anillo.ponerProgreso(0.04f)
                marcarModo(Protocolo.MODO_PROGRAMADO)
                btnRojo()
            }
            else -> {
                colores(false)
                val falta = tr.listaMs - ahora
                val seg = (falta / 1000).toInt()
                anillo.titulo = if (seg >= 3600) "%d:%02d:%02d".format(seg / 3600, (seg / 60) % 60, seg % 60)
                    else "%d:%02d".format(seg / 60, seg % 60)
                anillo.sufijo = ""
                anillo.subtitulo = L.t("Lista a las ", "Ready at ") + hora(horaMs(tr.listaMs)) + sinConexion
                anillo.activo = true
                val total = (tr.listaMs - tr.inicioCalorMs).coerceAtLeast(1L)
                anillo.ponerProgreso(1f - falta.toFloat() / total)
                marcarModo(if (tr.modo == Protocolo.MODO_PROGRAMADO) Protocolo.MODO_PROGRAMADO else Protocolo.MODO_CALENTAR)
                btnRojo()
            }
        }
        anillo.invalidate()
        return true
    }

    private fun btnRojo() {
        btnDetener.text = L.t("Detener", "Stop")
        btnDetener.setTextColor(t.rojo)
        btnDetener.background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.rojo)
    }

    /** Reloj de la pantalla: cada segundo vuelve a calcular el tiempo que falta */
    private val tic = object : Runnable {
        override fun run() {
            val tr = Avisos.trabajo(this@MainActivity)
            if (tr != null) {
                val st = lonchera.ultimoEstado
                val conectado = lonchera.conexion == Lonchera.Conexion.CONECTADO
                // con conexión, solo se pinta en vivo mientras la lonchera calienta o espera
                if (!conectado || st == null || st.estado == Protocolo.Estado.CALENTANDO ||
                    st.estado == Protocolo.Estado.PROGRAMADO || st.estado == Protocolo.Estado.LISTO ||
                    (st.estado == Protocolo.Estado.MANTENER && System.currentTimeMillis() >= tr.listaMs)) pintarTrabajo()
            }
            anillo.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        anillo.removeCallbacks(tic)
        anillo.post(tic)
        Avisos.cuenta(this)
    }

    override fun onPause() {
        anillo.removeCallbacks(tic)
        super.onPause()
    }

    /** Si hay un minutero guardado y ya está dentro de las 5 horas, mandarlo ahora */
    private fun enviarPlanSiToca() {
        val p = Avisos.plan(this) ?: return
        if (System.currentTimeMillis() < p.comidaMs - Avisos.VENTANA_MIN * 60_000L) return
        if (System.currentTimeMillis() > p.comidaMs - p.minutos * 60_000L) { Avisos.borrarPlan(this); return }
        lonchera.sincronizarHora()
        lonchera.enviar(Protocolo.programado(p.minutos, p.tempC, horaMs(p.comidaMs)))
        Avisos.borrarPlan(this)
        Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, p.minutos, p.comidaMs)
    }

    /** Lo que dice la lonchera corrige el trabajo guardado (también si lo prendieron con los botones de la lonchera) */
    private fun sincronizarTrabajo(s: Protocolo.Status) {
        val ahora = System.currentTimeMillis()
        val tr = Avisos.trabajo(this)
        val recien = ahora - prefs.getLong("trabajo_guardado", 0L) < 15_000L
        when (s.estado) {
            Protocolo.Estado.CALENTANDO -> if (s.minutosRestantes > 0) {
                val lista = ahora + s.minutosRestantes * 60_000L
                val total = if (s.minutosProgramados > 0) s.minutosProgramados else s.minutosRestantes
                if (tr == null) Avisos.iniciarTrabajo(this, Protocolo.MODO_CALENTAR, total, lista)
                // la lonchera cuenta en minutos: solo se corrige si hay más de 90 segundos de diferencia
                else if (kotlin.math.abs(tr.listaMs - lista) > 90_000L && !recien) Avisos.esperarComida(this, lista)
            }
            Protocolo.Estado.PROGRAMADO -> if (tr == null && s.horaComidaMin > 0) {
                val c = Calendar.getInstance()
                val ahoraMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
                val faltan = (s.horaComidaMin - ahoraMin + 1440) % 1440
                val lista = ahora - (c.get(Calendar.SECOND) * 1000L + c.get(Calendar.MILLISECOND)) + faltan * 60_000L
                val min = if (s.minutosProgramados > 0) s.minutosProgramados else 30
                Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, min, lista)
            }
            Protocolo.Estado.LISTO -> {
                // la lonchera no está haciendo nada pero la app creía que sí: alguien lo detuvo en la lonchera
                if (tr != null && !recien && Avisos.plan(this) == null && ahora in tr.inicioCalorMs..(tr.listaMs - 120_000L)) {
                    Avisos.olvidarComida(this)
                }
            }
            else -> {}
        }
    }

    private fun mostrarEstado(s: Protocolo.Status) {
        // la comida terminó de calentarse: avisar
        val antes = estadoAntes
        estadoAntes = s.estado
        if ((antes == Protocolo.Estado.CALENTANDO || antes == Protocolo.Estado.PROGRAMADO) &&
            (s.estado == Protocolo.Estado.MANTENER || s.estado == Protocolo.Estado.LISTO)) {
            Avisos.avisarComidaLista(this)
        }
        sincronizarTrabajo(s)
        anillo.sufijo = ""
        colores(false)
        btnRojo()
        txtInfo.text = if (s.cargando) L.t("Conectada · cargando", "Connected · charging") else L.t("Conectada", "Connected")
        mostrarBateria(s.bateria, s.cargando)

        val tr = Avisos.trabajo(this)
        when (s.estado) {
            Protocolo.Estado.LISTO -> if (!pintarTrabajo()) {
                anillo.titulo = L.t("Lista", "Ready")
                anillo.subtitulo = L.t("Elige una función", "Choose a function") +
                    (if (s.temperatura > 0) " · " + grados(s.temperaturaC) else "")
                anillo.activo = false
                anillo.ponerProgreso(0f)
                marcarModo(0)
            }
            Protocolo.Estado.CALENTANDO, Protocolo.Estado.PROGRAMADO -> if (!pintarTrabajo()) {
                anillo.titulo = "${s.minutosRestantes} min"
                anillo.subtitulo = L.t("Calentando", "Heating") + " · " + grados(s.temperaturaC)
                anillo.activo = true
                marcarModo(Protocolo.MODO_CALENTAR)
            }
            Protocolo.Estado.MANTENER -> if (tr != null && System.currentTimeMillis() >= tr.listaMs) {
                pintarTrabajo()
                anillo.subtitulo = L.t("Lista · manteniendo caliente", "Ready · keeping warm") + " · " + grados(s.temperaturaC)
            } else {
                anillo.titulo = grados(s.temperaturaC)
                anillo.subtitulo = L.t("Manteniendo caliente", "Keeping warm")
                anillo.activo = true
                anillo.ponerProgreso(1f)
                marcarModo(Protocolo.MODO_MANTENER)
            }
            Protocolo.Estado.PAUSA -> {
                anillo.titulo = L.t("Pausa", "Paused")
                anillo.subtitulo = L.t("Código", "Code") + " ${s.codigo}"
                anillo.activo = false
            }
            Protocolo.Estado.FALLA -> {
                anillo.titulo = L.t("Revisar", "Check")
                anillo.subtitulo = L.t("La lonchera reporta una falla", "The lunch box reports a fault")
                anillo.activo = false
                marcarModo(0)
            }
            Protocolo.Estado.DESCONOCIDO -> {
                anillo.titulo = "?"
                anillo.subtitulo = L.t("Estado", "State") + " ${s.codigo}"
                anillo.activo = false
            }
        }
        anillo.invalidate()
    }

    private var bateriaAntes = -1

    private fun mostrarBateria(porciento: Int, cargando: Boolean) {
        if (filaBateria.visibility != View.VISIBLE) {
            filaBateria.visibility = View.VISIBLE
            filaBateria.alpha = 0f
            filaBateria.scaleX = 0.6f; filaBateria.scaleY = 0.6f
            filaBateria.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        }
        bateria.poner(porciento, cargando)
        // el número sube o baja contando
        val desde = if (bateriaAntes < 0) 0 else bateriaAntes
        if (desde != porciento) {
            ValueAnimator.ofInt(desde, porciento).apply {
                duration = 900
                addUpdateListener { txtBateria.text = "${it.animatedValue}%" }
                start()
            }
        } else txtBateria.text = "$porciento%"
        txtBateria.setTextColor(when {
            cargando -> t.verde
            porciento <= 25 -> t.rojo
            else -> t.texto
        })
        bateriaAntes = porciento
    }

    private fun anotar(linea: String) {
        val c = Calendar.getInstance()
        registro.add("%02d:%02d:%02d  %s".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND), linea))
        if (registro.size > 300) registro.removeAt(0)
    }

    // ================= Acciones =================

    private lateinit var txtAviso: TextView
    private val ocultarAviso = Runnable {
        txtAviso.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(220).withEndAction { txtAviso.visibility = View.GONE }.start()
    }

    private fun aviso(texto: String) {
        txtAviso.removeCallbacks(ocultarAviso)
        txtAviso.text = texto
        txtAviso.bringToFront()
        if (txtAviso.visibility != View.VISIBLE) {
            txtAviso.visibility = View.VISIBLE
            txtAviso.alpha = 0f
            txtAviso.translationY = dp(40).toFloat()
            txtAviso.scaleX = 0.9f; txtAviso.scaleY = 0.9f
        }
        txtAviso.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(320)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
        txtAviso.postDelayed(ocultarAviso, 2400)
    }

    private fun mandar(b: ByteArray, okTexto: String) {
        if (lonchera.conexion != Lonchera.Conexion.CONECTADO || !lonchera.enviar(b)) {
            aviso(L.t("Primero conecta la lonchera", "Connect the lunch box first"))
            return
        }
        aviso(okTexto)
        // pedir el estado enseguida para ver el cambio
        anillo.postDelayed({ lonchera.enviar(Protocolo.pedirEstado()) }, 600)
    }

    /** Pide permiso de notificaciones (Android 13+) la primera vez que se usa */
    private fun pedirNotificaciones() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 12)
    }

    private fun conectada(): Boolean {
        if (lonchera.conexion == Lonchera.Conexion.CONECTADO) return true
        aviso(L.t("Primero conecta la lonchera", "Connect the lunch box first"))
        return false
    }

    private fun mantener() {
        if (!conectada()) return
        Avisos.borrarPlan(this)
        Avisos.olvidarComida(this)
        mandar(Protocolo.mantenerCaliente(), L.t("Mantener caliente activado", "Keep warm started"))
    }

    private fun detener() {
        val tr = Avisos.trabajo(this)
        val yaLista = tr != null && System.currentTimeMillis() >= tr.listaMs
        Avisos.borrarPlan(this)
        Avisos.olvidarComida(this)
        btnRojo()
        if (lonchera.conexion != Lonchera.Conexion.CONECTADO) {
            aviso(if (yaLista) L.t("Buen provecho", "Enjoy your meal") else L.t("Cancelado en la app. Conecta la lonchera para detenerla.", "Canceled in the app. Connect the lunch box to stop it."))
            mostrarConexion(lonchera.conexion)
            return
        }
        mandar(Protocolo.parar(), L.t("Detenido", "Stopped"))
    }

    private fun encenderApagar() {
        if (!conectada()) return
        val h = Hoja(this, t, L.t("Lonchera", "Lunch box"), L.t("Enciende o apaga la lonchera", "Turn the lunch box on or off"))
        h.fila(R.drawable.ic_encender, L.t("Encender", "Turn on"), L.t("Deja la lonchera lista para usar", "Gets the lunch box ready"), t.verde) {
            h.cerrar(); mandar(Protocolo.encender(), L.t("Encendida", "Turned on"))
        }
        h.fila(R.drawable.ic_encender, L.t("Apagar", "Turn off"), L.t("Apaga la lonchera", "Turns the lunch box off"), t.rojo) {
            h.cerrar(); mandar(Protocolo.apagar(), L.t("Apagada", "Turned off"))
        }
        h.mostrar()
    }

    private fun selector(min: Int, max: Int, valor: Int, formato: (Int) -> String): NumberPicker =
        NumberPicker(this).apply {
            minValue = min
            maxValue = max
            value = valor.coerceIn(min, max)
            wrapSelectorWheel = false
            setFormatter { formato(it) }
            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 29) textColor = t.texto
            setOnValueChangedListener { v, _, _ -> v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }

    /** Cajita redonda con un título arriba y el selector adentro */
    private fun caja(titulo: String, v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = redondo(t.fondo, dp(22).toFloat())
        setPadding(dp(6), dp(12), dp(6), dp(6))
        addView(TextView(this@MainActivity).apply {
            text = titulo
            textSize = 13f
            setTextColor(t.suave)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        addView(v, LinearLayout.LayoutParams(-1, -2))
    }

    private fun dosCajas(a: View, b: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
    }

    private fun dialogoCalentar() {
        if (!conectada()) return
        val minutos = selector(Protocolo.MIN_CALENTAR, Protocolo.MAX_CALENTAR, prefs.getInt("min_calentar", 30)) { "$it min" }
        val temp = selector(Protocolo.TEMP_MIN_C, Protocolo.TEMP_MAX_C, prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C)) { grados(it) }
        val h = Hoja(this, t, L.t("Calentar", "Heat"), L.t("Elige cuánto tiempo y qué tan caliente", "Choose how long and how hot"))
        h.agregar(dosCajas(caja(L.t("Tiempo", "Time"), minutos), caja(L.t("Temperatura", "Temperature"), temp)))
        h.botones(L.t("Cancelar", "Cancel"), L.t("Empezar", "Start")) {
            prefs.edit().putInt("min_calentar", minutos.value).putInt("temp", temp.value).apply()
            h.cerrar()
            pedirNotificaciones()
            Avisos.borrarPlan(this)
            Avisos.iniciarTrabajo(this, Protocolo.MODO_CALENTAR, minutos.value, System.currentTimeMillis() + minutos.value * 60_000L)
            mandar(Protocolo.calentar(minutos.value, temp.value), L.t("Calentando", "Heating"))
        }
        h.mostrar()
    }

    private fun dialogoProgramar() {
        if (!conectada()) return
        val ahora = Calendar.getInstance()
        val guardada = prefs.getInt("hora_comida", ahora.get(Calendar.HOUR_OF_DAY) * 60 + ahora.get(Calendar.MINUTE) + 90)
        @Suppress("InflateParams")
        val reloj = layoutInflater.inflate(R.layout.reloj, null) as TimePicker
        reloj.setIs24HourView(formato24)
        reloj.hour = (guardada / 60) % 24
        reloj.minute = guardada % 60
        val minutos = selector(Protocolo.MIN_CALENTAR, Protocolo.MAX_CALENTAR, prefs.getInt("min_calentar", 30)) { "$it min" }
        val temp = selector(Protocolo.TEMP_MIN_C, Protocolo.TEMP_MAX_C, prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C)) { grados(it) }
        val h = Hoja(this, t, L.t("Minutero", "Timer"), L.t("La comida estará lista a la hora que elijas", "Your meal will be ready at the time you pick"))
        h.agregar(caja(L.t("Hora de comer", "Meal time"), reloj))
        h.agregar(dosCajas(caja(L.t("Calentar", "Heat for"), minutos), caja(L.t("Temperatura", "Temperature"), temp)), 12)
        h.botones(L.t("Cancelar", "Cancel"), L.t("Programar", "Schedule")) {
            val c = Calendar.getInstance()
            val ahoraMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            val comida = reloj.hour * 60 + reloj.minute
            val faltan = (comida - ahoraMin + 1440) % 1440
            if (faltan < minutos.value) {
                aviso(L.t("No da tiempo de calentar antes de esa hora", "Not enough time to heat before then"))
                return@botones
            }
            prefs.edit().putInt("hora_comida", comida).putInt("min_calentar", minutos.value).putInt("temp", temp.value).apply()
            h.cerrar()
            pedirNotificaciones()
            val comidaMs = System.currentTimeMillis() - (c.get(Calendar.SECOND) * 1000L + c.get(Calendar.MILLISECOND)) + faltan * 60_000L
            if (faltan <= Protocolo.MAX_PROGRAMADO_MIN) {
                // la lonchera lo acepta directo
                Avisos.borrarPlan(this)
                Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, minutos.value, comidaMs)
                lonchera.sincronizarHora()
                mandar(Protocolo.programado(minutos.value, temp.value, comida),
                    L.t("Comida programada para las ", "Meal scheduled for ") + hora(comida))
            } else {
                // más de 5 horas: la app lo guarda y se lo manda sola a la lonchera más tarde
                Avisos.guardarPlan(this, Avisos.Plan(comidaMs, minutos.value, temp.value))
                aviso(L.t("Comida programada para las ", "Meal scheduled for ") + hora(comida))
                pintarTrabajo()
            }
        }
        h.mostrar()
    }

    private fun renombrar() {
        val campo = EditText(this).apply {
            setText(txtNombre.text)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSelection(text.length)
            textSize = 18f
            setTextColor(t.texto)
            setHintTextColor(t.suave)
            hint = L.t("Mi lonchera", "My lunch box")
            background = redondo(t.fondo, dp(18).toFloat(), dp(2), t.naranja)
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        val h = Hoja(this, t, L.t("Nombre de la lonchera", "Lunch box name"), L.t("Así se va a ver en la pantalla", "This is how it shows on screen"))
        h.agregar(campo)
        h.botones(L.t("Cancelar", "Cancel"), L.t("Guardar", "Save")) {
            val n = campo.text.toString().trim()
            if (n.isNotEmpty()) {
                prefs.edit().putString("nombre", n).apply()
                txtNombre.animate().alpha(0f).setDuration(120).withEndAction {
                    txtNombre.text = n
                    txtNombre.animate().alpha(1f).setDuration(200).start()
                }.start()
            }
            h.cerrar()
        }
        h.mostrar()
        campo.postDelayed({
            campo.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(campo, 0)
        }, 400)
    }

    // ================= Conectar =================

    private fun permisosNecesarios(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun tienePermisos() = permisosNecesarios().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun conPermisos(luego: () -> Unit) {
        if (tienePermisos()) { luego(); return }
        luegoDePermisos = luego
        requestPermissions(permisosNecesarios(), 10)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10) {
            if (tienePermisos()) luegoDePermisos?.invoke()
            else aviso(L.t("Sin el permiso de Bluetooth no se puede conectar", "Bluetooth permission is needed to connect"))
            luegoDePermisos = null
        }
    }

    @Deprecated("Activity clásica")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 11 && lonchera.bluetoothEncendido) botonConectar()
    }

    private fun botonConectar() {
        if (lonchera.conexion == Lonchera.Conexion.CONECTADO || lonchera.conexion == Lonchera.Conexion.CONECTANDO) {
            lonchera.desconectar()
            return
        }
        conPermisos {
            if (!lonchera.bluetoothEncendido) {
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 11)
                } catch (_: Exception) {
                    aviso(L.t("Enciende el Bluetooth", "Turn on Bluetooth"))
                }
                return@conPermisos
            }
            dialogoBuscar()
        }
    }

    private var listaOtros: LinearLayout? = null
    private var txtOtros: TextView? = null
    private var ayudaBusqueda: View? = null
    private var cantidadOtros = 0
    private var encontroLonchera = false

    private fun dialogoBuscar() {
        vistos.clear()
        cantidadOtros = 0
        encontroLonchera = false
        val h = Hoja(this, t, L.t("Conectar lonchera", "Connect lunch box"),
            L.t("Mantén la lonchera encendida y a menos de 1 metro", "Keep it powered on and within 1 meter (3 ft)"))
        val buscandoTxt = TextView(this).apply {
            text = L.t("Buscando loncheras cerca...", "Looking for lunch boxes nearby...")
            textSize = 14f
            setTextColor(t.naranja)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        }
        ObjectAnimator.ofFloat(buscandoTxt, View.ALPHA, 1f, 0.35f).apply {
            duration = 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
        }
        h.agregar(buscandoTxt)

        // loncheras (siempre arriba)
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        h.agregar(lista)
        listaBusqueda = lista
        lista.tag = h

        // ayuda si no aparece
        val ayuda = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = redondo(t.fondo, dp(20).toFloat(), dp(1), t.borde)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            visibility = View.GONE
            addView(TextView(this@MainActivity).apply {
                text = L.t("¿No aparece tu lonchera?", "Can't find your lunch box?")
                textSize = 16f
                setTextColor(t.texto)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = L.t(
                    "1. Cierra por completo cualquier otra app conectada a la lonchera. Mientras otra app la tiene conectada, la lonchera se esconde.\n2. Apaga y prende la lonchera.\n3. Acércala al teléfono y busca otra vez.",
                    "1. Fully close any other app connected to the lunch box. While another app is connected, the lunch box hides.\n2. Turn the lunch box off and on.\n3. Bring it close to the phone and search again.")
                textSize = 14f
                setTextColor(t.suave)
                setPadding(0, dp(6), 0, dp(12))
            })
            addView(h.boton(L.t("Buscar otra vez", "Search again"), true) {
                visibility = View.GONE
                lonchera.pararBusqueda()
                lonchera.buscar()
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }
        ayudaBusqueda = ayuda
        h.agregar(ayuda, 4)

        // otros equipos (escondidos)
        val otros = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val tituloOtros = TextView(this).apply {
            textSize = 14f
            setTextColor(t.suave)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(4), dp(14), dp(4), dp(10))
            visibility = View.GONE
            setOnClickListener {
                val abrir = otros.visibility != View.VISIBLE
                otros.visibility = if (abrir) View.VISIBLE else View.GONE
                if (abrir) for (k in 0 until otros.childCount) otros.getChildAt(k).entrar(30L * k)
                pintarOtros(abrir)
            }
        }
        txtOtros = tituloOtros
        listaOtros = otros
        h.agregar(tituloOtros)
        h.agregar(otros)

        h.alCerrar = { lonchera.pararBusqueda(); listaBusqueda = null; listaOtros = null; txtOtros = null; ayudaBusqueda = null }
        h.botones(L.t("Cerrar", "Close"), null, null)
        h.mostrar()

        // la lonchera guardada aparece enseguida (aunque no se esté anunciando)
        val guardada = prefs.getString("direccion", null)
        for (dev in lonchera.yaConectados()) {
            val n = try { dev.name } catch (_: SecurityException) { null } ?: continue
            if (dev.address == guardada || n.startsWith("QIMI", true) || n.contains("lunch", true))
                agregarEncontrado(Lonchera.Encontrado(dev, n, -50, true))
        }
        if (guardada != null && !vistos.contains(guardada)) {
            try {
                val dev = BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(guardada)
                if (dev != null) agregarEncontrado(Lonchera.Encontrado(dev, L.t("Guardada", "Saved"), -100, true))
            } catch (_: Exception) {}
        }

        lonchera.alFallarBusqueda = {
            ayudaBusqueda?.visibility = View.VISIBLE
            aviso(L.t("El teléfono pausó la búsqueda. Espera 30 segundos y busca otra vez.", "The phone paused searching. Wait 30 seconds and try again."))
        }
        lonchera.buscar()
        // si en 8 segundos no salió ninguna lonchera, mostrar la ayuda
        lista.postDelayed({
            if (listaBusqueda != null && !encontroLonchera) ayudaBusqueda?.let { it.visibility = View.VISIBLE; it.entrar(0) }
        }, 8000)
    }

    private fun pintarOtros(abierto: Boolean) {
        txtOtros?.text = (if (abierto) "▾  " else "▸  ") + L.t("Otros equipos Bluetooth", "Other Bluetooth devices") + " ($cantidadOtros)"
    }

    private fun agregarEncontrado(e: Lonchera.Encontrado) {
        val lista = listaBusqueda ?: return
        val dir = e.device.address
        if (!vistos.add(dir)) return
        val guardada = dir == prefs.getString("direccion", null)
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = if (e.esLonchera) degradado(t.naranjaClaro, t.naranja, dp(20).toFloat()) else redondo(t.fondo, dp(20).toFloat())
            setOnClickListener {
                prefs.edit().putString("direccion", dir).apply()
                (lista.tag as? Hoja)?.cerrar()
                lonchera.conectar(dir)
            }
            rebote()
        }
        val textos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val blanco = Color.WHITE
        textos.addView(TextView(this).apply {
            text = when {
                guardada -> prefs.getString("nombre", null) ?: L.t("Mi lonchera", "My lunch box")
                e.esLonchera -> L.t("Lonchera", "Lunch box")
                else -> e.nombre
            }
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (e.esLonchera) blanco else t.texto)
        })
        textos.addView(TextView(this).apply {
            text = if (guardada) L.t("Tu lonchera guardada · toca para conectar", "Your saved lunch box · tap to connect") else dir
            textSize = 12f
            setTextColor(if (e.esLonchera) blanco else t.suave)
        })
        item.addView(textos, LinearLayout.LayoutParams(0, -2, 1f))
        if (e.senal > -100) item.addView(TextView(this).apply {
            text = when {
                e.senal > -60 -> L.t("Muy cerca", "Very close")
                e.senal > -80 -> L.t("Cerca", "Close")
                else -> L.t("Lejos", "Far")
            }
            textSize = 12f
            setTextColor(if (e.esLonchera) blanco else t.suave)
        })
        val lp = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        if (e.esLonchera) {
            if (e.senal > -100) encontroLonchera = true
            if (encontroLonchera) ayudaBusqueda?.visibility = View.GONE
            lista.addView(item, lp)
            item.entrar(0)
            item.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        } else {
            val otros = listaOtros ?: return
            otros.addView(item, lp)
            cantidadOtros++
            txtOtros?.visibility = View.VISIBLE
            pintarOtros(otros.visibility == View.VISIBLE)
        }
    }

    // ================= Ajustes =================

    private fun ajustes() {
        val h = Hoja(this, t, L.t("Ajustes", "Settings"))
        val conectado = lonchera.conexion == Lonchera.Conexion.CONECTADO
        h.fila(R.drawable.ic_termometro, L.t("Temperatura", "Temperature"), L.t("Cómo se muestran los grados", "How degrees are shown"),
            derecha = h.interruptor("°C", "°F", fahrenheit) { f ->
                prefs.edit().putBoolean("fahrenheit", f).apply()
                lonchera.fahrenheit = f
                if (lonchera.conexion == Lonchera.Conexion.CONECTADO) lonchera.sincronizarHora()
                lonchera.ultimoEstado?.let { mostrarEstado(it) }
            })
        h.fila(R.drawable.ic_reloj, L.t("Formato de hora", "Time format"), L.t("Cómo se ven las horas", "How times are shown"),
            Color.parseColor("#14B8A6"),
            derecha = h.interruptor("12 h", "24 h", formato24) { es24 ->
                prefs.edit().putBoolean("formato24", es24).apply()
                val st = lonchera.ultimoEstado
                if (st != null) mostrarEstado(st) else pintarTrabajo()
            })
        h.fila(R.drawable.ic_sincronizar, L.t("Sincronizar la hora", "Sync the time"),
            L.t("Pone en la lonchera la hora del teléfono", "Sets the phone's time on the lunch box"), Color.parseColor("#3D8BFF")) {
            if (conectada()) { lonchera.sincronizarHora(); aviso(L.t("Hora sincronizada", "Time synced")) }
        }
        h.fila(R.drawable.ic_lista, L.t("Diagnóstico", "Diagnostics"),
            L.t("Lo que dice la lonchera por Bluetooth", "What the lunch box says over Bluetooth"), Color.parseColor("#8B5CF6")) {
            h.cerrar(); diagnostico()
        }
        h.fila(R.drawable.ic_bluetooth, if (conectado) L.t("Desconectar", "Disconnect") else L.t("Buscar otra lonchera", "Find another lunch box"),
            if (conectado) L.t("Cierra la conexión Bluetooth", "Closes the Bluetooth connection") else L.t("Conectar una lonchera nueva", "Connect a new lunch box"),
            t.verde) {
            h.cerrar()
            if (conectado) lonchera.desconectar() else botonConectar()
        }
        h.fila(R.drawable.ic_basura, L.t("Olvidar esta lonchera", "Forget this lunch box"),
            L.t("Borra la lonchera guardada y su nombre", "Removes the saved lunch box and its name"), t.rojo) {
            h.cerrar()
            lonchera.desconectar()
            prefs.edit().remove("direccion").remove("nombre").apply()
            txtNombre.text = L.t("Mi lonchera", "My lunch box")
            aviso(L.t("Lonchera olvidada", "Lunch box forgotten"))
        }
        h.fila(R.drawable.ic_info, L.t("Acerca de", "About"), "Best-Lunch", t.suave) { h.cerrar(); acercaDe() }
        h.mostrar()
    }

    private fun diagnostico() {
        val h = Hoja(this, t, L.t("Diagnóstico", "Diagnostics"),
            L.t("Mensajes entre el teléfono y la lonchera", "Messages between the phone and the lunch box"))
        h.agregar(TextView(this).apply {
            text = if (registro.isEmpty()) L.t("Todavía no hay mensajes.", "No messages yet.") else registro.takeLast(120).joinToString("\n")
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(t.texto)
            setTextIsSelectable(true)
            background = redondo(t.fondo, dp(18).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        })
        h.botones(L.t("Cerrar", "Close"), L.t("Copiar", "Copy")) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Best-Lunch", registro.joinToString("\n")))
            aviso(L.t("Copiado", "Copied"))
            h.cerrar()
        }
        h.mostrar()
    }

    private fun acercaDe() {
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        val h = Hoja(this, t, "Best-Lunch", L.t("Versión ", "Version ") + version)
        h.agregar(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
        }.also { it.layoutParams = LinearLayout.LayoutParams(dp(96), dp(96)) }.let { icono ->
            FrameLayout(this).apply { addView(icono, FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER)) }
        })
        h.agregar(TextView(this).apply {
            text = L.t("Controla tu lonchera eléctrica por Bluetooth: mantener caliente, calentar y programar la hora de comer.",
                "Control your electric lunch box over Bluetooth: keep warm, heat and schedule your meal time.")
            textSize = 15f
            setTextColor(t.texto)
            gravity = Gravity.CENTER
        }, 12)
        h.agregar(TextView(this).apply {
            text = L.t("Desarrollador: ", "Developer: ") + "Luisell Peña Rodríguez"
            textSize = 14f
            setTextColor(t.suave)
            gravity = Gravity.CENTER
        }, 14)
        h.botones(null, "OK") { h.cerrar() }
        h.mostrar()
    }
}
