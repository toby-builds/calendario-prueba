package org.fossify.calendar.captura

import java.util.Calendar

/** Convierte la fecha y la hora que devuelve el servidor a la hora del telefono. */
object CapturaFechas {

    /**
     * "2026-12-19" + "15:30" -> milisegundos en la zona horaria del aparato.
     *
     * La hora se entiende en 24 horas, pero tambien en 12 con am/pm o con las palabras que
     * suele devolver el modelo ("2:00 p. m.", "2 pm", "2 de la tarde", "2 de la manana").
     *
     * - Hora vacia = evento de todo el dia: se toma medianoche.
     * - Hora que no se entiende = null, nunca medianoche. Antes se convertia en 00:00 sin
     *   avisar, y un "2:00 p. m." acababa a las dos de la manana.
     */
    fun millis(fecha: String, hora: String): Long? {
        val partesFecha = fecha.trim().split("-")
        if (partesFecha.size != 3) return null
        val anio = partesFecha[0].toIntOrNull() ?: return null
        val mes = partesFecha[1].toIntOrNull() ?: return null
        val dia = partesFecha[2].toIntOrNull() ?: return null
        if (mes !in 1..12 || dia !in 1..31 || anio < 1900) return null

        val horaLimpia = hora.trim()
        val minutos = if (horaLimpia.isEmpty()) 0 else (minutosDelDia(horaLimpia) ?: return null)

        return try {
            Calendar.getInstance().apply {
                clear()
                set(anio, mes - 1, dia, minutos / 60, minutos % 60, 0)
            }.timeInMillis
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * La hora de fin, solo si la imagen la trae y es posterior al inicio. Devuelve null cuando
     * no hay fin utilizable (vacio, no se entiende, o anterior al inicio): asi no se inventan
     * duraciones.
     *
     * Si viene hora de fin sin fecha de fin, se aplica sobre el mismo dia del inicio.
     */
    fun finSiVino(inicio: Long, horaFin: String, fechaFin: String?): Long? {
        if (horaFin.isBlank()) return null
        val fecha = fechaFin?.trim().orEmpty()
        val fin = if (fecha.isNotEmpty()) millis(fecha, horaFin) else horaEnElDiaDe(inicio, horaFin)
        if (fin == null || fin <= inicio) return null
        return fin
    }

    /** Compatibilidad con llamadas viejas: si no hay fin utilizable devuelve el inicio. */
    fun fin(inicio: Long, horaFin: String, fechaFin: String?): Long =
        finSiVino(inicio, horaFin, fechaFin) ?: inicio

    fun todoElDia(horaInicio: String, todoElDiaMarcado: Boolean): Boolean =
        todoElDiaMarcado || horaInicio.trim().isEmpty()

    /**
     * El lector de hoy, cuando la imagen no trae hora, devuelve 00:00 de inicio y 02:00 de fin
     * (el propio lector suma dos horas). Eso no es una hora: es medianoche inventada. Se
     * reconoce por esa firma exacta para no crear un evento a las 12 de la noche.
     */
    fun horaInventada(horaInicio: String, horaFin: String): Boolean {
        val inicio = horaInicio.trim()
        val fin = horaFin.trim()
        val esMedianoche = inicio == "00:00" || inicio == "0:00" || inicio.isEmpty()
        return esMedianoche && (fin.isEmpty() || fin == "02:00" || fin == "2:00")
    }

    /** La hora, en minutos desde medianoche, aplicada al mismo dia que [inicio]. */
    private fun horaEnElDiaDe(inicio: Long, hora: String): Long? {
        val minutos = minutosDelDia(hora) ?: return null
        return try {
            Calendar.getInstance().apply {
                timeInMillis = inicio
                set(Calendar.HOUR_OF_DAY, minutos / 60)
                set(Calendar.MINUTE, minutos % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * "15:30", "3:30 p. m.", "3 pm", "3 de la tarde", "3 de la manana" -> minutos del dia.
     * Null si no se entiende o si se contradice (por ejemplo "14:00 p. m.").
     */
    private fun minutosDelDia(texto: String): Int? {
        val t = texto.trim().lowercase()
            .replace("a. m.", "am")
            .replace("p. m.", "pm")
            .replace("a.m.", "am")
            .replace("p.m.", "pm")
            .replace("a. m", "am")
            .replace("p. m", "pm")
            .replace("hrs", "")
            .replace("hs", "")
            .replace('\u00a0', ' ')
            .trim()
        if (t.isEmpty()) return null

        val numero = Regex("""(\d{1,2})(?:\s*[:h.]\s*(\d{1,2}))?""").find(t) ?: return null
        val hora = numero.groupValues[1].toIntOrNull() ?: return null
        val minutoTexto = numero.groupValues[2]
        val minuto = if (minutoTexto.isEmpty()) 0 else (minutoTexto.toIntOrNull() ?: return null)
        if (hora !in 0..23 || minuto !in 0..59) return null

        val resto = t.substring(numero.range.last + 1).trim()
        val tarde = Regex("""\b(pm|tarde)\b""").containsMatchIn(resto)
        val noche = Regex("""\b(noche)\b""").containsMatchIn(resto)
        val manana = Regex("""\b(am|mañana|manana|madrugada)\b""").containsMatchIn(resto)

        if ((tarde || noche) && manana) return null
        if (hora > 12 && (tarde || noche || manana)) return null

        // "3 de la tarde" y "8 de la noche" son de la tarde; "3 de la noche" y "12 de la
        // noche" son de la madrugada.
        val hora24 = when {
            tarde && hora in 1..11 -> hora + 12
            noche && hora in 6..11 -> hora + 12
            noche && hora == 12 -> 0
            manana && hora == 12 -> 0
            else -> hora
        }
        return hora24 * 60 + minuto
    }
}
