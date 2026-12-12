package org.fossify.calendar.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.fossify.calendar.helpers.DayIcon
import org.fossify.calendar.services.LiveService
import org.fossify.commons.helpers.ensureBackgroundThread

/**
 * Cambia el icono del dia a medianoche, al encender el telefono, al cambiar la hora
 * y al actualizar la app. Sin red y sin consultar nada.
 */
class DayIconReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != DAY_ICON_ACTION && action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED && action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        ensureBackgroundThread {
            DayIcon.sync(context.applicationContext)
            DayIcon.scheduleMidnight(context.applicationContext)
        }
        LiveService.start(context.applicationContext)
    }
}

const val DAY_ICON_ACTION = "org.fossify.calendar.DAY_ICON"
