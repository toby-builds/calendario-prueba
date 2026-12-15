package org.fossify.calendar.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.fossify.calendar.R
import org.fossify.calendar.helpers.Descripcion
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.models.Event
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.paletaDia
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.adjustAlpha
import kotlin.math.roundToInt

/**
 * Rejilla de horas de un solo dia, dibujada a mano: la columna de horas a la izquierda,
 * una linea por hora y cada evento colocado en su hora con la altura de lo que dura.
 * No depende del motor de la semana, asi que no puede romper la vista del dia.
 */
class RejillaDia @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var alTocarEvento: ((Event) -> Unit)? = null
    var alTocarHueco: ((Int) -> Unit)? = null

    private val densidad = resources.displayMetrics.density
    private var filaHora = (120 * densidad)
    private var margenIzquierdo = (96 * densidad)
    private val margenDerecho = (12 * densidad)

    // Roboto va empaquetada en la app: no dependemos de la letra que traiga el telefono.
    private val fuenteNormal: Typeface =
        androidx.core.content.res.ResourcesCompat.getFont(context, R.font.roboto_regular) ?: Typeface.DEFAULT
    private val fuenteMedia: Typeface =
        androidx.core.content.res.ResourcesCompat.getFont(context, R.font.roboto_medium) ?: Typeface.DEFAULT_BOLD

    private val pincelHora = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11.5f * resources.displayMetrics.scaledDensity
        color = 0xFF6B6660.toInt()
        textAlign = Paint.Align.LEFT
        typeface = fuenteMedia
    }
    private val pincelEtiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.RIGHT
        typeface = fuenteMedia
    }
    private val pincelEtiquetaFondo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pincelLinea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.5f * resources.displayMetrics.density
        isAntiAlias = true
        color = 0x22000000
    }
    private val pincelTarjeta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pincelBarra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pincelFilo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.6f
    }
    private val pincelMarco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * resources.displayMetrics.density
    }
    private val pincelTitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // 13sp: ESTIMADO. No se pudo medir en el Google del usuario; es el valor conservador.
        textSize = 13 * resources.displayMetrics.scaledDensity
        typeface = fuenteMedia
    }
    private val pincelDetalle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12.5f * resources.displayMetrics.scaledDensity
        typeface = fuenteNormal
    }

    var esHoy: Boolean = false
    var etiquetaDia: String = ""
    var numeroDia: String = ""

    // Aire de arriba: una fila de hora entera, la misma regla que la vista Semana, que rellena
    // su columna de horas con una fila (WeekFragmentsHolder.addHours: setPadding(0, itemHeight, 0, 0)).
    // Antes eran 12dp fijos y la etiqueta de la 1 quedaba pegada a la banda del dia.
    private val margenSuperior: Float
        get() = filaHora

    private val pincelAhora = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2 * resources.displayMetrics.density
        color = 0xFFBC4450.toInt()
    }

    private val eventos = ArrayList<Event>()
    private var nombresCategorias: Map<Long, String> = emptyMap()
    private val zonas = ArrayList<Pair<RectF, Event>>()

    fun ponerEventos(lista: List<Event>, nombres: Map<Long, String> = emptyMap()) {
        eventos.clear()
        eventos.addAll(lista)
        nombresCategorias = nombres
        invalidate()
    }

    /**
     * Deja exactamente [horas] horas visibles en el alto disponible.
     *
     * El alto se fija tambien en los layoutParams, no solo con requestLayout(): cuando el ajuste
     * se pide dentro de un pase de medida, el requestLayout se pierde y la rejilla se quedaba con
     * el alto de una medida anterior (523dp medidos frente a 1323dp dibujados). El lienzo se
     * recortaba a la hora 10, dejaba el hueco de abajo y el ScrollView no tenia nada que desplazar,
     * por eso el dia abria siempre en la 1. Con el alto explicito, lienzo y dibujo miden lo mismo.
     */
    fun ajustarA(horas: Int, alturaDisponiblePx: Int) {
        if (alturaDisponiblePx > 0 && horas > 0) {
            filaHora = alturaDisponiblePx.toFloat() / horas
            val alto = altoDeLaRejilla()
            val params = layoutParams
            if (params != null && params.height != alto) {
                params.height = alto
                layoutParams = params
            }
            requestLayout()
            invalidate()
        }
    }

    /** Alto del lienzo: el margen de arriba mas las 23 horas dibujadas (la medianoche no va). */
    private fun altoDeLaRejilla(): Int =
        (margenSuperior + filaHora * 23).roundToInt() + (6 * densidad).roundToInt()

    fun altoDeUnaHora(): Float = filaHora

    fun coloresDelTema() {
        // Valores medidos sobre la maqueta aprobada: no se heredan del tema.
        val paleta = context.paletaDia()
        pincelTitulo.color = paleta.texto
        pincelDetalle.color = paleta.secundario
        // Rotulos de hora en gris neutro, no en el tostado de la paleta del dia.
        pincelHora.color = context.getProperTextColor().adjustAlpha(0.62f)
        // Las mismas lineas que el mes.
        pincelLinea.color = context.getColor(R.color.linea_rejilla)
        pincelTarjeta.color = paleta.tarjeta
        esOscuro = paleta.oscura
        invalidate()
    }

    private var esOscuro = false

    private fun fondoCategoria(nombre: String?): Int {
        val claro = when (nombre) {
            "Festivos" -> 0xFFF6E9C0.toInt()
            "Finanzas" -> 0xFFF9DFCD.toInt()
            "Arbitral" -> 0xFFF4DCDE.toInt()
            "Eventos" -> 0xFFDCEBE1.toInt()
            "Personal" -> 0xFFDDE7F5.toInt()
            else -> 0xFFF3EBE0.toInt()
        }
        if (!esOscuro) {
            return claro
        }
        // En oscuro, el mismo color pero profundo: se mezcla con negro al 78%.
        val r = ((claro shr 16 and 0xFF) * 0.22f).toInt()
        val g = ((claro shr 8 and 0xFF) * 0.22f).toInt()
        val b = ((claro and 0xFF) * 0.22f).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun colorCategoria(nombre: String?, porDefecto: Int): Int = when (nombre) {
        "Festivos" -> 0xFFD9A93A.toInt()
        "Finanzas" -> 0xFFDF7A3C.toInt()
        "Arbitral" -> 0xFFB03A46.toInt()
        "Eventos" -> 0xFF3E7D5A.toInt()
        "Personal" -> 0xFF3F6FA8.toInt()
        else -> porDefecto
    }

    private fun colorCategoriaViejo(nombre: String?, porDefecto: Int): Int = when (nombre) {
        "Personal" -> 0xFF4DA3FF.toInt()
        "Arbitral" -> 0xFFBC4450.toInt()
        "Eventos" -> 0xFF4CD964.toInt()
        "Finanzas" -> 0xFFFF7F5C.toInt()
        "Festivos" -> 0xFFF5D06B.toInt()
        else -> porDefecto
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val ancho = MeasureSpec.getSize(widthMeasureSpec)
        margenIzquierdo = ancho * 0.17f
        setMeasuredDimension(ancho, altoDeLaRejilla())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pincelTarjeta.color == 0) {
            coloresDelTema()
        }
        zonas.clear()
        val ancho = width.toFloat()
        val finLinea = ancho - 2 * densidad

        // Horas y lineas: la rejilla arranca en la 1, la medianoche no se dibuja.
        for (h in 1..23) {
            val y = margenSuperior + ((h - 1) * filaHora).toFloat()
            canvas.drawLine(margenIzquierdo, y, finLinea, y, pincelLinea)
            val etiqueta = etiquetaHora(h)
            val altoTexto = pincelHora.descent() - pincelHora.ascent()
            canvas.drawText(etiqueta, 5 * densidad, y + altoTexto / 2, pincelHora)
        }

        // Raya que separa la cabecera de la rejilla
        canvas.drawLine(0f, 0f, ancho, 0f, pincelLinea)

        // Linea vertical que separa la columna de las horas de la columna del dia.
        canvas.drawLine(margenIzquierdo, 0f, margenIzquierdo, margenSuperior + filaHora * 23, pincelLinea)

        // Eventos: los que se solapan van lado a lado, no uno debajo del otro
        val anchoDisponible = finLinea - margenIzquierdo
        for ((evento, columna, columnas) in repartirColumnas(eventos)) {
            val inicio = Formatter.getDateTimeFromTS(evento.startTS)
            val fin = Formatter.getDateTimeFromTS(evento.endTS)
            val desdeMinReal = if (evento.getIsAllDay()) 0 else inicio.minuteOfDay
            var hastaMinReal = if (evento.getIsAllDay()) 24 * 60 else fin.minuteOfDay
            // La rejilla empieza en la 1: lo que caiga antes se pega arriba.
            val desdeMin = desdeMinReal.coerceAtLeast(60)
            if (hastaMinReal <= desdeMin) {
                hastaMinReal = (desdeMin + 30).coerceAtMost(24 * 60)
            }
            val arriba = margenSuperior + ((desdeMin - 60) / 60f * filaHora)
            val alto = ((hastaMinReal - desdeMin) / 60f * filaHora).coerceAtLeast(28 * densidad)
            val anchoColumna = anchoDisponible / columnas
            // 6dp de aire entre tarjetas solapadas: ESTIMADO, no medido en Google.
            val izquierda = margenIzquierdo + columna * anchoColumna + (if (columna > 0) 6 * densidad else 0f)
            // La tarjeta llega casi al borde, como en Google: sin aire de sobra.
            val derecha = (izquierda + anchoColumna - (if (columna < columnas - 1) 6 * densidad else 0f))
                .coerceAtMost(finLinea - 10 * densidad)
            val caja = RectF(izquierda, arriba + 1 * densidad, derecha, arriba + alto - 1 * densidad)

            pincelTarjeta.color = fondoCategoria(nombresCategorias[evento.calendarId])
            canvas.drawRoundRect(caja, 11 * densidad, 11 * densidad, pincelTarjeta)
            // Filo superior apenas mas oscuro, para que la tarjeta no se vea plana.
            // Mismas lineas que el mes.
            pincelFilo.color = context.getColor(R.color.linea_rejilla)
            canvas.drawLine(caja.left + 11 * densidad, caja.top + 1.2f, caja.right - 11 * densidad, caja.top + 1.2f, pincelFilo)

            // barra de color de la categoria, a la izquierda y con las esquinas de fuera redondeadas
            val barra = RectF(caja.left, caja.top, caja.left + 5 * densidad, caja.bottom)
            pincelBarra.color = colorCategoria(nombresCategorias[evento.calendarId], if (evento.color == 0) 0xFF4DA3FF.toInt() else evento.color)
            canvas.save()
            canvas.clipRect(barra)
            canvas.drawRoundRect(caja, 12 * densidad, 12 * densidad, pincelBarra)
            canvas.restore()

            // Margenes parejos a los dos lados y el texto usando todo el ancho: nada de franja muerta.
            val margenTexto = 12 * densidad
            val textoX = caja.left + margenTexto
            val limiteDerecho = caja.right - margenTexto
            val anchoTexto = limiteDerecho - textoX

            val horaInicio = hora12(inicio)
            val horaFin = hora12(fin)
            val detalle = if (evento.getIsAllDay()) {
                context.getString(R.string.all_day)
            } else {
                "$horaInicio - $horaFin"
            }

            // Defecto 6: solo se pinta lo que cabe entero. Se cuentan los renglones
            // con el alto real del bloque, no con umbrales fijos, y la ultima linea
            // que entra termina en puntos suspensivos en vez de partirse en el canto.
            val altoRenglon = 15 * densidad
            val primerRenglon = caja.top + 17 * densidad
            val renglonesQueCaben = ((caja.bottom - 3 * densidad - primerRenglon) / altoRenglon)
                .toInt().coerceAtLeast(1)
            val maxLineas = minOf(
                when {
                    caja.height() > 78 * densidad -> 3
                    caja.height() > 46 * densidad -> 2
                    else -> 1
                },
                renglonesQueCaben
            )
            val lineas = partirEn(evento.title, pincelTitulo, anchoTexto, maxLineas)
            var y = primerRenglon
            for (linea in lineas) {
                if (y > caja.bottom - 3 * densidad) break
                canvas.drawText(linea, textoX, y, pincelTitulo)
                y += altoRenglon
            }

            if (caja.bottom - y > 4 * densidad) {
                canvas.drawText(recortar(detalle, pincelDetalle, anchoTexto), textoX, y, pincelDetalle)
                y += altoRenglon
            }

            // Defecto 5: la primera linea de la descripcion solo si no repite lo que
            // ya dice el titulo (el torneo y la Navidad salian dos veces en la tarjeta).
            val primeraLinea = evento.description.lineSequence().firstOrNull { it.isNotBlank() }
            val descripcionLimpia = primeraLinea
                ?.let { Descripcion.normal(Descripcion.sinEmojis(it)) }
                ?.takeIf { it.length >= 4 }
            val repiteElTitulo = descripcionLimpia != null &&
                Descripcion.normal(Descripcion.sinEmojis(evento.title)).contains(descripcionLimpia)
            if (!primeraLinea.isNullOrBlank() && !repiteElTitulo && caja.bottom - y > 4 * densidad) {
                canvas.drawText(recortar(primeraLinea, pincelDetalle, anchoTexto), textoX, y, pincelDetalle)
            }

            zonas.add(Pair(RectF(caja), evento))
        }

        // Marca del ahora: linea roja con su punto a la izquierda
        if (esHoy) {
            val ahora = org.joda.time.DateTime()
            val y = margenSuperior + ((ahora.hourOfDay + ahora.minuteOfHour / 60f) - 1f) * filaHora
            if (y in margenSuperior..(margenSuperior + filaHora * 23)) {
                canvas.drawLine(margenIzquierdo - 2 * densidad, y, finLinea, y, pincelAhora)
                pincelAhora.style = Paint.Style.FILL
                canvas.drawCircle(margenIzquierdo - 6 * densidad, y, 4 * densidad, pincelAhora)
                pincelAhora.style = Paint.Style.STROKE
            }
        }
    }

    private val formatoHora = java.text.SimpleDateFormat("h:mm", java.util.Locale.getDefault())

    private fun hora12(fecha: org.joda.time.DateTime): String =
        "${formatoHora.format(java.util.Date(fecha.millis))} ${if (fecha.hourOfDay < 12) "AM" else "PM"}"

    private fun etiquetaHora(hora: Int): String {
        val h = if (hora % 12 == 0) 12 else hora % 12
        val sufijo = if (hora < 12) "AM" else "PM"
        return "$h $sufijo"
    }

    /** Parte el titulo en hasta [maxLineas] lineas llenando el ancho; la ultima se recorta si no cabe. */
    private fun partirEn(texto: String, pincel: Paint, anchoMaximo: Float, maxLineas: Int): List<String> {
        if (anchoMaximo <= 0) {
            return listOf("")
        }
        if (pincel.measureText(texto) <= anchoMaximo || maxLineas <= 1) {
            return listOf(recortar(texto, pincel, anchoMaximo))
        }
        val palabras = texto.split(" ").filter { it.isNotBlank() }
        if (palabras.size < 2) {
            return listOf(recortar(texto, pincel, anchoMaximo))
        }
        val lineas = ArrayList<String>()
        var pendientes = palabras
        while (lineas.size < maxLineas && pendientes.isNotEmpty()) {
            var mejor = 1
            for (corte in 1..pendientes.size) {
                val prueba = pendientes.subList(0, corte).joinToString(" ")
                if (pincel.measureText(prueba) <= anchoMaximo) {
                    mejor = corte
                } else {
                    break
                }
            }
            val esUltima = lineas.size == maxLineas - 1
            if (esUltima) {
                lineas.add(recortar(pendientes.joinToString(" "), pincel, anchoMaximo))
                pendientes = emptyList()
            } else {
                lineas.add(pendientes.subList(0, mejor).joinToString(" "))
                pendientes = pendientes.subList(mejor, pendientes.size)
            }
        }
        return lineas
    }

    private fun recortar(texto: String, pincel: Paint, anchoMaximo: Float): String {
        if (anchoMaximo <= 0) {
            return ""
        }
        if (pincel.measureText(texto) <= anchoMaximo) {
            return texto
        }
        var corte = texto.length
        while (corte > 1 && pincel.measureText(texto.substring(0, corte) + "…") > anchoMaximo) {
            corte--
        }
        return texto.substring(0, corte) + "…"
    }

    /** Reparte los eventos que se solapan en columnas lado a lado, sin sangria ni apilar. */
    private fun repartirColumnas(lista: List<Event>): List<Triple<Event, Int, Int>> {
        if (lista.isEmpty()) {
            return emptyList()
        }
        val ordenados = lista.sortedBy { it.startTS }
        val resultado = ArrayList<Triple<Event, Int, Int>>()
        var i = 0
        while (i < ordenados.size) {
            val grupo = ArrayList<Event>()
            var finGrupo = ordenados[i].endTS
            grupo.add(ordenados[i])
            var j = i + 1
            while (j < ordenados.size && ordenados[j].startTS < finGrupo) {
                grupo.add(ordenados[j])
                finGrupo = maxOf(finGrupo, ordenados[j].endTS)
                j++
            }

            // Columnas: cada evento va a la primera columna que ya haya quedado libre
            val finPorColumna = ArrayList<Long>()
            val columnaDe = HashMap<Event, Int>()
            for (evento in grupo) {
                var columna = -1
                for (c in finPorColumna.indices) {
                    if (finPorColumna[c] <= evento.startTS) {
                        columna = c
                        break
                    }
                }
                if (columna == -1) {
                    finPorColumna.add(evento.endTS)
                    columna = finPorColumna.size - 1
                } else {
                    finPorColumna[columna] = evento.endTS
                }
                columnaDe[evento] = columna
            }
            val total = finPorColumna.size.coerceAtLeast(1)
            for (evento in grupo) {
                resultado.add(Triple(evento, columnaDe[evento] ?: 0, total))
            }
            i = j
        }
        return resultado
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            for ((zona, evento) in zonas) {
                if (zona.contains(event.x, event.y)) {
                    alTocarEvento?.invoke(evento)
                    return true
                }
            }
            // Tocar un hueco vacio abre un evento nuevo a esa hora
            val minutos = ((((event.y - margenSuperior) / filaHora) * 60).toInt() + 60)
            if (event.x > margenIzquierdo && minutos in 0..(24 * 60 - 15)) {
                val redondeado = (minutos / 15) * 15
                alTocarHueco?.invoke(redondeado)
                return true
            }
        }
        return true
    }
}
