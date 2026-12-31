package org.fossify.calendar.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.extensions.isTaskCompleted
import org.fossify.calendar.extensions.updateTaskCompletion
import org.fossify.calendar.helpers.EmojiCalendario
import org.fossify.calendar.helpers.FLAG_ALL_DAY
import org.fossify.calendar.models.Event
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PuertaWidget : ContentProvider() {

    companion object {
        private const val AUTORIDAD = "org.fossify.calendar.widget"
        private const val PERMISO_LECTURA = "org.fossify.calendar.permission.READ_WIDGET"
        private const val PERMISO_ESCRITURA = "org.fossify.calendar.permission.WRITE_WIDGET"

        private const val CODIGO_EVENTOS = 1
        private const val CODIGO_CALENDARIOS = 2

        private const val LIMITE_POR_DEFECTO = 12
        private const val LIMITE_MAXIMO = 30
        private const val UNA_HORA_MS = 60L * 60L * 1000L

        private val URI_EVENTOS: Uri = Uri.parse("content://$AUTORIDAD/v1/eventos")
        private val URI_CALENDARIOS: Uri = Uri.parse("content://$AUTORIDAD/v1/calendarios")

        private val COLUMNAS_EVENTOS = arrayOf(
            "_id",
            "titulo",
            "inicio",
            "fin",
            "todo_el_dia",
            "color",
            "categoria",
            "emojis",
            "terminado",
            "lugar"
        )

        private val COLUMNAS_CALENDARIOS = arrayOf(
            "_id",
            "nombre",
            "color",
            "emojis"
        )

        private val emparejador = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(AUTORIDAD, "v1/eventos", CODIGO_EVENTOS)
            addURI(AUTORIDAD, "v1/calendarios", CODIGO_CALENDARIOS)
        }
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = when (emparejador.match(uri)) {
        CODIGO_EVENTOS -> "vnd.android.cursor.dir/vnd.$AUTORIDAD.eventos"
        CODIGO_CALENDARIOS -> "vnd.android.cursor.dir/vnd.$AUTORIDAD.calendarios"
        else -> null
    }

    private fun exigirPermisoLectura() {
        val ctx = context ?: throw SecurityException("Contexto no disponible")
        if (ctx.checkCallingPermission(PERMISO_LECTURA) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Falta el permiso $PERMISO_LECTURA")
        }
    }

    private fun tienePermisoEscritura(): Boolean {
        val ctx = context ?: return false
        return ctx.checkCallingPermission(PERMISO_ESCRITURA) == PackageManager.PERMISSION_GRANTED
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        exigirPermisoLectura()
        val ctx = context ?: return null

        return when (emparejador.match(uri)) {
            CODIGO_EVENTOS -> consultarEventos(ctx, uri)
            CODIGO_CALENDARIOS -> consultarCalendarios(ctx)
            else -> throw IllegalArgumentException("URI no soportada: $uri")
        }
    }

    private fun consultarEventos(ctx: android.content.Context, uri: Uri): Cursor {
        val ahoraMs = System.currentTimeMillis()
        val desdeMs = uri.getQueryParameter("desde")?.toLongOrNull() ?: ahoraMs
        val hastaMs = uri.getQueryParameter("hasta")?.toLongOrNull() ?: (ahoraMs + 7L * 24L * 60L * 60L * 1000L)
        val limiteSolicitado = uri.getQueryParameter("limite")?.toIntOrNull() ?: LIMITE_POR_DEFECTO
        val limite = limiteSolicitado.coerceIn(1, LIMITE_MAXIMO)

        val desdeSeg = desdeMs / 1000L
        val hastaSeg = hastaMs / 1000L
        val corteTerminadosMs = ahoraMs - UNA_HORA_MS

        val eventosRecibidos = ArrayList<Event>()
        val senal = CountDownLatch(1)

        ctx.eventsHelper.getEventsSync(
            fromTS = desdeSeg,
            toTS = hastaSeg,
            eventId = -1L,
            applyTypeFilter = true,
            searchQuery = ""
        ) { lista ->
            eventosRecibidos.addAll(lista)
            senal.countDown()
        }

        senal.await(10, TimeUnit.SECONDS)

        val filtrados = eventosRecibidos
            .filter { evento ->
                val finMs = evento.endTS * 1000L
                finMs >= corteTerminadosMs
            }
            .sortedBy { it.startTS }
            .take(limite)

        val cursor = MatrixCursor(COLUMNAS_EVENTOS)
        val calendarsDao = ctx.calendarsDB

        for (evento in filtrados) {
            val idEvento = evento.id ?: 0L
            val inicioMs = evento.startTS * 1000L
            val finMs = evento.endTS * 1000L
            val todoElDia = if ((evento.flags and FLAG_ALL_DAY) != 0) 1 else 0

            val calendario = calendarsDao.getCalendarWithId(evento.calendarId)
            val categoria = calendario?.title ?: ""
            val color = if (evento.color != 0) evento.color else (calendario?.color ?: 0)
            val emojis = EmojiCalendario.para(evento.title).joinToString(separator = "")
            val terminado = if (ctx.isTaskCompleted(evento)) 1 else 0

            cursor.addRow(
                arrayOf<Any>(
                    idEvento,
                    evento.title,
                    inicioMs,
                    finMs,
                    todoElDia,
                    color,
                    categoria,
                    emojis,
                    terminado,
                    evento.location
                )
            )
        }

        return cursor
    }

    private fun consultarCalendarios(ctx: android.content.Context): Cursor {
        val cursor = MatrixCursor(COLUMNAS_CALENDARIOS)
        val calendarios = ctx.calendarsDB.getCalendars()

        for (cal in calendarios) {
            val emojis = EmojiCalendario.para(cal.title).joinToString(separator = "")
            cursor.addRow(
                arrayOf<Any>(
                    cal.id ?: 0L,
                    cal.title,
                    cal.color,
                    emojis
                )
            )
        }
        return cursor
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "terminar") {
            return Bundle().apply { putBoolean("ok", false) }
        }

        if (!tienePermisoEscritura()) {
            return Bundle().apply { putBoolean("ok", false) }
        }

        val ctx = context ?: return Bundle().apply { putBoolean("ok", false) }
        val idEvento = arg?.toLongOrNull() ?: return Bundle().apply { putBoolean("ok", false) }
        val inicioMs = extras?.getLong("inicio", 0L) ?: 0L

        return try {
            val original = ctx.eventsDB.getEventOrTaskWithId(idEvento)
                ?: return Bundle().apply { putBoolean("ok", false) }

            val ocurrencia = original.copy(startTS = inicioMs / 1000L)
            ctx.updateTaskCompletion(ocurrencia, true)

            ctx.contentResolver.notifyChange(URI_EVENTOS, null)
            ctx.contentResolver.notifyChange(Uri.parse("content://$AUTORIDAD"), null)

            Bundle().apply { putBoolean("ok", true) }
        } catch (_: Exception) {
            Bundle().apply { putBoolean("ok", false) }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
