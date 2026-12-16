package org.fossify.calendar.dialogs

import android.app.Activity
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.fossify.calendar.sync.Crypto
import org.fossify.calendar.sync.SyncScheduler

/**
 * La contrasena del calendario: la llave sale de ella, como en Proton Pass.
 *
 * Tres momentos: crearla la primera vez, pedirla al abrir, y cambiarla. La contrasena no se
 * guarda en ningun sitio: solo la sal y un comprobante para saber si es la buena.
 */
object ClaveDialog {

    private fun campo(activity: Activity, pista: String): EditText = EditText(activity).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        hint = pista
        setSingleLine(true)
    }

    private fun contenedor(activity: Activity, vararg vistas: android.view.View): LinearLayout {
        val margen = (activity.resources.displayMetrics.density * 20).toInt()
        val caja = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, margen / 2, margen, 0)
        }
        for (vista in vistas) {
            caja.addView(
                vista,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        return caja
    }

    private fun texto(activity: Activity, contenido: String): TextView = TextView(activity).apply {
        text = contenido
    }

    /** Primera vez: crear la contrasena, con confirmacion y el aviso de que no hay vuelta. */
    fun crear(activity: Activity, alListo: () -> Unit) {
        val clave = campo(activity, "Contrasena")
        val repetida = campo(activity, "Repite la contrasena")
        val aviso = texto(
            activity,
            "Esta contrasena es la llave de tu calendario. No la guardamos nosotros y no se puede " +
                "recuperar: si la olvidas, los eventos cifrados no se pueden abrir, ni en este telefono " +
                "ni en uno nuevo. La unica copia de seguridad de tus datos es el punto de regreso, que se " +
                "restaura con la copia en claro."
        )
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Crea la contrasena del calendario")
            .setView(contenedor(activity, aviso, clave, repetida))
            .setPositiveButton("Crear", null)
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val una = clave.text.toString()
                val otra = repetida.text.toString()
                when {
                    una.length < 8 -> clave.error = "Al menos 8 caracteres"
                    una != otra -> repetida.error = "Las dos tienen que ser iguales"
                    Crypto.crear(activity, una) -> {
                        Toast.makeText(activity, "Contrasena creada", Toast.LENGTH_SHORT).show()
                        dialogo.dismiss()
                        alListo()
                        SyncScheduler.pullNow(activity)
                    }
                    else -> clave.error = "No se pudo crear la contrasena"
                }
            }
        }
        dialogo.show()
    }

    /** Cada apertura: pedir la contrasena para desbloquear. */
    fun desbloquear(activity: Activity, alListo: () -> Unit) {
        val clave = campo(activity, "Contrasena")
        val aviso = texto(activity, "Escribe la contrasena de tu calendario para abrirlo.")
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Calendario cerrado")
            .setView(contenedor(activity, aviso, clave))
            .setPositiveButton("Abrir", null)
            .setNegativeButton("Ahora no") { _, _ -> alListo() }
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (Crypto.desbloquear(activity, clave.text.toString())) {
                    dialogo.dismiss()
                    alListo()
                    SyncScheduler.pullNow(activity)
                } else {
                    clave.error = "Esa no es la contrasena"
                }
            }
        }
        dialogo.show()
    }

    /** Cambiar la contrasena: se comprueba la vieja y se vuelve a cifrar todo con la nueva. */
    fun cambiar(activity: Activity, alListo: () -> Unit) {
        val vieja = campo(activity, "Contrasena actual")
        val nueva = campo(activity, "Contrasena nueva")
        val repetida = campo(activity, "Repite la nueva")
        val aviso = texto(
            activity,
            "Al cambiarla se vuelve a cifrar todo el calendario con la nueva. Si la olvidas, no hay " +
                "forma de abrirlo: la unica copia de seguridad es el punto de regreso."
        )
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Cambiar la contrasena")
            .setView(contenedor(activity, aviso, vieja, nueva, repetida))
            .setPositiveButton("Cambiar", null)
            .setNegativeButton("Cancelar") { _, _ -> alListo() }
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val una = nueva.text.toString()
                if (una.length < 8) {
                    nueva.error = "Al menos 8 caracteres"
                    return@setOnClickListener
                }
                if (una != repetida.text.toString()) {
                    repetida.error = "Las dos tienen que ser iguales"
                    return@setOnClickListener
                }
                if (!Crypto.cambiar(activity, vieja.text.toString(), una)) {
                    vieja.error = "Esa no es la contrasena actual"
                    return@setOnClickListener
                }
                Toast.makeText(activity, "Contrasena cambiada, se vuelve a cifrar todo", Toast.LENGTH_LONG).show()
                dialogo.dismiss()
                alListo()
                SyncScheduler.pushNow(activity)
            }
        }
        dialogo.show()
    }
}
