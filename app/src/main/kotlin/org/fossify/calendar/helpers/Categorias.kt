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
    private val aprobadas = listOf(
        "Personal" to 0xFF4DA3FF.toInt(),   // azul
        "Arbitral" to 0xFFC2414F.toInt(),   // rojo cereza
        "Eventos" to 0xFF4CD964.toInt(),    // verde
        "Finanzas" to 0xFFFF7F5C.toInt(),   // salmon
        "Festivos" to 0xFFF5D06B.toInt(),   // amarillo palido
        "\uD83E\uDE7A Salud" to 0xFF7E57C2.toInt(),          // violeta, con el estetoscopio
        "\uD83C\uDFDF\uFE0F\u26BD Fútbol" to 0xFFC2414F.toInt(),  // rojo cereza (provisional)
    )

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

    fun asegurar(context: Context) {
        try {
            val existentes = context.calendarsDB.getCalendars().map { clave(it.title) }.toSet()
            var cambiado = false
            for ((nombre, color) in aprobadas) {
                if (existentes.contains(clave(nombre))) {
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
            fusionarDuplicados(context)
            marcarFestivos(context)
            limpiarCalendariosQueYaNoExisten(context)
        } catch (t: Throwable) {
            // sin categorias nuevas se sigue igual: no es critico
        }
    }

    // Arranques cruzados dejaron dos calendarios con el mismo nombre (Finanzas, y quiza otros).
    // Se queda el de id mas bajo, los eventos del sobrante pasan al que se queda y del sobrante
    // solo se borra la fila del calendario: ningun evento se toca.
    private fun fusionarDuplicados(context: Context) {
        val todas = context.calendarsDB.getCalendars().filter { it.caldavCalendarId == 0 }
        val grupos = todas.groupBy { it.title.trim().lowercase() }
        var cambiado = false
        for ((_, grupo) in grupos) {
            if (grupo.size < 2) {
                continue
            }
            val bueno = grupo.minByOrNull { it.id ?: Long.MAX_VALUE } ?: continue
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
            .firstOrNull { it.title.trim().equals("Festivos", ignoreCase = true) && it.caldavCalendarId == 0 }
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
