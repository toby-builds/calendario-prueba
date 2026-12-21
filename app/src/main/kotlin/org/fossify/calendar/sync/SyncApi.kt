package org.fossify.calendar.sync

import org.fossify.calendar.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cliente del canal propio del calendario. El contenido de cada evento viaja cifrado con la
 * llave del telefono: el servidor guarda bloques cerrados, no titulos ni horas.
 * La direccion y el token se inyectan al compilar (BuildConfig). Si estan vacios, no se sincroniza.
 */
object SyncApi {

    fun isConfigured(): Boolean =
        BuildConfig.SYNC_BASE_URL.isNotBlank() && BuildConfig.SYNC_TOKEN.isNotBlank()

    private fun connection(path: String, method: String): HttpURLConnection {
        val conn = URL(BuildConfig.SYNC_BASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("Authorization", "Bearer " + BuildConfig.SYNC_TOKEN)
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        // Para poder distinguir en los registros del servidor que version pide.
        conn.setRequestProperty("X-App-Version", BuildConfig.VERSION_NAME)
        if (method != "GET") {
            conn.doOutput = true
        }
        return conn
    }

    private fun exchange(conn: HttpURLConnection, payload: JSONObject?): JSONObject {
        if (payload != null) {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("HTTP $code: " + text.take(200))
        }
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    /** Los sobres de la llave, tal cual los dejo la app. Null si el servidor no tiene ninguno. */
    fun clave(): String? {
        val json = exchange(connection("/api/clave", "GET"), null)
        val datos = json.optString("datos", "")
        // optString devuelve el texto "null" cuando el servidor manda un nulo de verdad.
        return if (datos.isBlank() || datos == "null") null else datos
    }

    fun guardarClave(datos: String): Boolean = try {
        exchange(connection("/api/clave", "PUT"), JSONObject().put("datos", datos))
        true
    } catch (t: Throwable) {
        false
    }

    fun pull(since: Long): Pair<Long, List<RemoteEvent>> {
        val json = exchange(connection("/api/events?since=$since", "GET"), null)
        val now = json.optLong("now", System.currentTimeMillis())
        val array = json.optJSONArray("events") ?: JSONArray()
        val events = ArrayList<RemoteEvent>(array.length())
        for (i in 0 until array.length()) {
            events.add(RemoteEvent.fromJson(array.getJSONObject(i)))
        }
        return now to events
    }

    fun push(event: RemoteEvent): RemoteEvent? = pushMany(listOf(event)).firstOrNull()

    /** Sube una tanda. El servidor responde con lo que guardo, en el mismo orden. */
    fun pushMany(events: List<RemoteEvent>): List<RemoteEvent> {
        if (events.isEmpty()) {
            return emptyList()
        }
        val array = JSONArray()
        for (event in events) {
            array.put(event.toJson())
        }
        val json = exchange(connection("/api/events", "POST"), JSONObject().put("events", array))
        val guardados = json.optJSONArray("events") ?: return emptyList()
        val salida = ArrayList<RemoteEvent>(guardados.length())
        for (i in 0 until guardados.length()) {
            salida.add(RemoteEvent.fromJson(guardados.getJSONObject(i)))
        }
        return salida
    }

    /**
     * Recordatorios: los cambios que ya tiene el servidor de Recordatorios, traidos por la puerta
     * de este worker. Devuelve el cursor nuevo y la lista de cambios.
     */
    fun pullRecordatorios(desde: Long): Pair<Long, List<RemoteRecordatorio>> {
        val json = exchange(connection("/api/recordatorios?desde=$desde", "GET"), null)
        val cursor = json.optLong("cursor", desde)
        val array = json.optJSONArray("cambios") ?: JSONArray()
        val cambios = ArrayList<RemoteRecordatorio>(array.length())
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i).optJSONObject("item") ?: continue
            cambios.add(RemoteRecordatorio.fromJson(item))
        }
        return cursor to cambios
    }

    /** Marca hecho: en Recordatorios eso es borrar el recordatorio en su servidor. */
    fun marcarRecordatorioHecho(id: String, rev: Int): Boolean = try {
        exchange(connection("/api/recordatorios/$id", "DELETE"), JSONObject().put("rev", rev))
        true
    } catch (t: Throwable) {
        false
    }

    /** Si el recordatorio repite: en vez de borrarlo, se pasa a la proxima fecha. */
    fun moverRecordatorio(id: String, rev: Int, nuevoDueAt: Long): Boolean = try {
        exchange(connection("/api/recordatorios/$id", "PATCH"),
            JSONObject().put("rev", rev).put("dueAt", nuevoDueAt))
        true
    } catch (t: Throwable) {
        false
    }

    fun tombstone(id: String) {
        val payload = JSONObject().put("ids", JSONArray().put(id))
        exchange(connection("/api/events/delete", "POST"), payload)
    }
}
