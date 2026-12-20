package com.luisell.bestlunch

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

/** Ícono de batería animado: se llena suave, cambia de color, parpadea si está baja y muestra un rayo al cargar */
class Bateria(ctx: Context) : View(ctx) {

    var colorBorde = Color.parseColor("#A59C94")
    private val verde = Color.parseColor("#2DBE6C")
    private val naranja = Color.parseColor("#FF9A3D")
    private val rojo = Color.parseColor("#E5484D")

    private var nivel = 0f          // 0..1 dibujado ahora
    private var destino = 0f
    private var cargando = false
    private var fase = 0f
    private val d = resources.displayMetrics.density

    private val pBorde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * d }
    private val pRelleno = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pRayo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val r = RectF()
    private val rayo = Path()
    private var animNivel: ValueAnimator? = null

    private val latido = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { fase = it.animatedValue as Float; invalidate() }
    }

    /** porciento 0..100; animado */
    fun poner(porciento: Int, carga: Boolean) {
        cargando = carga
        destino = (porciento.coerceIn(0, 100)) / 100f
        animNivel?.cancel()
        animNivel = ValueAnimator.ofFloat(nivel, destino).apply {
            duration = 900
            interpolator = DecelerateInterpolator()
            addUpdateListener { nivel = it.animatedValue as Float; invalidate() }
            start()
        }
        val animar = cargando || destino <= 0.25f
        if (animar && !latido.isStarted) latido.start()
        if (!animar && latido.isStarted) { latido.cancel(); fase = 0f }
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((30 * d).toInt(), (16 * d).toInt())

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        latido.cancel()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val punta = 3f * d
        val m = pBorde.strokeWidth / 2f
        // cuerpo
        r.set(m, m, w - punta - m, h - m)
        pBorde.color = colorBorde
        c.drawRoundRect(r, 4f * d, 4f * d, pBorde)
        // puntita
        pRelleno.color = colorBorde
        pRelleno.alpha = 255
        c.drawRoundRect(w - punta, h * 0.32f, w, h * 0.68f, 1.5f * d, 1.5f * d, pRelleno)

        // relleno
        val color = when {
            nivel > 0.5f -> verde
            nivel > 0.25f -> naranja
            else -> rojo
        }
        val pad = 3f * d
        var nivelVisto = nivel
        if (cargando) {
            // ola que va subiendo mientras carga
            nivelVisto = nivel + (1f - nivel) * fase * 0.6f
        }
        val ancho = (r.width() - pad * 2) * nivelVisto.coerceIn(0f, 1f)
        pRelleno.color = if (cargando) verde else color
        pRelleno.alpha = when {
            !cargando && destino <= 0.25f -> (110 + 145 * kotlin.math.abs(1f - fase * 2f)).toInt() // parpadeo
            cargando -> (200 - 80 * fase).toInt()
            else -> 255
        }
        if (ancho > 0.5f) c.drawRoundRect(r.left + pad, r.top + pad, r.left + pad + ancho, r.bottom - pad, 2f * d, 2f * d, pRelleno)

        // rayo cuando carga
        if (cargando) {
            val cx = r.centerX()
            val cy = r.centerY()
            val s = h * 0.36f
            rayo.reset()
            rayo.moveTo(cx + s * 0.15f, cy - s)
            rayo.lineTo(cx - s * 0.55f, cy + s * 0.12f)
            rayo.lineTo(cx - s * 0.05f, cy + s * 0.12f)
            rayo.lineTo(cx - s * 0.15f, cy + s)
            rayo.lineTo(cx + s * 0.55f, cy - s * 0.12f)
            rayo.lineTo(cx + s * 0.05f, cy - s * 0.12f)
            rayo.close()
            pRayo.setShadowLayer(2f * d, 0f, 0f, Color.parseColor("#66000000"))
            c.drawPath(rayo, pRayo)
        }
    }
}
