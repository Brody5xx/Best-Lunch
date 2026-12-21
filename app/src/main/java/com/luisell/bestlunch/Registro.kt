package com.luisell.bestlunch

import android.content.Context
import java.io.File
import java.util.Calendar

/** Diagnóstico guardado en un archivo: queda aunque la app se cierre (incluye lo que pasa en el fondo) */
object Registro {
    private const val MAX = 800

    private fun archivo(c: Context) = File(c.applicationContext.filesDir, "registro.txt")

    @Synchronized
    fun anotar(c: Context, linea: String) {
        try {
            val cal = Calendar.getInstance()
            val txt = "%02d/%02d %02d:%02d:%02d  %s\n".format(
                cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND), linea)
            val f = archivo(c)
            f.appendText(txt)
            if (f.length() > 120_000) {
                val lineas = f.readLines()
                f.writeText(lineas.takeLast(MAX).joinToString("\n") + "\n")
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun leer(c: Context): List<String> = try { archivo(c).readLines() } catch (_: Exception) { emptyList() }

    @Synchronized
    fun borrar(c: Context) { try { archivo(c).delete() } catch (_: Exception) {} }
}
