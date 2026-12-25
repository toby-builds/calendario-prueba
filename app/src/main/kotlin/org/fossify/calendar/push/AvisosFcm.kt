package org.fossify.calendar.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.fossify.calendar.BuildConfig
import org.fossify.calendar.sync.Crypto
import org.fossify.calendar.sync.RemoteEvent
import org.fossify.calendar.sync.SyncApi
import org.fossify.calendar.sync.SyncRunner
import org.fossify.calendar.sync.SyncScheduler
import org.fossify.commons.helpers.ensureBackgroundThread
import org.json.JSONArray

/**
 * El despertador de Google: recibe el aviso con la app cerrada, sin servicio en primer plano.
 *
 * Llega un aviso, se aplica el cambio y el recordatorio del evento se programa con la alarma
 * de siempre. No se pinta nada por su cuenta: el aviso que suena es el mismo de hoy, con el
 * mismo trino.
 */
class AvisosFcm : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        guardarToken(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val datos = message.data
        val rearma = datos[REARMA] == "1"
        ensureBackgroundThread {
            // La app puede estar cerrada: se abre la sesion guardada antes de descifrar nada.
            Crypto.abrirSesion(this)
            val eventos = eventosDelAviso(datos[EVENTOS])
            if (eventos.isNotEmpty()) {
                // El aviso traia el cambio dentro: se aplica sin preguntar nada al servidor.
                SyncRunner.applyPush(this, eventos)
            } else {
                // Aviso sin cuerpo: se baja lo que cambio (una sola peticion).
                SyncScheduler.pullNow(this)
            }
            if (rearma) {
                // El vigilante pide rearmar: se vuelven a programar las alarmas de los eventos.
                SyncRunner.rearmar(this)
            }
        }
    }

    private fun eventosDelAviso(texto: String?): List<RemoteEvent> {
        if (texto.isNullOrBlank()) {
            return emptyList()
        }
        return try {
            val array = JSONArray(texto)
            ArrayList<RemoteEvent>(array.length()).apply {
                for (i in 0 until array.length()) {
                    add(RemoteEvent.fromJson(array.getJSONObject(i)))
                }
            }
        } catch (t: Throwable) {
            // aviso raro: se cae a la bajada normal
            emptyList()
        }
    }

    companion object {
        /** Tema al que se apunta la app. El servidor manda los avisos a este tema. */
        val TEMA: String = BuildConfig.SYNC_TOPIC

        private const val PREFS = "fcm"
        private const val CLAVE_TOKEN = "token"
        private const val EVENTOS = "eventos"

        /** Marca del aviso que pide rearmar las alarmas (lo manda el vigilante). */
        private const val REARMA = "rearma"

        /** Sin configuracion de Firebase (compilacion sin el archivo) no hay nada que pedir. */
        fun disponible(context: Context): Boolean = try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (t: Throwable) {
            false
        }

        /**
         * Pide el token y se apunta al tema. Se llama al arrancar la app.
         * Si el telefono no tiene los servicios de Google o falta el archivo, no hace nada:
         * la bajada de cada 15 minutos sigue siendo la red de seguridad.
         */
        fun registrar(context: Context) {
            if (!SyncApi.isConfigured() || !disponible(context)) {
                return
            }
            try {
                val app = context.applicationContext
                FirebaseMessaging.getInstance().subscribeToTopic(TEMA)
                FirebaseMessaging.getInstance().token.addOnCompleteListener { tarea ->
                    // Sin servicios de Google la tarea falla, y leer .result en una tarea fallida
                    // lanza y tumba la app: se mira primero si salio bien, y aun asi se protege.
                    if (!tarea.isSuccessful) {
                        return@addOnCompleteListener
                    }
                    val token = try {
                        tarea.result
                    } catch (t: Throwable) {
                        null
                    }
                    if (token != null) {
                        guardarToken(app, token)
                    }
                }
            } catch (t: Throwable) {
                // sin servicios de Google no hay avisos: queda la red de seguridad
            }
        }

        fun guardarToken(context: Context, token: String) {
            if (token.isBlank()) {
                return
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(CLAVE_TOKEN, token)
                .apply()
        }

        /** El token de este telefono, para poder mirarlo en la app cuando algo no llega. */
        fun tokenGuardado(context: Context): String =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CLAVE_TOKEN, "") ?: ""
    }
}
