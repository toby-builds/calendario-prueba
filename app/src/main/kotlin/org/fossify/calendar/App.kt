package org.fossify.calendar

import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.helpers.DayIcon
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.hasDummyAlarm
import org.fossify.calendar.jobs.AppStartupWorker
import org.fossify.calendar.sync.SyncScheduler
import org.fossify.commons.FossifyApp
import org.fossify.commons.helpers.ensureBackgroundThread

class App : FossifyApp() {
    override fun onCreate() {
        super.onCreate()
        // Red de seguridad: si la app se cae, avisa al servidor y deja la vista del dia en lista.
        org.fossify.calendar.sync.CrashReporter.instalar(this)
        // Sin temporizador: la app no consulta sola. Baja al abrir y sube cuando él toca algo.
        // Si WorkManager no esta listo (arranque raro del sistema), no se puede tumbar la app entera.
        try {
            SyncScheduler.cancelLegacyPeriodic(this)
            SyncScheduler.ensurePeriodic(this)
        } catch (t: Throwable) {
            // la sincronizacion periodica se reintenta en el siguiente arranque
        }
        applyPaletteV2()
        sembrarAcento()
        ensureBackgroundThread {
            DayIcon.sync(this)
            DayIcon.scheduleMidnight(this)
            // Las cinco categorias con los colores aprobados, si aun no estan.
            org.fossify.calendar.helpers.Categorias.asegurar(this)
        }
        if (!hasDummyAlarm()) {
            AppStartupWorker.start(this)
        }
    }

    // El color de acento vive solo en el telefono: al instalar de cero vuelve al azul.
    // Se siembra el rojo vino una vez para que una instalacion limpia lo recupere sola.
    private fun sembrarAcento() {
        if (config.acentoV3Sembrado) {
            return
        }
        // El acento del tema claro sale de accentColor, no de primaryColor: se siembran los dos.
        // El tema SI sigue al telefono (claro/oscuro); lo unico que se fija es el acento.
        config.isSystemThemeEnabled = true
        config.primaryColor = org.fossify.calendar.helpers.Config.ACENTO_VINO
        config.accentColor = org.fossify.calendar.helpers.Config.ACENTO_VINO
        config.customPrimaryColor = org.fossify.calendar.helpers.Config.ACENTO_VINO
        config.acentoSembrado = true
        config.acentoV2Sembrado = true
        config.acentoV3Sembrado = true
    }

    // Una sola vez: pone en sus cinco calendarios la paleta aprobada, también en la app ya instalada.
    private fun applyPaletteV2() {
        if (config.paletteV2Applied) {
            return
        }
        ensureBackgroundThread {
            val colors = mapOf(
                "Personal" to 0xFF4DA3FF.toInt(),
                "Arbitral" to 0xFFC2414F.toInt(),
                "Eventos" to 0xFF4CD964.toInt(),
                "Finanzas" to 0xFFFF7F5C.toInt(),
                "Festivos" to 0xFFF5D06B.toInt()
            )
            calendarsDB.getCalendars().forEach { calendar ->
                val color = colors[calendar.title] ?: return@forEach
                if (calendar.color != color) {
                    calendar.color = color
                    calendarsDB.insertOrUpdate(calendar)
                }
            }
            config.paletteV2Applied = true
        }
    }
}
