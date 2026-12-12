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
        "eventos" to "cat_eventos",
        "finanzas" to "cat_finanzas",
        "salud" to "cat_salud",
        "personal" to "cat_personal",
    )

    /** Escena de respaldo segun el titulo del calendario. */
    fun porTituloDeCalendario(titulo: String): String =
        porCategoria[titulo.trim().lowercase()] ?: "cat_personal"

    /** Escena que se debe pintar: la propia si existe, si no la de la categoria. */
    fun resolver(context: Context, escena: String, tituloCalendario: String): String =
        if (escena.isNotBlank() && idDe(context, escena) != 0) escena else porTituloDeCalendario(tituloCalendario)

    fun existe(context: Context, nombre: String): Boolean = idDe(context, nombre) != 0

    fun recurso(context: Context, nombre: String): Int {
        val propio = idDe(context, nombre)
        return if (propio != 0) propio else idDe(context, "cat_personal")
    }

    /** Recurso de la escena que corresponde a un evento, ya con el respaldo aplicado. */
    fun recursoDeEvento(context: Context, escena: String, tituloCalendario: String): Int =
        recurso(context, resolver(context, escena, tituloCalendario))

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
