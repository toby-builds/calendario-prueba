package org.fossify.calendar.helpers

import android.content.Context

/**
 * Ilustraciones de fondo que vienen de Avisos (219 escenas).
 * Regla de Avisos: si el evento no tiene escena propia, se usa la de su categoria.
 */
object Escenas {

    const val AUTOMATICA = ""

    private val CACHE = HashMap<String, Int>()

    private val porCategoria = mapOf(
        "arbitral" to "cat_arbitral",
        // Futbol y Festivos no tenian ilustracion propia: caian en la de Personal.
        "futbol" to "estadio_neutro",
        "eventos" to "cat_eventos",
        "festivos" to "fiesta_abril",
        "finanzas" to "cat_finanzas",
        "salud" to "cat_salud",
        "personal" to "cat_personal",
    )

    // Estadio por equipo, buscando su nombre en el titulo del evento. Si no hay pista, neutro.
    private val estadios = listOf(
        listOf("real madrid", "bernabeu") to "estadio_bernabeu",
        listOf("barcelona", "barca", "camp nou") to "estadio_campnou",
        listOf("santa fe", "millonarios", "el campin") to "estadio_elcampin",
        listOf("nacional", "medellin", "atanasio") to "estadio_atanasio",
        listOf("once caldas", "palogrande", "manizales") to "estadio_palogrande",
        listOf("river", "boca", "monumental") to "estadio_monumental",
        listOf("lyon", "groupama") to "estadio_groupama",
        listOf("tottenham") to "estadio_tottenham",
        listOf("arsenal", "emirates") to "estadio_emirates",
        listOf("manchester city", "etihad") to "estadio_etihad",
        listOf("athletic", "san mames") to "estadio_sanmames",
    )

    fun estadioPara(titulo: String): String {
        if (titulo.isBlank()) {
            return "estadio_neutro"
        }
        val limpio = java.text.Normalizer.normalize(titulo.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        for ((claves, escena) in estadios) {
            if (claves.any { limpio.contains(it) }) {
                return escena
            }
        }
        return "estadio_neutro"
    }

    /** Escena de respaldo segun el titulo del calendario. Sin tildes: "Fútbol" tiene que encontrar "futbol". */
    fun porTituloDeCalendario(titulo: String): String {
        val limpio = java.text.Normalizer.normalize(titulo.trim().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return porCategoria[limpio] ?: "cat_personal"
    }

    /** Escena que se debe pintar: la propia si existe, si no la de la categoria. */
    fun resolver(context: Context, escena: String, tituloCalendario: String, tituloEvento: String = ""): String {
        if (escena.isNotBlank() && idDe(context, escena) != 0) {
            return escena
        }
        val base = porTituloDeCalendario(tituloCalendario)
        return if (base == "estadio_neutro") estadioPara(tituloEvento) else base
    }

    fun existe(context: Context, nombre: String): Boolean = idDe(context, nombre) != 0

    fun recurso(context: Context, nombre: String): Int {
        val propio = idDe(context, nombre)
        return if (propio != 0) propio else idDe(context, "cat_personal")
    }

    /** Recurso de la escena que corresponde a un evento, ya con el respaldo aplicado. */
    fun recursoDeEvento(context: Context, escena: String, tituloCalendario: String, tituloEvento: String = ""): Int =
        recurso(context, resolver(context, escena, tituloCalendario, tituloEvento))

    private fun idDe(context: Context, nombre: String): Int {
        val limpio = nombre.trim().lowercase().replace("-", "_").replace(" ", "_")
        if (!limpio.matches(Regex("[a-z0-9_]+"))) return 0
        CACHE[limpio]?.let { return it }
        val id = context.resources.getIdentifier("escena_$limpio", "drawable", context.packageName)
        CACHE[limpio] = id
        return id
    }

    /** Nombre legible para el selector: crest_boca_juniors -> Boca Juniors. */
    fun nombreVisible(nombre: String): String =
        nombre.split("_")
            .filter { it.isNotBlank() && it.length > 1 }
            .joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
}
