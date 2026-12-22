package org.fossify.calendar.sync

import android.content.Context
import org.fossify.calendar.BuildConfig
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Red de seguridad: si la app se cae, manda el error al servidor y deja la vista del día
 * en modo lista para que la proxima vez abra. El aviso se hace en un hilo aparte y con
 * tiempo limite corto, porque el proceso esta muriendo.
 */
object CrashReporter {

    private const val PREFS = "seguridad_calendario"
    private const val CLAVE_REJILLA_OFF = "rejilla_desactivada"
    private const val CLAVE_VERSION_REJILLA = "version_rejilla"

    fun instalar(contexto: Context) {
        val app = contexto.applicationContext
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, error ->
            try {
                val vista = leerVista(app)
                val texto = describir(error, vista)
                if (vista == VISTA_DIA) {
                    desactivarRejilla(app)
                }
                enviar(texto)
            } catch (ignorado: Throwable) {
            }
            anterior?.uncaughtException(hilo, error)
        }
    }

    /** La rejilla del dia queda apagada hasta que se instale otra version. */
    fun rejillaPermitida(contexto: Context): Boolean {
        val prefs = contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val versionGuardada = prefs.getString(CLAVE_VERSION_REJILLA, "")
        if (versionGuardada != BuildConfig.VERSION_NAME) {
            prefs.edit()
                .putString(CLAVE_VERSION_REJILLA, BuildConfig.VERSION_NAME)
                .putBoolean(CLAVE_REJILLA_OFF, false)
                .apply()
            return true
        }
        return !prefs.getBoolean(CLAVE_REJILLA_OFF, false)
    }

    private fun desactivarRejilla(contexto: Context) {
        contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(CLAVE_VERSION_REJILLA, BuildConfig.VERSION_NAME)
            .putBoolean(CLAVE_REJILLA_OFF, true)
            .commit()
    }

    private fun leerVista(contexto: Context): Int {
        return try {
            org.fossify.calendar.helpers.Config(contexto).storedView
        } catch (ignorado: Throwable) {
            -1
        }
    }

    private fun describir(error: Throwable, vista: Int): String {
        val sb = StringBuilder()
        sb.append("vista=").append(vista).append('\n')
        sb.append(error.javaClass.name).append(": ").append(error.message ?: "").append('\n')
        error.stackTrace.take(25).forEach { sb.append("  at ").append(it.toString()).append('\n') }
        val causa = error.cause
        if (causa != null) {
            sb.append("causa: ").append(causa.javaClass.name).append(": ").append(causa.message ?: "").append('\n')
            causa.stackTrace.take(15).forEach { sb.append("  at ").append(it.toString()).append('\n') }
        }
        return sb.toString().take(6000)
    }

    /** Un aviso de diagnostico que no es una caida: sale por el mismo canal y en su hilo. */
    fun reportar(texto: String) {
        runCatching { enviar(texto) }
    }

    private fun enviar(texto: String) {
        if (!SyncApi.isConfigured()) {
            return
        }
        val hilo = Thread {
            try {
                val url = URL(BuildConfig.SYNC_BASE_URL.trimEnd('/') + "/api/crash")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer " + BuildConfig.SYNC_TOKEN)
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("X-App-Version", BuildConfig.VERSION_NAME)
                val cuerpo = JSONObject()
                    .put("version", BuildConfig.VERSION_NAME)
                    .put("texto", texto)
                    .toString()
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(cuerpo) }
                conn.responseCode
                conn.disconnect()
            } catch (ignorado: Throwable) {
            }
        }
        hilo.start()
        hilo.join(3500)
    }

    const val VISTA_DIA = org.fossify.calendar.helpers.DAILY_VIEW
}
