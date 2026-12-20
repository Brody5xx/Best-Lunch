package com.luisell.bestlunch

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Hoja bonita que sube desde abajo (reemplaza las ventanas grises) */
class Hoja(private val a: Activity, private val t: Tema, titulo: String, subtitulo: String? = null) {

    private val d = Dialog(a)
    private val raiz = FrameLayout(a)
    private val panel = LinearLayout(a)
    val cuerpo = LinearLayout(a)
    private val botones = LinearLayout(a)
    var alCerrar: (() -> Unit)? = null
    private var cerrando = false

    init {
        panel.orientation = LinearLayout.VERTICAL
        val r = a.dp(30).toFloat()
        panel.background = GradientDrawable().apply {
            setColor(t.tarjeta)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        panel.setPadding(a.dp(22), a.dp(10), a.dp(22), a.dp(26))
        panel.isClickable = true

        // rayita para arrastrar
        panel.addView(View(a).apply { background = redondo(t.borde, a.dp(3).toFloat()) },
            LinearLayout.LayoutParams(a.dp(44), a.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = a.dp(16) })

        panel.addView(TextView(a).apply {
            text = titulo
            textSize = 24f
            setTextColor(t.texto)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        })
        if (subtitulo != null) panel.addView(TextView(a).apply {
            text = subtitulo
            textSize = 14f
            setTextColor(t.suave)
            setPadding(0, a.dp(4), 0, 0)
        })

        cuerpo.orientation = LinearLayout.VERTICAL
        val sc = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(cuerpo) }
        panel.addView(sc, LinearLayout.LayoutParams(-1, -2, 1f).apply { topMargin = a.dp(16) })

        botones.orientation = LinearLayout.HORIZONTAL
        botones.visibility = View.GONE
        panel.addView(botones, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(18) })

        raiz.setBackgroundColor(Color.parseColor("#99000000"))
        raiz.setOnClickListener { cerrar() }
        raiz.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        d.setContentView(raiz)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.setOnKeyListener { _, code, e ->
            if (code == android.view.KeyEvent.KEYCODE_BACK && e.action == android.view.KeyEvent.ACTION_UP) { cerrar(); true } else false
        }
        d.setOnDismissListener { alCerrar?.invoke() }
    }

    /** Limita el alto para que nunca tape toda la pantalla */
    private fun limitarAlto() {
        val max = (a.resources.displayMetrics.heightPixels * 0.85f).toInt()
        panel.measure(View.MeasureSpec.makeMeasureSpec(a.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        if (panel.measuredHeight > max) panel.layoutParams = (panel.layoutParams as FrameLayout.LayoutParams).apply { height = max }
    }

    fun mostrar(): Hoja {
        limitarAlto()
        d.show()
        raiz.alpha = 0f
        raiz.animate().alpha(1f).setDuration(220).start()
        panel.translationY = a.dp(500).toFloat()
        panel.animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(2.2f)).start()
        // las filas entran una por una
        for (i in 0 until cuerpo.childCount) cuerpo.getChildAt(i).entrar(60L + 45L * i)
        return this
    }

    fun cerrar() {
        if (cerrando) return
        cerrando = true
        raiz.animate().alpha(0f).setDuration(240).start()
        panel.animate().translationY(panel.height.toFloat() + a.dp(40)).setDuration(240)
            .setInterpolator(DecelerateInterpolator()).withEndAction { try { d.dismiss() } catch (_: Exception) {} }.start()
    }

    // ---------- Piezas ----------

    /** Fila con ícono de color, título, explicación y algo a la derecha */
    fun fila(icono: Int, titulo: String, sub: String? = null, colorIcono: Int = t.naranja,
             derecha: View? = null, flecha: Boolean = true, alTocar: (() -> Unit)? = null): LinearLayout {
        val f = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
            background = redondo(t.fondo, a.dp(20).toFloat())
            if (alTocar != null) { setOnClickListener { alTocar() }; rebote() }
        }
        f.addView(ImageView(a).apply {
            setImageResource(icono)
            imageTintList = ColorStateList.valueOf(colorIcono)
            setPadding(a.dp(9), a.dp(9), a.dp(9), a.dp(9))
            background = redondo((colorIcono and 0x00FFFFFF) or 0x24000000, a.dp(14).toFloat())
        }, LinearLayout.LayoutParams(a.dp(42), a.dp(42)).apply { rightMargin = a.dp(14) })
        val textos = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        textos.addView(TextView(a).apply {
            text = titulo
            textSize = 16f
            setTextColor(t.texto)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        if (sub != null) textos.addView(TextView(a).apply {
            text = sub
            textSize = 13f
            setTextColor(t.suave)
        })
        f.addView(textos, LinearLayout.LayoutParams(0, -2, 1f))
        if (derecha != null) f.addView(derecha)
        else if (flecha && alTocar != null) f.addView(ImageView(a).apply {
            setImageResource(R.drawable.ic_flecha)
            imageTintList = ColorStateList.valueOf(t.suave)
        }, LinearLayout.LayoutParams(a.dp(22), a.dp(22)))
        cuerpo.addView(f, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = a.dp(10) })
        return f
    }

    fun agregar(v: View, arriba: Int = 0) {
        cuerpo.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(arriba) })
    }

    /** Botones de abajo: uno suave y uno naranja */
    fun botones(secundario: String?, principal: String?, alPrincipal: (() -> Unit)?) {
        botones.visibility = View.VISIBLE
        if (secundario != null) botones.addView(boton(secundario, false) { cerrar() },
            LinearLayout.LayoutParams(0, a.dp(54), 1f).apply { if (principal != null) rightMargin = a.dp(6) })
        if (principal != null) botones.addView(boton(principal, true) { alPrincipal?.invoke() },
            LinearLayout.LayoutParams(0, a.dp(54), 1f).apply { if (secundario != null) leftMargin = a.dp(6) })
    }

    fun boton(texto: String, principal: Boolean, alTocar: () -> Unit) = TextView(a).apply {
        text = texto
        gravity = Gravity.CENTER
        textSize = 16f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(if (principal) Color.WHITE else t.texto)
        background = if (principal) degradado(t.naranjaClaro, t.naranja, a.dp(27).toFloat())
            else redondo(t.fondo, a.dp(27).toFloat(), a.dp(1), t.borde)
        setOnClickListener { alTocar() }
        rebote()
    }

    /** Selector de dos opciones con una bolita que se desliza */
    fun interruptor(izq: String, der: String, derActivo: Boolean, alCambiar: (Boolean) -> Unit): FrameLayout {
        val ancho = a.dp(104)
        val alto = a.dp(38)
        val caja = FrameLayout(a).apply { background = redondo(t.anilloFondo, alto / 2f) }
        val bola = View(a).apply { background = degradado(t.naranjaClaro, t.naranja, alto / 2f) }
        caja.addView(bola, FrameLayout.LayoutParams(ancho / 2 - a.dp(4), alto - a.dp(8)).apply { leftMargin = a.dp(4); topMargin = a.dp(4) })
        val fila = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        val tI = TextView(a).apply { text = izq; gravity = Gravity.CENTER; textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        val tD = TextView(a).apply { text = der; gravity = Gravity.CENTER; textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        fila.addView(tI, LinearLayout.LayoutParams(0, -1, 1f))
        fila.addView(tD, LinearLayout.LayoutParams(0, -1, 1f))
        caja.addView(fila, FrameLayout.LayoutParams(-1, -1))
        var estado = derActivo
        fun pintar(animar: Boolean) {
            val x = if (estado) (ancho / 2 - a.dp(4)).toFloat() else 0f
            if (animar) bola.animate().translationX(x).setDuration(260).setInterpolator(OvershootInterpolator(1.6f)).start()
            else bola.translationX = x
            tI.setTextColor(if (!estado) Color.WHITE else t.suave)
            tD.setTextColor(if (estado) Color.WHITE else t.suave)
        }
        pintar(false)
        caja.setOnClickListener {
            estado = !estado
            pintar(true)
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            alCambiar(estado)
        }
        caja.layoutParams = LinearLayout.LayoutParams(ancho, alto)
        return caja
    }
}
