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
 * Pide el codigo de recuperacion cuando la app todavia no tiene la llave.
 * Sin codigo no se baja nada del servidor: los eventos llegan cifrados y no habria con que abrirlos.
 */
object CodigoCifradoDialog {

    fun mostrar(activity: Activity, alCerrar: () -> Unit) {
        val margen = (activity.resources.displayMetrics.density * 20).toInt()
        val contenedor = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, margen / 2, margen, 0)
        }
        val explicacion = TextView(activity).apply {
            text = "Este calendario va cifrado. Pega el codigo de 52 caracteres que te di. " +
                "Sin el, la app no puede abrir los eventos que vienen del servidor."
        }
        val campo = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            hint = "XXXXX-XXXXX-XXXXX-..."
            setSingleLine(true)
        }
        contenedor.addView(explicacion)
        contenedor.addView(
            campo,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Codigo de recuperacion")
            .setView(contenedor)
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Ahora no") { _, _ -> alCerrar() }
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val codigo = campo.text.toString()
                if (Crypto.instalar(activity, codigo)) {
                    Toast.makeText(activity, "Listo: el codigo quedo guardado", Toast.LENGTH_SHORT).show()
                    dialogo.dismiss()
                    alCerrar()
                    SyncScheduler.pullNow(activity)
                } else {
                    campo.error = "Ese codigo no sirve. Tienen que ser los 52 caracteres."
                }
            }
        }
        dialogo.show()
    }
}
