import sys

def rep(path, old, new):
    s = open(path, encoding='utf-8').read()
    if s.count(old) != 1:
        print('NO ENCONTRADO (%d) en %s: %r' % (s.count(old), path, old[:70]))
        sys.exit(1)
    open(path, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('ok', path)


# ---------------------------------------------------------------- 1) VALARM en el lector de .ics
I = 'app/src/main/kotlin/org/fossify/calendar/helpers/IcsLector.kt'

rep(I, """data class EventoExterno(
    val uid: String,
    val startTS: Long,
    val endTS: Long,
    val todoElDia: Boolean,
    val titulo: String,
    val lugar: String,
    val descripcion: String,
)""",
"""data class EventoExterno(
    val uid: String,
    val startTS: Long,
    val endTS: Long,
    val todoElDia: Boolean,
    val titulo: String,
    val lugar: String,
    val descripcion: String,
    /** Minutos antes del evento a los que avisa su VALARM. REMINDER_OFF si el .ics no trae aviso. */
    val minutosAviso: Int = REMINDER_OFF,
)""")

rep(I, """        val salida = ArrayList<EventoExterno>()
        var dentro = false
        var props = ArrayList<Prop>()

        for (linea in desplegar(texto)) {
            val recortada = linea.trim()
            val mayus = recortada.uppercase()
            when {
                mayus == "BEGIN:VEVENT" -> {
                    dentro = true
                    props = ArrayList()
                }

                mayus == "END:VEVENT" -> {
                    if (dentro) {
                        try {
                            agregar(props, desde, hasta, salida, maximo)
                        } catch (t: Throwable) {
                            // un evento raro no puede tumbar la suscripcion entera
                        }
                    }
                    dentro = false
                }

                dentro -> {
                    val corte = recortada.indexOf(':')
                    if (corte > 0) {
                        props.add(Prop(recortada.substring(0, corte), recortada.substring(corte + 1)))
                    }
                }
            }""",
"""        val salida = ArrayList<EventoExterno>()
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
            }""")

rep(I, """    private fun agregar(
        props: List<Prop>,
        desde: Long,
        hasta: Long,
        salida: ArrayList<EventoExterno>,
        maximo: Int,
    ) {""",
"""    private fun agregar(
        props: List<Prop>,
        desde: Long,
        hasta: Long,
        salida: ArrayList<EventoExterno>,
        maximo: Int,
        minutosAviso: Int = REMINDER_OFF,
    ) {""")

rep(I, """            salida.add(
                EventoExterno(
                    uid = if (uid.isEmpty()) "$arranque-$titulo" else "$uid#$arranque",
                    startTS = arranque,
                    endTS = final,
                    todoElDia = todoElDia,
                    titulo = titulo,
                    lugar = lugar,
                    descripcion = descripcion,
                )
            )""",
"""            salida.add(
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
            )""")

rep(I, """    private fun esFechaSola(valor: String): Boolean = valor.trim().length == 8""",
"""    private fun esFechaSola(valor: String): Boolean = valor.trim().length == 8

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
    }""")

# ---------------------------------------------------------------- 2) el aviso llega al evento
S = 'app/src/main/kotlin/org/fossify/calendar/helpers/Suscripciones.kt'

rep(S, """                reminder1Minutes = REMINDER_OFF,
                reminder2Minutes = REMINDER_OFF,
                reminder3Minutes = REMINDER_OFF,""",
"""                // El aviso que trae el .ics (su VALARM) se agenda tal cual. Si el archivo no
                // trae ninguno, el evento entra sin aviso: no nos inventamos alarmas.
                reminder1Minutes = e.minutosAviso,
                reminder1Type = REMINDER_NOTIFICATION,
                reminder2Minutes = REMINDER_OFF,
                reminder3Minutes = REMINDER_OFF,""")

print('parche del aviso aplicado')
