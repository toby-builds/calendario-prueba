package org.fossify.calendar.helpers

import java.text.Normalizer

/**
 * Emojis de cada fila del cajon, los que el eligio. Se busca por el nombre de la categoria,
 * sin distinguir mayusculas ni tildes. Devuelve la lista de emojis por separado para poder
 * poner aire entre ellos. Si el nombre no coincide con ninguna, no se pone emoji.
 */
object EmojiCalendario {
    // Dos emojis por categoria, los que fijo el: son el icono de la fila, no van en el nombre.
    private val mapa = listOf(
        listOf("futbol", "arbitral", "arbitro", "arbitraje") to listOf("\uD83C\uDFDF\uFE0F", "\u26BD"),
        listOf("evento", "fiesta", "celebracion") to listOf("\uD83C\uDF89", "\uD83E\uDD73"),
        listOf("festiv", "feriado", "vacacion") to listOf("\uD83C\uDF8A", "\uD83C\uDF7E"),
        listOf("salud", "medic", "medico") to listOf("\uD83D\uDE91", "\uD83E\uDE7A"),
        listOf("finanz", "banco", "dinero", "gasto", "pago") to listOf("\uD83D\uDCB3", "\uD83D\uDCB0"),
        listOf("personal", "privado") to listOf("\uD83D\uDE0E", "\uD83D\uDCAA"),
    )

    /**
     * El icono que el puso a mano en el calendario manda. Si no puso ninguno, se sigue
     * adivinando por el nombre, como antes.
     */
    fun para(calendario: org.fossify.calendar.models.CalendarEntity?): List<String> {
        val icono = calendario?.icono?.trim().orEmpty()
        if (icono.isNotEmpty()) return listOf(icono)
        return para(calendario?.title)
    }

    fun para(titulo: String?): List<String> {
        if (titulo.isNullOrBlank()) return emptyList()
        val limpio = Normalizer.normalize(titulo.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        for ((claves, emojis) in mapa) {
            if (claves.any { limpio.contains(it) }) return emojis
        }
        return emptyList()
    }
}
