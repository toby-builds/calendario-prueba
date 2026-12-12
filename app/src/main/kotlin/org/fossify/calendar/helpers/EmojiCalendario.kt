package org.fossify.calendar.helpers

import java.text.Normalizer

/**
 * Emojis de cada fila del cajon, los que el eligio. Se busca por el nombre de la categoria,
 * sin distinguir mayusculas ni tildes. Devuelve la lista de emojis por separado para poder
 * poner aire entre ellos. Si el nombre no coincide con ninguna, no se pone emoji.
 */
object EmojiCalendario {
    private val mapa = listOf(
        listOf("arbitral", "arbitro", "arbitraje", "futbol") to listOf("\uD83C\uDFDF", "\u26BD"),
        listOf("evento", "fiesta", "celebracion") to listOf("\uD83C\uDF89"),
        listOf("festiv", "feriado", "vacacion") to listOf("\uD83C\uDF8A"),
        listOf("finanz", "banco", "dinero", "gasto", "pago") to listOf("\uD83D\uDCB3", "\uD83D\uDCB0"),
        listOf("personal", "privado") to listOf("\uD83D\uDE0E", "\uD83D\uDCAA"),
    )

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
