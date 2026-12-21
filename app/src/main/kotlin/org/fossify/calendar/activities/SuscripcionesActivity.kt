package org.fossify.calendar.activities

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import org.fossify.calendar.R
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.helpers.Suscripcion
import org.fossify.calendar.helpers.Suscripciones
import org.fossify.calendar.models.CalendarEntity
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import java.text.DateFormat
import java.util.Date

/**
 * Suscripciones a calendarios de fuera: agregar una direccion .ics, ver como va cada una,
 * actualizarla a mano y quitarla. Los eventos llegan solos cada 6 horas.
 */
class SuscripcionesActivity : SimpleActivity() {

    private lateinit var lista: RecyclerView
    private lateinit var vacio: TextView
    private lateinit var adaptador: Adaptador

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getProperBackgroundColor())
        }

        val barra = MaterialToolbar(this).apply {
            title = getString(R.string.suscripciones)
            setTitleTextColor(getProperTextColor())
            setBackgroundColor(getProperBackgroundColor())
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
            navigationIcon?.setTint(getProperTextColor())
        }

        vacio = TextView(this).apply {
            text = getString(R.string.suscripciones_vacio)
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setTextColor(getProperTextColor())
            visibility = View.GONE
        }

        lista = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@SuscripcionesActivity)
        }

        val boton = Button(this).apply {
            text = getString(R.string.suscripciones_agregar)
            setOnClickListener { pedirDatos() }
        }

        raiz.addView(barra, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        raiz.addView(lista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        raiz.addView(vacio, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val parametrosBoton = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        parametrosBoton.bottomMargin = (16 * resources.displayMetrics.density).toInt()
        raiz.addView(boton, parametrosBoton)
        setContentView(raiz)
        // El boton de abajo quedaba debajo de la barra de navegacion y no se podia tocar:
        // se le da el hueco del sistema, como a las demas pantallas de la app.
        setupEdgeToEdge(padTopSystem = listOf(barra), padBottomSystem = listOf(raiz))

        adaptador = Adaptador(this)
        lista.adapter = adaptador
        cargar()
    }

    private fun cargar() {
        val suscripciones = Suscripciones.todas(this)
        adaptador.datos = suscripciones
        adaptador.notifyDataSetChanged()
        lista.visibility = if (suscripciones.isEmpty()) View.GONE else View.VISIBLE
        vacio.visibility = if (suscripciones.isEmpty()) View.VISIBLE else View.GONE
        // El nombre, el color y el icono buenos son los del calendario: si se cambian en
        // Gestionar calendarios, aqui tienen que verse igual. La base se lee fuera del hilo.
        ensureBackgroundThread {
            val mapa = try {
                calendarsDB.getCalendars().mapNotNull { c -> c.id?.let { it to c } }.toMap()
            } catch (ignorado: Exception) {
                emptyMap()
            }
            runOnUiThread {
                adaptador.calendarios = mapa
                adaptador.notifyDataSetChanged()
            }
        }
    }

    private fun pedirDatos() {
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        val campoNombre = EditText(this).apply {
            hint = getString(R.string.suscripciones_nombre)
            inputType = InputType.TYPE_CLASS_TEXT
            // Sirve para que las pruebas automaticas encuentren el campo sin adivinar coordenadas.
            contentDescription = "campo_nombre"
        }
        val campoUrl = EditText(this).apply {
            hint = getString(R.string.suscripciones_url)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            contentDescription = "campo_url"
        }
        caja.addView(campoNombre)
        caja.addView(campoUrl)

        AlertDialog.Builder(this)
            .setTitle(R.string.suscripciones_agregar)
            .setView(caja)
            .setPositiveButton(org.fossify.commons.R.string.ok) { _, _ ->
                val nombre = campoNombre.text.toString()
                val url = campoUrl.text.toString()
                // El alta escribe en la base de datos: fuera del hilo principal, o la app
                // se cae con "Cannot access database on the main thread".
                ensureBackgroundThread {
                    val nueva = Suscripciones.agregar(this, nombre, url)
                    runOnUiThread {
                        if (nueva == null) {
                            toast(R.string.suscripciones_url_mala)
                            return@runOnUiThread
                        }
                        cargar()
                        org.fossify.calendar.sync.SuscripcionesScheduler.ensurePeriodic(applicationContext)
                        actualizarUna(nueva.id)
                    }
                }
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .show()
    }

    fun actualizarUna(id: Long) {
        toast(R.string.suscripciones_actualizando)
        ensureBackgroundThread {
            val resumen = Suscripciones.actualizar(applicationContext, forzar = true, soloId = id)
            runOnUiThread {
                cargar()
                if (resumen.fallidas > 0) {
                    toast(resumen.errores.firstOrNull() ?: getString(R.string.suscripciones_fallo))
                } else {
                    toast(getString(R.string.suscripciones_listas, resumen.eventos))
                }
            }
        }
    }

    private fun actualizarTodas() {
        toast(R.string.suscripciones_actualizando)
        ensureBackgroundThread {
            val resumen = Suscripciones.actualizar(applicationContext, forzar = true)
            runOnUiThread {
                cargar()
                if (resumen.fallidas > 0) {
                    toast(resumen.errores.firstOrNull() ?: getString(R.string.suscripciones_fallo))
                } else {
                    toast(getString(R.string.suscripciones_listas, resumen.eventos))
                }
            }
        }
    }

    /** Enciende o apaga la suscripcion desde el interruptor de su fila. */
    fun cambiarActiva(suscripcion: Suscripcion, activa: Boolean) {
        ensureBackgroundThread {
            Suscripciones.activar(applicationContext, suscripcion.id, activa)
            runOnUiThread { cargar() }
            if (activa) {
                actualizarUna(suscripcion.id)
            }
        }
    }

    fun confirmarBorrado(suscripcion: Suscripcion) {
        AlertDialog.Builder(this)
            .setTitle(R.string.suscripciones_quitar)
            .setMessage(getString(R.string.suscripciones_quitar_confirmar, suscripcion.nombre))
            .setPositiveButton(org.fossify.commons.R.string.yes) { _, _ ->
                // Quitar tambien toca la base: hilo aparte, y se refresca al volver.
                ensureBackgroundThread {
                    Suscripciones.quitar(applicationContext, suscripcion.id)
                    runOnUiThread { cargar() }
                }
            }
            .setNegativeButton(org.fossify.commons.R.string.no, null)
            .show()
    }

    private class Fila(val vista: LinearLayout) : RecyclerView.ViewHolder(vista) {
        val nombre: TextView = TextView(vista.context)
        val detalle: TextView = TextView(vista.context)
        val estado: TextView = TextView(vista.context)
        val interruptor: Switch = Switch(vista.context)
    }

    private class Adaptador(private val actividad: SuscripcionesActivity) : RecyclerView.Adapter<Fila>() {
        var datos: List<Suscripcion> = emptyList()
        var calendarios: Map<Long, CalendarEntity> = emptyMap()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Fila {
            val caja = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 32, 48, 32)
                isClickable = true
            }
            val fila = Fila(caja)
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
            return fila
        }

        override fun onBindViewHolder(holder: Fila, position: Int) {
            val s = datos[position]
            val calendario = calendarios[s.id]
            holder.nombre.text = calendario?.getDisplayTitleConIcono() ?: s.nombre
            holder.nombre.setTextColor(calendario?.color ?: s.color)
            holder.detalle.text = s.url
            holder.detalle.setTextColor(actividad.getProperTextColor())
            val cuando = if (s.ultimaLectura > 0) {
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.ultimaLectura))
            } else {
                actividad.getString(R.string.suscripciones_nunca)
            }
            holder.estado.text = when {
                !s.activa -> actividad.getString(R.string.suscripciones_apagada)
                s.ultimoError.isBlank() -> actividad.getString(R.string.suscripciones_estado_ok, s.eventos, cuando)
                else -> actividad.getString(R.string.suscripciones_estado_error, s.ultimoError, cuando)
            }
            holder.estado.setTextColor(if (s.ultimoError.isBlank()) actividad.getProperTextColor() else 0xFFB03A46.toInt())
            holder.interruptor.setOnCheckedChangeListener(null)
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
            }
        }

        override fun getItemCount(): Int = datos.size
    }

    override fun onResume() {
        super.onResume()
        cargar()
        // Al entrar, una pasada rapida por si toca (cada 6 horas): no gasta nada si esta al dia.
        ensureBackgroundThread {
            Suscripciones.actualizar(applicationContext, forzar = false)
        }
    }
}
