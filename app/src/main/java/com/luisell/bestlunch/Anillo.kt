package com.luisell.bestlunch

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** El círculo grande de la pantalla: muestra el progreso, el tiempo y vapor animado */
class Anillo(ctx: Context) : View(ctx) {

    var colorFondo = Color.parseColor("#EEE7E0")
    var colorTexto = Color.parseColor("#1E1B18")
    var colorSuave = Color.parseColor("#8A817A")
    var colorA = Color.parseColor("#FF9A3D")
    var colorB = Color.parseColor("#FF5A1F")

    var titulo = "--"
    var subtitulo = ""
    /** "AM"/"PM" que se dibuja más chiquito al lado de la hora */
    var sufijo = ""
    var activo = false
        set(v) {
            if (field == v) return
            field = v
            if (v) giro.start() else { giro.cancel(); fase = 0f }
            invalidate()
        }

    private var progreso = 0f
    private var fase = 0f
    private val d = resources.displayMetrics.density

    private val pFondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pArco = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pPunto = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pVapor = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pTitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val pSufijo = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val rect = RectF()
    private val camino = Path()

    private val giro = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { fase = it.animatedValue as Float; invalidate() }
    }
    private var animProgreso: ValueAnimator? = null

    /** Cambia el progreso (0..1) con animación suave */
    fun ponerProgreso(p: Float) {
        val dest = p.coerceIn(0f, 1f)
        animProgreso?.cancel()
        animProgreso = ValueAnimator.ofFloat(progreso, dest).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener { progreso = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val ancho = MeasureSpec.getSize(w)
        val lado = min(ancho, (260 * d).toInt())
        setMeasuredDimension(ancho, lado)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        giro.cancel()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val grosor = 16 * d
        val r = min(width, height) / 2f - grosor - 6 * d
        rect.set(cx - r, cy - r, cx + r, cy + r)

        pFondo.strokeWidth = grosor
        pFondo.color = colorFondo
        c.drawCircle(cx, cy, r, pFondo)

        pArco.strokeWidth = grosor
        pArco.shader = SweepGradient(cx, cy, intArrayOf(colorA, colorB, colorA), floatArrayOf(0f, 0.5f, 1f))
        c.save()
        c.rotate(-90f, cx, cy)
        if (progreso > 0.001f) c.drawArc(rect, 0f, 360f * progreso, false, pArco)
        c.restore()

        if (activo) {
            // punto brillante que da vueltas
            val ang = Math.toRadians((fase * 360.0) - 90.0)
            pPunto.color = colorB
            pPunto.alpha = 230
            c.drawCircle(cx + r * cos(ang).toFloat(), cy + r * sin(ang).toFloat(), grosor * 0.55f, pPunto)
            // vapor que sube encima del texto
            pVapor.strokeWidth = 3.2f * d
            pVapor.color = colorA
            for (i in 0..2) {
                val f = (fase + i / 3f) % 1f
                pVapor.alpha = (255 * (1f - f)).toInt()
                val x = cx + (i - 1) * 18 * d
                val base = cy - 34 * d - f * 22 * d
                camino.reset()
                camino.moveTo(x, base + 16 * d)
                camino.cubicTo(x - 6 * d, base + 10 * d, x + 6 * d, base + 6 * d, x, base)
                c.drawPath(camino, pVapor)
            }
        }

        pTitulo.color = colorTexto
        pTitulo.textSize = 46 * d
        if (sufijo.isEmpty()) {
            c.drawText(titulo, cx, cy + 16 * d, pTitulo)
        } else {
            pSufijo.color = colorA
            pSufijo.textSize = 18 * d
            val anchoT = pTitulo.measureText(titulo)
            val anchoS = pSufijo.measureText(sufijo)
            val espacio = 6 * d
            val inicio = cx - (anchoT + espacio + anchoS) / 2f
            pTitulo.textAlign = Paint.Align.LEFT
            c.drawText(titulo, inicio, cy + 16 * d, pTitulo)
            pTitulo.textAlign = Paint.Align.CENTER
            c.drawText(sufijo, inicio + anchoT + espacio, cy + 16 * d, pSufijo)
        }
        pSub.color = colorSuave
        pSub.textSize = 15 * d
        // si el texto no cabe adentro del círculo, se hace más chiquito o se parte en dos líneas
        val maxAncho = r * 1.55f
        if (pSub.measureText(subtitulo) <= maxAncho) {
            c.drawText(subtitulo, cx, cy + 44 * d, pSub)
        } else {
            val partes = subtitulo.split(" · ", limit = 2)
            if (partes.size == 2) {
                pSub.textSize = 14 * d
                c.drawText(partes[0], cx, cy + 42 * d, pSub)
                c.drawText(partes[1], cx, cy + 62 * d, pSub)
            } else {
                while (pSub.measureText(subtitulo) > maxAncho && pSub.textSize > 10 * d) pSub.textSize -= 0.5f * d
                c.drawText(subtitulo, cx, cy + 44 * d, pSub)
            }
        }
    }
}
