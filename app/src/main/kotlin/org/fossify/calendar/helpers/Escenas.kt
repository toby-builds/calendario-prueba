package org.fossify.calendar.helpers

import android.content.Context

/**
 * Ilustraciones de fondo que vienen de Avisos (219 escenas).
 * Regla de Avisos: si el evento no tiene escena propia, se usa la de su categoria.
 */
object Escenas {

    const val AUTOMATICA = ""

    private val CACHE = HashMap<String, Int>()

    /**
     * Escenas que el servidor manda con un nombre que no tiene archivo. Se traducen a la que
     * de verdad existe, para que la ficha no caiga al relleno sin decir nada.
     */
    private val ALIAS_ESCENAS = mapOf(
        "arbitro_figura" to "cat_arbitral",
        "crest_fortaleza_ceif" to "estadio_techo",
    )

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

    /**
     * Escena que se debe pintar, en este orden: el estadio donde se juega segun el LUGAR,
     * la escena propia del evento, y si no la ilustracion de la categoria. Ya no se elige por
     * club: adivinar el estadio del equipo cuando el partido es en otra cancha daba fichas falsas.
     *
     * "estadio_neutro" no cuenta como escena propia: es el relleno con el que vienen muchos
     * partidos, y si se acepta se queda la foto generica aunque el lugar diga La Bombonera.
     */
    fun resolver(
        context: Context,
        escena: String,
        tituloCalendario: String,
        tituloEvento: String = "",
        lugar: String = ""
    ): String {
        val cruda = ALIAS_ESCENAS[escena.trim().lowercase()] ?: escena
        // Un ESCUDO nunca es la ilustracion de la ficha. Muchos partidos llegan con
        // "crest_boca_juniors" y compania en la escena: eso pintaba el escudo gigante en vez
        // del estadio. Se descarta aqui y decide el lugar.
        val pedida = if (cruda.trim().lowercase().startsWith("crest_")) "" else cruda
        // Manda el estadio donde se juega. Si el lugar dice un estadio de la tabla, esa es la
        // ilustracion aunque el evento traiga otra cosa en su escena.
        val delLugar = escenaDeLugar(context, lugar)
        if (delLugar.isNotBlank()) {
            return delLugar
        }
        if (pedida.isNotBlank() && pedida != "estadio_neutro" && idDe(context, pedida) != 0) {
            return pedida
        }
        // El lugar manda, pero solo si se reconoce el estadio. Si no, se respeta lo que traia
        // el evento tal cual (normalmente el neutro): poner el estadio del club cuando el
        // partido es en cancha ajena seria peor que una foto generica.
        if (pedida.isNotBlank() && idDe(context, pedida) != 0) {
            return pedida
        }
        // Si la escena que pide el evento no tiene archivo, queda dicho en el registro:
        // antes caia al relleno sin avisar y no habia forma de enterarse.
        if (pedida.isNotBlank() && idDe(context, pedida) == 0) {
            android.util.Log.w("Escenas", "escena sin archivo: $escena")
        }
        val base = porTituloDeCalendario(tituloCalendario)
        return if (base == "estadio_neutro") estadioPara(tituloEvento) else base
    }

    /**
     * Palabras que no distinguen un estadio de otro: cambian de un evento a otro sin querer
     * decir nada. "Centenario, Armenia" y "Centenario de Armenia" son el mismo sitio.
     */
    private val RELLENO_ESTADIO = setOf(
        "de", "del", "la", "el", "los", "las", "y", "e",
        "estadio", "stadium", "stadion", "arena", "park", "field", "ground"
    )

    /**
     * Nombres con los que el mismo estadio aparece escrito en los eventos y no se parece al de
     * la tabla: el nombre comercial, el viejo o el apodo. Se comparan ya normalizados.
     */
    private val ALIAS_ESTADIOS = mapOf(
        "bvb dortmund" to "estadio_signaliduna",
        "signal iduna" to "estadio_signaliduna",
        "westfalenstadion" to "estadio_signaliduna",
        "palmaseca" to "estadio_deportivo_cali",
        "alberto j armando" to "estadio_bombonera",
        "bombonera" to "estadio_bombonera",
        "giuseppe meazza" to "estadio_san_siro",
        "san siro" to "estadio_san_siro",
        "anoeta" to "estadio_reale_arena"
    )

    /** Nombre de estadio comparable: sin tildes, sin mayusculas y sin palabras de relleno. */
    private fun nombreDeEstadio(texto: String): String =
        sinTildes(texto)
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .split(" ")
            .filter { it.isNotEmpty() && it !in RELLENO_ESTADIO }
            .joinToString(" ")

    /**
     * Foto del estadio segun el LUGAR del evento: manda el estadio donde se juega, no el club
     * del titulo. "Alberto J. Armando (La Bombonera), Buenos Aires" da la Bombonera. Gana el
     * nombre de estadio mas largo que coincida y solo si esa foto esta empaquetada. El nombre
     * se compara ya normalizado, porque el mismo estadio llega escrito de varias formas.
     */
    private fun escenaDeLugar(context: Context, lugar: String): String {
        if (lugar.isBlank()) {
            return ""
        }
        val limpio = nombreDeEstadio(lugar)
        if (limpio.length < 4) {
            return ""
        }
        ALIAS_ESTADIOS[limpio]?.let { alias ->
            if (idDe(context, alias) != 0) {
                return alias
            }
        }
        val palabrasLugar = limpio.split(" ").toSet()
        var elegida = ""
        var largo = 0
        for (equipo in Equipos.todos) {
            if (equipo.escena.isBlank() || equipo.escena == "estadio_neutro") {
                continue
            }
            val estadio = nombreDeEstadio(equipo.estadio.substringBefore(","))
            if (estadio.length < 6 || estadio.length <= largo || idDe(context, equipo.escena) == 0) {
                continue
            }
            val palabrasEstadio = estadio.split(" ")
            val coincide = limpio.contains(estadio) ||
                (limpio.length >= 8 && estadio.contains(limpio)) ||
                (palabrasEstadio.size >= 2 && palabrasEstadio.all { it in palabrasLugar })
            if (coincide) {
                elegida = equipo.escena
                largo = estadio.length
            }
        }
        if (elegida.isNotBlank()) {
            return elegida
        }
        // Ultimo intento por alias sueltos dentro del lugar: "Estadio BVB, Dortmund" o
        // "Palmaseca, Palmira" no coinciden palabra por palabra con el nombre de la tabla.
        for ((alias, escena) in ALIAS_ESTADIOS) {
            if (alias.length < 6) {
                continue
            }
            val coincide = limpio.contains(alias) || (limpio.length >= 8 && alias.contains(limpio))
            if (coincide && idDe(context, escena) != 0) {
                return escena
            }
        }
        return ""
    }

    private fun sinTildes(texto: String): String =
        java.text.Normalizer.normalize(texto.trim().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /**
     * Escudo del equipo, si esta empaquetado. Devuelve 0 cuando no hay: en ese caso el nombre
     * del equipo se pinta solo, sin hueco de escudo.
     */
    fun cresta(context: Context, equipo: String): Int {
        if (equipo.isBlank()) return 0
        val limpio = java.text.Normalizer.normalize(equipo.trim().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
        if (limpio.isEmpty()) return 0
        val directo = context.resources.getIdentifier("escena_crest_$limpio", "drawable", context.packageName)
        if (directo != 0) return directo
        // "Sub 17", "Sub17" y "Sub-17" tienen que caer en el mismo archivo: sobra el guion bajo
        // que queda entre la letra y el numero.
        val compacto = limpio.replace(Regex("([a-z])_(\\d)"), "$1$2")
        val sinSeparador = context.resources.getIdentifier("escena_crest_$compacto", "drawable", context.packageName)
        if (sinSeparador != 0) return sinSeparador
        val alias = ALIAS_EQUIPOS[limpio] ?: ALIAS_EQUIPOS[compacto] ?: return 0
        return context.resources.getIdentifier("escena_crest_$alias", "drawable", context.packageName)
    }

    private val ALIAS_EQUIPOS = mapOf(
        "real_madrid_cf" to "real_madrid",
        "atletico_de_madrid" to "atletico_de_madrid",
        "fc_barcelona" to "fc_barcelona",
        "barcelona_sc" to "barcelona",
        "santa_fe" to "santa_fe",
        "independiente_santa_fe" to "independiente_santa_fe",
        "millonarios_fc" to "millonarios",
        "atletico_nacional" to "atletico_nacional",
        "america" to "america_de_cali",
        "deportivo_cali" to "deportivo_cali",
        "paris_saint_germain_fc" to "paris_saint_germain",
        "manchester_city_fc" to "manchester_city",
        "manchester_united_fc" to "manchester_united",
        "liverpool_fc" to "liverpool",
        "independiente_del_valle" to "ivc",
        // Los nombres que llegan en los eventos no siempre son la clave del archivo:
        // estos nueve ya tienen su escudo dentro de la app, solo faltaba el emparejamiento.
        "envigado_fc" to "envigado",
        "sevilla_fc" to "sevilla",
        "independiente_valle_del_cauca" to "ivc",
        "los_medanos_fc" to "lip_los_medanos_fc",
        "dep_concordia" to "lip_dep_concordia",
        "las_6_e_fc" to "lip_las_6_e_fc",
        "legendarios_fs" to "lip_legendarios_fs",
        "las_casitas_fc" to "lip_las_casitas_fc",
        "nueva_cabimas_fc" to "lip_nueva_cabimas_fc"
    )

    fun existe(context: Context, nombre: String): Boolean = idDe(context, nombre) != 0

    fun recurso(context: Context, nombre: String): Int {
        val propio = idDe(context, nombre)
        return if (propio != 0) propio else idDe(context, "cat_personal")
    }

    /** Recurso de la escena que corresponde a un evento, ya con el respaldo aplicado. */
    fun recursoDeEvento(
        context: Context,
        escena: String,
        tituloCalendario: String,
        tituloEvento: String = "",
        lugar: String = ""
    ): Int = recurso(context, resolver(context, escena, tituloCalendario, tituloEvento, lugar))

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
