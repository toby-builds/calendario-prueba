package org.fossify.calendar.activities

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.fossify.calendar.captura.CapturaCola
import org.fossify.calendar.captura.CapturaFotos
import org.fossify.calendar.captura.CapturaLector
import org.fossify.calendar.captura.CapturaPuente
import java.io.File

/**
 * La puerta de entrada cuando se comparte una captura con el Calendario.
 *
 * Hace tres cosas y ninguna mas:
 *  1. guarda una copia comprimida de la imagen (el original no se toca),
 *  2. abre el formulario del evento DE INMEDIATO, con la foto arriba, para que la pantalla de
 *     confirmacion no espere a nadie,
 *  3. lee la captura en segundo plano y llena los campos cuando la lectura llega.
 *
 * Una consulta por imagen compartida: aqui no se mira la galeria ni se corre nada en bucle.
 */
class CapturaActivity : Activity() {
    private val etiqueta = "CapturaCalendario"
    private lateinit var aviso: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inicio = System.currentTimeMillis()
        val uri = uriCompartido(intent)
        if (uri == null) {
            Toast.makeText(this, "No llego ninguna imagen", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Log.i(etiqueta, "captura recibida ts=$inicio")

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0E1116"))
            setPadding(60, 60, 60, 60)
        }
        val titulo = TextView(this).apply {
            text = "Leyendo la captura"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        aviso = TextView(this).apply {
            text = "El evento se abre enseguida. Los datos se llenan solos."
            textSize = 15f
            setTextColor(Color.parseColor("#A7B0BC"))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
        }
        val barra = ProgressBar(this).apply { isIndeterminate = true }
        raiz.addView(titulo)
        raiz.addView(aviso)
        raiz.addView(barra, LinearLayout.LayoutParams(120, 120))
        setContentView(raiz)

        Thread {
            val foto = CapturaFotos.guardar(this, uri)
            if (foto == null) {
                runOnUiThread {
                    Toast.makeText(this, "No pude leer la imagen", Toast.LENGTH_LONG).show()
                    finish()
                }
                return@Thread
            }
            Log.i(etiqueta, "foto lista ${System.currentTimeMillis() - inicio} ms")

            // La confirmacion se abre ya: los campos se llenan cuando llegue la lectura.
            runOnUiThread {
                startActivity(
                    Intent(this, EventActivity::class.java).apply {
                        action = Intent.ACTION_INSERT
                        putExtra("captura_foto", foto.absolutePath)
                        putExtra("captura_leyendo", true)
                        putExtra("captura_ms_inicio", inicio)
                    }
                )
            }

            val lectura = CapturaLector.leer(this, foto)
            CapturaPuente.publicar(
                CapturaPuente.Resultado(lectura.eventos, lectura.camino, lectura.ms, lectura.error)
            )
            if (lectura.error == "sin_conexion" || lectura.error == "sin_servidor") {
                // Sin internet: la lectura queda en cola y se hace cuando vuelva la conexion.
                CapturaCola.encolar(this, foto, null)
            }
            Log.i(etiqueta, "lectura publicada ${System.currentTimeMillis() - inicio} ms camino=${lectura.camino} eventos=${lectura.eventos.size} error=${lectura.error}")
            runOnUiThread { finish() }
        }.start()
    }

    private fun uriCompartido(intent: Intent?): Uri? {
        if (intent == null) return null
        @Suppress("DEPRECATION")
        val directo = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (directo != null) return directo
        val portapapeles = intent.clipData
        if (portapapeles != null && portapapeles.itemCount > 0) {
            return portapapeles.getItemAt(0).uri
        }
        return intent.data
    }
}
