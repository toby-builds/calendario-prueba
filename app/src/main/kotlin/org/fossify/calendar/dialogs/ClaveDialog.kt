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
 * La contrasena del calendario y el codigo de recuperacion.
 *
 * La llave maestra se guarda en dos sobres: uno con la contrasena y otro con el codigo. Normal
 * es entrar con la contrasena; si se olvida, se entra con el codigo y se pone una nueva.
 */
object ClaveDialog {

    private fun campo(activity: Activity, pista: String, oculto: Boolean = true): EditText = EditText(activity).apply {
        inputType = if (oculto) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        hint = pista
        setSingleLine(true)
    }

    private fun texto(activity: Activity, contenido: String): TextView = TextView(activity).apply {
        text = contenido
    }

    private fun caja(activity: Activity, vararg vistas: android.view.View): LinearLayout {
        val margen = (activity.resources.displayMetrics.density * 20).toInt()
        val contenedor = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, margen / 2, margen, 0)
        }
        for (vista in vistas) {
            contenedor.addView(
                vista,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        return contenedor
    }

    /** Primera vez: crear la contrasena. Despues se le enseña el codigo de recuperacion. */
    fun crear(activity: Activity, alListo: () -> Unit) {
        val clave = campo(activity, "Contrasena")
        val repetida = campo(activity, "Repite la contrasena")
        val aviso = texto(
            activity,
            "Esta contrasena abre tu calendario. No la guardamos nosotros. Si la olvidas podras " +
                "entrar con el codigo de recuperacion que te muestro despues, y poner una nueva."
        )
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Crea la contrasena del calendario")
            .setView(caja(activity, aviso, clave, repetida))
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
                    else -> {
                        val codigo = Crypto.crear(activity, una)
                        if (codigo == null) {
                            clave.error = "No se pudo crear la contrasena"
                        } else {
                            dialogo.dismiss()
                            mostrarCodigo(
                                activity = activity,
                                codigo = codigo,
                                esNuevo = true,
                                alCerrar = {
                                    alListo()
                                    SyncScheduler.pullNow(activity)
                                }
                            )
                        }
                    }
                }
            }
        }
        dialogo.show()
    }

    /** Cada apertura: pedir la contrasena, con salida por el codigo de recuperacion. */
    fun desbloquear(activity: Activity, alListo: () -> Unit) {
        val clave = campo(activity, "Contrasena")
        val aviso = texto(activity, "Escribe la contrasena de tu calendario para abrirlo.")
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Calendario cerrado")
            .setView(caja(activity, aviso, clave))
            .setPositiveButton("Abrir", null)
            .setNeutralButton("No recuerdo la contrasena", null)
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
                    // Puede que la contrasena se haya cambiado en otro sitio: se miran los
                    // sobres del servidor y se reintenta una vez.
                    aviso.text = "Buscando si la contrasena cambio en otro sitio..."
                    Thread {
                        val otros = Crypto.sincronizarSobres(activity)
                        activity.runOnUiThread {
                            aviso.text = "Escribe la contrasena de tu calendario para abrirlo."
                            if (otros && Crypto.desbloquear(activity, clave.text.toString())) {
                                dialogo.dismiss()
                                alListo()
                                SyncScheduler.pullNow(activity)
                            } else {
                                clave.error = "Esa no es la contrasena"
                            }
                        }
                    }.start()
                }
            }
            dialogo.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                dialogo.dismiss()
                pedirCodigo(activity, alListo)
            }
        }
        dialogo.show()
    }

    /** Entrar con el codigo de recuperacion y poner una contrasena nueva. */
    private fun pedirCodigo(activity: Activity, alListo: () -> Unit) {
        val codigo = campo(activity, "Codigo de recuperacion", oculto = false)
        val aviso = texto(
            activity,
            "Pega el codigo de 52 caracteres que te di. Con el abres el calendario y pones una " +
                "contrasena nueva."
        )
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Entrar con el codigo")
            .setView(caja(activity, aviso, codigo))
            .setPositiveButton("Entrar", null)
            .setNegativeButton("Cancelar") { _, _ -> alListo() }
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (!Crypto.abrirConCodigo(activity, codigo.text.toString())) {
                    codigo.error = "Ese codigo no sirve"
                    return@setOnClickListener
                }
                dialogo.dismiss()
                ponerContrasenaNueva(activity, alListo)
            }
        }
        dialogo.show()
    }

    /** Tras entrar con el codigo: contrasena nueva. Los eventos no se vuelven a cifrar. */
    private fun ponerContrasenaNueva(activity: Activity, alListo: () -> Unit) {
        val clave = campo(activity, "Contrasena nueva")
        val repetida = campo(activity, "Repite la contrasena")
        val aviso = texto(activity, "Entraste con el codigo. Ahora pon una contrasena nueva.")
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Contrasena nueva")
            .setView(caja(activity, aviso, clave, repetida))
            .setPositiveButton("Guardar", null)
            .setCancelable(false)
            .create()

        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val una = clave.text.toString()
                when {
                    una.length < 8 -> clave.error = "Al menos 8 caracteres"
                    una != repetida.text.toString() -> repetida.error = "Las dos tienen que ser iguales"
                    Crypto.ponerContrasena(activity, una) -> {
                        Toast.makeText(activity, "Contrasena guardada", Toast.LENGTH_SHORT).show()
                        dialogo.dismiss()
                        alListo()
                        SyncScheduler.pullNow(activity)
                    }
                    else -> clave.error = "No se pudo guardar"
                }
            }
        }
        dialogo.show()
    }

    /** Cambiar la contrasena: solo reescribe el sobre de la contrasena. */
    fun cambiar(activity: Activity, alListo: () -> Unit) {
        val vieja = campo(activity, "Contrasena actual")
        val nueva = campo(activity, "Contrasena nueva")
        val repetida = campo(activity, "Repite la nueva")
        val aviso = texto(
            activity,
            "Al cambiarla no se vuelve a cifrar nada: solo cambia la llave que abre el calendario."
        )
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Cambiar la contrasena")
            .setView(caja(activity, aviso, vieja, nueva, repetida))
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
                Toast.makeText(activity, "Contrasena cambiada", Toast.LENGTH_SHORT).show()
                dialogo.dismiss()
                alListo()
            }
        }
        dialogo.show()
    }

    /** Ver el codigo de recuperacion, o generar uno nuevo. Necesita el calendario abierto. */
    fun verCodigo(activity: Activity, alListo: () -> Unit) {
        val actual = Crypto.codigoActual(activity)
        if (actual == null) {
            Toast.makeText(activity, "Abre el calendario primero", Toast.LENGTH_SHORT).show()
            alListo()
            return
        }
        mostrarCodigo(activity = activity, codigo = actual, esNuevo = false, alCerrar = alListo, permitirNuevo = true)
    }

    private fun mostrarCodigo(
        activity: Activity,
        codigo: String,
        esNuevo: Boolean,
        alCerrar: () -> Unit,
        permitirNuevo: Boolean = false
    ) {
        val aviso = texto(
            activity,
            if (esNuevo) {
                "Guarda este codigo en un sitio seguro. Es la unica forma de abrir el calendario si " +
                    "olvidas la contrasena. Sin la contrasena y sin el codigo, los eventos cifrados no se " +
                    "pueden abrir."
            } else {
                "Este es tu codigo de recuperacion. Sirve para abrir el calendario si olvidas la " +
                    "contrasena. No se lo des a nadie."
            }
        )
        val valor = TextView(activity).apply {
            text = Crypto.formatear(codigo)
            setTextIsSelectable(true)
            val margen = (activity.resources.displayMetrics.density * 12).toInt()
            setPadding(0, margen, 0, 0)
        }
        val constructor = AlertDialog.Builder(activity)
            .setTitle(if (esNuevo) "Tu codigo de recuperacion" else "Codigo de recuperacion")
            .setView(caja(activity, aviso, valor))
            .setPositiveButton("Entendido") { _, _ -> alCerrar() }
            .setCancelable(false)

        if (permitirNuevo) {
            constructor.setNeutralButton("Generar uno nuevo") { _, _ ->
                val nuevo = Crypto.generarCodigoNuevo(activity)
                if (nuevo == null) {
                    Toast.makeText(activity, "No se pudo generar", Toast.LENGTH_SHORT).show()
                    alCerrar()
                } else {
                    mostrarCodigo(activity = activity, codigo = nuevo, esNuevo = true, alCerrar = alCerrar)
                }
            }
        }
        constructor.show()
    }
}
