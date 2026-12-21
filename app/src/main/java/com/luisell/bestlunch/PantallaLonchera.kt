package com.luisell.bestlunch

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import java.util.Calendar

/**
 * Copia de la pantalla LCD de la lonchera, dibujada a mano:
 * números de 7 segmentos, cuadros Clock / Heating time / Timer / Temperature,
 * reloj de alarma, candado y batería de rayitas.
 */
class PantallaLonchera(ctx: Context) : View(ctx) {

    /** Lo que muestra la pantalla de la lonchera */
    data class Datos(
        val apagada: Boolean = false,
        val alarma: Boolean = false,
        val calentando: Boolean = false,
        val minutos: Int? = null,          // Heating time
        val timerMin: Int? = null,         // Timer (minutos del día)
        val temperatura: Int? = null,      // en la unidad de la lonchera
        val fahrenheit: Boolean = true,
        val rayas: Int = 0,                // batería 0..4
        val bloqueada: Boolean = false
    )

    var datos = Datos()
        set(v) { field = v; destello(); invalidate() }

    /** true = conectada (luz encendida); false = última foto guardada */
    var enVivo = false
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val pSegOn = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pSegOff = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLinea = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val pFondo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pMarco = Paint(Paint.ANTI_ALIAS_FLAG)
    private val camino = Path()
    private val r = RectF()

    private var parpadeo = true
    private var brillo = 0f
    private val tic = object : Runnable {
        override fun run() { parpadeo = !parpadeo; invalidate(); postDelayed(this, 500) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tic) }
    override fun onDetachedFromWindow() { removeCallbacks(tic); super.onDetachedFromWindow() }

    /** Pequeño brillo cuando llega información nueva */
    private fun destello() {
        if (!enVivo) return
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 600
            addUpdateListener { brillo = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val ancho = MeasureSpec.getSize(w)
        setMeasuredDimension(ancho, (ancho * 0.66f).toInt())
    }

    override fun onDraw(c: Canvas) {
        val W = width.toFloat()
        val H = height.toFloat()

        // marco negro con borde azul (como la lonchera)
        r.set(0f, 0f, W, H)
        pMarco.color = Color.parseColor("#3D5687")
        c.drawRoundRect(r, 30 * d, 30 * d, pMarco)
        r.inset(4 * d, 4 * d)
        pMarco.color = Color.parseColor("#14171C")
        c.drawRoundRect(r, 27 * d, 27 * d, pMarco)

        // vidrio LCD
        val m = 14 * d
        r.set(m, m, W - m, H - m)
        val luz = enVivo && !datos.apagada
        val (a, b) = if (luz) Color.parseColor("#DDEDF4") to Color.parseColor("#B9D6E3")
            else Color.parseColor("#B9C4B2") to Color.parseColor("#A3AF9C")
        pFondo.shader = LinearGradient(0f, r.top, 0f, r.bottom, a, b, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 20 * d, 20 * d, pFondo)
        pFondo.shader = null
        if (brillo > 0f) {
            pFondo.color = Color.WHITE
            pFondo.alpha = (brillo * 70).toInt()
            c.drawRoundRect(r, 20 * d, 20 * d, pFondo)
        }

        val tinta = if (luz) Color.parseColor("#1D2B44") else Color.parseColor("#222820")
        pSegOn.color = tinta
        pSegOff.color = tinta
        pSegOff.alpha = 18
        pLinea.color = tinta
        pLinea.strokeWidth = 1.6f * d
        pTxt.color = tinta

        if (datos.apagada) {
            pTxt.textSize = 15 * d
            pTxt.alpha = 120
            c.drawText("OFF", r.centerX(), r.centerY() + 5 * d, pTxt)
            pTxt.alpha = 255
            return
        }

        // franja de arriba: alarma, candado y batería
        val arriba = r.top + r.height() * 0.20f
        val centroY = (r.top + arriba) / 2f
        if (datos.alarma) dibujarAlarma(c, r.centerX(), centroY + 2 * d, 10 * d)
        val batW = 46 * d
        val batX = r.right - 16 * d - batW
        dibujarBateria(c, batX, centroY - 9 * d, batW, 18 * d)
        dibujarCandado(c, batX - 22 * d, centroY, 8 * d, datos.bloqueada)

        // cuadrícula
        val medioY = arriba + (r.bottom - arriba) / 2f
        c.drawLine(r.left + 10 * d, arriba, r.right - 10 * d, arriba, pLinea)
        c.drawLine(r.left + 10 * d, medioY, r.right - 10 * d, medioY, pLinea)
        c.drawLine(r.centerX(), arriba + 4 * d, r.centerX(), r.bottom - 8 * d, pLinea)

        val alto = medioY - arriba
        val izq = RectF(r.left, arriba, r.centerX(), medioY)
        val der = RectF(r.centerX(), arriba, r.right, medioY)
        val izqAb = RectF(r.left, medioY, r.centerX(), r.bottom)
        val derAb = RectF(r.centerX(), medioY, r.right, r.bottom)

        // Clock (siempre: la lonchera tiene la hora del teléfono)
        val ahora = Calendar.getInstance()
        val hh = ahora.get(Calendar.HOUR_OF_DAY)
        val mm = ahora.get(Calendar.MINUTE)
        cuadro(c, izq, "Clock", "%02d".format(hh) + "%02d".format(mm), dosPuntos = parpadeo, alto = alto)
        // Heating time
        datos.minutos?.let { cuadro(c, der, "Heating time", it.coerceIn(0, 999).toString().padStart(2, ' '), sufijo = "Min", alto = alto) }
        // Timer
        datos.timerMin?.let { tm -> cuadro(c, izqAb, "Timer", "%02d".format((tm / 60) % 24) + "%02d".format(tm % 60), dosPuntos = true, alto = alto) }
        // Temperature
        datos.temperatura?.let { cuadro(c, derAb, "Temperature", it.coerceIn(0, 999).toString().padStart(3, ' '), grados = if (datos.fahrenheit) "F" else "C", alto = alto) }
    }

    /** Un cuadro con su título y números de 7 segmentos */
    private fun cuadro(c: Canvas, area: RectF, titulo: String, numeros: String, alto: Float,
                       dosPuntos: Boolean = false, sufijo: String? = null, grados: String? = null) {
        pTxt.textSize = alto * 0.17f
        pTxt.textAlign = Paint.Align.CENTER
        c.drawText(titulo, area.centerX(), area.top + alto * 0.24f, pTxt)

        val dh = alto * 0.48f            // alto de cada número
        val dw = dh * 0.52f              // ancho de cada número
        val sep = dw * 0.32f
        val conPuntos = numeros.length == 4
        val anchoPuntos = if (conPuntos) dw * 0.42f else 0f
        val extra = (if (sufijo != null) dw * 1.3f else 0f) + (if (grados != null) dw * 0.5f else 0f)
        val total = numeros.length * dw + (numeros.length - 1) * sep + anchoPuntos + extra
        var x = area.centerX() - total / 2f
        val y = area.top + alto * 0.36f
        numeros.forEachIndexed { i, ch ->
            digito(c, ch, x, y, dw, dh)
            x += dw + sep
            if (conPuntos && i == 1) {
                // centro del espacio entre el 2º y el 3er número
                val px = x - sep + (anchoPuntos + sep) / 2f
                val tam = dw * 0.13f
                val p = if (dosPuntos) pSegOn else pSegOff
                c.drawRect(px - tam, y + dh * 0.30f - tam, px + tam, y + dh * 0.30f + tam, p)
                c.drawRect(px - tam, y + dh * 0.70f - tam, px + tam, y + dh * 0.70f + tam, p)
                x += anchoPuntos
            }
        }
        if (sufijo != null) {
            pTxt.textSize = alto * 0.15f
            pTxt.textAlign = Paint.Align.LEFT
            c.drawText(sufijo, x, y + dh, pTxt)
        }
        if (grados != null) {
            pTxt.textSize = alto * 0.14f
            pTxt.textAlign = Paint.Align.LEFT
            c.drawText("°$grados", x - sep * 0.4f, y + alto * 0.10f, pTxt)
        }
        pTxt.textAlign = Paint.Align.CENTER
    }

    // segmentos: a arriba, b arriba-der, c abajo-der, d abajo, e abajo-izq, f arriba-izq, g medio
    private val mapa = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
        '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg", ' ' to ""
    )

    private fun digito(c: Canvas, ch: Char, x: Float, y: Float, w: Float, h: Float) {
        val on = mapa[ch] ?: ""
        val g = w * 0.17f            // grosor
        val mid = y + h / 2f
        for (s in "abcdefg") {
            val p = if (s in on) pSegOn else pSegOff
            when (s) {
                'a' -> horizontal(c, x, y, w, g, p)
                'g' -> horizontal(c, x, mid - g / 2f, w, g, p)
                'd' -> horizontal(c, x, y + h - g, w, g, p)
                'f' -> vertical(c, x, y, h / 2f, g, p)
                'e' -> vertical(c, x, mid, h / 2f, g, p)
                'b' -> vertical(c, x + w - g, y, h / 2f, g, p)
                'c' -> vertical(c, x + w - g, mid, h / 2f, g, p)
            }
        }
    }

    private fun horizontal(c: Canvas, x: Float, y: Float, w: Float, g: Float, p: Paint) {
        val e = g * 0.55f
        camino.reset()
        camino.moveTo(x + e, y + g / 2f)
        camino.lineTo(x + e + g / 2f, y)
        camino.lineTo(x + w - e - g / 2f, y)
        camino.lineTo(x + w - e, y + g / 2f)
        camino.lineTo(x + w - e - g / 2f, y + g)
        camino.lineTo(x + e + g / 2f, y + g)
        camino.close()
        c.drawPath(camino, p)
    }

    private fun vertical(c: Canvas, x: Float, y: Float, h: Float, g: Float, p: Paint) {
        val e = g * 0.55f
        camino.reset()
        camino.moveTo(x + g / 2f, y + e)
        camino.lineTo(x + g, y + e + g / 2f)
        camino.lineTo(x + g, y + h - e - g / 2f)
        camino.lineTo(x + g / 2f, y + h - e)
        camino.lineTo(x, y + h - e - g / 2f)
        camino.lineTo(x, y + e + g / 2f)
        camino.close()
        c.drawPath(camino, p)
    }

    private fun dibujarBateria(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val st = Paint(pLinea).apply { style = Paint.Style.STROKE; strokeWidth = 1.8f * d }
        val cuerpo = RectF(x, y, x + w - 4 * d, y + h)
        c.drawRoundRect(cuerpo, 3 * d, 3 * d, st)
        c.drawRect(x + w - 4 * d, y + h * 0.3f, x + w - 1 * d, y + h * 0.7f, pSegOn)
        val pad = 3 * d
        val bw = (cuerpo.width() - pad * 5) / 4f
        for (i in 0 until 4) {
            val bx = cuerpo.left + pad + i * (bw + pad)
            c.drawRect(bx, cuerpo.top + pad, bx + bw, cuerpo.bottom - pad, if (i < datos.rayas) pSegOn else pSegOff)
        }
    }

    private fun dibujarCandado(c: Canvas, cx: Float, cy: Float, s: Float, cerrado: Boolean) {
        val st = Paint(pLinea).apply { style = Paint.Style.STROKE; strokeWidth = 1.8f * d }
        // cuerpo redondo como el de la lonchera
        c.drawCircle(cx, cy + s * 0.35f, s * 0.75f, pSegOn)
        val arco = RectF(cx - s * 0.5f, cy - s * 1.0f, cx + s * 0.5f, cy + s * 0.1f)
        if (cerrado) c.drawArc(arco, 180f, 180f, false, st)
        else { c.save(); c.translate(s * 0.45f, -s * 0.2f); c.drawArc(arco, 200f, 160f, false, st); c.restore() }
    }

    private fun dibujarAlarma(c: Canvas, cx: Float, cy: Float, s: Float) {
        val st = Paint(pLinea).apply { style = Paint.Style.STROKE; strokeWidth = 1.7f * d; strokeCap = Paint.Cap.ROUND }
        c.drawCircle(cx, cy, s * 0.8f, st)
        c.drawLine(cx, cy, cx, cy - s * 0.45f, st)
        c.drawLine(cx, cy, cx + s * 0.35f, cy, st)
        c.drawLine(cx - s * 0.85f, cy - s * 0.7f, cx - s * 0.45f, cy - s * 1.0f, st)
        c.drawLine(cx + s * 0.85f, cy - s * 0.7f, cx + s * 0.45f, cy - s * 1.0f, st)
    }
}
