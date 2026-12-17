package org.fossify.calendar.helpers

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.fossify.calendar.extensions.config
import org.fossify.calendar.receivers.DAY_ICON_ACTION
import org.fossify.calendar.receivers.DayIconReceiver
import java.util.Calendar

/**
 * Icono del dia: mismo sistema que la app Avisos. Cada dia del ano tiene su icono ya dibujado
 * y su alias de actividad; aqui se enciende el de hoy y se apaga el de ayer.
 * Nunca lanza: si algo falla, el icono se queda como esta.
 */
object DayIcon {
    private const val PREFIX = "org.fossify.calendar.activities.SplashActivity."
    private const val DAY_PREFIX = PREFIX + "Dia"

    private fun todayCode(): Int {
        val cal = Calendar.getInstance()
        return (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH)
    }

    fun sync(context: Context) {
        try {
            val code = todayCode()
            // siempre a cuatro cifras: Dia0101 ... Dia1231
            val target = DAY_PREFIX + String.format("%04d", code)
            val pm = context.packageManager
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
            val activities = info.activities ?: emptyArray()

            // Cuales estan encendidos DE VERDAD: hay que mirar el cambio hecho en caliente, no
            // solo el manifiesto. Casi todos los dias vienen apagados en el manifiesto y se
            // encienden al vuelo, asi que mirar solo activity.enabled dejaba el de ayer puesto
            // y cada dia aparecia un icono mas. Y el que el manifiesto trae encendido de fabrica
            // (Dia1210) tampoco puede quedarse: cuenta como encendido y se apaga igual.
            val encendidos = ArrayList<String>()
            for (activity in activities) {
                val name = activity.name ?: continue
                if (!name.startsWith(PREFIX)) {
                    continue
                }
                val estado = try {
                    pm.getComponentEnabledSetting(ComponentName(context.packageName, name))
                } catch (t: Throwable) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
                // Un alias cuenta como encendido si se encendio en caliente o si nadie lo ha
                // tocado y el manifiesto ya lo trae encendido (Dia1210 viene asi de fabrica,
                // y era el que se quedaba pegado en el cajon junto al de hoy).
                val encendido = estado == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (estado == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && activity.enabled)
                if (encendido) {
                    encendidos.add(name)
                }
            }

            // Ya esta bien: el de hoy encendido y ninguno mas.
            if (encendidos.size == 1 && encendidos[0] == target) {
                context.config.dayIconCode = code
                return
            }

            // primero enciende el de hoy y despues apaga el resto, para no quedarse sin icono
            setState(pm, context, target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            for (name in encendidos) {
                if (name != target) {
                    setState(pm, context, name, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
                }
            }
            context.config.dayIconCode = code
        } catch (t: Throwable) {
            // sin icono dinamico: se queda el que este
        }
    }

    private fun setState(pm: PackageManager, context: Context, name: String, state: Int) {
        try {
            pm.setComponentEnabledSetting(ComponentName(context.packageName, name), state, PackageManager.DONT_KILL_APP)
        } catch (t: Throwable) {
            // alias inexistente o permiso: se ignora
        }
    }

    /** Alarma a medianoche, para que el numero cambie aunque no abra la app. */
    fun scheduleMidnight(context: Context) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 20)
            cal.set(Calendar.MILLISECOND, 0)
            val pendingIntent = pending(context)
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            } catch (t: Throwable) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            }
        } catch (t: Throwable) {
            // sin permiso de alarmas exactas: se corrige al abrir la app
        }
    }

    private fun pending(context: Context): PendingIntent {
        val intent = Intent(context, DayIconReceiver::class.java).setAction(DAY_ICON_ACTION)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
