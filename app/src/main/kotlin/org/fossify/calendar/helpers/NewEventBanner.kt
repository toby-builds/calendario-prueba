package org.fossify.calendar.helpers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import org.fossify.calendar.R
import org.fossify.calendar.activities.SplashActivity
import org.fossify.calendar.extensions.config
import org.fossify.calendar.models.Event
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cortinilla crema cuando llega un evento nuevo desde el servidor.
 * Nunca a pantalla completa: solo el aviso normal de Android, arriba.
 */
object NewEventBanner {
    private const val CHANNEL_ID = "evento_nuevo_v2" // id nuevo: el sonido de un canal no se puede cambiar despues
    private const val ID_BASE = 900000

    fun show(context: Context, event: Event, categoryColor: Int) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            createChannel(context, manager)

            val title = if (event.title.isBlank()) context.getString(R.string.banner_sin_titulo) else event.title
            val whenText = try {
                Formatter.sinPuntosAmPm(SimpleDateFormat("EEE d MMM · h:mm a", Locale.getDefault()).format(Date(event.startTS * 1000L)))
            } catch (t: Throwable) {
                ""
            }

            val views = RemoteViews(context.packageName, R.layout.notification_evento)
            views.setTextViewText(R.id.banner_titulo, title)
            views.setTextViewText(R.id.banner_cuando, whenText)
            // El evento lleva sus emojis: el bloque de detalle va tal cual, nunca el titulo pelado.
            // En el aviso solo va el principio del bloque: titulo, fecha y hasta la linea del balon
            // con los dos clubes. Lo demas (arbitro, VAR, relojes) es relleno en la cortinilla y se corta.
            val lineas = event.description.trim().lines().filter { it.isNotBlank() }
            // Orden nuevo: clubes, competicion, estadio. Se corta despues del estadio.
            val corte = lineas.indexOfFirst { it.trimStart().startsWith("🏟") }
            val bloque = if (corte >= 0) {
                lineas.take(corte + 1)
            } else {
                lineas.takeWhile { !it.trimStart().startsWith("🟨") }
            }
            val detalle = bloque.joinToString("\n")
            if (detalle.isBlank()) {
                views.setViewVisibility(R.id.banner_detalle, android.view.View.GONE)
            } else {
                views.setViewVisibility(R.id.banner_detalle, android.view.View.VISIBLE)
                views.setTextViewText(R.id.banner_detalle, detalle)
            }
            views.setInt(R.id.banner_punto, "setColorFilter", categoryColor)

            val intent = Intent(context, SplashActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_calendario)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(views)
                .setCustomBigContentView(views)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setSound(Uri.parse("android.resource://" + context.packageName + "/raw/evento_trio"))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

            // Se retira solo cuando el evento termina: corte por hora de fin, no de inicio.
            val restante = event.endTS * 1000L - System.currentTimeMillis()
            if (restante > 0) {
                notificationBuilder.setTimeoutAfter(restante)
            }

            val notification = notificationBuilder.build()

            val id = ID_BASE + (event.id?.toInt() ?: (event.startTS % 100000).toInt())
            manager.notify(id, notification)
        } catch (t: Throwable) {
            // sin permiso de notificaciones o sin canal: no se avisa y ya
        }
    }

    private fun createChannel(context: Context, manager: NotificationManager) {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.banner_canal), NotificationManager.IMPORTANCE_HIGH)
        channel.setShowBadge(true)
        channel.enableVibration(true)
        channel.lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .build()
        // El trino va empaquetado en la app: asi no depende de un archivo de fuera ni del tono del sistema.
        val sound = Uri.parse("android.resource://" + context.packageName + "/raw/evento_trio")
        channel.setSound(sound, attributes)
        manager.createNotificationChannel(channel)
    }
}
