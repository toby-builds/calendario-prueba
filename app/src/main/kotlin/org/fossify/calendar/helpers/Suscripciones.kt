package org.fossify.calendar.helpers

import android.content.Context
import android.content.Intent
import android.graphics.Color
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.updateWidgets
import org.fossify.calendar.models.CalendarEntity
import org.fossify.calendar.models.Event
import org.joda.time.DateTimeZone
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Un calendario de fuera al que la app esta suscrita. */
data class Suscripcion(
    val id: Long,
    val nombre: String,
    val url: String,
    val color: Int,
    val ultimaLectura: Long = 0L,
    val ultimoError: String = "",
    val eventos: Int = 0,
    /** Apagada: se queda guardada pero no se baja ni muestra sus eventos. */
    val activa: Boolean = true,
)

/**
 * Suscripciones a calendarios de fuera (.ics).
 *
 * Cada suscripcion es un calendario mas de la app, con su color, para que sus eventos se vean
 * junto a los propios pero aparte. Los eventos de fuera se guardan con dirty = 0 y sin id de
 * servidor: no se suben nunca y la sincronizacion normal los ignora.
 */
object Suscripciones {

    const val FUENTE = "suscripcion"
    private const val CLAVE = "suscripciones_json"
    const val REFRESCO_MS = 6 * 60 * 60 * 1000L
    private const val LIMITE_DESCARGA_MS = 25000L
    private const val TAMANO_MAXIMO = 10 * 1024 * 1024

    private val PALETA = intArrayOf(
        0xFF2F6BB8.toInt(),
        0xFF7A2233.toInt(),
        0xFF2E7D5B.toInt(),
        0xFFB0731E.toInt(),
        0xFF6A4C93.toInt(),
        0xFF1F7A8C.toInt(),
        0xFF9C3D54.toInt(),
        0xFF4E6E5D.toInt(),
    )

    data class Resumen(val actualizadas: Int, val fallidas: Int, val eventos: Int, val errores: List<String>)

    fun todas(context: Context): List<Suscripcion> {
        val crudo = context.config.suscripcionesJson
        if (crudo.isBlank()) {
            return emptyList()
        }
        return try {
            val array = JSONArray(crudo)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                Suscripcion(
                    id = o.optLong("id"),
                    nombre = o.optString("nombre"),
                    url = o.optString("url"),
                    color = o.optInt("color"),
                    ultimaLectura = o.optLong("ultimaLectura"),
                    ultimoError = o.optString("ultimoError"),
                    eventos = o.optInt("eventos"),
                    activa = o.optBoolean("activa", true),
                )
            }.filter { it.id > 0 && it.url.isNotBlank() }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    private fun guardar(context: Context, lista: List<Suscripcion>) {
        val array = JSONArray()
        for (s in lista) {
            array.put(
                JSONObject()
                    .put("id", s.id)
                    .put("nombre", s.nombre)
                    .put("url", s.url)
                    .put("color", s.color)
                    .put("ultimaLectura", s.ultimaLectura)
                    .put("ultimoError", s.ultimoError)
                    .put("eventos", s.eventos)
                    .put("activa", s.activa)
            )
        }
        context.config.suscripcionesJson = array.toString()
    }

    fun deCalendario(context: Context, calendarId: Long): Suscripcion? =
        todas(context).firstOrNull { it.id == calendarId }

    fun esDeSuscripcion(context: Context, calendarId: Long): Boolean =
        todas(context).any { it.id == calendarId }

    fun ids(context: Context): Set<Long> = todas(context).map { it.id }.toSet()

    /** Agrega una suscripcion y su calendario. Devuelve null si el nombre o la direccion no sirven. */
    fun agregar(context: Context, nombre: String, url: String): Suscripcion? {
        val limpioNombre = nombre.trim().ifBlank { "Calendario de fuera" }.take(60)
        val limpiaUrl = normalizarUrl(url) ?: return null
        val lista = todas(context).toMutableList()
        if (lista.size >= 30) {
            return null
        }
        val color = PALETA[lista.size % PALETA.size]
        // Que no se llame igual que una categoria de la app: la sincronizacion busca el
        // calendario por nombre y un choque mandaria eventos al sitio equivocado.
        val tituloLibre = if (context.calendarsDB.getCalendarIdWithTitle(limpioNombre) != null) {
            "$limpioNombre (de fuera)".take(60)
        } else {
            limpioNombre
        }
        val calendario = CalendarEntity(
            id = null,
            title = tituloLibre,
            color = color,
            caldavCalendarId = 0,
            type = OTHER_EVENT,
        )
        val calId = context.calendarsDB.insertOrUpdate(calendario)
        if (calId <= 0) {
            return null
        }
        val nueva = Suscripcion(id = calId, nombre = tituloLibre, url = limpiaUrl, color = color)
        lista.add(nueva)
        guardar(context, lista)
        asegurarVisible(context, calId)
        return nueva
    }

    /**
     * Enciende o apaga una suscripcion sin borrarla. Al apagarla se quitan sus eventos de la
     * app (para que no ensucien el calendario) pero se queda guardada, con su calendario, y al
     * encenderla se vuelve a bajar entera.
     */
    fun activar(context: Context, id: Long, activa: Boolean) {
        val lista = todas(context).toMutableList()
        val posicion = lista.indexOfFirst { it.id == id }
        if (posicion < 0) {
            return
        }
        val s = lista[posicion]
        if (s.activa == activa) {
            return
        }
        lista[posicion] = s.copy(
            activa = activa,
            ultimaLectura = if (activa) 0L else s.ultimaLectura,
            ultimoError = "",
        )
        guardar(context, lista)
        // La casilla del cajon y el filtro son la misma lista que esto: apagar aqui tiene que
        // desmarcarla alli, y encender tiene que volver a marcarla.
        if (activa) {
            asegurarVisible(context, id)
        } else {
            context.config.displayCalendars = context.config.displayCalendars.minus(id.toString())
        }
        if (!activa) {
            val eventos = context.eventsDB.getEventAndTasksIdsByCalendar(id)
            if (eventos.isNotEmpty()) {
                context.eventsDB.deleteEvents(eventos)
            }
            try {
                context.sendBroadcast(Intent(ACTION_EVENTS_CHANGED).setPackage(context.packageName))
            } catch (t: Throwable) {
                // sin pantalla abierta no hay a quien avisar
            }
            context.updateWidgets()
        }
    }

    fun quitar(context: Context, id: Long) {
        val lista = todas(context).toMutableList()
        val sub = lista.firstOrNull { it.id == id } ?: return
        lista.remove(sub)
        guardar(context, lista)
        val eventos = context.eventsDB.getEventAndTasksIdsByCalendar(id)
        if (eventos.isNotEmpty()) {
            context.eventsDB.deleteEvents(eventos)
        }
        // El calendario no puede quedarse en la lista. Se borra por id y, si el id quedo viejo
        // (por ejemplo despues de una restauracion), tambien por el nombre con el que se creo.
        val calendario = context.calendarsDB.getCalendarWithId(id)
        if (calendario != null) {
            context.calendarsDB.deleteCalendars(listOf(calendario))
        }
        val porNombre = context.calendarsDB.getCalendarIdWithTitle(sub.nombre)
        if (porNombre != null && porNombre != id) {
            val sobrante = context.calendarsDB.getCalendarWithId(porNombre)
            if (sobrante != null) {
                val eventosSobrantes = context.eventsDB.getEventAndTasksIdsByCalendar(porNombre)
                if (eventosSobrantes.isNotEmpty()) {
                    context.eventsDB.deleteEvents(eventosSobrantes)
                }
                context.calendarsDB.deleteCalendars(listOf(sobrante))
            }
        }
        // Y que no siga elegido en el filtro.
        context.config.displayCalendars = context.config.displayCalendars
            .minus(id.toString())
            .minus((porNombre ?: id).toString())
        try {
            context.sendBroadcast(Intent(ACTION_EVENTS_CHANGED).setPackage(context.packageName))
        } catch (t: Throwable) {
            // sin pantalla abierta no hay a quien avisar
        }
        context.updateWidgets()
    }

    /** Deja el calendario de la suscripcion visible en las vistas. */
    private fun asegurarVisible(context: Context, calendarId: Long) {
        val clave = calendarId.toString()
        val visibles = context.config.displayCalendars
        if (!visibles.contains(clave)) {
            context.config.displayCalendars = visibles.plus(clave)
        }
    }

    /** El aviso que el puso a mano en un evento de una suscripcion, si lo puso. */
    fun avisoManual(context: Context, uid: String): Int? {
        if (uid.isBlank()) return null
        return try {
            val o = org.json.JSONObject(context.config.suscripcionesAvisosManual)
            if (o.has(uid)) o.getInt(uid) else null
        } catch (t: Throwable) {
            null
        }
    }

    /** Guarda el aviso puesto a mano para que no se pierda al releer el .ics. */
    fun guardarAvisoManual(context: Context, uid: String, minutos: Int) {
        if (uid.isBlank()) return
        val o = try {
            org.json.JSONObject(context.config.suscripcionesAvisosManual)
        } catch (t: Throwable) {
            org.json.JSONObject()
        }
        try {
            o.put(uid, minutos)
            context.config.suscripcionesAvisosManual = o.toString()
        } catch (t: Throwable) {
            // si no se puede guardar, el aviso dura hasta la proxima lectura
        }
    }

    fun normalizarUrl(url: String): String? {
        var limpia = url.trim()
        if (limpia.isEmpty()) {
            return null
        }
        // webcal:// es lo que copian muchos sitios de calendarios: por debajo es https.
        if (limpia.startsWith("webcal://", ignoreCase = true)) {
            limpia = "https://" + limpia.substring("webcal://".length)
        }
        if (!limpia.startsWith("http://") && !limpia.startsWith("https://")) {
            limpia = "https://$limpia"
        }
        return try {
            val u = URL(limpia)
            if (u.host.isNullOrBlank()) null else u.toString()
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Actualiza las suscripciones que ya tocan (cada 6 horas) o todas si se pide.
     * Una que falle no toca a las demas: se guarda su error y se queda con lo ultimo bueno.
     */
    fun actualizar(context: Context, forzar: Boolean = false, soloId: Long? = null): Resumen {
        val lista = todas(context)
        if (lista.isEmpty()) {
            return Resumen(0, 0, 0, emptyList())
        }
        // Los eventos que ya estaban guardados se crearon sin aviso. Al llegar esta version
        // hay que rehacerlos una vez para que el aviso del .ics les llegue tambien a ellos.
        val faltanAvisos = !context.config.suscripcionesAvisosAplicados ||
            !context.config.suscripcionesAvisosAplicadosV2
        val refrescar = forzar || faltanAvisos
        val ahora = System.currentTimeMillis()
        val desde = ahora / 1000L - 30L * 86400L
        val hasta = ahora / 1000L + 365L * 86400L
        var actualizadas = 0
        var fallidas = 0
        var eventos = 0
        val errores = ArrayList<String>()
        val nuevaLista = ArrayList<Suscripcion>()

        for (s in lista) {
            if (!s.activa) {
                // Apagada: ni se baja ni se toca. Sigue guardada por si la vuelve a encender.
                nuevaLista.add(s)
                continue
            }
            if (soloId != null && s.id != soloId) {
                nuevaLista.add(s)
                continue
            }
            val toca = refrescar || s.ultimaLectura <= 0L || (ahora - s.ultimaLectura) >= REFRESCO_MS
            if (!toca) {
                nuevaLista.add(s)
                continue
            }
            try {
                val texto = descargar(s.url)
                val leidos = IcsLector.leer(texto, desde, hasta)
                reemplazar(context, s.id, leidos)
                nuevaLista.add(s.copy(ultimaLectura = ahora, ultimoError = "", eventos = leidos.size))
                actualizadas++
                eventos += leidos.size
            } catch (t: Throwable) {
                val mensaje = describir(t)
                nuevaLista.add(s.copy(ultimaLectura = ahora, ultimoError = mensaje))
                fallidas++
                errores.add("${s.nombre}: $mensaje")
            }
        }

        // La marca solo se pone cuando de verdad se rehizo alguna: si no habia internet,
        // se reintenta en la siguiente pasada.
        if (soloId == null && (actualizadas > 0 || lista.isEmpty())) {
            context.config.suscripcionesAvisosAplicados = true
            context.config.suscripcionesAvisosAplicadosV2 = true
        }
        guardar(context, nuevaLista)
        if (actualizadas > 0) {
            try {
                context.sendBroadcast(Intent(ACTION_EVENTS_CHANGED).setPackage(context.packageName))
            } catch (t: Throwable) {
                // sin pantalla abierta no hay a quien avisar
            }
            context.updateWidgets()
        }
        return Resumen(actualizadas, fallidas, eventos, errores)
    }

    private fun reemplazar(context: Context, calendarId: Long, eventos: List<EventoExterno>) {
        val viejos = context.eventsDB.getEventAndTasksIdsByCalendar(calendarId)
        if (viejos.isNotEmpty()) {
            context.eventsDB.deleteEvents(viejos)
        }
        val ahora = System.currentTimeMillis()
        for (e in eventos) {
            // El aviso que el puso a mano manda sobre el del .ics: si no, se le borraria
            // cada vez que la app relee el calendario.
            val avisoPuesto = avisoManual(context, e.uid.take(180))
            val evento = Event(
                id = null,
                startTS = e.startTS,
                endTS = e.endTS,
                title = e.titulo.ifBlank { "(sin titulo)" },
                location = e.lugar,
                description = e.descripcion,
                // Todo evento de una suscripcion lleva aviso. Si el .ics trae el suyo (su
                // VALARM), se respeta tal cual y no se duplica. Si no trae ninguno, se pone el
                // aviso por defecto de la app. Los eventos de todo el dia no suenan.
                reminder1Minutes = when {
                    avisoPuesto != null -> avisoPuesto
                    e.minutosAviso != REMINDER_OFF -> e.minutosAviso
                    e.todoElDia -> REMINDER_OFF
                    else -> context.config.defaultReminder1
                },
                reminder1Type = REMINDER_NOTIFICATION,
                reminder2Minutes = REMINDER_OFF,
                reminder3Minutes = REMINDER_OFF,
                flags = if (e.todoElDia) FLAG_ALL_DAY else 0,
                calendarId = calendarId,
                source = FUENTE,
                importId = e.uid.take(180),
                dirty = 0,
                serverId = "",
                lastUpdated = ahora,
                timeZone = DateTimeZone.getDefault().id,
            )
            context.eventsDB.insertOrUpdate(evento)
        }
    }

    private fun describir(t: Throwable): String {
        val texto = t.message ?: t.javaClass.simpleName
        return texto.take(160)
    }

    private fun descargar(direccion: String): String {
        // Tope para la descarga entera, no solo para cada lectura: un servidor que va
        // soltando el archivo a cuentagotas no puede tener esto colgado sin fin.
        val limite = System.currentTimeMillis() + LIMITE_DESCARGA_MS
        var conexion: HttpURLConnection? = null
        try {
            conexion = (URL(direccion).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Calendario/1.0")
                setRequestProperty("Accept", "text/calendar, text/plain, */*")
            }
            val codigo = conexion.responseCode
            if (codigo !in 200..299) {
                throw IllegalStateException("HTTP $codigo")
            }
            val entrada = conexion.inputStream
            val salida = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                if (System.currentTimeMillis() > limite) {
                    throw IllegalStateException("la descarga tardo demasiado")
                }
                val leidos = entrada.read(buffer)
                if (leidos <= 0) {
                    break
                }
                total += leidos
                if (total > TAMANO_MAXIMO) {
                    throw IllegalStateException("archivo demasiado grande")
                }
                salida.write(buffer, 0, leidos)
            }
            entrada.close()
            return salida.toString("UTF-8")
        } finally {
            try {
                conexion?.disconnect()
            } catch (t: Throwable) {
                // nada
            }
        }
    }

    fun colorDe(id: Long, context: Context): Int =
        deCalendario(context, id)?.color ?: Color.GRAY
}
