package org.fossify.calendar.helpers

import org.joda.time.DateTime
import org.joda.time.DateTimeZone

/** Un evento leido de un calendario de fuera (.ics). Las horas van en segundos, como en la app. */
data class EventoExterno(
    val uid: String,
    val startTS: Long,
    val endTS: Long,
    val todoElDia: Boolean,
    val titulo: String,
    val lugar: String,
    val descripcion: String,
    /** Minutos antes del evento a los que avisa su VALARM. REMINDER_OFF si el .ics no trae aviso. */
    val minutosAviso: Int = REMINDER_OFF,
)

/**
 * Lector de .ics para las suscripciones.
 *
 * Es aparte del importador de archivos de la app a proposito: ese exige campos que los
 * calendarios de fuera no siempre traen (UID, categorias) y revienta el archivo entero.
 * Aqui lo que no se entiende se salta y lo demas entra igual.
 */
object IcsLector {

    private data class Prop(val cabeza: String, val valor: String)

    fun leer(texto: String, desde: Long, hasta: Long, maximo: Int = 1500): List<EventoExterno> {
        val salida = ArrayList<EventoExterno>()
        var dentro = false
        var props = ArrayList<Prop>()
        var enAviso = false
        var aviso: ArrayList<Prop> = ArrayList()
        var minutosAviso = REMINDER_OFF

        for (linea in desplegar(texto)) {
            val recortada = linea.trim()
            val mayus = recortada.uppercase()
            when {
                mayus == "BEGIN:VEVENT" -> {
                    dentro = true
                    props = ArrayList()
                    enAviso = false
                    aviso = ArrayList()
                    minutosAviso = REMINDER_OFF
                }

                mayus == "BEGIN:VALARM" && dentro -> {
                    // El aviso que trae el .ics: se guarda aparte para no mezclarlo con el evento.
                    enAviso = true
                    aviso = ArrayList()
                }

                mayus == "END:VALARM" && dentro -> {
                    enAviso = false
                    if (minutosAviso == REMINDER_OFF) {
                        minutosAviso = minutosDeAviso(aviso)
                    }
                }

                mayus == "END:VEVENT" -> {
                    if (dentro) {
                        try {
                            agregar(props, desde, hasta, salida, maximo, minutosAviso)
                        } catch (t: Throwable) {
                            // un evento raro no puede tumbar la suscripcion entera
                        }
                    }
                    dentro = false
                    enAviso = false
                }

                dentro -> {
                    val corte = recortada.indexOf(':')
                    if (corte > 0) {
                        val p = Prop(recortada.substring(0, corte), recortada.substring(corte + 1))
                        if (enAviso) {
                            aviso.add(p)
                        } else {
                            props.add(p)
                        }
                    }
                }
            }
            if (salida.size >= maximo) {
                return salida
            }
        }
        return salida
    }

    /** Une las lineas partidas: las continuaciones empiezan por espacio o tabulador. */
    private fun desplegar(texto: String): List<String> {
        val salida = ArrayList<String>()
        val actual = StringBuilder()
        for (cruda in texto.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if (cruda.startsWith(" ") || cruda.startsWith("\t")) {
                actual.append(cruda.substring(1))
            } else {
                if (actual.isNotEmpty()) {
                    salida.add(actual.toString())
                }
                actual.setLength(0)
                actual.append(cruda)
            }
        }
        if (actual.isNotEmpty()) {
            salida.add(actual.toString())
        }
        return salida
    }

    private fun prop(props: List<Prop>, nombre: String): Prop? =
        props.firstOrNull { it.cabeza.substringBefore(';').uppercase() == nombre }

    private fun valor(props: List<Prop>, nombre: String): String? = prop(props, nombre)?.valor

    private fun agregar(
        props: List<Prop>,
        desde: Long,
        hasta: Long,
        salida: ArrayList<EventoExterno>,
        maximo: Int,
        minutosAviso: Int = REMINDER_OFF,
    ) {
        val estado = valor(props, "STATUS")?.uppercase() ?: ""
        if (estado.contains("CANCELLED")) {
            return
        }

        val inicioProp = prop(props, "DTSTART") ?: return
        val inicio = instante(inicioProp.valor, inicioProp.cabeza) ?: return
        val todoElDia = esFechaSola(inicioProp.valor) || inicioProp.cabeza.uppercase().contains("VALUE=DATE")

        val finProp = prop(props, "DTEND")
        val fin = when {
            finProp != null -> instante(finProp.valor, finProp.cabeza)
            else -> null
        }

        val duracionProp = valor(props, "DURATION")
        val duracion = when {
            fin != null && fin > inicio -> fin - inicio
            duracionProp != null -> segundosDeDuracion(duracionProp)
            todoElDia -> 86400L
            else -> 3600L
        }

        val titulo = limpiar(valor(props, "SUMMARY") ?: "")
        val lugar = limpiar(valor(props, "LOCATION") ?: "")
        val descripcion = limpiar(valor(props, "DESCRIPTION") ?: "")
        val uid = valor(props, "UID")?.trim().orEmpty()

        val rrule = valor(props, "RRULE")
        val exdates = ArrayList<Long>()
        for (p in props) {
            if (p.cabeza.substringBefore(';').uppercase() == "EXDATE") {
                for (trozo in p.valor.split(",")) {
                    instante(trozo.trim(), p.cabeza)?.let { exdates.add(it) }
                }
            }
        }

        val inicios = if (rrule.isNullOrBlank()) {
            listOf(inicio)
        } else {
            expandir(inicio, rrule, desde, hasta)
        }

        for (arranque in inicios) {
            if (salida.size >= maximo) {
                return
            }
            if (exdates.contains(arranque)) {
                continue
            }
            val final = arranque + duracion
            if (final < desde || arranque > hasta) {
                continue
            }
            salida.add(
                EventoExterno(
                    uid = if (uid.isEmpty()) "$arranque-$titulo" else "$uid#$arranque",
                    startTS = arranque,
                    endTS = final,
                    todoElDia = todoElDia,
                    titulo = titulo,
                    lugar = lugar,
                    descripcion = descripcion,
                    minutosAviso = minutosAviso,
                )
            )
        }
    }

    private fun esFechaSola(valor: String): Boolean = valor.trim().length == 8

    /**
     * Cuantos minutos antes avisa un VALARM. TRIGGER:-PT15M son quince minutos antes;
     * tambien vale -P1D, -PT1H30M y el formato absoluto (VALUE=DATE-TIME).
     * Si no se entiende, o el aviso salta al empezar, se devuelve REMINDER_OFF.
     */
    private fun minutosDeAviso(aviso: List<Prop>): Int {
        val disparo = aviso.firstOrNull { it.cabeza.substringBefore(';').uppercase() == "TRIGGER" } ?: return REMINDER_OFF
        val valor = disparo.valor.trim()
        if (valor.isEmpty()) {
            return REMINDER_OFF
        }
        if (valor.contains("T") && valor.length >= 15 && valor.first().isDigit()) {
            // Fecha absoluta: se mide contra el inicio del evento.
            val cuando = instante(valor, disparo.cabeza) ?: return REMINDER_OFF
            val inicio = aviso.firstOrNull { it.cabeza.substringBefore(';').uppercase() == "DTSTART" }
            if (inicio == null) {
                return REMINDER_OFF
            }
            val arranque = instante(inicio.valor, inicio.cabeza) ?: return REMINDER_OFF
            val minutos = ((arranque - cuando) / 60L).toInt()
            return if (minutos > 0) minutos else REMINDER_OFF
        }
        val antes = valor.startsWith("-")
        if (!antes) {
            // Un aviso que salta al empezar o despues no se agenda: la app solo agenda antes.
            return REMINDER_OFF
        }
        val cuerpo = valor.removePrefix("-").uppercase()
        var minutos = 0L
        var numero = StringBuilder()
        for (c in cuerpo) {
            if (c.isDigit()) {
                numero.append(c)
                continue
            }
            val n = numero.toString().toLongOrNull() ?: 0L
            numero = StringBuilder()
            when (c) {
                'W' -> minutos += n * 7 * 24 * 60
                'D' -> minutos += n * 24 * 60
                'H' -> minutos += n * 60
                'M' -> minutos += n
            }
        }
        if (minutos <= 0L || minutos > 60L * 24L * 30L) {
            return REMINDER_OFF
        }
        return minutos.toInt()
    }

    private fun zona(cabeza: String): DateTimeZone {
        val i = cabeza.indexOf("TZID=")
        if (i >= 0) {
            val id = cabeza.substring(i + 5).substringBefore(';').trim().trim('"')
            try {
                return DateTimeZone.forID(id)
            } catch (t: Throwable) {
                // zona desconocida: se usa la del telefono
            }
        }
        return DateTimeZone.getDefault()
    }

    /** Convierte un valor de fecha/hora de .ics a segundos. */
    private fun instante(valor: String, cabeza: String): Long? {
        val v = valor.trim()
        if (v.length < 8) {
            return null
        }
        val anio = v.substring(0, 4).toIntOrNull() ?: return null
        // Un anio imposible no entra: ademas de no servir para nada, hacia que la
        // sincronizacion del calendario propio se bajara todo otra vez en cada pasada.
        if (anio < 1900 || anio > 2100) {
            return null
        }
        val mes = v.substring(4, 6).toIntOrNull() ?: return null
        val dia = v.substring(6, 8).toIntOrNull() ?: return null
        if (mes !in 1..12 || dia !in 1..31) {
            return null
        }
        if (v.length == 8) {
            return DateTime(anio, mes, dia, 0, 0, 0, 0, DateTimeZone.getDefault()).millis / 1000L
        }
        val hora = v.substring(9, 11).toIntOrNull() ?: 0
        val minuto = v.substring(11, 13).toIntOrNull() ?: 0
        val segundo = if (v.length >= 15) v.substring(13, 15).toIntOrNull() ?: 0 else 0
        val z = if (v.endsWith("Z", ignoreCase = true)) DateTimeZone.UTC else zona(cabeza)
        return DateTime(anio, mes, dia, hora, minuto, segundo, 0, z).millis / 1000L
    }

    private fun segundosDeDuracion(valor: String): Long {
        // P1D, PT1H30M, P2W...
        var total = 0L
        var numero = StringBuilder()
        for (c in valor.uppercase()) {
            if (c.isDigit()) {
                numero.append(c)
                continue
            }
            val n = numero.toString().toLongOrNull() ?: 0L
            numero = StringBuilder()
            when (c) {
                'W' -> total += n * 7 * 86400
                'D' -> total += n * 86400
                'H' -> total += n * 3600
                'M' -> total += n * 60
                'S' -> total += n
            }
        }
        return if (total > 0) total else 3600L
    }

    /** Abre las repeticiones de un RRULE en fechas concretas dentro de la ventana. */
    private fun expandir(inicio: Long, rrule: String, desde: Long, hasta: Long): List<Long> {
        val campos = HashMap<String, String>()
        for (trozo in rrule.split(";")) {
            val i = trozo.indexOf('=')
            if (i > 0) {
                campos[trozo.substring(0, i).uppercase()] = trozo.substring(i + 1).trim()
            }
        }
        val frecuencia = campos["FREQ"]?.uppercase() ?: return listOf(inicio)
        val intervalo = campos["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val cuenta = campos["COUNT"]?.toIntOrNull() ?: 0
        val hastaRrule = campos["UNTIL"]?.let { instante(it, "") }
        val diasSemana = campos["BYDAY"]?.split(",")?.mapNotNull { codigoDia(it) }?.toSet().orEmpty()

        val salida = ArrayList<Long>()
        // En la zona del telefono, no en UTC: si no, un evento de las 20:30 cae en el dia
        // siguiente en UTC y el BYDAY de la semana se corre.
        val base = DateTime(inicio * 1000L, DateTimeZone.getDefault())
        var iteraciones = 0
        var n = 0
        while (iteraciones < 500 && salida.size < 400) {
            iteraciones++
            val actual: DateTime = when (frecuencia) {
                "DAILY" -> base.plusDays(n * intervalo)
                "WEEKLY" -> base.plusWeeks(n * intervalo)
                "MONTHLY" -> base.plusMonths(n * intervalo)
                "YEARLY" -> base.plusYears(n * intervalo)
                else -> return listOf(inicio)
            }
            n++

            val candidatos = if (frecuencia == "WEEKLY" && diasSemana.isNotEmpty()) {
                // una semana con varios dias: se emiten todos los que pide el BYDAY
                val lunes = actual.withDayOfWeek(1)
                diasSemana.map { dia -> lunes.plusDays(dia - 1) }
            } else {
                listOf(actual)
            }

            for (c in candidatos.sortedBy { it.millis }) {
                val seg = c.millis / 1000L
                if (hastaRrule != null && seg > hastaRrule) {
                    return salida.sorted()
                }
                if (cuenta > 0 && salida.size >= cuenta) {
                    return salida.sorted()
                }
                if (seg > hasta) {
                    return salida.sorted()
                }
                if (seg >= desde) {
                    salida.add(seg)
                }
            }
            if (actual.millis / 1000L > hasta && (hastaRrule == null || actual.millis / 1000L > hastaRrule)) {
                break
            }
        }
        return salida.sorted()
    }

    private fun codigoDia(codigo: String): Int? = when (codigo.trim().uppercase().takeLast(2)) {
        "MO" -> 1
        "TU" -> 2
        "WE" -> 3
        "TH" -> 4
        "FR" -> 5
        "SA" -> 6
        "SU" -> 7
        else -> null
    }

    private fun limpiar(valor: String): String {
        return valor
            .replace("\\n", "\n")
            .replace("\\N", "\n")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")
            .trim()
    }
}
