package com.luisell.bestlunch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-night-xxhdpi")
class Capturas {
    private fun foto(v: View, nombre: String) {
        val w = 1080; val h = 2340
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("/tmp/capturas").mkdirs()
        FileOutputStream("/tmp/capturas/$nombre.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun pantallas() {
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        val mc = MainActivity::class.java.getDeclaredMethod("mostrarConexion", Lonchera.Conexion::class.java); mc.isAccessible = true
        mc.invoke(act, Lonchera.Conexion.CONECTADO)
        val me = MainActivity::class.java.getDeclaredMethod("mostrarEstado", Protocolo.Status::class.java); me.isAccessible = true
        me.invoke(act, Protocolo.Status(Protocolo.Estado.LISTO, 0, 0, 18, 0, 50, false, 0, 0))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        foto(act.window.decorView, "inicio")
        me.invoke(act, Protocolo.leer("02 51 03 1E 00 82 96 03 03 00 03 1E 00 EB 03".split(" ").map { it.toInt(16).toByte() }.toByteArray())!!)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1200))
        foto(act.window.decorView, "lcd_timer")
        mc.invoke(act, Lonchera.Conexion.DESCONECTADO)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1200))
        foto(act.window.decorView, "lcd_offline")
        mc.invoke(act, Lonchera.Conexion.CONECTADO)
        me.invoke(act, Protocolo.Status(Protocolo.Estado.CALENTANDO, 2, 18, 72, 0, 25, true, 0, 30))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2300))
        foto(act.window.decorView, "cargando")
        act.getSharedPreferences("best_lunch", 0).edit().putBoolean("formato24", false).commit()
        me.invoke(act, Protocolo.Status(Protocolo.Estado.PROGRAMADO, 3, 0, 18, 16 * 60 + 12, 50, false, 0, 30))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500))
        foto(act.window.decorView, "doce")
        Avisos.iniciarTrabajo(act, Protocolo.MODO_CALENTAR, 30, System.currentTimeMillis() + 18 * 60_000L + 42_000L)
        mc.invoke(act, Lonchera.Conexion.DESCONECTADO)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500))
        foto(act.window.decorView, "vivo")
        Avisos.iniciarTrabajo(act, Protocolo.MODO_CALENTAR, 30, System.currentTimeMillis() - 5 * 60_000L)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500))
        foto(act.window.decorView, "listo")
        Avisos.olvidarComida(act)
        val md = MainActivity::class.java.getDeclaredMethod("dialogoDiario"); md.isAccessible = true; md.invoke(act)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        foto(ShadowDialog.getLatestDialog().window!!.decorView, "diario")
        ShadowDialog.getLatestDialog().dismiss()
        val f = Lonchera::class.java.getDeclaredField("conexion"); f.isAccessible = true; f.set(act.javaClass.getDeclaredField("lonchera").apply { isAccessible = true }.get(act), Lonchera.Conexion.CONECTADO)
        val mp = MainActivity::class.java.getDeclaredMethod("dialogoProgramar"); mp.isAccessible = true; mp.invoke(act)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        foto(ShadowDialog.getLatestDialog().window!!.decorView, "minutero")
        val m = MainActivity::class.java.getDeclaredMethod("ajustes"); m.isAccessible = true; m.invoke(act)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        val d = ShadowDialog.getLatestDialog()
        foto(d.window!!.decorView, "ajustes")
    }
}
