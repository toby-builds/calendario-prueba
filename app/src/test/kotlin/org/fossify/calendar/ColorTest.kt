package org.fossify.calendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.extensions.config
import org.fossify.calendar.helpers.YEARLY_VIEW
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Capturas SOLO de color: vino #7B1E28 de acento, blanco/negro de fondo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "es-rES-w411dp-h891dp-xhdpi", application = AppCaptura::class)
class ColorTest {

    private val vinoClaro = 0xFF7B1E28.toInt()
    private val vinoOscuro = 0xFFC25B63.toInt()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun colores(oscuro: Boolean) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // El acento no sale de primaryColor si el tema es el del sistema ("You"): se apaga a mano.
        val prefs = ctx.getSharedPreferences(ctx.packageName + "_preferences", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("is_using_system_theme", false)
            .putBoolean("use_system_theme", false)
            .putBoolean("is_system_theme", false)
            .apply()
        val c = ctx.config
        c.isSystemThemeEnabled = false
        c.primaryColor = if (oscuro) vinoOscuro else vinoClaro
        // con tema blanco o negro-blanco el acento sale de accentColor, no de primaryColor
        c.accentColor = if (oscuro) vinoOscuro else vinoClaro
        c.customPrimaryColor = if (oscuro) vinoOscuro else vinoClaro
        c.backgroundColor = if (oscuro) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        c.textColor = if (oscuro) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    private fun abrir(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val px = (24 * a.resources.displayMetrics.density).toInt()
        ViewCompat.dispatchApplyWindowInsets(
            a.window.decorView,
            WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px, 0, 0)).build()
        )
        idle()
        return a
    }

    private fun insetBarra(a: MainActivity): Int {
        val px = (24 * a.resources.displayMetrics.density).toInt()
        ViewCompat.dispatchApplyWindowInsets(
            a.window.decorView,
            WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px, 0, 0)).build()
        )
        idle()
        return px
    }

    private fun capturar(a: MainActivity, nombre: String) {
        val decor = a.window.decorView
        val dm = a.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        idle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        bmp.eraseColor(Color.WHITE)
        decor.draw(canvas)
        val barra = (24 * dm.density).toInt()
        canvas.drawRect(0f, 0f, w.toFloat(), barra.toFloat(), Paint().apply { color = 0x44000000 })
        canvas.drawLine(0f, barra.toFloat(), w.toFloat(), barra.toFloat(), Paint().apply { color = 0x99000000.toInt(); strokeWidth = 2f })
        val dir = File("build/capturas").apply { mkdirs() }
        val out = File(dir, "$nombre.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("CAPTURA_OK ${out.absolutePath}")
    }

    private fun tocarVista(a: android.app.Activity, etiqueta: String) {
        val cont = a.findViewById<android.view.ViewGroup?>(org.fossify.calendar.R.id.cajon_vistas) ?: return
        for (i in 0 until cont.childCount) {
            val fila = cont.getChildAt(i)
            val texto = (fila as? android.view.ViewGroup)?.let { g ->
                (0 until g.childCount).mapNotNull { g.getChildAt(it) as? android.widget.TextView }
                    .joinToString(" ") { it.text?.toString() ?: "" }
            } ?: ""
            if (texto.contains(etiqueta, ignoreCase = true)) {
                fila.performClick()
                return
            }
        }
    }

    @Test
    fun diaClaro() {
        colores(false)
        val a = abrir()
        tocarVista(a, "Día")
        idle()
        insetBarra(a)
        capturar(a, "COLOR-dia-claro")
    }

    @Test
    fun diaOscuro() {
        colores(true)
        val a = abrir()
        tocarVista(a, "Día")
        idle()
        insetBarra(a)
        capturar(a, "COLOR-dia-oscuro")
    }

    @Test
    fun anioClaro() {
        colores(false)
        ApplicationProvider.getApplicationContext<Context>().config.storedView = YEARLY_VIEW
        val a = abrir()
        capturar(a, "COLOR-anio-claro")
    }
}
