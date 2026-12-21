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

    /**
     * La hora de fin, solo si la imagen la trae y es posterior al inicio. Devuelve null cuando
     * no hay fin utilizable (vacio, "00:00" o anterior al inicio): asi no se inventan duraciones.
     */
    fun finSiVino(inicio: Long, horaFin: String, fechaFin: String?): Long? {
        if (horaFin.isBlank()) return null
        val fin = millis(fechaFin ?: "", horaFin) ?: return null
        if (fin <= inicio) return null
        return fin
    }
}
