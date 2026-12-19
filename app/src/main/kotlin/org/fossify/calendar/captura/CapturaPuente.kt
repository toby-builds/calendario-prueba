package org.fossify.calendar.captura

import android.os.Handler
import android.os.Looper

/**
 * El puente entre la pantalla que lee la captura y el formulario del evento.
 *
 * La confirmacion se abre de inmediato (vacia, con la foto arriba) y los campos se llenan en
 * cuanto llega la lectura. Para eso el formulario se apunta aqui y la lectura se publica cuando
 * termina. Se guarda el ultimo resultado: si la lectura llega antes de que el formulario se
 * apunte, igual la recibe.
 */
object CapturaPuente {
    data class Resultado(
        val eventos: List<EventoCaptura>,
        val camino: String,
        val ms: Long,
        val error: String?
    )

    private val principal = Handler(Looper.getMainLooper())
    private val oyentes = mutableListOf<(Resultado) -> Unit>()
    private var ultimo: Resultado? = null

    fun publicar(resultado: Resultado) {
        ultimo = resultado
        principal.post {
            oyentes.toList().forEach { it(resultado) }
        }
    }

    fun registrar(oyente: (Resultado) -> Unit) {
        oyentes.add(oyente)
        ultimo?.let { principal.post { oyente(it) } }
    }

    fun quitar(oyente: (Resultado) -> Unit) {
        oyentes.remove(oyente)
    }

    fun limpiar() {
        oyentes.clear()
        ultimo = null
    }
}
