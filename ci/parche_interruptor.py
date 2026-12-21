import sys

def rep(path, old, new):
    s = open(path, encoding='utf-8').read()
    if s.count(old) != 1:
        print('NO ENCONTRADO (%d) en %s: %r' % (s.count(old), path, old[:70]))
        sys.exit(1)
    open(path, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('ok', path)


S = 'app/src/main/kotlin/org/fossify/calendar/helpers/Suscripciones.kt'

# la suscripcion gana el estado "activa"
rep(S, """data class Suscripcion(
    val id: Long,
    val nombre: String,
    val url: String,
    val color: Int,
    val ultimaLectura: Long = 0L,
    val ultimoError: String = "",
    val eventos: Int = 0,
)""",
"""data class Suscripcion(
    val id: Long,
    val nombre: String,
    val url: String,
    val color: Int,
    val ultimaLectura: Long = 0L,
    val ultimoError: String = "",
    val eventos: Int = 0,
    /** Apagada: se queda guardada pero no se baja ni muestra sus eventos. */
    val activa: Boolean = true,
)""")

rep(S, """                    ultimaLectura = o.optLong("ultimaLectura"),
                    ultimoError = o.optString("ultimoError"),
                    eventos = o.optInt("eventos"),
                )""",
"""                    ultimaLectura = o.optLong("ultimaLectura"),
                    ultimoError = o.optString("ultimoError"),
                    eventos = o.optInt("eventos"),
                    activa = o.optBoolean("activa", true),
                )""")

rep(S, """                    .put("ultimaLectura", s.ultimaLectura)
                    .put("ultimoError", s.ultimoError)
                    .put("eventos", s.eventos)""",
"""                    .put("ultimaLectura", s.ultimaLectura)
                    .put("ultimoError", s.ultimoError)
                    .put("eventos", s.eventos)
                    .put("activa", s.activa)""")

# al actualizar, una apagada se salta
rep(S, """        for (s in lista) {
            if (soloId != null && s.id != soloId) {
                nuevaLista.add(s)
                continue
            }""",
"""        for (s in lista) {
            if (!s.activa) {
                // Apagada: ni se baja ni se toca. Sigue guardada por si la vuelve a encender.
                nuevaLista.add(s)
                continue
            }
            if (soloId != null && s.id != soloId) {
                nuevaLista.add(s)
                continue
            }""")

# funcion para encender y apagar
rep(S, """    fun quitar(context: Context, id: Long) {""",
"""    /**
     * Enciende o apaga una suscripcion sin borrarla. Al apagarla se quitan sus eventos de la
     * app (para que no ensucien el calendario) pero se queda guardada, con su calendario, y al
     * encenderla se vuelve a bajar entera.
     */
    fun activar(context: Context, id: Long, activa: Boolean) {
        val lista = todas(context).toMutableList()
        val posicion = lista.indexOfFirst { it.id == id }
        if (posicion < 0) {
            return
        }
        val s = lista[posicion]
        if (s.activa == activa) {
            return
        }
        lista[posicion] = s.copy(
            activa = activa,
            ultimaLectura = if (activa) 0L else s.ultimaLectura,
            ultimoError = "",
        )
        guardar(context, lista)
        if (!activa) {
            val eventos = context.eventsDB.getEventAndTasksIdsByCalendar(id)
            if (eventos.isNotEmpty()) {
                context.eventsDB.deleteEvents(eventos)
            }
            try {
                context.sendBroadcast(Intent(ACTION_EVENTS_CHANGED).setPackage(context.packageName))
            } catch (t: Throwable) {
                // sin pantalla abierta no hay a quien avisar
            }
            context.updateWidgets()
        }
    }

    fun quitar(context: Context, id: Long) {""")

# ---------------------------------------------------------------- pantalla: interruptor por fila
A = 'app/src/main/kotlin/org/fossify/calendar/activities/SuscripcionesActivity.kt'

rep(A, """import android.widget.LinearLayout
import android.widget.TextView""",
"""import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView""")

rep(A, """    private class Fila(val vista: LinearLayout) : RecyclerView.ViewHolder(vista) {
        val nombre: TextView = TextView(vista.context)
        val detalle: TextView = TextView(vista.context)
        val estado: TextView = TextView(vista.context)
    }""",
"""    private class Fila(val vista: LinearLayout) : RecyclerView.ViewHolder(vista) {
        val nombre: TextView = TextView(vista.context)
        val detalle: TextView = TextView(vista.context)
        val estado: TextView = TextView(vista.context)
        val interruptor: Switch = Switch(vista.context)
    }""")

rep(A, """            val fila = Fila(caja)
            fila.nombre.textSize = 18f
            fila.detalle.textSize = 13f
            fila.estado.textSize = 13f
            caja.addView(fila.nombre)
            caja.addView(fila.detalle)
            caja.addView(fila.estado)
            return fila""",
"""            val fila = Fila(caja)
            fila.nombre.textSize = 18f
            fila.detalle.textSize = 13f
            fila.estado.textSize = 13f
            // Los textos a la izquierda y el interruptor a la derecha: encender y apagar
            // sin borrar nada.
            val textos = LinearLayout(parent.context).apply { orientation = LinearLayout.VERTICAL }
            textos.addView(fila.nombre)
            textos.addView(fila.detalle)
            textos.addView(fila.estado)
            val renglon = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            renglon.addView(textos, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            renglon.addView(fila.interruptor, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            caja.addView(renglon)
            return fila""")

rep(A, """            holder.estado.text = if (s.ultimoError.isBlank()) {
                actividad.getString(R.string.suscripciones_estado_ok, s.eventos, cuando)
            } else {
                actividad.getString(R.string.suscripciones_estado_error, s.ultimoError, cuando)
            }""",
"""            holder.estado.text = when {
                !s.activa -> actividad.getString(R.string.suscripciones_apagada)
                s.ultimoError.isBlank() -> actividad.getString(R.string.suscripciones_estado_ok, s.eventos, cuando)
                else -> actividad.getString(R.string.suscripciones_estado_error, s.ultimoError, cuando)
            }""")

rep(A, """            holder.vista.setOnClickListener { actividad.actualizarUna(s.id) }
            holder.vista.setOnLongClickListener {
                actividad.confirmarBorrado(s)
                true
            }""",
"""            holder.interruptor.setOnCheckedChangeListener(null)
            holder.interruptor.isChecked = s.activa
            holder.interruptor.contentDescription = "interruptor_" + s.id
            holder.interruptor.setOnCheckedChangeListener { _, marcado ->
                if (marcado != s.activa) {
                    actividad.cambiarActiva(s, marcado)
                }
            }
            holder.vista.setOnClickListener { actividad.actualizarUna(s.id) }
            holder.vista.setOnLongClickListener {
                actividad.confirmarBorrado(s)
                true
            }""")

rep(A, """    fun confirmarBorrado(suscripcion: Suscripcion) {""",
"""    /** Enciende o apaga la suscripcion desde el interruptor de su fila. */
    fun cambiarActiva(suscripcion: Suscripcion, activa: Boolean) {
        ensureBackgroundThread {
            Suscripciones.activar(applicationContext, suscripcion.id, activa)
            runOnUiThread { cargar() }
            if (activa) {
                actualizarUna(suscripcion.id)
            }
        }
    }

    fun confirmarBorrado(suscripcion: Suscripcion) {""")

# cadena nueva
R = 'app/src/main/res/values/strings.xml'
rep(R, """    <string name="suscripciones_nunca">sin leer todavía</string>""",
"""    <string name="suscripciones_nunca">sin leer todavía</string>
    <string name="suscripciones_apagada">Apagada · no se baja ni se muestra</string>""")

print('parche del interruptor aplicado')
