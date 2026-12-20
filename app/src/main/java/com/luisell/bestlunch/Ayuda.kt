package com.luisell.bestlunch

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import java.util.Locale

/** Textos en español o inglés según el idioma del teléfono */
object L {
    private val es = Locale.getDefault().language == "es"
    fun t(espanol: String, ingles: String) = if (es) espanol else ingles
}

/** Colores claros u oscuros según el modo del teléfono */
class Tema(ctx: Context) {
    val oscuro = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val fondo = Color.parseColor(if (oscuro) "#151311" else "#FBF7F3")
    val tarjeta = Color.parseColor(if (oscuro) "#221F1C" else "#FFFFFF")
    val borde = Color.parseColor(if (oscuro) "#34302C" else "#EDE6DF")
    val texto = Color.parseColor(if (oscuro) "#F5F0EB" else "#1E1B18")
    val suave = Color.parseColor(if (oscuro) "#A59C94" else "#8A817A")
    val anilloFondo = Color.parseColor(if (oscuro) "#2E2A26" else "#F1EAE3")
    val naranja = Color.parseColor("#FF6A25")
    val naranjaClaro = Color.parseColor("#FF9A3D")
    val verde = Color.parseColor("#2DBE6C")
    val rojo = Color.parseColor("#E5484D")
    val gris = Color.parseColor("#B8AEA5")
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun redondo(color: Int, radio: Float, borde: Int = 0, colorBorde: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radio
    if (borde > 0) setStroke(borde, colorBorde)
}

fun degradado(a: Int, b: Int, radio: Float) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(a, b)).apply {
    cornerRadius = radio
}

/** Al tocar se hace un poquito más chico y rebota al soltar */
fun View.rebote() {
    setOnTouchListener { v, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(3f)).start()
        }
        false
    }
}

/** Entrada suave: aparece y sube un poco */
fun View.entrar(retraso: Long) {
    alpha = 0f
    translationY = context.dp(24).toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(retraso).setDuration(450)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
}
