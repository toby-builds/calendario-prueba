package org.fossify.calendar.captura

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Las fotos de las capturas compartidas: se guardan dentro de la app, no se suben a ningun
 * sitio permanente y quedan pegadas al evento que sale de ellas.
 *
 * Se comprimen dos veces: una copia buena (hasta 1600 px) que es la que se guarda con el
 * evento, y otra pequena (hasta 1024 px) que es la unica que viaja al servidor cuando hace
 * falta mirar la imagen. El original de la galeria no se toca ni se copia entero.
 */
object CapturaFotos {
    private const val CARPETA = "capturas"
    private const val PREFS = "capturas_fotos"

    private fun carpeta(context: Context): File =
        File(context.filesDir, CARPETA).apply { if (!exists()) mkdirs() }

    /** Decodifica el URI compartido y guarda una copia comprimida. Null si no se pudo leer. */
    fun guardar(context: Context, uri: Uri): File? = try {
        val crudo = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: run {
                android.util.Log.i("CapturaCalendario", "no pude abrir la imagen compartida: $uri")
                return null
            }
        val reducido = escalar(crudo, 1600)
        val destino = File(carpeta(context), "captura-" + System.currentTimeMillis() + ".jpg")
        FileOutputStream(destino).use { salida ->
            reducido.compress(Bitmap.CompressFormat.JPEG, 82, salida)
        }
        if (reducido !== crudo) crudo.recycle()
        destino
    } catch (t: Throwable) {
        android.util.Log.i("CapturaCalendario", "fallo leyendo la imagen: ${t.message}")
        null
    }

    fun escalar(origen: Bitmap, lado: Int): Bitmap {
        val mayor = maxOf(origen.width, origen.height)
        if (mayor <= lado) return origen
        val factor = lado.toFloat() / mayor
        return Bitmap.createScaledBitmap(
            origen,
            (origen.width * factor).toInt().coerceAtLeast(1),
            (origen.height * factor).toInt().coerceAtLeast(1),
            true
        )
    }

    /** Los bytes que se mandan al servidor cuando toca mirar la imagen. */
    fun paraSubir(foto: File): ByteArray {
        val original = BitmapFactory.decodeFile(foto.absolutePath) ?: return ByteArray(0)
        val chico = escalar(original, 1024)
        val salida = java.io.ByteArrayOutputStream()
        chico.compress(Bitmap.CompressFormat.JPEG, 78, salida)
        if (chico !== original) original.recycle()
        return salida.toByteArray()
    }

    fun bitmap(foto: File): Bitmap? = try {
        BitmapFactory.decodeFile(foto.absolutePath)
    } catch (t: Throwable) {
        null
    }

    // --- La foto que queda pegada al evento ---

    fun asociar(context: Context, eventId: Long?, foto: File?) {
        if (eventId == null || foto == null) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(eventId.toString(), foto.absolutePath).apply()
    }

    fun deEvento(context: Context, eventId: Long?): File? {
        if (eventId == null) return null
        val ruta = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(eventId.toString(), null) ?: return null
        val archivo = File(ruta)
        return if (archivo.exists()) archivo else null
    }

    fun borrarHuerfanas(context: Context, horas: Int = 72) {
        val limite = System.currentTimeMillis() - horas * 3600_000L
        val usadas = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.values
            .mapNotNull { it as? String }.toSet()
        carpeta(context).listFiles()?.forEach { archivo ->
            if (archivo.lastModified() < limite && archivo.absolutePath !in usadas) archivo.delete()
        }
    }

    fun listaVacia(): JSONArray = JSONArray()

    fun aJson(eventos: List<EventoCaptura>): String {
        val arreglo = JSONArray()
        eventos.forEach { e ->
            arreglo.put(
                JSONObject()
                    .put("titulo", e.titulo)
                    .put("fecha", e.fecha)
                    .put("hora_inicio", e.horaInicio)
                    .put("hora_fin", e.horaFin)
                    .put("lugar", e.lugar)
                    .put("todo_el_dia", e.todoElDia)
            )
        }
        return arreglo.toString()
    }

    fun deJson(texto: String?): List<EventoCaptura> {
        if (texto.isNullOrBlank()) return emptyList()
        return try {
            val arreglo = JSONArray(texto)
            (0 until arreglo.length()).mapNotNull { i ->
                val o = arreglo.optJSONObject(i) ?: return@mapNotNull null
                val titulo = o.optString("titulo", "").trim()
                val fecha = o.optString("fecha", "").trim()
                if (titulo.isEmpty() || fecha.isEmpty()) return@mapNotNull null
                EventoCaptura(
                    titulo = titulo,
                    fecha = fecha,
                    horaInicio = o.optString("hora_inicio", "00:00"),
                    horaFin = o.optString("hora_fin", ""),
                    lugar = o.optString("lugar", ""),
                    todoElDia = o.optBoolean("todo_el_dia", false)
                )
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }
}
