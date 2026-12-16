package org.fossify.calendar.dialogs

import android.app.Activity
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.fossify.calendar.sync.Crypto

/**
 * Vuelve a mostrar el codigo de recuperacion de este telefono.
 *
 * Es la llave: sin el no se abren los eventos cifrados, ni en este telefono ni en uno nuevo.
 * Se muestra solo cuando el usuario lo pide, con el aviso delante.
 */
object VerCodigoDialog {

    fun mostrar(activity: Activity) {
        val codigo = Crypto.codigo(activity)
        if (codigo.isNullOrBlank()) {
            AlertDialog.Builder(activity)
                .setTitle("Todavia no hay codigo")
                .setMessage("Este telefono no tiene la llave del calendario. Abre el calendario y pon el codigo que te di.")
                .setPositiveButton("Entendido", null)
                .show()
            return
        }

        val margen = (activity.resources.displayMetrics.density * 20).toInt()
        val contenedor = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, margen / 2, margen, 0)
        }
        val aviso = TextView(activity).apply {
            text = "Este codigo es la llave de tu calendario. Sin el no se pueden abrir los eventos " +
                "cifrados, ni en este telefono ni en uno nuevo. Guardalo en un sitio seguro y no se lo " +
                "des a nadie: quien lo tenga puede leer tu calendario."
        }
        val valor = TextView(activity).apply {
            text = codigo
            setTextIsSelectable(true)
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(0, margen / 2, 0, 0)
        }
        contenedor.addView(aviso)
        contenedor.addView(
            valor,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        AlertDialog.Builder(activity)
            .setTitle("Codigo de recuperacion")
            .setView(contenedor)
            .setPositiveButton("Entendido", null)
            .setCancelable(true)
            .show()
    }
}
