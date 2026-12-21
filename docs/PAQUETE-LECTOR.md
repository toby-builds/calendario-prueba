# Paquete para escribir el lector de capturas nuevo

Version 2 del lector. Sustituye al que hay hoy en la 1.6.86.
Lo que sigue es todo lo que hace falta: donde vive cada cosa, el codigo actual
completo, el encargo nuevo y las pruebas.

Regla de oro: el evento se abre en el formulario y **nunca se guarda solo**.

## 1. Archivos que hay que tocar

| Archivo | Que hace hoy | Que cambia |
|---|---|---|
| `app/src/main/kotlin/org/fossify/calendar/captura/CapturaLector.kt` | Decide el camino y llama al Worker | El camino pasa a ser: imagen siempre primero; texto como respaldo sin internet |
| `app/src/main/kotlin/org/fossify/calendar/captura/CapturaFotos.kt` | Comprime y guarda la foto | Sin cambios, salvo el tamano que se sube si hace falta |
| `app/src/main/kotlin/org/fossify/calendar/captura/EventoCaptura.kt` | Los campos de un evento leido | Igual |
| `app/src/main/kotlin/org/fossify/calendar/captura/CapturaPuente.kt` | Pasa la lectura al formulario | Igual |
| `app/src/main/kotlin/org/fossify/calendar/captura/CapturaCola.kt` | Guarda lecturas sin internet | Igual |
| `app/src/main/kotlin/org/fossify/calendar/captura/CapturaFechas.kt` | Convierte fecha y hora a instantes | Revisar: hoy asume cosas de la hora |
| `app/src/main/kotlin/org/fossify/calendar/activities/CapturaActivity.kt` | Recibe la imagen compartida y abre el formulario | Igual |
| `app/src/main/kotlin/org/fossify/calendar/activities/EventActivity.kt` (lineas 830-870) | Rellena el formulario con lo leido y avisa si hay varios | Igual |
| `worker/index.js` **nuevo**: `worker/lector.js` | No existe en el repo | Aqui va el Worker nuevo con el encargo |

El Worker de hoy (`calendario-vision`) **no esta en nuestra cuenta** y su codigo no
se puede leer. El nuevo se despliega en la cuenta `cesarronier`, junto a los demas.

## 2. El encargo nuevo (va dentro del Worker)

```
Eres el lector de imagenes de una app de calendario. Recibes una imagen y
devuelves los eventos que hay en ella.

1. Mira la imagen completa antes de responder. Puede ser un afiche, un papel
   escrito a mano, una programacion impresa, una captura de pantalla o la foto
   de una pizarra.
2. Un afiche o un aviso suele ser UN evento. Una programacion o una lista puede
   traer varios.
3. El titulo es lo que la persona diria al contarlo, no una etiqueta del cartel.
   Nunca "FECHA", "HORA", "LUGAR", "DIRECCION", "INFORMES" ni "PRECIO".
4. La fecha y la hora salen solo de lo que esta escrito. Si no hay hora escrita,
   el evento va todo el dia.
5. La hora de fin solo se pone si la imagen la dice. Nunca supongas una duracion.
6. El lugar es el valor que acompana a LUGAR / DIRECCION / SEDE, sin la etiqueta.
7. Si un dato no aparece, dejalo vacio. Mejor vacio que inventado.
8. No escribas nombres propios que no esten en la imagen.
9. Devuelve solo el JSON, sin explicaciones ni texto alrededor.

Formato exacto:
{"eventos":[{"titulo":"","fecha":"AAAA-MM-DD","hora_inicio":"HH:MM","hora_fin":"","lugar":"","todo_el_dia":false}]}
```

Sin ejemplos con nombres propios: los ejemplos concretos son los que se filtran
(hoy el modelo responde "Deportivo Cali vs America de Cali" a un afiche de una
escuela, copiado de su propio encargo).

## 3. Las tres pruebas

| # | Imagen | Tiene que devolver |
|---|---|---|
| 1 | `entrada/casos/afiche-escuela-padres.jpg` | Un evento. Titulo "El papel de los padres en el proceso terapeutico de sus hijos: Del consultorio al hogar". Fecha 2026-12-21. Hora 14:00. Lugar "Calle 29 No 13-60, Bavaria". **hora_fin vacia**. Sin "vs". |
| 2 | Programacion de partidos (feed de prueba) | Varios eventos, cada uno con sus equipos, su fecha y su hora. hora_fin solo si viene en el texto. |
| 3 | Foto de un papel con letra normal | Titulo legible. Fecha y hora si se leen. Nada inventado. |

Se da por bueno cuando pasan las tres. Si una falla, se dice cual y por que, y se
ajusta el encargo.

## 4. Modelo y coste

- Modelo de vision: `@cf/meta/llama-3.2-11b-vision-instruct`.
- Cuota gratis: 10.000 neuronas al dia. Una imagen de 1024 px con este encargo
  son unas 20 neuronas: entre 450 y 500 imagenes al dia.
- La imagen que se manda: JPEG de hasta 1024 px (la copia buena de 1600 px se
  queda en el telefono, pegada al evento).

## 5. Codigo actual, tal cual esta en la 1.6.86


### CapturaLector.kt

```kotlin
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
            if (eventos.isNotEmpty() || respuesta.first == null) {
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

```

### CapturaFotos.kt

```kotlin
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

```

### EventoCaptura.kt

```kotlin
package org.fossify.calendar.captura

/**
 * Un evento leido de una captura de pantalla, tal cual lo devuelve el servidor.
 * Las fechas y horas vienen como texto ("2026-12-19", "15:30") para no depender de la zona
 * horaria del servidor: el telefono las convierte a su hora local.
 */
data class EventoCaptura(
    val titulo: String,
    val fecha: String,
    val horaInicio: String,
    val horaFin: String,
    val lugar: String,
    val todoElDia: Boolean
)

```

### CapturaPuente.kt

```kotlin
package org.fossify.calendar.captura

import android.os.Handler
import android.os.Looper

/**
 * El puente entre la pantalla que lee la captura y el formulario del evento.
 *
 * La confirmacion se abre de inmediato (vacia, con la foto arriba) y los campos se llenan en
 * cuanto llega la lectura. Para eso el formulario se apunta aqui y la lectura se publica cuando
 * termina. Se guarda el ultimo resultado: si la lectura llega antes de que el formulario se
 * apunte, igual la recibe.
 */
object CapturaPuente {
    data class Resultado(
        val eventos: List<EventoCaptura>,
        val camino: String,
        val ms: Long,
        val error: String?
    )

    private val principal = Handler(Looper.getMainLooper())
    private val oyentes = mutableListOf<(Resultado) -> Unit>()
    private var ultimo: Resultado? = null

    fun publicar(resultado: Resultado) {
        ultimo = resultado
        principal.post {
            oyentes.toList().forEach { it(resultado) }
        }
    }

    fun registrar(oyente: (Resultado) -> Unit) {
        oyentes.add(oyente)
        ultimo?.let { principal.post { oyente(it) } }
    }

    fun quitar(oyente: (Resultado) -> Unit) {
        oyentes.remove(oyente)
    }

    fun limpiar() {
        oyentes.clear()
        ultimo = null
    }
}

```

### CapturaCola.kt

```kotlin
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

```

### CapturaFechas.kt

```kotlin
package org.fossify.calendar.captura

import java.util.Calendar

/** Convierte la fecha y la hora que devuelve el servidor a la hora del telefono. */
object CapturaFechas {

    /** "2026-12-19" + "15:30" -> milisegundos en la zona horaria del aparato. Null si no se entiende. */
    fun millis(fecha: String, hora: String): Long? {
        val partesFecha = fecha.split("-")
        if (partesFecha.size != 3) return null
        val anio = partesFecha[0].toIntOrNull() ?: return null
        val mes = partesFecha[1].toIntOrNull() ?: return null
        val dia = partesFecha[2].toIntOrNull() ?: return null
        val partesHora = hora.split(":")
        val h = partesHora.getOrNull(0)?.toIntOrNull() ?: 0
        val m = partesHora.getOrNull(1)?.toIntOrNull() ?: 0
        return try {
            Calendar.getInstance().apply {
                clear()
                set(anio, mes - 1, dia, h, m, 0)
            }.timeInMillis
        } catch (t: Throwable) {
            null
        }
    }

    /** La hora de fin; si no vino, dos horas despues del inicio. */
    fun fin(inicio: Long, horaFin: String, fechaFin: String?): Long {
        if (horaFin.isNotBlank()) {
            millis(fechaFin ?: "", horaFin)?.let { return it }
        }
        return inicio + 2 * 3600_000L
    }
}

```

### CapturaActivity.kt

```kotlin
package org.fossify.calendar.activities

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.fossify.calendar.captura.CapturaCola
import org.fossify.calendar.captura.CapturaFotos
import org.fossify.calendar.captura.CapturaLector
import org.fossify.calendar.captura.CapturaPuente
import java.io.File

/**
 * La puerta de entrada cuando se comparte una captura con el Calendario.
 *
 * Hace tres cosas y ninguna mas:
 *  1. guarda una copia comprimida de la imagen (el original no se toca),
 *  2. abre el formulario del evento DE INMEDIATO, con la foto arriba, para que la pantalla de
 *     confirmacion no espere a nadie,
 *  3. lee la captura en segundo plano y llena los campos cuando la lectura llega.
 *
 * Una consulta por imagen compartida: aqui no se mira la galeria ni se corre nada en bucle.
 */
class CapturaActivity : Activity() {
    private val etiqueta = "CapturaCalendario"
    private lateinit var aviso: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inicio = System.currentTimeMillis()
        val uri = uriCompartido(intent)
        if (uri == null) {
            Toast.makeText(this, "No llego ninguna imagen", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Log.i(etiqueta, "captura recibida ts=$inicio")

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0E1116"))
            setPadding(60, 60, 60, 60)
        }
        val titulo = TextView(this).apply {
            text = "Leyendo la captura"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        aviso = TextView(this).apply {
            text = "El evento se abre enseguida. Los datos se llenan solos."
            textSize = 15f
            setTextColor(Color.parseColor("#A7B0BC"))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
        }
        val barra = ProgressBar(this).apply { isIndeterminate = true }
        raiz.addView(titulo)
        raiz.addView(aviso)
        raiz.addView(barra, LinearLayout.LayoutParams(120, 120))
        setContentView(raiz)

        Thread {
            val foto = CapturaFotos.guardar(this, uri)
            if (foto == null) {
                runOnUiThread {
                    Toast.makeText(this, "No pude leer la imagen", Toast.LENGTH_LONG).show()
                    finish()
                }
                return@Thread
            }
            Log.i(etiqueta, "foto lista ${System.currentTimeMillis() - inicio} ms")

            // La confirmacion se abre ya: los campos se llenan cuando llegue la lectura.
            runOnUiThread {
                startActivity(
                    Intent(this, EventActivity::class.java).apply {
                        action = Intent.ACTION_INSERT
                        putExtra("captura_foto", foto.absolutePath)
                        putExtra("captura_leyendo", true)
                        putExtra("captura_ms_inicio", inicio)
                    }
                )
            }

            val lectura = CapturaLector.leer(this, foto)
            CapturaPuente.publicar(
                CapturaPuente.Resultado(lectura.eventos, lectura.camino, lectura.ms, lectura.error)
            )
            if (lectura.error == "sin_conexion" || lectura.error == "sin_servidor") {
                // Sin internet: la lectura queda en cola y se hace cuando vuelva la conexion.
                CapturaCola.encolar(this, foto, null)
            }
            Log.i(etiqueta, "lectura publicada ${System.currentTimeMillis() - inicio} ms camino=${lectura.camino} eventos=${lectura.eventos.size} error=${lectura.error}")
            runOnUiThread { finish() }
        }.start()
    }

    private fun uriCompartido(intent: Intent?): Uri? {
        if (intent == null) return null
        @Suppress("DEPRECATION")
        val directo = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (directo != null) return directo
        val portapapeles = intent.clipData
        if (portapapeles != null && portapapeles.itemCount > 0) {
            return portapapeles.getItemAt(0).uri
        }
        return intent.data
    }
}

```

### EventActivity.kt (lineas 829-872: donde se rellena el formulario)

```kotlin
            aplicarEventoCaptura(mCapturaIndice)
            return
        }
        if (!mCapturaLeyendo) return
        val oyente: (CapturaPuente.Resultado) -> Unit = { resultado ->
            if (resultado.eventos.isNotEmpty()) {
                mCapturaEventos = resultado.eventos
                ordenarCaptura()
                mCapturaIndice = 0
                aplicarEventoCaptura(0)
                val ms = if (mCapturaMsInicio > 0) System.currentTimeMillis() - mCapturaMsInicio else resultado.ms
                Log.i("CapturaCalendario", "campos llenos ts=" + System.currentTimeMillis() + " total=" + ms + " ms camino=" + resultado.camino)
                val segundos = String.format(java.util.Locale.getDefault(), "%.1f", ms / 1000f)
                toast("Captura leida en " + segundos + " s")
                if (resultado.eventos.size > 1) {
                    toast("La captura trae " + resultado.eventos.size + " eventos")
                }
            } else {
                val motivo = when (resultado.error) {
                    "sin_conexion" -> "Sin internet: guarda el evento a mano y la lectura queda en cola"
                    "sin_servidor" -> "Esta compilacion no lleva el servidor de lectura"
                    else -> "No pude leer la captura: llena el evento a mano"
                }
                toast(motivo)
            }
        }
        mCapturaOyente = oyente
        CapturaPuente.registrar(oyente)
    }

    /**
     * El primero de la lista tiene que ser el primero de la captura. Si el modelo los devolvio
     * en otro orden, se ordenan por fecha y hora: en una programacion eso es el orden de arriba
     * abajo, y el primero es el partido que viene.
     */
    private fun ordenarCaptura() {
        mCapturaEventos = mCapturaEventos.sortedWith(
            compareBy({ it.fecha }, { it.horaInicio })
        )
    }

    private fun mostrarFotoCaptura() {
        val foto = mCapturaFoto ?: return
        val mapa = CapturaFotos.bitmap(foto) ?: return
```


## 6. Lo que NO se toca

- El formulario del evento y su guardado.
- La cola sin internet.
- La foto que se queda pegada al evento.
- Nada de la 1.6.86.
