package org.fossify.calendar.helpers

import android.content.Context
import org.fossify.calendar.extensions.calendarsDB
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
    )

    fun asegurar(context: Context) {
        try {
            val existentes = context.calendarsDB.getCalendars().map { it.title.lowercase() }.toSet()
            var cambiado = false
            for ((nombre, color) in aprobadas) {
                if (existentes.contains(nombre.lowercase())) {
                    continue
                }
                context.calendarsDB.insertOrUpdate(
                    CalendarEntity(id = null, title = nombre, color = color)
                )
                cambiado = true
            }
            if (cambiado) {
                context.updateWidgets()
            }
        } catch (t: Throwable) {
            // sin categorias nuevas se sigue igual: no es critico
        }
    }
}
