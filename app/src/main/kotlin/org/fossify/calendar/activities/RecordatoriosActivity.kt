package org.fossify.calendar.activities

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.fossify.calendar.R
import org.fossify.calendar.helpers.Recordatorios

/**
 * Los recordatorios de la app Recordatorios, dentro del calendario. Solo lectura.
 * Si falta la app o el permiso, se pide el permiso o se dice lo que pasa, sin inventar nada.
 */
class RecordatoriosActivity : Activity() {
    private lateinit var aviso: TextView
    private lateinit var lista: ListView
    private var pedidoPermiso = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val margen = (resources.displayMetrics.density * 16).toInt()
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, margen, margen, margen)
        }
        val titulo = TextView(this).apply {
            text = getString(R.string.recordatorios)
            textSize = 22f
            gravity = Gravity.START
        }
        aviso = TextView(this).apply {
            textSize = 15f
            setPadding(0, margen, 0, margen)
        }
        lista = ListView(this)
        raiz.addView(titulo)
        raiz.addView(aviso)
        raiz.addView(lista)
        setContentView(raiz)
        cargar()
    }

    private fun cargar() {
        if (!Recordatorios.instalada(this)) {
            aviso.text = getString(R.string.recordatorios_sin_app)
            lista.adapter = null
            return
        }
        if (!Recordatorios.permisoConcedido(this)) {
            aviso.text = getString(R.string.recordatorios_pide_permiso)
            if (!pedidoPermiso) {
                pedidoPermiso = true
                requestPermissions(arrayOf(Recordatorios.PERMISO_LECTURA), 1)
            }
            return
        }
        val recordatorios = Recordatorios.leer(this)
        if (recordatorios.isEmpty()) {
            aviso.text = getString(R.string.recordatorios_vacio)
            lista.adapter = null
            return
        }
        aviso.text = getString(R.string.recordatorios_cuantos, recordatorios.size)
        val filas = recordatorios.map { it.titulo + "\n" + Recordatorios.formatear(it.cuando, it.todoElDia) }
        lista.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, filas)
    }

    override fun onRequestPermissionsResult(codigo: Int, permisos: Array<out String>, resultados: IntArray) {
        super.onRequestPermissionsResult(codigo, permisos, resultados)
        cargar()
    }

    override fun onResume() {
        super.onResume()
        cargar()
    }

    companion object {
        fun abrir(activity: Activity) {
            activity.startActivity(Intent(activity, RecordatoriosActivity::class.java))
        }
    }
}
