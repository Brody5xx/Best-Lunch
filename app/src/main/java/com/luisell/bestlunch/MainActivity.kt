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
    private lateinit var candado: ImageView
    private lateinit var btnConectar: TextView
    private lateinit var btnEncender: ImageView
    private lateinit var anillo: Anillo
    private lateinit var pantalla: PantallaLonchera
    private lateinit var txtPantalla: TextView
    private lateinit var btnDetener: TextView
    private val tarjetas = HashMap<Int, LinearLayout>()

    private var pulso: ObjectAnimator? = null
    private var modoActivo = -1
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
        lonchera.alResponder = { modo, ok -> respuestaTrabajo(modo, ok) }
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
        // candado: la lonchera tiene los botones bloqueados
        candado = ImageView(this).apply {
            setImageResource(R.drawable.ic_candado)
            imageTintList = ColorStateList.valueOf(t.naranja)
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = redondo(t.anilloFondo, dp(14).toFloat())
            visibility = View.GONE
            setOnClickListener {
                aviso(L.t("Los botones de la lonchera están bloqueados. La app la sigue controlando.", "The lunch box buttons are locked. The app can still control it."))
            }
        }
        filaInfo.addView(candado, LinearLayout.LayoutParams(dp(30), dp(30)).apply { leftMargin = dp(8) })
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

        // --- Pantalla de la lonchera (copia en vivo) ---
        pantalla = PantallaLonchera(this).apply { elevation = dp(4).toFloat() }
        col.addView(pantalla, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        txtPantalla = TextView(this).apply {
            textSize = 13f
            setTextColor(t.suave)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        col.addView(txtPantalla)

        // --- Anillo ---
        anillo = Anillo(this).apply {
            colorFondo = t.anilloFondo
            colorTexto = t.texto
            colorSuave = t.suave
        }
        col.addView(anillo, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })

        // --- Botón Detener (justo debajo del círculo para que siempre se vea) ---
        val filaDetener = FrameLayout(this)
        btnDetener = TextView(this).apply {
            text = L.t("Detener", "Stop")
            gravity = Gravity.CENTER
            textSize = 17f
            setTextColor(t.rojo)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.rojo)
            setPadding(dp(30), dp(13), dp(30), dp(13))
            minWidth = dp(200)
            compoundDrawablePadding = dp(8)
            visibility = View.GONE
            setOnClickListener { confirmarDetener() }
            rebote()
        }
        filaDetener.addView(btnDetener, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        col.addView(filaDetener, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        // --- Funciones ---
        val funciones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        funciones.addView(tarjetaModo(Protocolo.MODO_MANTENER, R.drawable.ic_vapor, L.t("Mantener caliente", "Keep warm")) { mantener() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { rightMargin = dp(6) })
        funciones.addView(tarjetaModo(Protocolo.MODO_CALENTAR, R.drawable.ic_fuego, L.t("Calentar", "Heat")) { dialogoCalentar() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { leftMargin = dp(6); rightMargin = dp(6) })
        funciones.addView(tarjetaModo(Protocolo.MODO_PROGRAMADO, R.drawable.ic_reloj, L.t("Minutero", "Timer")) { dialogoProgramar() },
            LinearLayout.LayoutParams(0, dp(150), 1f).apply { leftMargin = dp(6) })
        col.addView(funciones, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })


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
        btnDetener.animate().cancel()
        if (activo && (btnDetener.visibility != View.VISIBLE || btnDetener.alpha < 1f)) {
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
            pintarPantallaSinConexion()
            txtInfo.text = info
            if (filaBateria.visibility == View.VISIBLE)
                filaBateria.animate().alpha(0f).setDuration(200).withEndAction { filaBateria.visibility = View.GONE }.start()
            bateriaAntes = -1
            candado.visibility = View.GONE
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

    /** Pasa el estado de la lonchera a su pantalla copiada */
    private fun pintarPantalla(st: Protocolo.Status, enVivo: Boolean, cuando: Long) {
        val f = st.enFahrenheit
        val consigna = prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C).let { if (f) Math.round(it * 9f / 5f + 32f) else it }
        val rayas = when {
            st.bateriaCruda in 1..4 -> st.bateriaCruda
            else -> ((st.bateria + 12) / 25).coerceIn(0, 4)
        }
        pantalla.enVivo = enVivo
        pantalla.datos = when (st.estado) {
            Protocolo.Estado.PROGRAMADO -> PantallaLonchera.Datos(alarma = true, minutos = st.minutosProgramados,
                timerMin = st.horaComidaMin, temperatura = consigna, fahrenheit = f, rayas = rayas, bloqueada = st.bloqueada)
            Protocolo.Estado.CALENTANDO, Protocolo.Estado.MANTENER -> PantallaLonchera.Datos(calentando = true,
                minutos = st.minutosRestantes, temperatura = st.temperatura, fahrenheit = f, rayas = rayas, bloqueada = st.bloqueada)
            Protocolo.Estado.APAGADA -> PantallaLonchera.Datos(apagada = true)
            else -> PantallaLonchera.Datos(temperatura = st.temperatura, fahrenheit = f, rayas = rayas, bloqueada = st.bloqueada)
        }
        txtPantalla.text = if (enVivo) L.t("En vivo", "Live") else
            L.t("Sin conexión · última actualización: ", "Offline · last update: ") + Avisos.horaTexto(this, cuando)
        txtPantalla.setTextColor(if (enVivo) t.verde else t.suave)
        txtPantalla.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (enVivo) redondo(t.verde, dp(4).toFloat()).apply { setBounds(0, 0, dp(8), dp(8)) } else null, null, null, null)
        txtPantalla.compoundDrawablePadding = dp(6)
    }

    /** Guarda la última foto de la pantalla para mostrarla sin conexión */
    private fun guardarFoto(st: Protocolo.Status) {
        val v = listOf(st.codigo, st.minutosRestantes, st.temperatura, st.horaComidaMin, st.bateria, if (st.cargando) 1 else 0,
            st.banderas, st.minutosProgramados, st.bateriaCruda).joinToString(",")
        prefs.edit().putString("foto_pantalla", v).putLong("foto_cuando", System.currentTimeMillis()).apply()
    }

    private fun fotoGuardada(): Protocolo.Status? {
        val v = prefs.getString("foto_pantalla", null)?.split(",")?.mapNotNull { it.toIntOrNull() } ?: return null
        if (v.size < 9) return null
        return Protocolo.Status(Protocolo.estadoDe(v[0]), v[0], v[1], v[2], v[3], v[4], v[5] == 1, v[6], v[7], v[8])
    }

    private fun pintarPantallaSinConexion() {
        val f = fotoGuardada()
        if (f == null) {
            pantalla.enVivo = false
            pantalla.datos = PantallaLonchera.Datos(rayas = 0)
            txtPantalla.text = L.t("Conecta la lonchera para ver su pantalla", "Connect the lunch box to see its screen")
            txtPantalla.setTextColor(t.suave)
            txtPantalla.setCompoundDrawables(null, null, null, null)
        } else pintarPantalla(f, false, prefs.getLong("foto_cuando", 0L))
    }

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
                btnDetener.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
                btnDetener.background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.verde)
                btnDetener.animate().cancel()
                if (btnDetener.visibility != View.VISIBLE || btnDetener.alpha < 1f) { btnDetener.visibility = View.VISIBLE; btnDetener.entrar(0) }
            }
            ahora < tr.inicioCalorMs -> {
                colores(false)
                tituloHora(horaMs(tr.listaMs))
                val plan = Avisos.plan(this)
                anillo.subtitulo = if (plan != null)
                    (if (plan.encender) L.t("La app la prende a las ", "The app turns it on at ") else L.t("Se programa sola a las ", "Auto-sends at ")) + hora(horaMs(plan.envioMs))
                else L.t("Calienta en ", "Heats in ") + duracion(tr.inicioCalorMs - ahora) + sinConexion
                anillo.activo = true
                anillo.ponerProgreso(0.04f)
                marcarModo(Protocolo.MODO_PROGRAMADO)
                btnRojo()
            }
            conectado && lonchera.ultimoEstado?.estado == Protocolo.Estado.PROGRAMADO -> {
                // el reloj dice que ya debería calentar, pero la lonchera todavía espera
                colores(false)
                tituloHora(horaMs(tr.listaMs))
                anillo.subtitulo = L.t("Por empezar a calentar", "About to start heating")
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
        btnDetener.setCompoundDrawablesRelativeWithIntrinsicBounds(icono(R.drawable.ic_parar, t.rojo), null, null, null)
        btnDetener.background = redondo(t.tarjeta, dp(28).toFloat(), dp(2), t.rojo)
    }

    private fun icono(id: Int, color: Int) = getDrawable(id)?.mutate()?.apply {
        setTint(color)
        setBounds(0, 0, dp(18), dp(18))
    }

    /** Pregunta antes de detener (para no detenerla por accidente) */
    private fun confirmarDetener() {
        val tr = Avisos.trabajo(this)
        if (tr != null && System.currentTimeMillis() >= tr.listaMs) { detener(); return }
        val h = Hoja(this, t, L.t("¿Detener la lonchera?", "Stop the lunch box?"),
            L.t("Se apaga el calentamiento y se cancela el aviso.", "Heating turns off and the reminder is canceled."))
        h.botones(L.t("Seguir", "Keep going"), L.t("Detener", "Stop")) { h.cerrar(); detener() }
        h.mostrar()
    }

    /** Reloj de la pantalla: cada segundo vuelve a calcular el tiempo que falta */
    private val tic = object : Runnable {
        override fun run() {
            if (lonchera.conexion == Lonchera.Conexion.CONECTADO && Avisos.plan(this@MainActivity) != null) enviarPlanSiToca()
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
        val ahora = System.currentTimeMillis()
        if (ahora < p.envioMs) return
        if (p.encender) {
            // la app prende la lonchera ella misma con "Calentar"
            if (ahora > p.comidaMs - 3 * 60_000L) { Avisos.borrarPlan(this); return }
            lonchera.enviar(Protocolo.calentar(p.minutos, p.tempC))
            Avisos.borrarPlan(this)
            Avisos.iniciarTrabajo(this, Protocolo.MODO_CALENTAR, p.minutos, ahora + p.minutos * 60_000L)
            anotar("Plan: la app prendió la lonchera (Calentar ${p.minutos} min)")
            return
        }
        if (ahora > p.comidaMs - p.minutos * 60_000L) { Avisos.borrarPlan(this); return }
        lonchera.sincronizarHora()
        lonchera.enviar(Protocolo.programado(p.minutos, p.tempC, horaMs(p.comidaMs)))
        Avisos.borrarPlan(this)
        Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, p.minutos, p.comidaMs)
    }

    /** Lo que dice la lonchera corrige el trabajo guardado (también si lo prendieron con los botones de la lonchera) */
    private var ultimoReenvio = 0L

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
            Protocolo.Estado.PROGRAMADO -> if (s.horaComidaMin > 0 && !recien) {
                // la hora que tiene guardada la lonchera es la que vale
                val c = Calendar.getInstance()
                val ahoraMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
                val faltan = (s.horaComidaMin - ahoraMin + 1440) % 1440
                val lista = ahora - (c.get(Calendar.SECOND) * 1000L + c.get(Calendar.MILLISECOND)) + faltan * 60_000L
                val min = if (s.minutosProgramados > 0) s.minutosProgramados else (tr?.minutos ?: 30)
                if (tr == null || kotlin.math.abs(tr.listaMs - lista) >= 60_000L || tr.minutos != min) {
                    anotar("Hora de la lonchera: ${hora(s.horaComidaMin)}, $min min")
                    Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, min, lista)
                }
            }
            Protocolo.Estado.LISTO -> {
                // la lonchera no está haciendo nada pero la app creía que sí: alguien lo detuvo en la lonchera
                if (tr != null && !recien && Avisos.plan(this) == null && ahora in tr.inicioCalorMs..(tr.listaMs - 120_000L)) {
                    Avisos.olvidarComida(this)
                }
                // la app cree que hay un Minutero, pero la lonchera NO lo tiene: se lo vuelve a mandar
                else if (tr != null && tr.modo == Protocolo.MODO_PROGRAMADO && Avisos.plan(this) == null && !recien &&
                    ahora < tr.inicioCalorMs - 60_000L && ahora - ultimoReenvio > 60_000L) {
                    ultimoReenvio = ahora
                    val temp = if (Avisos.esDelDiario(this)) Avisos.diario(this).tempC else prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C)
                    if (Avisos.laGuarda(tr.listaMs, tr.minutos, ahora) && tr.listaMs - ahora <= Protocolo.MAX_PROGRAMADO_MIN * 60_000L) {
                        anotar("La lonchera no tiene el Minutero de las ${hora(horaMs(tr.listaMs))}: se lo vuelvo a mandar")
                        lonchera.sincronizarHora()
                        lonchera.enviar(Protocolo.programado(tr.minutos, temp, horaMs(tr.listaMs)))
                        prefs.edit().putLong("trabajo_guardado", ahora).apply()
                    } else if (!Avisos.laGuarda(tr.listaMs, tr.minutos, ahora)) {
                        // ya es muy tarde para el minutero de la lonchera: la app la prende sola
                        anotar("Minutero perdido y ya muy cerca: plan B")
                        Avisos.guardarPlan(this, Avisos.Plan(tr.listaMs, tr.minutos, temp, encender = true))
                    }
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
        guardarFoto(s)
        pintarPantalla(s, lonchera.conexion == Lonchera.Conexion.CONECTADO, System.currentTimeMillis())
        anillo.sufijo = ""
        colores(false)
        btnRojo()
        txtInfo.text = if (s.cargando) L.t("Conectada · cargando", "Connected · charging") else L.t("Conectada", "Connected")
        mostrarBateria(s.bateria, s.cargando)
        val bloq = s.bloqueada
        if (bloq && candado.visibility != View.VISIBLE) {
            candado.visibility = View.VISIBLE
            candado.scaleX = 0f; candado.scaleY = 0f
            candado.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(android.view.animation.OvershootInterpolator(2.5f)).start()
        } else if (!bloq) candado.visibility = View.GONE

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
            Protocolo.Estado.APAGADA -> {
                anillo.titulo = L.t("Apagada", "Off")
                anillo.subtitulo = L.t("Toca el botón de encender", "Tap the power button")
                anillo.activo = false
                anillo.ponerProgreso(0f)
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

    private fun anotar(linea: String) = Registro.anotar(this, linea)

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
        anillo.postDelayed({ lonchera.enviar(Protocolo.pedirEstado()) }, 2500)
        // ¿la lonchera aceptó el trabajo? (calentar o minutero)
        val modo = if (b.size > 3 && b[1] == 0x40.toByte() && b[2] == 0x00.toByte()) b[3].toInt() else -1
        if (modo == Protocolo.MODO_CALENTAR || modo == Protocolo.MODO_PROGRAMADO) {
            anillo.removeCallbacks(revisarAceptado)
            anillo.postDelayed(revisarAceptado, 6000)
        }
    }

    /** La lonchera contestó a un comando de trabajo */
    private fun respuestaTrabajo(modo: Int, ok: Boolean) {
        if (modo < 0) return       // era la respuesta a la hora, no al trabajo
        if (enPrueba) { anotar("   PRUEBA: modo $modo -> " + if (ok) "ACEPTADO" else "RECHAZADO"); return }
        if (!ok && modo != Protocolo.MODO_PARAR) {
            anillo.removeCallbacks(revisarAceptado)
            anotar("Rechazado: modo $modo")
            val tr = Avisos.trabajo(this)
            val ahora = System.currentTimeMillis()
            if (modo == Protocolo.MODO_PROGRAMADO && tr != null && tr.listaMs - ahora > (tr.minutos + 3) * 60_000L) {
                // plan B: la app prende la lonchera ella misma a la hora de empezar
                val plan = Avisos.Plan(tr.listaMs, tr.minutos, prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C), encender = true)
                Avisos.guardarPlan(this, plan)
                anotar("Plan B: la app la prende a las " + hora(horaMs(plan.envioMs)))
                anillo.postDelayed({ pedirSinAhorroBateria() }, 2500)
                pintarTrabajo()
                val h = Hoja(this, t, L.t("Listo, la app se encarga", "Done, the app will handle it"),
                    L.t("La lonchera no acepta su minutero cuando la comida está tan cerca (menos de 1 hora). Por eso no sale en su pantalla, pero la app la va a prender sola a las ",
                        "The lunch box doesn't accept its timer for that time, so the app will turn it on at ") +
                        hora(horaMs(plan.envioMs)) + L.t(". Deja el teléfono cerca y con Bluetooth.", ". Keep the phone nearby with Bluetooth on."))
                h.botones(null, L.t("Entendido", "Got it")) { h.cerrar() }
                h.mostrar()
                return
            }
            rechazado()
        }
    }

    private fun rechazado() {
        Avisos.olvidarComida(this)
        Avisos.borrarPlan(this)
        lonchera.ultimoEstado?.let { mostrarEstado(it) } ?: pintarTrabajo()
        val h = Hoja(this, t, L.t("La lonchera no lo aceptó", "The lunch box didn't accept it"),
            L.t("Pitó pero no guardó el trabajo. Mándame lo que dice Ajustes → Diagnóstico para revisarlo.",
                "It beeped but didn't save the job. Send what Settings → Diagnostics says."))
        h.botones(null, L.t("Entendido", "Got it")) { h.cerrar() }
        h.mostrar()
    }

    /** Si 6 segundos después la lonchera sigue sin hacer nada, no lo aceptó */
    private var enPrueba = false

    /** Prueba cada función unos segundos (siempre la detiene) y anota qué acepta la lonchera */
    private fun hacerPrueba() {
        if (!conectada()) return
        enPrueba = true
        anillo.removeCallbacks(revisarAceptado)
        val c = Calendar.getInstance()
        val ahoraMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        fun comida(mas: Int) = (ahoraMin + mas) % 1440
        val pasos = listOf<Pair<String, () -> ByteArray>>(
            "1 Mantener caliente 60C" to { Protocolo.mantenerCaliente() },
            "2 Calentar 20 min 90C" to { Protocolo.calentar(20, 90) },
            "3 Minutero comida en 65 min, 30 min" to { Protocolo.programado(30, 90, comida(65)) },
            "4 Minutero comida en 55 min, 30 min" to { Protocolo.programado(30, 90, comida(55)) },
            "5 Minutero comida en 60 min, 30 min" to { Protocolo.programado(30, 90, comida(60)) },
            "6 Minutero comida en 50 min, 20 min" to { Protocolo.programado(20, 90, comida(50)) }
        )
        aviso(L.t("Haciendo la prueba (unos 40 segundos)...", "Running the test (about 40 seconds)..."))
        anotar("===== PRUEBA ===== hora del teléfono " + hora(ahoraMin))
        lonchera.sincronizarHora()
        var retraso = 1500L
        for ((nombre, cmd) in pasos) {
            anillo.postDelayed({ anotar("PRUEBA $nombre"); lonchera.enviar(cmd()) }, retraso)
            anillo.postDelayed({ lonchera.enviar(Protocolo.pedirEstado()) }, retraso + 2000)
            anillo.postDelayed({ lonchera.enviar(Protocolo.parar()) }, retraso + 4000)
            retraso += 6500
        }
        anillo.postDelayed({
            lonchera.enviar(Protocolo.parar())
            enPrueba = false
            anotar("===== FIN DE LA PRUEBA =====")
            val h = Hoja(this, t, L.t("Prueba terminada", "Test finished"),
                L.t("La lonchera quedó detenida. Abre Diagnóstico, toca Copiar y mándamelo.", "The lunch box is stopped. Open Diagnostics, tap Copy and send it."))
            h.botones(null, L.t("Abrir diagnóstico", "Open diagnostics")) { h.cerrar(); diagnostico() }
            h.mostrar()
        }, retraso + 1000)
    }

    private val revisarAceptado = Runnable {
        val st = lonchera.ultimoEstado
        if (lonchera.conexion == Lonchera.Conexion.CONECTADO && st != null && st.estado == Protocolo.Estado.LISTO) {
            anotar("La lonchera no aceptó el trabajo (sigue en Lista)")
            Avisos.olvidarComida(this)
            mostrarEstado(st)
            val h = Hoja(this, t, L.t("La lonchera no lo aceptó", "The lunch box didn't accept it"),
                L.t("Pitó pero no guardó el trabajo. Revisa que la lonchera esté encendida y sin bloqueo, y vuelve a intentarlo. Si sigue pasando, mándame lo que dice Ajustes → Diagnóstico.",
                    "It beeped but didn't save the job. Make sure it's on and unlocked, then try again. If it keeps happening, send what Settings → Diagnostics says."))
            h.botones(null, L.t("Entendido", "Got it")) { h.cerrar() }
            h.mostrar()
        }
    }

    /** Para que la app pueda prender la lonchera con la pantalla apagada, Android no la debe dormir */
    private fun pedirSinAhorroBateria() {
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        anotar("La app está en ahorro de batería: se pide quitarlo")
        val h = Hoja(this, t, L.t("Un permiso importante", "An important permission"),
            L.t("Para que la app pueda prender la lonchera sola con la pantalla apagada, el teléfono no la debe poner a dormir. En la ventana que sale, toca Permitir.",
                "So the app can turn the lunch box on by itself with the screen off, the phone must not put it to sleep. Tap Allow in the next window."))
        h.botones(L.t("Ahora no", "Not now"), L.t("Continuar", "Continue")) {
            h.cerrar()
            try {
                @android.annotation.SuppressLint("BatteryLife")
                val i = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))
                startActivity(i)
            } catch (_: Exception) {
                try { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
            }
        }
        h.mostrar()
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
        if (Avisos.esDelDiario(this)) {
            // se cancela solo esta comida; el horario sigue para los próximos días
            val p = Avisos.plan(this)
            Avisos.saltarDiario(this, maxOf(p?.comidaMs ?: 0L, tr?.listaMs ?: 0L))
        }
        Avisos.borrarPlan(this)
        Avisos.olvidarComida(this)
        anillo.postDelayed({ Avisos.siguienteDiario(this); pintarTrabajo() }, 1500)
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
            // displayedValues en vez de formatter: así el número del medio se ve desde el principio
            displayedValues = (min..max).map { formato(it) }.toTypedArray()
            value = valor.coerceIn(min, max)
            wrapSelectorWheel = false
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

    /** Una hora posible para comer (cada 5 minutos) */
    private data class Turno(val ms: Long, val texto: String)

    /** Horas de una sección: 0 = próximas 5 h, 1 = más tarde hoy, 2 = mañana */
    private fun turnos(seccion: Int, minutosCalentar: Int): List<Turno> {
        val ahora = System.currentTimeMillis()
        val paso = 5 * 60_000L
        val cal = Calendar.getInstance().apply { set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val finHoy = (cal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 55) }.timeInMillis
        val limite5h = ahora + Protocolo.MAX_PROGRAMADO_MIN * 60_000L
        // la lonchera necesita unos minutos antes de empezar a calentar
        val primero = ((ahora + minutosCalentar * 60_000L + 5 * 60_000L + paso - 1) / paso) * paso
        val (desde, hasta) = when (seccion) {
            0 -> primero to minOf(limite5h, finHoy + 24 * 3600_000L)
            1 -> maxOf(primero, ((limite5h / paso) + 1) * paso) to finHoy
            else -> {
                val m = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
                maxOf(m, primero, ((limite5h / paso) + 1) * paso) to m + 24 * 3600_000L - paso
            }
        }
        val lista = ArrayList<Turno>()
        var x = desde
        while (x <= hasta) { lista.add(Turno(x, hora(horaMs(x)))); x += paso }
        return lista
    }

    /** Selector de 3 o más opciones con una pastilla que se desliza */
    private fun segmentos(opciones: List<String>, inicial: Int, alCambiar: (Int) -> Unit): FrameLayout {
        val caja = FrameLayout(this).apply { background = redondo(t.fondo, dp(22).toFloat()) }
        val pastilla = View(this).apply { background = degradado(t.naranjaClaro, t.naranja, dp(19).toFloat()) }
        caja.addView(pastilla, FrameLayout.LayoutParams(0, dp(38)).apply { topMargin = dp(3); leftMargin = dp(3) })
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val textos = ArrayList<TextView>()
        var actual = inicial
        fun pintar(animar: Boolean) {
            val ancho = (caja.width - dp(6)) / opciones.size
            if (ancho <= 0) return
            pastilla.layoutParams = (pastilla.layoutParams as FrameLayout.LayoutParams).apply { width = ancho }
            val x = (ancho * actual).toFloat()
            if (animar) pastilla.animate().translationX(x).setDuration(280).setInterpolator(android.view.animation.OvershootInterpolator(1.2f)).start()
            else pastilla.translationX = x
            textos.forEachIndexed { k, tv -> tv.setTextColor(if (k == actual) Color.WHITE else t.suave) }
        }
        opciones.forEachIndexed { k, o ->
            val tv = TextView(this).apply {
                text = o
                gravity = Gravity.CENTER
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setOnClickListener {
                    if (actual == k || !isEnabled) return@setOnClickListener
                    actual = k
                    pintar(true)
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    alCambiar(k)
                }
            }
            textos.add(tv)
            fila.addView(tv, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        caja.addView(fila, FrameLayout.LayoutParams(-1, dp(44)))
        caja.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pintar(false) }
        caja.tag = textos
        return caja
    }

    private fun dialogoProgramar() {
        if (!conectada()) return
        val minutos = selector(Protocolo.MIN_CALENTAR, Protocolo.MAX_CALENTAR, prefs.getInt("min_calentar", 30)) { "$it min" }
        val temp = selector(Protocolo.TEMP_MIN_C, Protocolo.TEMP_MAX_C, prefs.getInt("temp", Protocolo.TEMP_DEFECTO_C)) { grados(it) }

        // ruedita de horas (cada 5 minutos) con íconos
        val rueda = RuedaHoras(this, t)
        val verde = t.verde
        val info = TextView(this).apply {
            textSize = 14f
            setTextColor(t.texto)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(4))
            compoundDrawablePadding = dp(4)
        }
        var seccion = 0
        var lista: List<Turno> = emptyList()

        fun laGuarda(ms: Long) = Avisos.laGuarda(ms, minutos.value)

        fun explicar() {
            val tr = lista.getOrNull(rueda.valor) ?: run { info.text = ""; return }
            val inicio = tr.ms - minutos.value * 60_000L
            val faltan = tr.ms - System.currentTimeMillis()
            val hastaInicio = inicio - System.currentTimeMillis()
            val linea1 = L.t("Empieza a calentar a las ", "Starts heating at ") + hora(horaMs(inicio)) +
                (if (hastaInicio > 60_000L) " (" + L.t("en ", "in ") + duracion(hastaInicio) + ")" else "")
            val guarda = laGuarda(tr.ms)
            val linea2 = when {
                faltan > Protocolo.MAX_PROGRAMADO_MIN * 60_000L -> L.t("La lonchera lo guarda. La app se lo manda a las ", "The lunch box stores it. The app sends it at ") +
                    hora(horaMs(tr.ms - Avisos.VENTANA_MIN * 60_000L))
                guarda -> L.t("La lonchera lo guarda y sale en su pantalla", "The lunch box stores it and shows it")
                else -> L.t("Muy cerca para la lonchera: la app la prende a las ", "Too soon for the lunch box: the app turns it on at ") + hora(horaMs(inicio))
            }
            info.text = linea1 + "\n" + linea2
            info.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icono(if (guarda) R.drawable.ic_guardado else R.drawable.ic_rayo,
                if (guarda) verde else t.naranja)?.apply { setBounds(0, 0, dp(26), dp(26)) }, null, null)
        }

        fun cargar(sec: Int, buscarMin: Int?) {
            val anterior = lista.getOrNull(rueda.valor)?.ms
            lista = turnos(sec, minutos.value)
            rueda.items = lista.map {
                if (laGuarda(it.ms)) RuedaHoras.Item(it.texto, R.drawable.ic_guardado, verde)
                else RuedaHoras.Item(it.texto, R.drawable.ic_rayo, t.naranja)
            }
            if (lista.isEmpty()) { info.text = L.t("No hay horas en esta sección", "No times in this section"); info.setCompoundDrawables(null, null, null, null); return }
            var idx = 0
            if (anterior != null) idx = lista.indexOfFirst { it.ms == anterior }.coerceAtLeast(0)
            if (buscarMin != null) lista.indexOfFirst { horaMs(it.ms) == buscarMin }.let { if (it >= 0) idx = it }
            rueda.ponerValor(idx)
            explicar()
        }

        // leyenda de los dos íconos
        fun leyendaItem(ic: Int, color: Int, txt: String) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(this@MainActivity).apply {
                setImageResource(ic); imageTintList = ColorStateList.valueOf(color)
                background = redondo((color and 0x00FFFFFF) or 0x30000000, dp(12).toFloat())
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(TextView(this@MainActivity).apply { text = txt; textSize = 12f; setTextColor(t.suave); setPadding(dp(6), 0, 0, 0) })
        }
        val leyenda = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(8))
            addView(leyendaItem(R.drawable.ic_guardado, verde, L.t("La lonchera lo guarda", "Lunch box stores it")))
            addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(14), 1))
            addView(leyendaItem(R.drawable.ic_rayo, t.naranja, L.t("La app la prende", "App turns it on")))
        }

        // sección donde cae la última hora usada
        val guardada = prefs.getInt("hora_comida", -1)
        if (guardada >= 0) for (sec in 0..2) {
            if (turnos(sec, minutos.value).any { horaMs(it.ms) == guardada }) { seccion = sec; break }
        }

        val tabs = segmentos(listOf(L.t("Próximas 5 h", "Next 5 h"), L.t("Más tarde", "Later today"), L.t("Mañana", "Tomorrow")), seccion) { k ->
            seccion = k
            rueda.alpha = 0f
            rueda.translationY = dp(14).toFloat()
            cargar(k, null)
            rueda.animate().alpha(1f).translationY(0f).setDuration(260).start()
        }
        // si ya no quedan horas hoy después de 5 h, esa pestaña se ve apagada
        @Suppress("UNCHECKED_CAST")
        (tabs.tag as List<TextView>)[1].let { tv -> if (turnos(1, minutos.value).isEmpty()) { tv.isEnabled = false; tv.alpha = 0.35f } }

        cargar(seccion, if (guardada >= 0) guardada else null)
        rueda.alCambiar = { explicar() }
        minutos.setOnValueChangedListener { v, _, _ -> v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); cargar(seccion, null) }

        val h = Hoja(this, t, L.t("Minutero", "Timer"), L.t("La comida estará lista a la hora que elijas", "Your meal will be ready at the time you pick"))
        h.agregar(tabs)
        h.agregar(caja(L.t("Hora de comer", "Meal time"), LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rueda, LinearLayout.LayoutParams(-1, -2))
            addView(info)
            addView(leyenda)
        }), 12)
        h.agregar(dosCajas(caja(L.t("Calentar", "Heat for"), minutos), caja(L.t("Temperatura", "Temperature"), temp)), 12)
        h.botones(L.t("Cancelar", "Cancel"), L.t("Programar", "Schedule")) {
            val tr = lista.getOrNull(rueda.valor) ?: return@botones
            val faltan = ((tr.ms - System.currentTimeMillis()) / 60_000L).toInt()
            if (faltan < minutos.value + 3) {
                aviso(L.t("No da tiempo de calentar antes de esa hora", "Not enough time to heat before then"))
                cargar(seccion, null)
                return@botones
            }
            val comida = horaMs(tr.ms)
            prefs.edit().putInt("hora_comida", comida).putInt("min_calentar", minutos.value).putInt("temp", temp.value).apply()
            h.cerrar()
            pedirNotificaciones()
            if (faltan <= Protocolo.MAX_PROGRAMADO_MIN) {
                // la lonchera lo acepta directo
                Avisos.borrarPlan(this)
                Avisos.iniciarTrabajo(this, Protocolo.MODO_PROGRAMADO, minutos.value, tr.ms)
                lonchera.sincronizarHora()
                mandar(Protocolo.programado(minutos.value, temp.value, comida),
                    L.t("Comida programada para las ", "Meal scheduled for ") + hora(comida))
            } else {
                // más de 5 horas: la app lo guarda y se lo manda sola a la lonchera más tarde
                Avisos.guardarPlan(this, Avisos.Plan(tr.ms, minutos.value, temp.value))
                anillo.postDelayed({ pedirSinAhorroBateria() }, 1200)
                aviso(L.t("Comida programada para las ", "Meal scheduled for ") + hora(comida) +
                    if (seccion == 2) L.t(" de mañana", " tomorrow") else "")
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
        val d = Avisos.diario(this)
        h.fila(R.drawable.ic_calendario, L.t("Horario fijo", "Fixed schedule"),
            if (d.activo) resumenDiario(d) else L.t("Apagado · la lonchera se programa sola", "Off · the lunch box sets itself up"),
            Color.parseColor("#F59E0B")) { h.cerrar(); dialogoDiario() }
        h.fila(R.drawable.ic_campana, L.t("Avisar 5 min antes", "Notify 5 min before"),
            L.t("Una notificación antes de que esté lista", "A notification before it's ready"), Color.parseColor("#EC4899"),
            derecha = h.interruptor("No", L.t("Sí", "Yes"), prefs.getBoolean("aviso_antes", true)) { si ->
                prefs.edit().putBoolean("aviso_antes", si).apply()
                Avisos.trabajo(this)?.let { tr -> if (tr.listaMs > System.currentTimeMillis()) Avisos.esperarComida(this, tr.listaMs) }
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

    private val letrasDias get() = if (L.t("es", "en") == "es") listOf("D", "L", "M", "X", "J", "V", "S") else listOf("S", "M", "T", "W", "T", "F", "S")

    private fun resumenDiario(d: Avisos.Diario): String {
        val dias = when (d.dias) {
            0b1111111 -> L.t("Todos los días", "Every day")
            0b0111110 -> L.t("Lunes a viernes", "Monday to Friday")
            0b1000001 -> L.t("Fines de semana", "Weekends")
            else -> (1..7).map { it % 7 }.filter { d.tiene(it) }.joinToString(" ") { letrasDias[it] }
        }
        return "$dias · " + hora(d.comidaMin)
    }

    private fun dialogoDiario() {
        val d = Avisos.diario(this)
        var dias = d.dias
        var activo = d.activo
        val h = Hoja(this, t, L.t("Horario fijo", "Fixed schedule"),
            L.t("Tu comida lista a la misma hora los días que elijas. La app programa la lonchera sola.",
                "Your meal ready at the same time on the days you pick. The app sets up the lunch box by itself."))
        h.fila(R.drawable.ic_calendario, L.t("Activado", "On"), null, Color.parseColor("#F59E0B"),
            derecha = h.interruptor("No", L.t("Sí", "Yes"), activo) { activo = it })

        // días: L M X J V S D (lunes primero)
        val filaDias = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (k in 1..7) {
            val dia = k % 7
            val b = TextView(this).apply {
                text = letrasDias[dia]
                gravity = Gravity.CENTER
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            fun pintar() {
                val on = dias and (1 shl dia) != 0
                b.background = if (on) degradado(t.naranjaClaro, t.naranja, dp(21).toFloat()) else redondo(t.fondo, dp(21).toFloat(), dp(1), t.borde)
                b.setTextColor(if (on) Color.WHITE else t.suave)
            }
            pintar()
            b.setOnClickListener {
                dias = dias xor (1 shl dia)
                pintar()
                it.animate().scaleX(1.18f).scaleY(1.18f).setDuration(110).withEndAction { it.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }.start()
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            filaDias.addView(b, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        }
        h.agregar(filaDias, 4)

        @Suppress("InflateParams")
        val reloj = layoutInflater.inflate(R.layout.reloj, null) as TimePicker
        reloj.setIs24HourView(formato24)
        reloj.hour = d.comidaMin / 60
        reloj.minute = d.comidaMin % 60
        val minutos = selector(Protocolo.MIN_CALENTAR, Protocolo.MAX_CALENTAR, d.minutos) { "$it min" }
        val temp = selector(Protocolo.TEMP_MIN_C, Protocolo.TEMP_MAX_C, d.tempC) { grados(it) }
        h.agregar(caja(L.t("Hora de comer", "Meal time"), reloj), 14)
        h.agregar(dosCajas(caja(L.t("Calentar", "Heat for"), minutos), caja(L.t("Temperatura", "Temperature"), temp)), 12)
        h.agregar(TextView(this).apply {
            text = L.t("Unas 4 horas y media antes de comer, el teléfono tiene que estar cerca de la lonchera y con Bluetooth para mandarle el horario.",
                "About 4.5 hours before the meal, keep the phone near the lunch box with Bluetooth on so it can send the schedule.")
            textSize = 13f
            setTextColor(t.suave)
        }, 12)
        h.botones(L.t("Cancelar", "Cancel"), L.t("Guardar", "Save")) {
            if (activo && dias == 0) { aviso(L.t("Elige al menos un día", "Pick at least one day")); return@botones }
            val nuevo = Avisos.Diario(activo, reloj.hour * 60 + reloj.minute, dias, minutos.value, temp.value)
            pedirNotificaciones()
            Avisos.guardarDiario(this, nuevo)
            if (activo) anillo.postDelayed({ pedirSinAhorroBateria() }, 1200)
            h.cerrar()
            if (activo) {
                val prox = Avisos.plan(this)
                aviso(if (prox != null) L.t("Próxima comida: ", "Next meal: ") + Avisos.horaTexto(this, prox.comidaMs) + " · " +
                    java.text.SimpleDateFormat("EEE d", java.util.Locale.getDefault()).format(java.util.Date(prox.comidaMs))
                    else L.t("Horario guardado", "Schedule saved"))
                lonchera.ultimoEstado?.let { mostrarEstado(it) } ?: pintarTrabajo()
                if (lonchera.conexion == Lonchera.Conexion.CONECTADO) enviarPlanSiToca()
            } else aviso(L.t("Horario apagado", "Schedule off"))
        }
        h.mostrar()
    }

    private fun diagnostico() {
        val h = Hoja(this, t, L.t("Diagnóstico", "Diagnostics"),
            L.t("Mensajes entre el teléfono y la lonchera", "Messages between the phone and the lunch box"))
        h.agregar(TextView(this).apply {
            val reg = Registro.leer(this@MainActivity)
            text = if (reg.isEmpty()) L.t("Todavía no hay mensajes.", "No messages yet.") else reg.takeLast(150).joinToString("\n")
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(t.texto)
            setTextIsSelectable(true)
            background = redondo(t.fondo, dp(18).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        })
        if (lonchera.conexion == Lonchera.Conexion.CONECTADO) h.agregar(h.boton(L.t("Hacer prueba de funciones", "Run function test"), false) {
            h.cerrar(); hacerPrueba()
        }.apply { minHeight = dp(52) }, 12)
        h.botones(L.t("Cerrar", "Close"), L.t("Copiar", "Copy")) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            // solo lo importante (sin las preguntas de estado repetidas) para que quepa
            val reg = Registro.leer(this).filterNot { it.contains("-> 02 51 0B 03") }
            cm.setPrimaryClip(ClipData.newPlainText("Best-Lunch", reg.takeLast(400).joinToString("\n")))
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
