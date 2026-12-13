package org.fossify.calendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.getWeeklyViewItemHeight
import org.fossify.commons.extensions.getProperTextColor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Seis capturas: dia, semana y mes en claro y en oscuro, con la barra de estado simulada. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "es-rES-w411dp-h891dp-xhdpi", application = AppCaptura::class)
class SeisTest {

    companion object {
        private var yaSembrado = false
    }

    private val vinoClaro = 0xFF7B1E28.toInt()
    private val vinoOscuro = 0xFFC25B63.toInt()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Deja correr los hilos de fondo y vacia el looper: sin esto las listas salen vacias. */
    private fun esperar(vueltas: Int = 40) {
        repeat(vueltas) {
            Thread.sleep(50)
            idle()
        }
    }

    private fun colores(oscuro: Boolean) {
        // La app sigue el tema del telefono: el modo se emula con el qualifier, no con preferencias.
        org.robolectric.RuntimeEnvironment.setQualifiers(if (oscuro) "+night" else "+notnight")
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val c = ctx.config
        c.isSystemThemeEnabled = true
        c.primaryColor = if (oscuro) vinoOscuro else vinoClaro
        c.accentColor = if (oscuro) vinoOscuro else vinoClaro
        c.backgroundColor = if (oscuro) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        c.textColor = if (oscuro) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    private fun sembrarEventos(ctx: Context) {
        // Room no deja tocar la base desde el hilo principal: se siembra en un hilo y se espera.
        val hilo = Thread {
        // La base se comparte entre las pruebas de la clase: se borra lo anterior
        // y se siembra de cero, si no los eventos salen duplicados en las capturas.
        val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
        if (previos.isNotEmpty()) {
            ctx.eventsDB.deleteEvents(previos)
        }
        val calendarios = ctx.calendarsDB.getCalendars()
        ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
        val cal = calendarios.firstOrNull() ?: return@Thread
        val hoy = org.joda.time.DateTime()
        val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
            org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(hoy)
        )
        // Horas distintas y como mucho dos solapados, mas un dia cargado para ver el "+N" del mes.
        val planes = listOf(
            Triple(0, 9, "Med"), Triple(0, 11, "Pago"),
            Triple(0, 10, "Fiesta"), Triple(0, 10, "Cena"),
            Triple(2, 8, "Gym"), Triple(2, 15, "Banco"),
            Triple(3, 9, "Reunión"), Triple(3, 9, "Cine"), Triple(3, 18, "Viaje"),
            Triple(5, 12, "Med"),
            Triple(7, 14, "Pago"), Triple(7, 14, "Cumple"),
            Triple(14, 8, "Reunión"), Triple(14, 9, "Banco"), Triple(14, 10, "Gym"),
            Triple(14, 11, "Cine"), Triple(14, 12, "Cena"), Triple(14, 13, "Viaje"),
        )
        planes.forEachIndexed { indice, (dia, hora, titulo) ->
            val inicio = base + dia * 86400L + hora * 3600L
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = inicio,
                    endTS = inicio + 1800L,
                    title = titulo,
                    description = if (titulo == "Med") "⚽ 🏆 Liga BetPlay · 🟢⚪🐯 Nacional vs 🔵⚪ Millonarios" else "",
                    color = cal.color,
                    calendarId = cal.id ?: 1L
                )
            )
        }
        }
        hilo.start()
        hilo.join()
    }

    private fun abrir(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        return a
    }

    private fun insetBarra(a: MainActivity): Int {
        val px = (24 * a.resources.displayMetrics.density).toInt()
        ViewCompat.dispatchApplyWindowInsets(
            a.window.decorView,
            WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px, 0, 0)).build()
        )
        idle()
        return px
    }

    private fun capturar(a: MainActivity, nombre: String) {
        val decor = a.window.decorView
        val dm = a.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        idle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        bmp.eraseColor(Color.WHITE)
        decor.draw(canvas)
        val barra = (24 * dm.density).toInt()
        canvas.drawRect(0f, 0f, w.toFloat(), barra.toFloat(), Paint().apply { color = 0x44000000 })
        canvas.drawLine(0f, barra.toFloat(), w.toFloat(), barra.toFloat(), Paint().apply { color = 0x99000000.toInt(); strokeWidth = 2f })
        val dir = File("build/capturas").apply { mkdirs() }
        val out = File(dir, "$nombre.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("CAPTURA_OK ${out.absolutePath}")
    }

    // Las filas del cajon ahora se crean en codigo: se buscan por su texto.
    private fun tocarVista(a: android.app.Activity, etiqueta: String) {
        val cont = a.findViewById<android.view.ViewGroup?>(org.fossify.calendar.R.id.cajon_vistas) ?: return
        for (i in 0 until cont.childCount) {
            val fila = cont.getChildAt(i)
            val texto = (fila as? android.view.ViewGroup)?.let { g ->
                (0 until g.childCount).mapNotNull { g.getChildAt(it) as? android.widget.TextView }
                    .joinToString(" ") { it.text?.toString() ?: "" }
            } ?: ""
            if (texto.contains(etiqueta, ignoreCase = true)) {
                fila.performClick()
                return
            }
        }
    }

    private fun una(nombre: String, vista: String, oscuro: Boolean) {
        colores(oscuro)
        // Primero se abre la app: es la que crea el calendario local la primera vez.
        // Sembrar antes dejaba la base vacia y las capturas en oscuro salian sin eventos.
        val a = abrir()
        esperar()
        sembrarEventos(ApplicationProvider.getApplicationContext<Context>())
        tocarVista(a, vista)
        idle()
        // La semana dibuja los eventos despues del primer layout: hay que darle mas vueltas
        // o la captura sale vacia (pasaba en oscuro).
        repeat(6) {
            esperar()
            idle()
        }
        if (nombre.contains("dia")) {
            // En la vista de dia, bajar a la manana para que se vean las tarjetas sembradas.
            val scroll = a.findViewById<android.view.View?>(org.fossify.calendar.R.id.day_grid_scroll)
            scroll?.let { v ->
                v.scrollTo(0, 1400)
                idle()
                esperar()
            }
        }
        if (nombre.contains("semana")) {
            // Diagnostico: cuantas columnas y cuantos bloques de evento hay de verdad.
            val cont = a.findViewById<android.view.ViewGroup?>(org.fossify.calendar.R.id.week_events_columns_holder)
            println("DIAG $nombre columnas=" + (cont?.childCount ?: -1))
            var n = -1
            val h = Thread {
                n = ApplicationProvider.getApplicationContext<Context>().eventsDB.getAllEvents().size
            }
            h.start(); h.join()
            println("DIAG $nombre eventosEnBase=" + n + " visibles=" + org.fossify.calendar.activities.REJILLA_ACTIVA)
            cont?.let { c ->
                for (i in 0 until c.childCount) {
                    val col = c.getChildAt(i)
                    println("DIAG col $i tag=" + col.tag + " hijos=" + (col as? android.view.ViewGroup)?.childCount + " vis=" + col.visibility)
                }
            }
        }
        if (nombre.contains("semana")) {
            val cont = a.findViewById<android.view.ViewGroup?>(org.fossify.calendar.R.id.week_events_columns_holder)
            val sb = StringBuilder()
            cont?.let { c ->
                for (i in 0 until c.childCount) {
                    val col = c.getChildAt(i)
                    sb.append("col $i tag=${col.tag} x=${col.x} w=${col.width} hijos=${(col as? android.view.ViewGroup)?.childCount}\n")
                    val g = col as? android.view.ViewGroup
                    if (g != null) for (j in 0 until g.childCount) {
                        val ch = g.getChildAt(j)
                        val etiqueta = ((ch as? android.view.ViewGroup)?.getChildAt(0) as? android.widget.TextView)?.text
                        sb.append("   bloque $j x=${ch.x} y=${ch.y} w=${ch.width} texto=$etiqueta\n")
                    }
                }
            }
            FileOutputStream(File("build/capturas/SEMANA-DATOS-$nombre.txt")).use { it.write(sb.toString().toByteArray()) }
        }
        insetBarra(a)
        capturar(a, nombre)
    }

    private fun unaAnio(nombre: String, oscuro: Boolean) {
        colores(oscuro)
        ApplicationProvider.getApplicationContext<Context>().config.storedView =
            org.fossify.calendar.helpers.YEARLY_VIEW
        val a = abrir()
        esperar()
        if (nombre.contains("dia")) {
            // En la vista de dia, bajar a la manana para que se vean las tarjetas sembradas.
            val scroll = a.findViewById<android.view.View?>(org.fossify.calendar.R.id.day_grid_scroll)
            scroll?.let { v ->
                v.scrollTo(0, 1400)
                idle()
                esperar()
            }
        }
        if (nombre.contains("semana")) {
            // Diagnostico: cuantas columnas y cuantos bloques de evento hay de verdad.
            val cont = a.findViewById<android.view.ViewGroup?>(org.fossify.calendar.R.id.week_events_columns_holder)
            println("DIAG $nombre columnas=" + (cont?.childCount ?: -1))
            var n = -1
            val h = Thread {
                n = ApplicationProvider.getApplicationContext<Context>().eventsDB.getAllEvents().size
            }
            h.start(); h.join()
            println("DIAG $nombre eventosEnBase=" + n + " visibles=" + org.fossify.calendar.activities.REJILLA_ACTIVA)
            cont?.let { c ->
                for (i in 0 until c.childCount) {
                    val col = c.getChildAt(i)
                    println("DIAG col $i tag=" + col.tag + " hijos=" + (col as? android.view.ViewGroup)?.childCount + " vis=" + col.visibility)
                }
            }
        }
        insetBarra(a)
        capturar(a, nombre)
    }

    // Deja el cajon en el estado que tenia el telefono: un "finanzas" duplicado con un evento
    // dentro, y Festivos creado pero sin marcar. Despues corre la fusion y deja el resultado escrito.
    private fun prepararDuplicados(ctx: Context, nombre: String) {
        val hilo = Thread {
            val original = ctx.calendarsDB.getCalendars().firstOrNull { it.title == "Finanzas" }
            val copia = ctx.calendarsDB.insertOrUpdate(
                org.fossify.calendar.models.CalendarEntity(id = null, title = "finanzas", color = 0xFFFF7F5C.toInt())
            )
            val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = base + 15 * 3600L,
                    endTS = base + 16 * 3600L,
                    title = "Pago tarjeta",
                    color = 0,
                    calendarId = copia
                )
            )
            // Festivos creado y sin marcar, como en el telefono.
            val festivosId = ctx.calendarsDB.insertOrUpdate(
                org.fossify.calendar.models.CalendarEntity(id = null, title = "Festivos", color = 0xFFF5D06B.toInt())
            )
            ctx.config.removeDisplayCalendars(HashSet(listOf(festivosId.toString())))
            val antes = ctx.calendarsDB.getCalendars().joinToString(" | ") { "${it.id}:${it.title}" }
            val eventosAntes = ctx.eventsDB.getAllEvents().size
            org.fossify.calendar.helpers.Categorias.asegurar(ctx)
            val despues = ctx.calendarsDB.getCalendars().joinToString(" | ") { "${it.id}:${it.title}" }
            val eventosDespues = ctx.eventsDB.getAllEvents().size
            val pagos = ctx.eventsDB.getAllEvents().count { it.title == "Pago tarjeta" }
            val visibles = ctx.config.displayCalendars.sorted().joinToString(",")
            val texto = "ANTES: $antes\neventos=$eventosAntes\nDESPUES: $despues\neventos=$eventosDespues\npagoTarjeta=$pagos\nvisibles=$visibles\nfinanzasOriginal=${original?.id}\n"
            FileOutputStream(File("build/capturas/CAJON-DATOS-$nombre.txt")).use { it.write(texto.toByteArray()) }
        }
        hilo.start()
        hilo.join()
    }

    private fun conCajon(nombre: String, oscuro: Boolean) {
        colores(oscuro)
        // Primero la app abre la base; despues se deja el cajon como en el telefono
        // (un Finanzas duplicado y Festivos sin marcar) y se corre la fusion.
        abrir()
        esperar()
        prepararDuplicados(ApplicationProvider.getApplicationContext<Context>(), nombre)
        // Actividad nueva para que el cajon se arme con la base ya fusionada.
        val b = org.robolectric.Robolectric.buildActivity(org.fossify.calendar.activities.MainActivity::class.java).setup().get()
        idle()
        esperar(200)
        tocarVista(b, "Día")
        idle()
        insetBarra(b)
        val dm = b.resources.displayMetrics
        val decor = b.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        idle()
        b.findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.cajon_raiz)
            .openDrawer(androidx.core.view.GravityCompat.START, false)
        idle()
        capturar(b, nombre)
    }

    @Test fun anioClaro() = unaAnio("SEIS-anio-claro", false)
    @Test fun anioOscuro() = unaAnio("SEIS-anio-oscuro", true)
    private fun agenda(nombre: String, oscuro: Boolean) {
        colores(oscuro)
        // Primero se abre la app: es la que crea el calendario local la primera vez.
        // Sembrar antes dejaba la base vacia y las capturas en oscuro salian sin eventos.
        val a = abrir()
        esperar()
        sembrarEventos(ApplicationProvider.getApplicationContext<Context>())
        // Por el camino real: tocar Agenda en el cajon.
        tocarVista(a, "Agenda")
        idle()
        esperar(120)
        val lista = a.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.calendar_events_list)
        val sb = StringBuilder()
        sb.append("items=${lista?.adapter?.itemCount ?: -1} hijos=${lista?.childCount} w=${lista?.width} h=${lista?.height}\n")
        if (lista != null) {
            for (i in 0 until minOf(4, lista.childCount)) {
                val ch = lista.getChildAt(i)
                val g = ch as? android.view.ViewGroup
                val textos = if (g == null) "" else (0 until g.childCount).mapNotNull { g.getChildAt(it) as? android.widget.TextView }
                    .joinToString("|") { "${it.text}@${it.alpha}/${it.width}x${it.height}" }
                sb.append("hijo $i ${ch.javaClass.simpleName} ${ch.width}x${ch.height} top=${ch.top} alpha=${ch.alpha} vis=${ch.visibility} textos=$textos\n")
            }
            var p: android.view.View? = lista
            while (p != null) {
                sb.append("cadena ${p.javaClass.simpleName} ${p.width}x${p.height} alpha=${p.alpha} vis=${p.visibility} bg=${p.background}\n")
                p = p.parent as? android.view.View
            }
        }
        val datos = sb.toString()
        println("AGENDA_ITEMS $datos")
        // Se deja escrito en un archivo: la salida de la prueba no siempre se guarda.
        FileOutputStream(File("build/capturas/AGENDA-DATOS-$nombre.txt")).use { it.write(datos.toByteArray()) }
        insetBarra(a)
        esperar(20)
        capturar(a, nombre)
        if (lista != null && lista.width > 0) {
            val bmp = Bitmap.createBitmap(lista.width, lista.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            bmp.eraseColor(Color.WHITE)
            lista.draw(c)
            FileOutputStream(File("build/capturas/AGENDA-LISTA-$nombre.png")).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    // La lista de la agenda no se dibuja en este banco de pruebas (el RecyclerView queda
    // sin hijos). Para poder ver la fila de un evento, se infla la fila suelta y se dibuja.
    @Test fun filaAgenda() {
        colores(false)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fila = android.view.LayoutInflater.from(ctx)
            .inflate(org.fossify.calendar.R.layout.event_list_item, null, false)
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_title)?.text = "Fútbol · Manchester City"
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_time)?.text = "08:30 a. m. - 10:30 a. m."
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_description)?.text = "007 · llevar los papeles y la planilla firmada"
        // Los mismos colores que pone el adaptador: titulo a tinta llena, hora y descripcion al 78 %.
        val tinta = ctx.getProperTextColor()
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_title)?.setTextColor(tinta)
        val suave = androidx.core.graphics.ColorUtils.setAlphaComponent(tinta, 199)
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_time)?.setTextColor(suave)
        fila.findViewById<android.widget.TextView>(org.fossify.calendar.R.id.event_item_description)?.setTextColor(suave)
        // La barra de color la pinta el adaptador en la app; aqui se pinta a mano para verla.
        fila.findViewById<android.view.View>(org.fossify.calendar.R.id.event_item_color_bar)?.background =
            android.graphics.drawable.ColorDrawable(0xFF7B1E28.toInt())
        // Fondo claro detras, como el de la lista.
        val fondo = android.widget.FrameLayout(ctx).apply { setBackgroundColor(0xFFFCFCFF.toInt()) }
        fondo.addView(fila)
        val ancho = 760
        fondo.measure(android.view.View.MeasureSpec.makeMeasureSpec(ancho, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        fondo.layout(0, 0, ancho, fondo.measuredHeight)
        val bmp = Bitmap.createBitmap(ancho, fondo.measuredHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        bmp.eraseColor(Color.WHITE)
        fondo.draw(c)
        FileOutputStream(File("build/capturas/FILA-agenda.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("FILA_OK ${fondo.measuredHeight}")
    }

    @Test fun agendaClaro() = agenda("SEIS-agenda-claro", false)
    @Test fun agendaOscuro() = agenda("SEIS-agenda-oscuro", true)

    // Tres maquetas de la semana con distinta altura de hora, para que el usuario elija.
    private fun semanaConAlto(nombre: String, dp: Float, oscuro: Boolean) {
        colores(oscuro)
        ApplicationProvider.getApplicationContext<Context>().config.weeklyViewItemHeightMultiplier =
            dp / 60f
        val a = abrir()
        esperar()
        sembrarEventos(ApplicationProvider.getApplicationContext<Context>())
        tocarVista(a, "Semana")
        idle()
        repeat(6) { esperar(); idle() }
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val altoHora = ctx.getWeeklyViewItemHeight()
        val altoLista = a.findViewById<android.view.View?>(org.fossify.calendar.R.id.week_events_holder)?.height ?: 0
        val horasVisibles = if (altoHora > 0) altoLista / altoHora else 0f
        val texto = "dpPedidos=$dp altoHoraPx=$altoHora altoListaPx=$altoLista horasVisibles=$horasVisibles\n"
        FileOutputStream(File("build/capturas/ALTO-$nombre.txt")).use { it.write(texto.toByteArray()) }
        insetBarra(a)
        capturar(a, nombre)
    }

    @Test fun semanaA60() = semanaConAlto("SEMANA-A-60dp", 60f, false)
    @Test fun semanaB80() = semanaConAlto("SEMANA-B-80dp", 80f, false)
    @Test fun semanaC110() = semanaConAlto("SEMANA-C-110dp", 110f, false)

    @Test fun cajonClaro() = conCajon("SEIS-cajon-claro", false)
    @Test fun cajonOscuro() = conCajon("SEIS-cajon-oscuro", true)

    @Test fun diaClaro() = una("SEIS-dia-claro", "Día", false)
    @Test fun diaOscuro() = una("SEIS-dia-oscuro", "Día", true)
    @Test fun semanaClaro() = una("SEIS-semana-claro", "Semana", false)
    @Test fun semanaOscuro() = una("SEIS-semana-oscuro", "Semana", true)
    @Test fun mesClaro() = una("SEIS-mes-claro", "Mes", false)
    @Test fun mesOscuro() = una("SEIS-mes-oscuro", "Mes", true)
}
