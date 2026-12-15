package org.fossify.calendar.activities

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import org.fossify.calendar.R
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.rescheduleReminder
import org.fossify.calendar.helpers.EVENT_ID
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.models.Event
import org.fossify.commons.extensions.showPickSecondsDialogHelper
import org.fossify.commons.helpers.ensureBackgroundThread

class SnoozeReminderActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showPickSecondsDialogHelper(config.snoozeTime, true, cancelCallback = { dialogCancelled() }) {
            ensureBackgroundThread {
                val eventId = intent.getLongExtra(EVENT_ID, 0L)
                val event = eventsDB.getEventOrTaskWithId(eventId)
                config.snoozeTime = it / 60
                rescheduleReminder(event, it / 60)
                runOnUiThread {
                    avisarAplazado(event, it / 60)
                    finishActivity()
                }
            }
        }
    }

    /**
     * Deja en la cortina, en silencio, cuanto se aplazo y a que hora vuelve a sonar.
     *
     * Lleva el mismo identificador que el aviso del evento: cuando el recordatorio suene de
     * verdad lo reemplaza, y si el evento se borra o se le cambia la hora a mano, el mismo
     * cancelNotification que quita el aviso del evento quita este.
     */
    private fun avisarAplazado(event: Event?, minutos: Int) {
        val id = event?.id ?: return
        try {
            val cuando = System.currentTimeMillis() + minutos * 60_000L
            val hora = Formatter.getTime(this, Formatter.getDateTimeFromTS(cuando / 1000L))
            val gestor = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val canal = NotificationChannel(CANAL, getString(R.string.aplazado_canal), NotificationManager.IMPORTANCE_MIN)
            canal.setSound(null, null)
            canal.enableVibration(false)
            canal.setShowBadge(false)
            gestor.createNotificationChannel(canal)

            val texto = getString(R.string.aplazado_texto, minutos, hora)
            val abrir = PendingIntent.getActivity(
                this, id.toInt(), Intent(this, SplashActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val aviso = NotificationCompat.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_stat_calendario)
                .setContentTitle(if (event.title.isBlank()) getString(R.string.app_name) else event.title)
                .setContentText(texto)
                .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(abrir)
                .build()
            gestor.notify(id.toInt(), aviso)
        } catch (t: Throwable) {
            // sin permiso de notificaciones no se puede avisar: el aplazo ya quedo hecho
        }
    }

    private fun dialogCancelled() {
        finishActivity()
    }

    private fun finishActivity() {
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val CANAL = "calendario_aplazado"
    }
}
