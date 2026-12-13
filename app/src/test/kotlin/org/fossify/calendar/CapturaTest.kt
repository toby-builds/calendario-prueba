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
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.helpers.YEARLY_VIEW
import org.fossify.commons.FossifyApp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Application solo para las capturas: inicializa WorkManager ANTES de que la app arranque,
 * porque App.onCreate lanza AppStartupWorker y sin WorkManager se cae al crear la Application.
 */
class AppCaptura : FossifyApp() {
    override fun onCreate() {
        try {
            val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
            WorkManager.initialize(this, config)
        } catch (t: Throwable) {
            println("AVISO WorkManager: ${t.javaClass.simpleName}: ${t.message}")
        }
        super.onCreate()
    }
}

/**
 * Capturas PNG de la app sin telefono: Robolectric con graficos nativos (Skia de verdad,
 * texto legible) y una barra de estado FALSA inyectada por insets, para que la imagen se
 * parezca a lo que ve el usuario en el telefono.
 *
 * Los PNG quedan en app/build/capturas/. La banda gris de arriba la pinta este test: es la
 * barra de estado simulada, no parte de la app.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "es-rES-w411dp-h891dp-xhdpi", application = AppCaptura::class)
class CapturaTest {

    /** Alto de la barra de estado en dp. En su TECNO mide ~66 px a densidad 2 => ~33 dp. */
    private val altoBarraDp = 24

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Deja correr los hilos de fondo y vacia el looper: sin esto la ficha sale como evento nuevo. */
    private fun esperar(vueltas: Int = 40) {
        repeat(vueltas) {
            Thread.sleep(50)
            idle()
        }
    }

    private fun abrir(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        return activity
    }

    private fun irA(activity: MainActivity, etiqueta: String) {
        // Las filas del cajon se crean en codigo: se buscan por su etiqueta.
        tocarVista(activity, etiqueta)
        idle()
    }

    /** Inyecta un inset de barra de estado como el que manda el sistema en el telefono. */
    private fun insetBarra(activity: MainActivity): Int {
        val px = (altoBarraDp * activity.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px, 0, 0))
            .build()
        ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, insets)
        idle()
        return px
    }

    private fun preparar(activity: android.app.Activity): Triple<View, Int, Int> {
        val decor = activity.window.decorView
        val dm = activity.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        idle()
        return Triple(decor, w, h)
    }

    /** Donde cae de verdad la cabecera, para comprobarlo con numeros y no solo a ojo. */
    private fun medirCabecera(activity: MainActivity, etiqueta: String, barraPx: Int) {
        val valor = activity.findViewById<View>(R.id.top_value)
        val loc = IntArray(2)
        valor?.getLocationOnScreen(loc)
        val contenido = activity.findViewById<View>(R.id.main_coordinator)
        println("MEDIDA $etiqueta barraPx=$barraPx paddingTopContenido=${contenido?.paddingTop} topValueY=${loc[1]} topValueAlto=${valor?.height}")
    }

    private fun capturar(activity: android.app.Activity, nombre: String, barraPx: Int = 0) {
        val (decor, w, h) = preparar(activity)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        bmp.eraseColor(Color.WHITE)
        decor.draw(canvas)
        if (barraPx > 0) {
            // La barra de estado simulada: banda gris translucida y su borde inferior.
            val relleno = Paint().apply { color = 0x44000000 }
            canvas.drawRect(0f, 0f, w.toFloat(), barraPx.toFloat(), relleno)
            val linea = Paint().apply { color = 0x99000000.toInt(); strokeWidth = 2f }
            canvas.drawLine(0f, barraPx.toFloat(), w.toFloat(), barraPx.toFloat(), linea)
        }
        val dir = File("build/capturas").apply { mkdirs() }
        val out = File(dir, "$nombre.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("CAPTURA_OK ${out.absolutePath} ${w}x${h} barra=$barraPx")
    }

    // --- sin barra: la app tal cual la dibuja Robolectric (insets 0) ---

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

    @Test
    fun dia() {
        // La rejilla abre en la hora actual: los eventos tienen que caer ahi para salir en la foto.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            var calendarios = ctx.calendarsDB.getCalendars()
            var futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            if (futbol == null) {
                ctx.calendarsDB.insertOrUpdate(
                    org.fossify.calendar.models.CalendarEntity(
                        id = null,
                        title = "Fútbol",
                        color = 0xFFC2414F.toInt()
                    )
                )
                calendarios = ctx.calendarsDB.getCalendars()
                futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            }
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val cal = futbol ?: return@Thread
            // Hora fija (13:30 de hoy) para que el antes y el despues se puedan comparar de verdad.
            val hoyInicio = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            val base = hoyInicio + 13 * 3600L + 1800L
            // Uno de dos horas, que tiene que llenar la celda, y uno corto, para ver la proporcion.
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = base + 1800L,
                    endTS = base + 1800L + 7200L,
                    title = "⚽ Fútbol · Santa Fe vs Nacional",
                    description = "Estadio El Campín, Bogotá",
                    location = "Estadio El Campín, Bogotá",
                    timeZone = "America/Caracas",
                    color = cal.color,
                    calendarId = cal.id ?: 1L,
                    scene = "cat_arbitral"
                )
            )
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = base + 3 * 3600L,
                    endTS = base + 3 * 3600L + 1800L,
                    title = "⚽ Fútbol · Millonarios vs Deportivo Cali",
                    description = "Estadio El Campín, Bogotá",
                    location = "Estadio El Campín, Bogotá",
                    timeZone = "America/Caracas",
                    color = cal.color,
                    calendarId = cal.id ?: 1L,
                    scene = "cat_arbitral"
                )
            )
        }
        hilo.start()
        hilo.join()
        val activity = abrir()
        irA(activity, "Día")
        preparar(activity)
        // La rejilla abre en la hora actual; aqui se coloca en la 13 para que salgan los partidos.
        val scrollDia = activity.findViewById<android.widget.ScrollView>(org.fossify.calendar.R.id.day_grid_scroll)
        val rejillaDia = activity.findViewById<org.fossify.calendar.views.RejillaDia>(org.fossify.calendar.R.id.day_grid)
        if (scrollDia != null && rejillaDia != null) {
            scrollDia.scrollTo(0, ((13 - 1) * rejillaDia.altoDeUnaHora()).toInt())
            idle()
        }
        medirCabecera(activity, "dia-sin-barra", 0)
        capturar(activity, "01-dia")
    }

    @Test
    fun semana() {
        // Dos partidos a la misma hora, por la tarde: es lo que hay que poder ver en la foto.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            var calendarios = ctx.calendarsDB.getCalendars()
            var futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            if (futbol == null) {
                ctx.calendarsDB.insertOrUpdate(
                    org.fossify.calendar.models.CalendarEntity(id = null, title = "Fútbol", color = 0xFFC2414F.toInt())
                )
                calendarios = ctx.calendarsDB.getCalendars()
                futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            }
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val cal = futbol ?: return@Thread
            val hoyInicio = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            val tarde = hoyInicio + 15 * 3600L + 45 * 60L
            val ejemplos = listOf(
                Triple("⚽ Fútbol · Olympique Lyonnais vs Marsella", tarde, 7200L),
                Triple("⚽ Fútbol · Real Madrid vs Osasuna", tarde + 15 * 60L, 7200L)
            )
            for ((titulo, inicio, dur) in ejemplos) {
                ctx.eventsDB.insertOrUpdate(
                    org.fossify.calendar.models.Event(
                        id = null,
                        startTS = inicio,
                        endTS = inicio + dur,
                        title = titulo,
                        description = "LaLiga",
                        location = "Estadio",
                        timeZone = "America/Caracas",
                        color = cal.color,
                        calendarId = cal.id ?: 1L,
                        scene = ""
                    )
                )
            }
        }
        hilo.start()
        hilo.join()
        val activity = abrir()
        irA(activity, "Semana")
        idle()
        val scrollSemana = activity.findViewById<android.view.View>(org.fossify.calendar.R.id.week_events_scrollview)
        scrollSemana?.scrollTo(0, (15 * 48 * activity.resources.displayMetrics.density).toInt())
        idle()
        capturar(activity, "02-semana")
    }

    @Test
    fun mes() {
        val activity = abrir()
        irA(activity, "Mes")
        capturar(activity, "03-mes")
    }

    @Test
    fun anio() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.config.storedView = YEARLY_VIEW
        val activity = abrir()
        capturar(activity, "04-anio")
    }

    @Test
    fun semanaConCajon() {
        val activity = abrir()
        irA(activity, "Semana")
        preparar(activity)
        val cajon = activity.findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.cajon_raiz)
        cajon.openDrawer(androidx.core.view.GravityCompat.START, false)
        idle()
        capturar(activity, "05-semana-cajon")
    }

    // --- con barra de estado simulada: esto es lo que se parece a su telefono ---

    @Test
    fun diaConBarra() {
        val activity = abrir()
        irA(activity, "Día")
        val px = insetBarra(activity)
        preparar(activity)
        medirCabecera(activity, "dia-con-barra", px)
        capturar(activity, "06-dia-barra", px)
    }

    @Test
    fun mesConBarra() {
        val activity = abrir()
        irA(activity, "Mes")
        val px = insetBarra(activity)
        preparar(activity)
        medirCabecera(activity, "mes-con-barra", px)
        capturar(activity, "07-mes-barra", px)
    }

    @Test
    fun anioConBarra() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.config.storedView = YEARLY_VIEW
        val activity = abrir()
        val px = insetBarra(activity)
        preparar(activity)
        medirCabecera(activity, "anio-con-barra", px)
        capturar(activity, "08-anio-barra", px)
    }

    @Test
    fun semanaConBarra() {
        val activity = abrir()
        irA(activity, "Semana")
        val px = insetBarra(activity)
        capturar(activity, "09-semana-barra", px)
    }
    /**
     * La ficha con la ilustracion como cuadro enmarcado y todo lo demas en texto.
     * El evento se siembra en un hilo porque Room no deja escribir desde el principal.
     */
    @Test
    fun fichaCuadroTexto() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var id = 0L
        var inicio = 0L
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            var calendarios = ctx.calendarsDB.getCalendars()
            var futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            if (futbol == null) {
                // La captura tiene que ser coherente: un partido en su calendario de futbol, no en Personal.
                ctx.calendarsDB.insertOrUpdate(
                    org.fossify.calendar.models.CalendarEntity(
                        id = null,
                        title = "Fútbol",
                        color = 0xFFC2414F.toInt()
                    )
                )
                calendarios = ctx.calendarsDB.getCalendars()
                futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            }
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val cal = futbol ?: return@Thread
            val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            inicio = base + 20 * 3600L + 1800L
            id = ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = inicio,
                    endTS = inicio + 7200L,
                    title = "⚽ Fútbol · Atlético Bucaramanga vs Independiente Santa Fe",
                    description = "Liga BetPlay DIMAYOR II-2026 · Final · Vuelta\n" +
                        "Estadio Américo Montanini, Bucaramanga\n" +
                        "Árbitro: por confirmar\n" +
                        "Vuelta: 19 de diciembre · Palogrande, Manizales",
                    location = "Estadio Américo Montanini, Bucaramanga",
                    timeZone = "America/Caracas",
                    color = cal.color,
                    calendarId = cal.id ?: 1L,
                    // Sin escena propia: tiene que caer en la del estadio por el titulo del partido.
                    scene = "",
                    reminder1Minutes = 15
                )
            )
        }
        hilo.start()
        hilo.join()
        val intent = android.content.Intent(ctx, org.fossify.calendar.activities.EventActivity::class.java).apply {
            putExtra(org.fossify.calendar.helpers.EVENT_ID, id)
            putExtra(org.fossify.calendar.helpers.EVENT_OCCURRENCE_TS, inicio)
        }
        val a = Robolectric.buildActivity(org.fossify.calendar.activities.EventActivity::class.java, intent).setup().get()
        esperar()
        capturar(a, "V70-cuadro-texto")
    }


    /** Comprueba que la app pide los eventos al servidor al abrir y cuantos deja en la base. */
    @Test
    fun sincronizaBaja() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val activity = abrir()
        repeat(12) { Thread.sleep(2000); idle() }
        val hilo = Thread {
            try {
                val todos = ctx.eventsDB.getAllEvents()
                val cals = ctx.calendarsDB.getCalendars()
                val diag = StringBuilder()
                diag.appendLine("eventos_en_base=${todos.size}")
                diag.appendLine("calendarios=${cals.size}")
                diag.appendLine("visibles=${ctx.config.displayCalendars}")
                diag.appendLine("configurado=${org.fossify.calendar.sync.SyncApi.isConfigured()}")
                diag.appendLine("base=${org.fossify.calendar.BuildConfig.SYNC_BASE_URL}")
                File("build/capturas").mkdirs()
                File("build/capturas/V72-sync.txt").writeText(diag.toString())
            } catch (t: Throwable) {
                File("build/capturas").mkdirs()
                File("build/capturas/V72-sync.txt").writeText("fallo: $t")
            }
        }
        hilo.start(); hilo.join()
        capturar(activity, "V72-tras-sincronizar")
    }


    /** La ficha con un evento de verdad, con la descripcion tal como la manda el servidor. */
    private val descripcionReal = "🏆 Liga BetPlay DIMAYOR II-2026 · Partido de ida\n" +
        "⚽ 🟢⚪🐯 Atlético Nacional vs 🔴🔵 Deportivo Pasto\n" +
        "🟨 Árbitro: Carlos Andrés Márquez Ortega (Colombia)\n" +
        "🕒 8:15 p. m. (hora de Colombia)\n" +
        "🕒 9:15 p. m. (Caracas)"

    @Test
    fun fichaReal() {
        abrir()
        val (id, inicio) = sembrar(
            "⚽ 🇨🇴 Fútbol · Atlético Nacional vs Deportivo Pasto · 🏆 Liga BetPlay",
            descripcionReal,
            "🏟️ Atanasio Girardot, Medellín",
            "Fútbol"
        )
        val a = abrirEvento(id, inicio)
        capturar(a, "V73-recogido")
        a.findViewById<View>(org.fossify.calendar.R.id.editar_texto)?.performClick()
        idle()
        esperar()
        capturar(a, "V74-desplegado")
    }

    /** Siembra un evento y lo deja en la base. Devuelve id y hora de inicio. */
    private fun sembrar(titulo: String, descripcion: String, lugar: String, calendario: String): Pair<Long, Long> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var id = 0L
        var inicio = 0L
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            var calendarios = ctx.calendarsDB.getCalendars()
            var cal = calendarios.firstOrNull { it.title == calendario }
            if (cal == null) {
                ctx.calendarsDB.insertOrUpdate(
                    org.fossify.calendar.models.CalendarEntity(id = null, title = calendario, color = 0xFFC2414F.toInt())
                )
                calendarios = ctx.calendarsDB.getCalendars()
                cal = calendarios.firstOrNull { it.title == calendario }
            }
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val c = cal ?: return@Thread
            val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            inicio = base + 21 * 3600L
            id = ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null,
                    startTS = inicio,
                    endTS = inicio + 7200L,
                    title = titulo,
                    description = descripcion,
                    location = lugar,
                    timeZone = "America/Caracas",
                    color = c.color,
                    calendarId = c.id ?: 1L,
                    scene = "",
                    reminder1Minutes = 15
                )
            )
        }
        hilo.start()
        hilo.join()
        return Pair(id, inicio)
    }

    private fun abrirEvento(id: Long, inicio: Long): android.app.Activity {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = android.content.Intent(ctx, org.fossify.calendar.activities.EventActivity::class.java).apply {
            putExtra(org.fossify.calendar.helpers.EVENT_ID, id)
            putExtra(org.fossify.calendar.helpers.EVENT_OCCURRENCE_TS, inicio)
        }
        val a = Robolectric.buildActivity(org.fossify.calendar.activities.EventActivity::class.java, intent).setup().get()
        esperar()
        return a
    }

    private val descripcionPartido = "9:00 p. m. España\n" +
        "4:00 p. m. Caracas\n" +
        "LaLiga 2026/27 · Jornada 16\n" +
        "Real Madrid vs Osasuna\n" +
        "Árbitro: Alejandro Quintero\n" +
        "VAR: Alejandro Muñiz\n" +
        "Santiago Bernabéu, Madrid"

    /** La descripcion de un partido agrupada en hora, grupo y detalle, con "Editar texto" cerrado. */
    @Test
    fun descripcionDePartido() {
        // La app arranca primero: si no, la base no esta inicializada y el evento no llega a guardarse.
        abrir()
        val (id, inicio) = sembrar(
            "⚽ Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16",
            descripcionPartido,
            "Santiago Bernabéu, Madrid",
            "Fútbol"
        )
        val a = abrirEvento(id, inicio)
        capturar(a, "01-ficha-descripcion")
    }

    /** La descripcion de su cita medica, tal cual la manda el servidor. */
    private val descripcionCita = "🩺 Cita médica con el doctor\n" +
        "🕒 7:00 AM a 8:00 AM (hora de Caracas)\n" +
        "🧪 Ver resultados de laboratorio del 9 dic (glucosa 149, colesterol 394, triglicéridos 249)\n" +
        "📄 Llevar el papel de los resultados\n" +
        "💊 Preguntar qué pastilla de colesterol queda (la atorvastatina quedó suspendida)\n" +
        "🔔 Después de la cita: reactivar la serie de recordatorios"

    /** La ficha recogida con SU cita medica: la hora no puede quedar en "7:00 AM de". */
    @Test
    fun fichaCitaMedica() {
        abrir()
        val (id, inicio) = sembrar(
            "🩺 Cita médica · 🧪 Resultados de laboratorio",
            descripcionCita,
            "",
            "Salud"
        )
        val a = abrirEvento(id, inicio)
        capturar(a, "01b-ficha-cita-medica")
    }

    /** La misma ficha con la ilustracion a otra fraccion: sirve para elegir la proporcion. */
    private fun fichaConFraccion(frac: Float, nombre: String) {
        abrir()
        val (id, inicio) = sembrar(
            "⚽ Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16",
            descripcionPartido,
            "Santiago Bernabéu, Madrid",
            "Fútbol"
        )
        val previo = org.fossify.calendar.activities.EventActivity.altoRecogido
        org.fossify.calendar.activities.EventActivity.altoRecogido = frac
        try {
            val a = abrirEvento(id, inicio)
            capturar(a, nombre)
        } finally {
            org.fossify.calendar.activities.EventActivity.altoRecogido = previo
        }
    }

    /** La ficha recogida con la ilustracion al 55 por ciento. */
    @Test
    fun fichaAl55() = fichaConFraccion(0.55f, "04-ficha-al-55")

    /** La ficha recogida con la ilustracion al 57 por ciento. */
    @Test
    fun fichaAl57() = fichaConFraccion(0.57f, "05-ficha-al-57")

    /** El mismo evento con el texto plano desplegado: se escribe como siempre, el dato no cambia. */
    @Test
    fun descripcionEditando() {
        // La app arranca primero: si no, la base no esta inicializada y el evento no llega a guardarse.
        abrir()
        val (id, inicio) = sembrar(
            "⚽ Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16",
            descripcionPartido,
            "Santiago Bernabéu, Madrid",
            "Fútbol"
        )
        val a = abrirEvento(id, inicio)
        a.findViewById<View>(org.fossify.calendar.R.id.editar_texto)?.performClick()
        idle()
        esperar()
        capturar(a, "02-ficha-editar")
    }

    /** Un evento que no es partido: la descripcion tiene que verse como siempre, sin bloque. */
    @Test
    fun descripcionSencilla() {
        // La app arranca primero: si no, la base no esta inicializada y el evento no llega a guardarse.
        abrir()
        val (id, inicio) = sembrar(
            "Cita con el dentista",
            "Llevar la orden del seguro\n" +
                "Confirmar con la clínica el día antes\n" +
                "Preguntar cuánto cuesta la limpieza",
            "Clínica Dental Norte",
            "Personal"
        )
        val a = abrirEvento(id, inicio)
        capturar(a, "03-ficha-sin-partido")
    }

    /** La Agenda con eventos de verdad: asi se ve el velo de la ilustracion y la fecha en la tarjeta. */
    @Test
    fun agendaConEventos() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            var calendarios = ctx.calendarsDB.getCalendars()
            var futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            if (futbol == null) {
                // La captura tiene que ser coherente: un partido en su calendario de futbol, no en Personal.
                ctx.calendarsDB.insertOrUpdate(
                    org.fossify.calendar.models.CalendarEntity(
                        id = null,
                        title = "Fútbol",
                        color = 0xFFC2414F.toInt()
                    )
                )
                calendarios = ctx.calendarsDB.getCalendars()
                futbol = calendarios.firstOrNull { it.title == "Fútbol" }
            }
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val cal = futbol ?: return@Thread
            // Relativos a AHORA: la lista solo pinta de la hora actual en adelante.
            val base = (System.currentTimeMillis() / 1000L / 1800L) * 1800L
            val ejemplos = listOf(
                Triple("⚽ Fútbol · Santa Fe vs Nacional", 3600L, "Estadio El Campín, Bogotá"),
                Triple("⚽ Fútbol · Millonarios vs Deportivo Cali", 3 * 3600L, "Estadio El Campín, Bogotá"),
                Triple("⚽ Fútbol · Nacional vs Medellín", 5 * 3600L, "Atanasio Girardot, Medellín")
            )
            for ((titulo, segundos, lugar) in ejemplos) {
                ctx.eventsDB.insertOrUpdate(
                    org.fossify.calendar.models.Event(
                        id = null,
                        startTS = base + segundos,
                        endTS = base + segundos + 3600L,
                        title = titulo,
                        description = lugar,
                        location = lugar,
                        timeZone = "America/Caracas",
                        color = cal.color,
                        calendarId = cal.id ?: 1L,
                        scene = "cat_arbitral"
                    )
                )
            }
        }
        // La app, al arrancar, crea y fusiona sus calendarios: se siembra DESPUES, sobre los definitivos.
        val activity = abrir()
        hilo.start()
        hilo.join()
        irA(activity, "Día")
        idle()
        irA(activity, "Agenda")
        activity.supportFragmentManager.executePendingTransactions()
        // La lista carga los eventos en segundo plano: se espera hasta que el adaptador tenga filas.
        repeat(25) {
            idle()
            val lista = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(org.fossify.calendar.R.id.calendar_events_list)
            if ((lista?.adapter?.itemCount ?: 0) > 0) {
                return@repeat
            }
            Thread.sleep(200)
        }
        // La lista tiene filas en el adaptador pero hay que forzar que se dibujen antes de la foto.
        val recycler = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(org.fossify.calendar.R.id.calendar_events_list)
        recycler?.requestLayout()
        idle()
        preparar(activity)
        recycler?.scrollToPosition(0)
        idle()
        preparar(activity)
        idle()
        // Diagnostico: se sube como texto junto a las capturas para saber por que la lista sale vacia.
        val itemsEnLista = recycler?.adapter?.itemCount ?: -1
        val hijosEnLista = recycler?.childCount ?: -1
        val altoLista = recycler?.height ?: -1
        val hiloDiag = Thread {
        try {
            val ahora = System.currentTimeMillis() / 1000L
            val diag = StringBuilder()
            val todos = ctx.eventsDB.getAllEvents()
            diag.appendLine("ahora=$ahora")
            diag.appendLine("eventos_en_base=${todos.size}")
            todos.forEach {
                diag.appendLine("  id=${it.id} start=${it.startTS} fin=${it.endTS} cal=${it.calendarId} titulo=${it.title}")
            }
            diag.appendLine("displayCalendars=${ctx.config.displayCalendars}")
            val tipos = ctx.config.getDisplayCalendarsAsList()
            diag.appendLine("tipos=$tipos")
            val hastaSeisMeses = ahora + 6L * 30 * 24 * 3600
            val consultaAgenda = ctx.eventsDB.getOneTimeEventsFromToWithCalendarIds(hastaSeisMeses, ahora, tipos)
            diag.appendLine("consulta_agenda=${consultaAgenda.size}")
            val hoyInicio = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            val consultaDia = ctx.eventsDB.getOneTimeEventsFromToWithCalendarIds(hoyInicio + 24 * 3600, hoyInicio, tipos)
            diag.appendLine("consulta_dia=${consultaDia.size}")
            diag.appendLine("items_en_lista=$itemsEnLista hijos=$hijosEnLista alto=$altoLista")
            File("build/capturas").mkdirs()
            File("build/capturas/V71-agenda.txt").writeText(diag.toString())
        } catch (t: Throwable) {
            File("build/capturas").mkdirs()
            File("build/capturas/V71-agenda.txt").writeText("fallo el diagnostico: $t")
        }
        }
        hiloDiag.start()
        hiloDiag.join()
        // La lista se dibuja aparte encima de la foto: en este test su contenido no sale en el decor.
        val (decorAgenda, wAgenda, hAgenda) = preparar(activity)
        val bmpAgenda = Bitmap.createBitmap(wAgenda, hAgenda, Bitmap.Config.ARGB_8888)
        val canvasAgenda = Canvas(bmpAgenda)
        bmpAgenda.eraseColor(Color.WHITE)
        decorAgenda.draw(canvasAgenda)
        recycler?.let { r ->
            // En este entorno la lista no se dibuja sola: hay que medirla, acomodarla y pintar
            // cada fila a mano, si no la foto sale en blanco.
            val anchoLista = if (r.width > 0) r.width else wAgenda
            val altoLista = if (r.height > 0) r.height else hAgenda
            r.measure(
                View.MeasureSpec.makeMeasureSpec(anchoLista, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(altoLista, View.MeasureSpec.EXACTLY)
            )
            r.layout(0, 0, anchoLista, altoLista)
            idle()
            val loc = IntArray(2)
            r.getLocationOnScreen(loc)
            canvasAgenda.save()
            canvasAgenda.translate(loc[0].toFloat(), loc[1].toFloat() - r.scrollY.toFloat())
            for (i in 0 until r.childCount) {
                val fila = r.getChildAt(i) ?: continue
                if (fila.width <= 0 || fila.height <= 0) continue
                canvasAgenda.save()
                canvasAgenda.translate(fila.left.toFloat(), fila.top.toFloat())
                fila.draw(canvasAgenda)
                canvasAgenda.restore()
            }
            canvasAgenda.restore()
        }
        File("build/capturas").mkdirs()
        FileOutputStream(File("build/capturas/V71-agenda.png")).use { bmpAgenda.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Dos eventos en dos calendarios distintos tienen que salir de dos colores en la lista.
     * Si el color del calendario no se resuelve, todo cae en Personal (azul) y se ve igual.
     */
    @Test
    fun dosColores() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread {
            org.fossify.calendar.helpers.Categorias.asegurar(ctx)
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            val calendarios = ctx.calendarsDB.getCalendars()
            ctx.config.displayCalendars = calendarios.mapNotNull { it.id?.toString() }.toSet()
            val personal = calendarios.firstOrNull { it.title.trim().equals("Personal", ignoreCase = true) }
            val futbol = ctx.calendarsDB.getLocalCalendarIdWithTitle("\uD83C\uDFDF\uFE0F\u26BD Fútbol")
            println("COLOR personalId=" + personal?.id + " color=" + personal?.color + " futbolId=" + futbol)
            // Prueba de resolucion con los nombres reales del servidor, emojis incluidos.
            val nombresDelServidor = listOf(
                "Personal", "\uD83D\uDE0E\uD83D\uDCAA Personal", "Arbitral",
                "Eventos", "\uD83C\uDF89\uD83E\uDD73 Eventos", "Finanzas",
                "\uD83D\uDCB3\uD83D\uDCB0 Finanzas", "\uD83E\uDE7A\uD83D\uDC8A Salud",
                "\uD83C\uDFDF\uFE0F\u26BD Fútbol", "\uD83C\uDFDF\uFE0F\u26BD\uFE0F Fútbol"
            )
            for (nombre in nombresDelServidor) {
                val exacto = ctx.calendarsDB.getLocalCalendarIdWithTitle(nombre)
                val porClave = ctx.calendarsDB.getCalendars()
                    .firstOrNull { it.caldavCalendarId == 0 && org.fossify.calendar.helpers.Categorias.clave(it.title) == org.fossify.calendar.helpers.Categorias.clave(nombre) }
                    ?.id
                println("COLOR nombre='" + nombre + "' clave='" + org.fossify.calendar.helpers.Categorias.clave(nombre) + "' exacto=" + exacto + " porClave=" + porClave)
            }
            val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null, startTS = base + 9 * 3600L, endTS = base + 10 * 3600L,
                    title = "Cita personal", description = "", location = "",
                    color = 0, calendarId = personal?.id ?: 1L
                )
            )
            if (futbol != null) {
                ctx.eventsDB.insertOrUpdate(
                    org.fossify.calendar.models.Event(
                        id = null, startTS = base + 11 * 3600L, endTS = base + 12 * 3600L,
                        title = "⚽ Atlético Bucaramanga vs Independiente Santa Fe", description = "",
                        location = "", color = 0, calendarId = futbol
                    )
                )
            }
        }
        hilo.start()
        hilo.join()
        val activity = abrir()
        irA(activity, "Mes")
        esperar()
        capturar(activity, "V70-dos-colores")
    }

    /** La lista de calendarios con sus nombres y colores, en el orden fijado. */
    @Test
    fun calendarios() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread { org.fossify.calendar.helpers.Categorias.asegurar(ctx) }
        hilo.start()
        hilo.join()
        val a = Robolectric.buildActivity(
            org.fossify.calendar.activities.ManageCalendarsActivity::class.java
        ).setup().get()
        esperar()
        capturar(a, "V70-calendarios")
    }

    /** Dos calendarios con el mismo nombre (con y sin emojis) se fusionan y no se pierde ningun evento. */
    @Test
    fun fusionDeDuplicados() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread {
            val previos = ctx.eventsDB.getAllEvents().mapNotNull { it.id }
            if (previos.isNotEmpty()) ctx.eventsDB.deleteEvents(previos)
            val viejo = ctx.calendarsDB.insertOrUpdate(
                org.fossify.calendar.models.CalendarEntity(id = null, title = "⚽ Fútbol", color = 0xFFC2414F.toInt())
            )
            val nuevo = ctx.calendarsDB.insertOrUpdate(
                org.fossify.calendar.models.CalendarEntity(id = null, title = "🏟️⚽ Fútbol", color = 0xFFC2414F.toInt())
            )
            val base = org.fossify.calendar.helpers.Formatter.getDayStartTS(
                org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(org.joda.time.DateTime())
            )
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null, startTS = base + 9 * 3600L, endTS = base + 10 * 3600L,
                    title = "Evento del calendario viejo", description = "", location = "",
                    color = 0, calendarId = viejo
                )
            )
            ctx.eventsDB.insertOrUpdate(
                org.fossify.calendar.models.Event(
                    id = null, startTS = base + 11 * 3600L, endTS = base + 12 * 3600L,
                    title = "Evento del calendario nuevo", description = "", location = "",
                    color = 0, calendarId = nuevo
                )
            )
            org.fossify.calendar.helpers.Categorias.asegurar(ctx)
            val futbol = ctx.calendarsDB.getCalendars().filter {
                org.fossify.calendar.helpers.Categorias.clave(it.title) == "futbol"
            }
            val eventos = ctx.eventsDB.getAllEvents().filter { it.title.startsWith("Evento del calendario") }
            println("FUSION calendariosFutbol=" + futbol.map { it.title } + " eventos=" + eventos.map { it.title + "->" + it.calendarId })
        }
        hilo.start()
        hilo.join()
        val a = Robolectric.buildActivity(
            org.fossify.calendar.activities.ManageCalendarsActivity::class.java
        ).setup().get()
        esperar()
        capturar(a, "V70-fusion")
    }

    /** El cajon "Mis calendarios": los emojis salen UNA vez, como icono de la fila. */
    @Test
    fun cajonCalendarios() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val hilo = Thread { org.fossify.calendar.helpers.Categorias.asegurar(ctx) }
        hilo.start()
        hilo.join()
        val activity = abrir()
        esperar()
        val cajon = activity.findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.cajon_raiz)
        cajon?.post { cajon.openDrawer(androidx.core.view.GravityCompat.START) }
        esperar()
        capturar(activity, "V70-cajon")
    }

}
