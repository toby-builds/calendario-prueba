package org.fossify.calendar.captura

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import org.fossify.calendar.R
import org.fossify.calendar.activities.EventActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * La cola de capturas sin internet.
 *
 * Si se comparte una captura sin conexion, el evento se guarda a mano y la lectura queda aqui.
 * Se procesa cuando vuelve la conexion (el sistema avisa) y al abrir la app. Nada de revisar
 * la red en bucle: un aviso del sistema y una pasada al abrir, nada mas.
 */
object CapturaCola {
    private const val ETIQUETA = "CapturaCalendario"
    private const val PREFS = "capturas_cola"
    private const val CLAVE = "pendientes"
    private const val CANAL = "capturas"
    private var corriendo = false

    fun encolar(context: Context, foto: File?, eventId: Long?) {
        if (foto == null) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arreglo = leer(prefs)
        arreglo.put(
            JSONObject()
                .put("foto", foto.absolutePath)
                .put("evento", eventId ?: 0L)
                .put("ts", System.currentTimeMillis())
        )
        prefs.edit().putString(CLAVE, arreglo.toString()).apply()
        Log.i(ETIQUETA, "captura en cola: ${arreglo.length()} pendientes")
    }

    /** Cuando el evento se guarda a mano, la captura en cola queda apuntando a ese evento. */
    fun asociarEvento(context: Context, rutaFoto: String?, eventId: Long?) {
        if (rutaFoto == null || eventId == null || eventId == 0L) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arreglo = leer(prefs)
        var cambio = false
        for (i in 0 until arreglo.length()) {
            val entrada = arreglo.optJSONObject(i) ?: continue
            if (entrada.optString("foto") == rutaFoto && entrada.optLong("evento", 0L) == 0L) {
                entrada.put("evento", eventId)
                cambio = true
            }
        }
        if (cambio) prefs.edit().putString(CLAVE, arreglo.toString()).apply()
    }

    private fun leer(prefs: android.content.SharedPreferences): JSONArray = try {
        JSONArray(prefs.getString(CLAVE, "[]") ?: "[]")
    } catch (t: Throwable) {
        JSONArray()
    }

    fun pendientes(context: Context): Int =
        leer(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)).length()

    /** Una pasada por la cola. Si no hay internet, se queda como esta y se reintenta al volver. */
    fun procesar(context: Context) {
        if (corriendo) return
        corriendo = true
        try {
            val app = context.applicationContext
            if (!CapturaLector.hayInternet(app)) return
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val arreglo = leer(prefs)
            if (arreglo.length() == 0) return
            val quedan = JSONArray()
            for (i in 0 until arreglo.length()) {
                val entrada = arreglo.optJSONObject(i) ?: continue
                val foto = File(entrada.optString("foto", ""))
                if (!foto.exists()) continue
                val lectura = CapturaLector.leer(app, foto)
                if (lectura.eventos.isEmpty()) {
                    quedan.put(entrada)
                    continue
                }
                avisar(app, entrada, lectura)
            }
            prefs.edit().putString(CLAVE, quedan.toString()).apply()
        } catch (t: Throwable) {
            Log.i(ETIQUETA, "la cola fallo: ${t.message}")
        } finally {
            corriendo = false
        }
    }

    private fun avisar(context: Context, entrada: JSONObject, lectura: CapturaLector.Lectura) {
        val eventId = entrada.optLong("evento", 0L)
        val foto = entrada.optString("foto", "")
        val intent = Intent(context, EventActivity::class.java).apply {
            putExtra(org.fossify.calendar.helpers.EVENT_ID, eventId)
            putExtra("captura_foto", foto)
            putExtra("captura_eventos", CapturaFotos.aJson(lectura.eventos))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendiente = PendingIntent.getActivity(
            context,
            (entrada.optLong("ts", System.currentTimeMillis()) % 100000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val gestor = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            gestor.createNotificationChannel(
                NotificationChannel(
                    CANAL,
                    "Calendario",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val aviso = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_calendar_vector)
            .setContentTitle("Captura leida")
            .setContentText("Toca para revisar: " + lectura.eventos.first().titulo)
            .setContentIntent(pendiente)
            .setAutoCancel(true)
            .build()
        gestor.notify(9000 + (entrada.optLong("ts", 0L) % 1000).toInt(), aviso)
    }

    /** El aviso del sistema cuando vuelve la conexion. Se apunta una sola vez, al abrir la app. */
    fun vigilarRed(context: Context) {
        val gestor = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        try {
            gestor.registerNetworkCallback(
                android.net.NetworkRequest.Builder()
                    .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(red: Network) {
                        Thread { procesar(context.applicationContext) }.start()
                    }
                }
            )
        } catch (t: Throwable) {
            Log.i(ETIQUETA, "no se pudo vigilar la red: ${t.message}")
        }
    }
}
