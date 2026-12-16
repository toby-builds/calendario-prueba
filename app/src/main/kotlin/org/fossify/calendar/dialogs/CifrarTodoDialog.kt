package org.fossify.calendar.dialogs

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import org.fossify.calendar.sync.SyncRunner

/**
 * El cifrado del calendario lo decide el usuario, no la app.
 *
 * Cuando hay eventos que todavia estan en claro, se ofrece: dice cuantos son, pide confirmacion,
 * muestra el avance y al final da el resumen. Nada se cifra sin que se toque "Cifrar ahora".
 */
object CifrarTodoDialog {

    fun mostrar(activity: Activity, cantidad: Int, alCerrar: () -> Unit) {
        val texto = "Hay $cantidad eventos sin cifrar. Se van a cifrar todos y se volveran a subir " +
            "al servidor. Despues solo se podran abrir con tu codigo de recuperacion."
        AlertDialog.Builder(activity)
            .setTitle("Cifrar el calendario")
            .setMessage(texto)
            .setPositiveButton("Cifrar ahora") { _, _ -> ejecutar(activity, alCerrar) }
            .setNegativeButton("Ahora no") { _, _ -> alCerrar() }
            .setCancelable(false)
            .show()
    }

    private fun ejecutar(activity: Activity, alCerrar: () -> Unit) {
        val progreso = AlertDialog.Builder(activity)
            .setTitle("Cifrando")
            .setMessage("Preparando...")
            .setCancelable(false)
            .create()
        progreso.show()

        val hilo = Thread {
            val resultado = try {
                SyncRunner.cifrarTodo(activity.applicationContext) { hechos, total ->
                    activity.runOnUiThread {
                        try {
                            progreso.setMessage("Cifrando... $hechos de $total")
                        } catch (t: Throwable) {
                            // la pantalla ya no esta: se sigue igual
                        }
                    }
                }
            } catch (t: Throwable) {
                SyncRunner.ResultadoCifrado(0, 0, 0)
            }
            activity.runOnUiThread {
                try {
                    progreso.dismiss()
                } catch (t: Throwable) {
                    // ya estaba cerrado
                }
                val resumen = "Cifrados: ${resultado.cifrados}. Fallaron: ${resultado.fallidos}. " +
                    "Sin cifrar: ${resultado.pendientes}."
                AlertDialog.Builder(activity)
                    .setTitle("Cifrado terminado")
                    .setMessage(resumen)
                    .setPositiveButton("Entendido") { _, _ -> alCerrar() }
                    .setCancelable(false)
                    .show()
            }
        }
        hilo.isDaemon = true
        hilo.start()
    }
}
