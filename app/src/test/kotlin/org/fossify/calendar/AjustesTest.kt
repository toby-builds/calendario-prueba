package org.fossify.calendar

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.fossify.calendar.activities.SettingsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "es-rES-w411dp-h891dp-xhdpi", application = AppCaptura::class)
class AjustesTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun personalizarApariencia() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        println("PKG: ${ctx.packageName}")
        val nombre = "org.fossify.commons.activities.CustomizationActivity"
        try {
            val info = ctx.packageManager.resolveActivity(Intent().setClassName(ctx, nombre), 0)
            println("RESOLVE_$nombre: $info")
        } catch (t: Throwable) {
            println("RESOLVE_FALLO ${t.javaClass.name}: ${t.message}")
        }

        val activity = try {
            Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        } catch (t: Throwable) {
            println("SETTINGS_NO_ARRANCA ${t.javaClass.name}: ${t.message}")
            t.stackTrace.take(15).forEach { println("   at $it") }
            return
        }
        idle()
        val holder = activity.findViewById<View>(R.id.settings_color_customization_holder)
        println("HOLDER: $holder")
        if (holder == null) return

        try {
            holder.performClick()
            idle()
            val intento = shadowOf(activity).nextStartedActivity
            println("INTENT: ${intento?.component} extras=${intento?.extras}")
            val nueva = Robolectric.buildActivity(org.fossify.commons.activities.CustomizationActivity::class.java, intento).setup().get()
            println("OK_CUSTOMIZATION: ${nueva.javaClass.name}")
        } catch (t: Throwable) {
            println("EXCEPCION ${t.javaClass.name}: ${t.message}")
            t.stackTrace.take(30).forEach { println("   at $it") }
            var c = t.cause
            var n = 1
            while (c != null && n < 5) {
                println("CAUSA$n ${c.javaClass.name}: ${c.message}")
                c.stackTrace.take(15).forEach { println("   at $it") }
                c = c.cause
                n++
            }
        }
    }
}
