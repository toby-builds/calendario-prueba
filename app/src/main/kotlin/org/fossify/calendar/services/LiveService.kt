package org.fossify.calendar.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import org.fossify.calendar.R
import org.fossify.calendar.activities.SplashActivity
import org.fossify.calendar.sync.LiveSync

/**
 * Mantiene la conexion viva con el servidor aunque la app este cerrada, como el servicio de Avisos.
 * Notificacion fija (obligatoria para un servicio en primer plano), sin sonido ni vibracion.
 */
class LiveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (t: Throwable) {
            // sin permiso de notificaciones el sistema puede rechazarlo: igual intentamos conectar
        }
        LiveSync.start(this)
        return START_STICKY
    }

    override fun onDestroy() {
        LiveSync.stop()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.conexion_canal), NotificationManager.IMPORTANCE_MIN)
        channel.setShowBadge(false)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_SECRET
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, SplashActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_calendario)
            .setContentTitle(getString(R.string.conexion_titulo))
            .setContentText(getString(R.string.conexion_texto))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "calendario_conexion"
        private const val NOTIFICATION_ID = 4711

        fun start(context: Context) {
            try {
                val intent = Intent(context, LiveService::class.java)
                context.startForegroundService(intent)
            } catch (t: Throwable) {
                try {
                    context.startService(Intent(context, LiveService::class.java))
                } catch (ignored: Throwable) {
                }
            }
        }
    }
}
