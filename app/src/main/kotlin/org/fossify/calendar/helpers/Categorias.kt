package org.fossify.calendar.helpers

import android.content.Context
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.updateWidgets
import org.fossify.calendar.models.CalendarEntity

/**
 * Crea las cinco categorias con los colores aprobados, si no existen.
 * Los colores son los que el aprobo y no se tocan: si ya existe una categoria con ese
 * nombre, se respeta la que el tenga puesta.
 */
object Categorias {
    // Los nombres exactos que fijo el usuario, con dos emojis cada uno, y en este orden:
    // Futbol primero y despues Eventos, Festivos, Salud, Personal y Finanzas.
    // El nombre va LIMPIO, sin emojis: los emojis los pinta la app como icono de la fila.
    private val aprobadas = listOf(
        "Fútbol" to 0xFFC2414F.toInt(),      // rojo cereza
        "Eventos" to 0xFF4CD964.toInt(),     // verde
        "Festivos" to 0xFFF5D06B.toInt(),    // amarillo palido
        "Salud" to 0xFF7E57C2.toInt(),       // violeta
        "Personal" to 0xFF4DA3FF.toInt(),    // azul
        "Finanzas" to 0xFFFF7F5C.toInt(),    // salmon
    )

    // Asi se llaman esas categorias en el servidor: con sus dos emojis. Al subir un evento se
    // manda este nombre, no el del telefono, para no ir borrando los emojis del servidor.
    private val nombreEnServidor = mapOf(
        "futbol" to "\uD83C\uDFDF\uFE0F\u26BD Fútbol",
        "eventos" to "\uD83C\uDF89\uD83E\uDD73 Eventos",
        "festivos" to "\uD83C\uDF8A\uD83C\uDF7E Festivos",
        "salud" to "\uD83D\uDE91\uD83E\uDE7A Salud",
        "personal" to "\uD83D\uDE0E\uD83D\uDCAA Personal",
        "finanzas" to "\uD83D\uDCB3\uD83D\uDCB0 Finanzas",
    )

    fun nombreParaServidor(tituloLocal: String): String =
        nombreEnServidor[clave(tituloLocal)] ?: tituloLocal

    /**
     * Nombre comparable: sin el selector de variacion del emoji, sin espacios de sobra y en
     * minusculas. Asi "🏟️⚽ Futbol" y "🏟️⚽  Fútbol" son el mismo calendario.
     */
    fun clave(nombre: String): String {
        val sinEmoji = nombre.replace(Regex("[\\p{So}\\p{Sk}\\p{Cn}\\uFE0F\\u200D\\u20E3]"), " ")
        val sinTildes = java.text.Normalizer.normalize(sinEmoji, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return sinTildes.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().lowercase()
    }

    /**
     * "Arbitral" ya no es una categoria de la app: si un evento llega del servidor con ese nombre,
     * se resuelve al calendario de Futbol, que es donde viven los partidos.
     */
    private val alias = mapOf("arbitral" to "futbol")

    fun claveConAlias(nombre: String): String = alias[clave(nombre)] ?: clave(nombre)

    fun asegurar(context: Context) {
        try {
            // Primero se juntan los duplicados: si quedan dos calendarios con el mismo nombre
            // (con o sin emojis), se pasan los eventos al bueno y el viejo se borra.
            fusionarDuplicados(context)
            var cambiado = false
            for ((nombre, color) in aprobadas) {
                val yaEsta = context.calendarsDB.getCalendars()
                    .firstOrNull { clave(it.title) == clave(nombre) && it.caldavCalendarId == 0 }
                    ?: context.calendarsDB.getCalendars().firstOrNull { clave(it.title) == clave(nombre) }
                if (yaEsta != null) {
                    // Si existe con otro nombre (Personal sin emojis, por ejemplo), se renombra
                    // al nombre aprobado: asi el telefono y el servidor hablan igual.
                    if (yaEsta.title != nombre || yaEsta.color != color) {
                        yaEsta.title = nombre
                        yaEsta.color = color
                        context.calendarsDB.insertOrUpdate(yaEsta)
                        cambiado = true
                    }
                    continue
                }
                val nuevoId = context.calendarsDB.insertOrUpdate(
                    CalendarEntity(id = null, title = nombre, color = color)
                )
                // Una categoria nueva se marca sola: si no, nace invisible.
                context.config.addDisplayCalendar(nuevoId.toString())
                cambiado = true
            }
            if (cambiado) {
                context.updateWidgets()
            }
            quitarArbitralVacio(context)
            fusionarDuplicados(context)
            marcarFestivos(context)
            limpiarCalendariosQueYaNoExisten(context)
            // Red de seguridad: si la lista de calendarios visibles quedo vacia, la app abre
            // sin nada aunque los eventos sigan en la base. Se vuelven a marcar todos.
            if (context.config.displayCalendars.isEmpty()) {
                val todos = context.calendarsDB.getCalendars().mapNotNull { it.id?.toString() }.toSet()
                if (todos.isNotEmpty()) {
                    context.config.displayCalendars = todos
                    context.updateWidgets()
                }
            }
        } catch (t: Throwable) {
            // sin categorias nuevas se sigue igual: no es critico
        }
    }

    /**
     * El calendario "Arbitral" sobraba y confundia. Solo se borra la fila si ya no le queda
     * ningun evento: si todavia tiene, se deja quieto y sus eventos se repintan al sincronizar.
     */
    private fun quitarArbitralVacio(context: Context) {
        val sobrante = context.calendarsDB.getCalendars()
            .firstOrNull { it.caldavCalendarId == 0 && clave(it.title) == "arbitral" } ?: return
        val id = sobrante.id ?: return
        val conEventos = context.eventsDB.getAllEvents().any { it.calendarId == id }
        if (conEventos) {
            return
        }
        context.calendarsDB.deleteCalendars(listOf(sobrante))
        context.config.removeDisplayCalendars(hashSetOf(id.toString()))
        context.updateWidgets()
    }

    // Arranques cruzados dejaron dos calendarios con el mismo nombre (Finanzas, y quiza otros).
    // Se queda el de id mas bajo, los eventos del sobrante pasan al que se queda y del sobrante
    // solo se borra la fila del calendario: ningun evento se toca.
    private fun fusionarDuplicados(context: Context) {
        val todas = context.calendarsDB.getCalendars().filter { it.caldavCalendarId == 0 }
        val grupos = todas.groupBy { claveConAlias(it.title) }
        val nombresAprobados = aprobadas.map { clave(it.first) to it.first }.toMap()
        var cambiado = false
        for ((claveGrupo, grupo) in grupos) {
            if (grupo.size < 2) {
                continue
            }
            // Se queda el que ya tiene el nombre aprobado; si ninguno lo tiene, el de id mas bajo.
            val aprobado = nombresAprobados[claveGrupo]
            val bueno = grupo.firstOrNull { it.title == aprobado }
                ?: grupo.minByOrNull { it.id ?: Long.MAX_VALUE } ?: continue
            val idBueno = bueno.id ?: continue
            val visibles = HashSet(context.config.displayCalendars)
            for (sobrante in grupo) {
                val idSobrante = sobrante.id ?: continue
                if (idSobrante == idBueno) {
                    continue
                }
                context.eventsDB.moverEventosDeCalendario(idBueno, idSobrante)
                context.calendarsDB.deleteCalendars(listOf(sobrante))
                if (visibles.remove(idSobrante.toString())) {
                    visibles.add(idBueno.toString())
                }
                cambiado = true
            }
            context.config.displayCalendars = visibles
        }
        if (cambiado) {
            context.updateWidgets()
        }
    }

    // Festivos es su calendario nativo para cargar festivos: tiene que salir marcado.
    private fun marcarFestivos(context: Context) {
        if (context.config.festivosMarcado) {
            return
        }
        val festivos = context.calendarsDB.getCalendars()
            .firstOrNull { clave(it.title) == "festivos" && it.caldavCalendarId == 0 }
        festivos?.id?.let { context.config.addDisplayCalendar(it.toString()) }
        context.config.festivosMarcado = true
    }

    // Al fusionar quedan ids viejos en la lista de visibles: se limpian para no dejar basura.
    private fun limpiarCalendariosQueYaNoExisten(context: Context) {
        val vivos = context.calendarsDB.getCalendars().mapNotNull { it.id?.toString() }.toSet()
        val actuales = context.config.displayCalendars
        val limpios = actuales.intersect(vivos)
        if (limpios.size != actuales.size) {
            context.config.displayCalendars = limpios
        }
    }
}
