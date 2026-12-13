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
    val sePuedeMostrar: Boolean get() = tienePartido || (hora.isNotEmpty() && grupo.isNotEmpty())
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

        val agrupada = DescripcionAgrupada(
            horas.map { acortarHora(it) }.joinToString(" · "),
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
     * "8:00 p. m. (hora oficial, Colombia UTC-5)" se queda en "8:00 p. m. Colombia": la hora y
     * la zona, nada mas. Asi las dos zonas caben en un renglon.
     */
    private fun acortarHora(linea: String): String {
        val hora = Regex("""\d{1,2}:\d{2}\s*[ap]\.?\s*m\.?""", RegexOption.IGNORE_CASE).find(linea)?.value ?: linea
        val dentro = Regex("""\(([^)]*)\)""").find(linea)?.groupValues?.get(1)
        if (dentro != null) {
            val zona = dentro.split(",", " ").map { it.trim() }.firstOrNull {
                it.isNotEmpty() && it.any { c -> c.isLetter() } &&
                    !it.equals("hora", true) && !it.equals("oficial", true) && !it.startsWith("UTC", true)
            }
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
