package org.fossify.calendar

import android.app.NotificationManager
import android.content.Context
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.helpers.DayIcon
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.hasDummyAlarm
import org.fossify.calendar.jobs.AppStartupWorker
import org.fossify.calendar.push.AvisosFcm
import org.fossify.calendar.sync.SyncScheduler
import org.fossify.commons.FossifyApp
import org.fossify.commons.helpers.ensureBackgroundThread

class App : FossifyApp() {
    override fun onCreate() {
        // Antes de que ninguna pantalla pregunte: esta app es nuestra y va firmada por nosotros.
        // Si se deja para despues de super.onCreate(), el aviso de "version falsa" de la libreria
        // base alcanza a salir en cada pantalla y tapa todo.
        getSharedPreferences("Prefs", Context.MODE_PRIVATE).edit()
            .putInt("app_sideloading_status", org.fossify.commons.helpers.SIDELOADING_FALSE)
            .apply()
        super.onCreate()
        // Red de seguridad: si la app se cae, avisa al servidor y deja la vista del dia en lista.
        org.fossify.calendar.sync.CrashReporter.instalar(this)
        // Avisos de Google: pide el token y se apunta al tema. Si la compilacion no lleva
        // Firebase (o el telefono no tiene los servicios de Google), no hace nada.
        AvisosFcm.registrar(this)
        // Sin temporizador: la app no consulta sola. Baja al abrir y sube cuando él toca algo.
        // Si WorkManager no esta listo (arranque raro del sistema), no se puede tumbar la app entera.
        try {
            SyncScheduler.cancelLegacyPeriodic(this)
            SyncScheduler.ensurePeriodic(this)
            // Suscripciones de fuera: cada 6 horas, en su propio trabajo.
            org.fossify.calendar.sync.SuscripcionesScheduler.ensurePeriodic(this)
        } catch (t: Throwable) {
            // la sincronizacion periodica se reintenta en el siguiente arranque
        }
        // Esta es nuestra app, con nuestra firma: el aviso de "version falsa" de la libreria base
        // no tiene sentido aqui y asustaba. Se marca como revisada antes de que abra la primera pantalla.
        config.appSideloadingStatus = org.fossify.commons.helpers.SIDELOADING_FALSE
        // Capturas sin internet: una pasada al abrir y el aviso del sistema cuando vuelve la red.
        // Nada de revisar la conexion en bucle.
        ensureBackgroundThread {
            try {
                org.fossify.calendar.captura.CapturaLector.calentar()
                org.fossify.calendar.captura.CapturaCola.procesar(this)
                org.fossify.calendar.captura.CapturaFotos.borrarHuerfanas(this)
            } catch (t: Throwable) {
                // si la cola falla, se reintenta en el siguiente arranque
            }
        }
        org.fossify.calendar.captura.CapturaCola.vigilarRed(this)
        // el usuario trabaja en 12 horas: la ficha salia en 24 y el Dia en 12. Se fija una vez;
        // si el lo cambia en Ajustes, no se le vuelve a tocar.
        val prefsCalco = getSharedPreferences("calco", Context.MODE_PRIVATE)
        if (!prefsCalco.getBoolean("doce_horas_fijadas", false)) {
            config.use24HourFormat = false
            prefsCalco.edit().putBoolean("doce_horas_fijadas", true).apply()
        }
        applyPaletteV2()
        sembrarAcento()
        limpiarCanalesViejos()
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

    /**
     * Una sola vez, al instalar la v17: estrena el canal del tono y borra los canales viejos.
     * Los avisos ya programados no guardan el canal: lo resuelven al sonar, asi que con el id
     * nuevo suenan con el trino de la app sin tocar ninguna alarma.
     */
    private fun limpiarCanalesViejos() {
        if (config.canalTonoV3Listo) {
            return
        }
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notificationChannels.forEach { canal ->
                val id = canal.id
                if (id.startsWith("simple_calendar_") && !id.startsWith("simple_calendar_v3_")) {
                    manager.deleteNotificationChannel(id)
                }
            }
            // Marca nueva: garantiza un id de canal distinto aunque el anterior se repitiera.
            config.lastReminderChannel = System.currentTimeMillis()
            config.lastSoundUri = ""
            config.canalTonoV3Listo = true
        } catch (t: Throwable) {
            // si falla, el canal nuevo se crea igual al primer aviso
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
