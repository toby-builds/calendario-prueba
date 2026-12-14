package org.fossify.calendar.helpers

/**
 * La descripcion de un partido llega como renglones sueltos: la hora, el torneo, los equipos,
 * el arbitro, el estadio. Esto los agrupa en tres niveles para leerlos de un golpe.
 *
 * Si el texto no parece un partido no se agrupa nada: la ficha queda exactamente como antes,
 * sin huecos ni encabezados vacios.
 */
data class DescripcionAgrupada(
    val hora: String,
    val grupo: String,
    val equipoA: String,
    val equipoB: String,
    val detalle: List<String>
) {
    val tienePartido: Boolean get() = equipoA.isNotEmpty() && equipoB.isNotEmpty()
    val sePuedeMostrar: Boolean get() = tienePartido || grupo.isNotEmpty() || hora.isNotEmpty()
}

object Descripcion {

    private val RE_HORA = Regex("""^\s*\d{1,2}:\d{2}\s*([ap]\.?\s*m\.?)""", RegexOption.IGNORE_CASE)
    private val RE_EQUIPOS = Regex("""^(.{2,40}?)\s+(?:vs\.?|contra)\s+(.{2,40})$""", RegexOption.IGNORE_CASE)

    fun agrupar(texto: String?, lugar: String?): DescripcionAgrupada? {
        if (texto.isNullOrBlank()) return null
        val renglones = texto.lines()
            .map { sinEmojis(it).trim() }
            .filter { it.isNotEmpty() }
        if (renglones.size < 2) return null

        val horas = mutableListOf<String>()
        var grupo = ""
        var equipoA = ""
        var equipoB = ""
        val detalle = mutableListOf<String>()

        for (renglon in renglones) {
            if (RE_HORA.containsMatchIn(renglon)) {
                horas.add(renglon)
                continue
            }
            // El estadio ya esta en la fila del lugar: no se repite aqui.
            if (esElLugar(renglon, lugar)) continue

            if (equipoA.isEmpty() && !renglon.contains(":")) {
                val m = RE_EQUIPOS.find(renglon)
                if (m != null) {
                    equipoA = sinEmojis(m.groupValues[1]).trim()
                    equipoB = sinEmojis(m.groupValues[2]).trim()
                    continue
                }
            }
            // El grupo es el primer renglon sin dos puntos: torneo, jornada, fase.
            if (grupo.isEmpty() && !renglon.contains(":")) {
                grupo = renglon
                continue
            }
            detalle.add(renglon)
        }

        // Si ningun renglon sirvio de grupo (todos traian dos puntos), el primero hace de grupo:
        // asi toda ficha con descripcion entra en el bloque compacto.
        if (grupo.isEmpty() && detalle.isNotEmpty()) {
            grupo = detalle.removeAt(0)
        }

        val agrupada = DescripcionAgrupada(
            componerHoras(horas),
            grupo, equipoA, equipoB, detalle
        )
        return if (agrupada.sePuedeMostrar) agrupada else null
    }

    private fun esElLugar(renglon: String, lugar: String?): Boolean {
        if (lugar.isNullOrBlank()) return false
        val a = normal(renglon)
        val b = normal(lugar)
        if (a.length < 5 || b.length < 5) return false
        return b.contains(a) || a.contains(b)
    }

    /**
     * Palabras que no son un pais: si el parentesis dice "(hora de Caracas)", la zona es
     * Caracas y no "de". Ese "de" suelto es lo que dejaba la ficha en "7:00 AM de".
     */
    private val PALABRAS_SIN_PAIS = setOf(
        "hora", "horas", "oficial", "local", "de", "del", "la", "el", "en", "a", "y",
        "zona", "horaria", "utc", "gmt", "am", "pm", "a.m.", "p.m."
    )

    /** "hora de Caracas" da Caracas; "hora oficial, Colombia UTC-5" da Colombia. */
    private fun zonaDe(dentro: String): String? =
        dentro.split(",", " ").map { it.trim() }.firstOrNull { palabra ->
            palabra.isNotEmpty() && palabra.any { c -> c.isLetter() } &&
                palabra.lowercase() !in PALABRAS_SIN_PAIS &&
                !palabra.startsWith("UTC", true) && !palabra.startsWith("GMT", true)
        }

    private val RE_HORA_SUELTA = Regex("""\d{1,2}:\d{2}\s*[ap]\.?\s*m\.?""", RegexOption.IGNORE_CASE)

    /** Lo que va detras de la hora: el pais. Vacio si la linea solo trae la hora. */
    private fun paisDe(horaCorta: String): String {
        val m = RE_HORA_SUELTA.find(horaCorta) ?: return ""
        return horaCorta.substring(m.range.last + 1).trim().trim('.', '·', '-', ',', ' ')
    }

    private fun llevaPais(horaCorta: String): Boolean {
        val pais = paisDe(horaCorta)
        return pais.isNotEmpty() && pais.lowercase() !in PALABRAS_SIN_PAIS
    }

    /**
     * Dos horas solo se enseñan si cada una dice de que pais es: "9:00 p. m. España ·
     * 4:00 p. m. Caracas". Si a alguna le falta el pais, se queda solo la de Caracas,
     * que es la hora del dueno; dos horas sueltas parecen un error.
     */
    private fun componerHoras(horas: List<String>): String {
        val cortas = horas.map { acortarHora(it) }
        if (cortas.size <= 1) return cortas.joinToString(" · ")
        if (cortas.all { llevaPais(it) }) return cortas.joinToString(" · ")
        val conPais = cortas.filter { llevaPais(it) }
        val caracas = conPais.filter { paisDe(it).contains("caracas", true) }
        return when {
            caracas.isNotEmpty() -> caracas.first()
            conPais.isNotEmpty() -> conPais.first()
            else -> cortas.first()
        }
    }

    /**
     * "8:00 p. m. (hora oficial, Colombia UTC-5)" se queda en "8:00 p. m. Colombia": la hora y
     * la zona, nada mas. Asi las dos zonas caben en un renglon.
     */
    private fun acortarHora(linea: String): String {
        val hora = Regex("""\d{1,2}:\d{2}\s*[ap]\.?\s*m\.?""", RegexOption.IGNORE_CASE).find(linea)?.value ?: linea
        val dentro = Regex("""\(([^)]*)\)""").find(linea)?.groupValues?.get(1)
        if (dentro != null) {
            val zona = zonaDe(dentro)
            return if (zona == null) hora else "$hora $zona"
        }
        // Sin parentesis la etiqueta va detras de la hora ("9:00 p. m. Espana"): se conserva,
        // porque en la ficha recogida dos horas sueltas no dicen de que pais es cada una.
        val etiqueta = linea.substringAfter(hora, "").trim().trim('.', '·', '-', ',', ' ')
        return if (etiqueta.isEmpty()) hora else "$hora $etiqueta"
    }

    /** Fuera los emojis del principio: los nombres de equipo y las horas van limpios. */
    fun sinEmojis(texto: String): String =
        texto.replace(Regex("""^[\p{So}\p{Sk}\p{Cn}\uFE0F\u200D\u20E3\s]+"""), "")

    fun normal(texto: String): String =
        java.text.Normalizer.normalize(texto.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .trim()
}
