package com.luisell.bestlunch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ruedita de horas dibujada a mano: cada hora lleva su ícono, efecto 3D,
 * se desliza con impulso, se acomoda sola en una hora y hace "clic" en cada una.
 */
class RuedaHoras(ctx: Context, private val t: Tema) : View(ctx) {

    data class Item(val texto: String, val icono: Int, val color: Int)

    var items: List<Item> = emptyList()
        set(v) {
            field = v
            iconos.clear()
            offset = offset.coerceIn(0f, maxOffset())
            invalidate()
        }
    var alCambiar: ((Int) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val alto = 54 * d
    private val visibles = 5
    private var offset = 0f
    private var ultimoIdx = -1
    private val scroller = OverScroller(ctx)
    private val iconos = HashMap<Int, Drawable>()

    private val pTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val pFondo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    val valor: Int get() = if (items.isEmpty()) 0 else (offset / alto).roundToInt().coerceIn(0, items.size - 1)

    fun ponerValor(i: Int, animar: Boolean = false) {
        if (items.isEmpty()) return
        val destino = i.coerceIn(0, items.size - 1) * alto
        scroller.forceFinished(true)
        if (animar) { scroller.startScroll(0, offset.toInt(), 0, (destino - offset).toInt(), 350); postInvalidateOnAnimation() }
        else { offset = destino; ultimoIdx = i; invalidate() }
    }

    private fun maxOffset() = ((items.size - 1).coerceAtLeast(0)) * alto

    private fun icono(id: Int): Drawable? = iconos.getOrPut(id) { context.getDrawable(id)!!.mutate() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (alto * visibles).toInt())

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        // franja del medio
        pFondo.color = t.anilloFondo
        rect.set(10 * d, cy - alto / 2 + 3 * d, width - 10 * d, cy + alto / 2 - 3 * d)
        c.drawRoundRect(rect, 18 * d, 18 * d, pFondo)

        if (items.isEmpty()) return
        val primero = ((offset - cy) / alto).toInt().coerceAtLeast(0)
        val ultimo = ((offset + cy) / alto).toInt() + 1
        for (i in primero..minOf(ultimo, items.size - 1)) {
            val y = cy + i * alto - offset
            val dist = abs(y - cy) / alto
            if (dist > 3f) continue
            val it = items[i]
            val escala = 1f - (dist.coerceAtMost(2.5f)) * 0.12f
            val alfa = (255 * (1f - dist * 0.36f)).toInt().coerceIn(35, 255)
            val centro = dist < 0.5f

            pTexto.textSize = 21 * d * escala
            pTexto.typeface = Typeface.create("sans-serif-medium", if (centro) Typeface.BOLD else Typeface.NORMAL)
            pTexto.color = if (centro) t.texto else t.suave
            pTexto.alpha = alfa
            val anchoTxt = pTexto.measureText(it.texto)
            val tamIcono = (26 * d * escala * (if (centro) 1.08f else 1f)).toInt()
            val espacio = 12 * d * escala
            val total = tamIcono + espacio + anchoTxt
            val x0 = width / 2f - total / 2f

            // íconos: círculo de color suave detrás
            pFondo.color = it.color
            pFondo.alpha = (alfa * (if (centro) 0.22f else 0.12f)).toInt()
            c.drawCircle(x0 + tamIcono / 2f, y, tamIcono * 0.78f, pFondo)
            icono(it.icono)?.apply {
                setTint(it.color)
                alpha = alfa
                val pad = (tamIcono * 0.12f).toInt()
                setBounds((x0 + pad).toInt(), (y - tamIcono / 2f + pad).toInt(), (x0 + tamIcono - pad).toInt(), (y + tamIcono / 2f - pad).toInt())
                draw(c)
            }
            val fm = pTexto.fontMetrics
            c.drawText(it.texto, x0 + tamIcono + espacio, y - (fm.ascent + fm.descent) / 2f, pTexto)
        }
        avisarCambio()
    }

    private fun avisarCambio() {
        val i = valor
        if (i != ultimoIdx) {
            if (ultimoIdx >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            ultimoIdx = i
            alCambiar?.invoke(i)
        }
    }

    // ---------- Tocar y deslizar ----------

    private val gestos = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            offset = (offset + dy).coerceIn(-alto * 0.4f, maxOffset() + alto * 0.4f)
            invalidate()
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(0, offset.toInt(), 0, (-vy).toInt(), 0, 0, 0, maxOffset().toInt())
            // que termine justo en una hora
            val fin = (((scroller.finalY / alto).roundToInt() * alto)).coerceIn(0f, maxOffset())
            scroller.forceFinished(true)
            val dur = (350 + abs(fin - offset) / alto * 35).toInt().coerceAtMost(1100)
            scroller.startScroll(0, offset.toInt(), 0, (fin - offset).toInt(), dur)
            postInvalidateOnAnimation()
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            // tocar una hora de arriba o de abajo la lleva al centro
            val pasos = ((e.y - height / 2f) / alto).roundToInt()
            if (pasos != 0) ponerValor(valor + pasos, true)
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = gestos.onTouchEvent(e)
        if ((e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) && scroller.isFinished) acomodar()
        return r || super.onTouchEvent(e)
    }

    private fun acomodar() {
        val destino = (valor * alto)
        if (abs(destino - offset) > 0.5f) {
            scroller.startScroll(0, offset.toInt(), 0, (destino - offset).toInt(), 260)
            postInvalidateOnAnimation()
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offset = scroller.currY.toFloat()
            invalidate()
            if (scroller.isFinished) acomodar()
        }
    }
}
