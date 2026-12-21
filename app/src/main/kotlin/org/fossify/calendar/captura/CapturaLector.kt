package org.fossify.calendar.captura

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.fossify.calendar.BuildConfig
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * El lector de capturas.
 *
 * Dos caminos, y siempre se intenta el rapido primero:
 *  1. El telefono saca el texto de la imagen (ML Kit, en el propio aparato, sin internet) y
 *     manda SOLO ese texto al modelo, que lo ordena en campos. Es el camino normal.
 *  2. Si la imagen no trae texto util (una foto, un afiche), se manda la imagen comprimida al
 *     modelo de vision, que la mira y devuelve los mismos campos.
 *
 * Una consulta por imagen compartida. Nada de mirar la galeria ni de correr en segundo plano.
 */
object CapturaLector {
    private const val ETIQUETA = "CapturaCalendario"
    private const val MINIMO_TEXTO = 25

    data class Lectura(
        val eventos: List<EventoCaptura>,
        val camino: String,
        val ms: Long,
        val error: String? = null
    )

    fun hayInternet(context: Context): Boolean {
        val gestor = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val red = gestor.activeNetwork ?: return false
        val capacidades = gestor.getNetworkCapabilities(red) ?: return false
        return capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // Basta con la direccion: el token es opcional (si el Worker no lo pide, va vacio).
    fun configurado(): Boolean = BuildConfig.VISION_BASE_URL.isNotBlank()

    /**
     * Carga el modelo de texto antes de que haga falta. En un telefono normal el primer OCR
     * tarda un par de segundos en cargar el modelo; eso no puede caerle encima al que acaba de
     * darle Compartir. Se hace una sola vez, al abrir la app, con una imagen diminuta.
     */
    fun calentar() {
        try {
            val lienzo = Bitmap.createBitmap(120, 40, Bitmap.Config.ARGB_8888)
            val lapiz = android.graphics.Canvas(lienzo)
            lapiz.drawColor(android.graphics.Color.WHITE)
            val pincel = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 18f
            }
            lapiz.drawText("12:30", 4f, 26f, pincel)
            textoDeImagen(lienzo)
            lienzo.recycle()
            Log.i(ETIQUETA, "modelo de texto cargado")
        } catch (t: Throwable) {
            Log.i(ETIQUETA, "no se pudo calentar el modelo de texto: ${t.message}")
        }
    }

    /** Saca el texto de la imagen en el propio telefono. Vacio si no hay nada legible. */
    fun textoDeImagen(bitmap: Bitmap): String {
        val inicio = System.currentTimeMillis()
        val cliente = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val espera = CountDownLatch(1)
        var texto = ""
        try {
            cliente.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { resultado -> texto = resultado.text }
                .addOnFailureListener { texto = "" }
                .addOnCompleteListener { espera.countDown() }
            espera.await(7, TimeUnit.SECONDS)
        } catch (t: Throwable) {
            texto = ""
        } finally {
            cliente.close()
        }
        Log.i(ETIQUETA, "ocr ${System.currentTimeMillis() - inicio} ms, ${texto.length} caracteres")
        return texto
    }

    /**
     * Lee la foto y devuelve los eventos. Nunca lanza: los fallos vuelven en [Lectura.error]
     * para que la pantalla pueda decir que paso.
     */
    fun leer(context: Context, foto: File): Lectura {
        val inicio = System.currentTimeMillis()
        if (!configurado()) {
            return Lectura(emptyList(), "sin_servidor", 0, "sin_servidor")
        }
        if (!hayInternet(context)) {
            return Lectura(emptyList(), "sin_conexion", 0, "sin_conexion")
        }

        val bitmap = CapturaFotos.bitmap(foto)
        val texto = if (bitmap != null) textoDeImagen(bitmap) else ""
        val msOcr = System.currentTimeMillis() - inicio

        if (texto.trim().length >= MINIMO_TEXTO) {
            val respuesta = pedir("/ordenar", JSONObject().put("texto", texto))
            val eventos = respuesta.second
            Log.i(
                ETIQUETA,
                "camino=texto ocr=${msOcr}ms total=${System.currentTimeMillis() - inicio}ms " +
                    "eventos=${eventos.size} error=${respuesta.first}"
            )
            // Si el texto no dio ningun evento, se prueba con la imagen: el texto puede venir
            // desordenado y la imagen dice mas.
            if (eventos.isNotEmpty()) {
                return Lectura(eventos, "texto", System.currentTimeMillis() - inicio, respuesta.first)
            }
        }

        val bytes = CapturaFotos.paraSubir(foto)
        if (bytes.isEmpty()) {
            return Lectura(emptyList(), "imagen", System.currentTimeMillis() - inicio, "imagen_ilegible")
        }
        val respuesta = pedirImagen(bytes)
        Log.i(
            ETIQUETA,
            "camino=imagen ocr=${msOcr}ms total=${System.currentTimeMillis() - inicio}ms " +
                "eventos=${respuesta.second.size} error=${respuesta.first}"
        )
        return Lectura(respuesta.second, "imagen", System.currentTimeMillis() - inicio, respuesta.first)
    }

    private fun pedir(ruta: String, cuerpo: JSONObject): Pair<String?, List<EventoCaptura>> {
        return try {
            val conexion = java.net.URL(BuildConfig.VISION_BASE_URL.trimEnd('/') + ruta)
                .openConnection() as java.net.HttpURLConnection
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 6000
            conexion.readTimeout = 25000
            conexion.doOutput = true
            conexion.setRequestProperty("Authorization", "Bearer " + BuildConfig.VISION_TOKEN)
            conexion.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conexion.setRequestProperty("User-Agent", "CalendarioApp/" + BuildConfig.VERSION_NAME)
            conexion.outputStream.use { it.write(cuerpo.toString().toByteArray()) }
            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) conexion.inputStream else conexion.errorStream
            val texto = flujo?.bufferedReader()?.use { it.readText() } ?: ""
            conexion.disconnect()
            if (codigo !in 200..299) {
                Pair("http_$codigo", emptyList())
            } else {
                Pair(null, leerEventos(JSONObject(texto)))
            }
        } catch (t: Throwable) {
            Pair("sin_conexion", emptyList())
        }
    }

    private fun pedirImagen(bytes: ByteArray): Pair<String?, List<EventoCaptura>> {
        return try {
            val conexion = java.net.URL(BuildConfig.VISION_BASE_URL.trimEnd('/') + "/leer")
                .openConnection() as java.net.HttpURLConnection
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 6000
            conexion.readTimeout = 30000
            conexion.doOutput = true
            conexion.setRequestProperty("Authorization", "Bearer " + BuildConfig.VISION_TOKEN)
            conexion.setRequestProperty("Content-Type", "image/jpeg")
            conexion.setRequestProperty("User-Agent", "CalendarioApp/" + BuildConfig.VERSION_NAME)
            conexion.outputStream.use { it.write(bytes) }
            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) conexion.inputStream else conexion.errorStream
            val texto = flujo?.bufferedReader()?.use { it.readText() } ?: ""
            conexion.disconnect()
            if (codigo !in 200..299) Pair("http_$codigo", emptyList())
            else Pair(null, leerEventos(JSONObject(texto)))
        } catch (t: Throwable) {
            Pair("sin_conexion", emptyList())
        }
    }

    private fun leerEventos(json: JSONObject): List<EventoCaptura> {
        val arreglo = json.optJSONArray("eventos") ?: return emptyList()
        val salida = ArrayList<EventoCaptura>(arreglo.length())
        for (i in 0 until arreglo.length()) {
            val o = arreglo.optJSONObject(i) ?: continue
            val titulo = o.optString("titulo", "").trim()
            val fecha = o.optString("fecha", "").trim()
            if (titulo.isEmpty() || fecha.isEmpty()) continue
            salida.add(
                EventoCaptura(
                    titulo = titulo,
                    fecha = fecha,
                    horaInicio = o.optString("hora_inicio", "00:00"),
                    horaFin = o.optString("hora_fin", ""),
                    lugar = o.optString("lugar", ""),
                    todoElDia = o.optBoolean("todo_el_dia", false)
                )
            )
        }
        return salida
    }
}
