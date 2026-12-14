package org.fossify.calendar.views

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.SparseIntArray
import android.view.View
import org.fossify.calendar.R
import org.fossify.calendar.extensions.*
import org.fossify.calendar.helpers.COLUMN_COUNT
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.ROW_COUNT
import org.fossify.calendar.models.DayMonthly
import org.fossify.calendar.models.Event
import org.fossify.calendar.models.MonthViewEvent
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.FontHelper
import org.fossify.commons.helpers.HIGHER_ALPHA
import org.fossify.commons.helpers.LOWER_ALPHA
import org.fossify.commons.helpers.MEDIUM_ALPHA
import org.joda.time.DateTime
import org.joda.time.Days
import kotlin.math.max
import kotlin.math.min

// used in the Monthly view fragment, 1 view per screen
class MonthView(context: Context, attrs: AttributeSet, defStyle: Int) : View(context, attrs, defStyle) {
    companion object {
        private const val BG_CORNER_RADIUS = 8f
        private const val EVENT_DOT_COLUMN_COUNT = 3
        private const val EVENT_DOT_ROW_COUNT = 1
    }

    private var textPaint: Paint
    private var eventTitlePaint: TextPaint
    private var gridPaint: Paint
    private var circleStrokePaint: Paint
    private var plusTextPaint: Paint
    private var eventDotPaint: Paint
    private var config = context.config
    private var dayWidth = 0f
    private var dayHeight = 0f
    private var primaryColor = 0
    private var textColor = 0
    private var weekendsTextColor = 0
    private var weekDaysLetterHeight = 0
    private var eventTitleHeight = 0
    private var currDayOfWeek = 0
    private var smallPadding = 0
    private var maxEventsPerDay = 0
    private var horizontalOffset = 0
    private var showWeekNumbers = false
    private var dimPastEvents = true
    private var dimCompletedTasks = true
    private var highlightWeekends = false
    private var isPrintVersion = false
    private var isMonthDayView = false
    private var allEvents = ArrayList<MonthViewEvent>()
    private var bgRectF = RectF()
    private var dayTextRect = Rect()
    private var dayLetters = ArrayList<String>()
    private var days = ArrayList<DayMonthly>()
    private var dayVerticalOffsets = SparseIntArray()
    private var selectedDayCoords = Point(-1, -1)

    constructor(context: Context, attrs: AttributeSet) : this(context, attrs, 0)

    init {
        primaryColor = context.getProperPrimaryColor()
        textColor = context.getProperTextColor()
        weekendsTextColor = config.highlightWeekendsColor
        showWeekNumbers = config.showWeekNumbers
        dimPastEvents = config.dimPastEvents
        dimCompletedTasks = config.dimCompletedTasks
        highlightWeekends = config.highlightWeekends

        smallPadding = resources.displayMetrics.density.toInt()
        val normalTextSize = resources.getDimensionPixelSize(org.fossify.commons.R.dimen.normal_text_size)
        weekDaysLetterHeight = normalTextSize * 2

        textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = normalTextSize.toFloat()
            textAlign = Paint.Align.CENTER
            // Numeros firmes como en la app que el usuario usa hoy: 17 sp y peso 600.
            textSize = resources.getDimensionPixelSize(R.dimen.mes_numero_texto).toFloat()
            typeface = android.graphics.Typeface.create("sans-serif-semibold", android.graphics.Typeface.NORMAL)
            fontFeatureSettings = "tnum"
        }

        eventDotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        plusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            alpha = 175
            textSize = normalTextSize.toFloat()
            textAlign = Paint.Align.CENTER
            typeface = FontHelper.getTypeface(context)
        }

        gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resources.getColor(R.color.linea_rejilla)
            strokeWidth = resources.getDimension(R.dimen.linea_rejilla_alto)
        }

        circleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.getDimension(R.dimen.circle_stroke_width)
            color = primaryColor
        }

        val smallerTextSize = resources.getDimensionPixelSize(org.fossify.commons.R.dimen.smaller_text_size)
        eventTitleHeight = smallerTextSize
        eventTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = smallerTextSize.toFloat()
            textAlign = Paint.Align.LEFT
            typeface = FontHelper.getTypeface(context)
        }

        initWeekDayLetters()
        setupCurrentDayOfWeekIndex()
    }

    fun updateDays(newDays: ArrayList<DayMonthly>, isMonthDayView: Boolean) {
        this.isMonthDayView = isMonthDayView
        days = newDays
        showWeekNumbers = config.showWeekNumbers
        horizontalOffset = context.getWeekNumberWidth()
        initWeekDayLetters()
        setupCurrentDayOfWeekIndex()
        groupAllEvents()
        invalidate()
    }

    private fun groupAllEvents() {
        days.forEach { day ->
            val dayIndexOnMonthView = day.indexOnMonthView

            day.dayEvents.forEach { event ->
                // make sure we properly handle events lasting multiple days and repeating ones
                val validDayEvent = isDayValid(event, day.code)
                val lastEvent = allEvents.lastOrNull { it.id == event.id }
                val notYetAddedOrIsRepeatingEvent = lastEvent == null || lastEvent.endTS <= event.startTS

                // handle overlapping repeating events e.g. an event that lasts 3 days, but repeats every 2 days has a one day overlap
                val canOverlap = event.endTS - event.startTS > event.repeatInterval
                val shouldAddEvent = notYetAddedOrIsRepeatingEvent || canOverlap && (lastEvent.startTS < event.startTS)

                if (shouldAddEvent && !validDayEvent) {
                    val daysCnt = getEventLastingDaysCount(event)

                    val monthViewEvent = MonthViewEvent(
                        id = event.id!!,
                        title = event.title,
                        startTS = event.startTS,
                        endTS = event.endTS,
                        color = event.color,
                        startDayIndex = dayIndexOnMonthView,
                        daysCnt = daysCnt,
                        originalStartDayIndex = dayIndexOnMonthView,
                        isAllDay = event.getIsAllDay(),
                        isPastEvent = event.isPastEvent,
                        isTask = event.isTask(),
                        isTaskCompleted = event.isTaskCompleted(),
                        isAttendeeInviteDeclined = event.isAttendeeInviteDeclined(),
                        isEventCanceled = event.isEventCanceled()
                    )
                    allEvents.add(monthViewEvent)
                }
            }
        }

        allEvents = allEvents.asSequence().sortedWith(
            compareBy({ -it.daysCnt }, { !it.isAllDay }, { it.startTS }, { it.endTS }, { it.startDayIndex }, { it.title })
        ).toMutableList() as ArrayList<MonthViewEvent>
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        dayVerticalOffsets.clear()
        measureDaySize(canvas)

        if (true) {
            drawGrid(canvas)
        }

        addWeekDayLetters(canvas)
        if (showWeekNumbers && days.isNotEmpty()) {
            addWeekNumbers(canvas)
        }

        val ultimoDelMes = days.indexOfLast { it.isThisMonth }
        val filas = ROW_COUNT
        var curId = 0
        for (y in 0 until filas) {
            for (x in 0 until COLUMN_COUNT) {
                val day = days.getOrNull(curId) ?: diaSintetico(curId)
                if (day != null) {
                    val dayNumber = day.value.toString()
                    val textPaint = getTextPaint(day)
                    textPaint.getTextBounds(dayNumber, 0, dayNumber.length, dayTextRect)
                    dayVerticalOffsets.put(day.indexOnMonthView, dayVerticalOffsets[day.indexOnMonthView] + weekDaysLetterHeight)
                    val verticalOffset = dayVerticalOffsets[day.indexOnMonthView]
                    val xPos = x * dayWidth + horizontalOffset
                    val yPos = y * dayHeight + verticalOffset
                    val textY = yPos + textPaint.textSize
                    val xPosCenter = xPos + dayWidth / 2

                    val isDaySelected = selectedDayCoords.x != -1 && x == selectedDayCoords.x && y == selectedDayCoords.y
                    if (isDaySelected) {
                        canvas.drawCircle(
                            xPosCenter,
                            textY - dayTextRect.height() / 2,
                            textPaint.textSize * 0.8f,
                            circleStrokePaint
                        )
                        if (day.isToday) {
                            textPaint.color = textColor
                        }
                    } else if (day.isToday && !isPrintVersion) {
                        // Cuadrado redondeado con borde y sin relleno, como en Proton.
                        val lado = textPaint.textSize * 2.15f
                        val centroY = textY - dayTextRect.height() / 2
                        circleStrokePaint.color = primaryColor
                        // El numero tiene que verse dentro del cuadro.
                        textPaint.color = primaryColor
                        canvas.drawRoundRect(
                            xPosCenter - lado / 2,
                            centroY - lado / 2,
                            xPosCenter + lado / 2,
                            centroY + lado / 2,
                            lado * 0.28f,
                            lado * 0.28f,
                            circleStrokePaint
                        )
                    }

                    // Etiquetas de evento dentro de la celda, con su color, como en Proton.
                    if (day.isThisMonth && !isPrintVersion && day.dayEvents.isNotEmpty()) {
                        val densidad = resources.displayMetrics.density
                        // Proton: chip de 16dp de alto y radio de 4dp (values/dimens.xml:121-122),
                        // 1dp de margen arriba y 1/2dp a los lados (:123-125).
                        val chipAlto = min(resources.getDimension(R.dimen.mes_chip_alto), dayHeight * 0.18f)
                        val chipRadio = resources.getDimension(R.dimen.mes_chip_radio)
                        val chipGap = resources.getDimension(R.dimen.mes_chip_margen_v)
                        val chipIzq = xPos + resources.getDimension(R.dimen.mes_chip_margen_izq)
                        val chipDer = min(
                            xPos + dayWidth - resources.getDimension(R.dimen.mes_chip_margen_der),
                            width - 3 * densidad
                        )
                        // Solo los que caben de verdad en la fila: si no, se salian a la de abajo.
                        val altoDisponible = dayHeight - (textY - yPos) - 6 * densidad
                        val caben = (altoDisponible / (chipAlto + chipGap)).toInt().coerceAtLeast(1)
                        val ordenados = day.dayEvents.sortedWith(compareBy({ it.startTS }, { it.endTS }, { it.title }))
                        // Si no caben las tres etiquetas, van dos y el "+N", como en Apple.
                        val visibles = if (ordenados.size <= caben) {
                            ordenados.take(3)
                        } else {
                            ordenados.take((caben - 1).coerceAtLeast(1))
                        }
                        var yChip = textY + textPaint.textSize * 0.85f
                        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                        val textoChip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            textSize = resources.getDimension(R.dimen.mes_chip_texto)
                            typeface = android.graphics.Typeface.DEFAULT
                        }
                        for (evento in visibles) {
                            chipPaint.color = (evento.color and 0x00FFFFFF) or 0x33000000
                            canvas.drawRoundRect(
                                chipIzq, yChip, chipDer, yChip + chipAlto,
                                chipRadio, chipRadio, chipPaint
                            )
                            textoChip.color = evento.color
                            canvas.save()
                            canvas.clipRect(chipIzq + 3 * densidad, yChip, chipDer - 3 * densidad, yChip + chipAlto)
                            // El chip del mes lleva el nombre, no los emojis: con los emojis dentro
                            // solo cabian tres letras. Y si aun no cabe, puntos suspensivos.
                            val anchoChip = chipDer - chipIzq - 7 * densidad
                            val recortado = TextUtils.ellipsize(
                                sinEmojis(evento.title),
                                TextPaint(textoChip),
                                anchoChip,
                                TextUtils.TruncateAt.END
                            ).toString()
                            canvas.drawText(recortado, chipIzq + 4 * densidad, yChip + chipAlto * 0.78f, textoChip)
                            canvas.restore()
                            yChip += chipAlto + chipGap
                        }
                        if (visibles.size < ordenados.size) {
                            textoChip.color = primaryColor
                            canvas.drawText("+${ordenados.size - visibles.size}", chipIzq + 4 * densidad, yChip + chipAlto * 0.78f, textoChip)
                        }
                    }

                    val esDelMesSiguiente = !day.isThisMonth && curId > ultimoDelMes
                    if (day.isThisMonth || esDelMesSiguiente) {
                        canvas.drawText(dayNumber, xPosCenter, textY, textPaint)
                    }
                    // Etiqueta del mes que empieza, encima de la fila nueva y sobre la linea.
                    if (esDelMesSiguiente && curId == ultimoDelMes + 1) {
                        val fecha = org.fossify.calendar.helpers.Formatter.getDateTimeFromCode(day.code)
                        val nombreMes = fecha.monthOfYear()
                            .getAsShortText(java.util.Locale.getDefault())
                            .replaceFirstChar { it.uppercase() }
                        val pincelMes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = textColor
                            textSize = textPaint.textSize * 0.95f
                            textAlign = Paint.Align.CENTER
                            typeface = textPaint.typeface
                        }
                        // Centrada encima de la fila donde cambia el mes, como en la referencia.
                        canvas.drawText(nombreMes, xPosCenter, yPos - 6 * resources.displayMetrics.density, pincelMes)
                    }
                    // Primer dia de otro mes: etiqueta pequena con el mes en minusculas.
                    if (false) {
                        val mes = org.joda.time.DateTime(
                            day.code.substring(0, 4).toInt(),
                            day.code.substring(4, 6).toInt(),
                            1, 0, 0
                        ).monthOfYear().getAsShortText(java.util.Locale.getDefault()).lowercase()
                        val pincelMes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = textColor.adjustAlpha(0.42f)
                            textSize = textPaint.textSize * 0.95f
                            typeface = android.graphics.Typeface.DEFAULT
                        }
                        canvas.drawText(mes, xPosCenter + textPaint.measureText(dayNumber) / 2 + 3 * resources.displayMetrics.density, textY, pincelMes)
                    }
                    dayVerticalOffsets.put(day.indexOnMonthView, (verticalOffset + textPaint.textSize * 2).toInt())
                }
                curId++
            }
        }

        // Las barras largas del mes se sustituyen por etiquetas dentro de la celda.
    }

    /** Fuera los emojis del texto del chip: ocupan el ancho y dejan el nombre en tres letras. */
    private fun sinEmojis(texto: String): String =
        texto.replace(Regex("""[\p{So}\p{Sk}\p{Cn}\uFE0F\u200D\u20E3]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun drawGrid(canvas: Canvas) {
        // Sin verticales: Apple no las tiene en el mes, solo la rayita entre semana y semana.

        // horizontal lines
        canvas.drawLine(0f, 0f, canvas.width.toFloat(), 0f, gridPaint)
        for (i in 0 until ROW_COUNT) {
            canvas.drawLine(0f, i * dayHeight + weekDaysLetterHeight, canvas.width.toFloat(), i * dayHeight + weekDaysLetterHeight, gridPaint)
        }
        // Sin linea al final del ultimo dia: en la referencia no hay raya de cierre.
    }

    private fun addWeekDayLetters(canvas: Canvas) {
        for (i in 0 until COLUMN_COUNT) {
            val xPos = horizontalOffset + (i + 1) * dayWidth - dayWidth / 2
            // Letra chiquita y gris claro; el dia de hoy se queda en el acento.
            val weekDayLetterPaint = if (i == currDayOfWeek && !isPrintVersion) {
                getColoredPaint(primaryColor)
            } else {
                Paint(textPaint).apply {
                    color = textColor.adjustAlpha(0.62f)
                    textSize = textPaint.textSize * 0.8f
                }
            }
            canvas.drawText(dayLetters[i], xPos, weekDaysLetterHeight * 0.7f, weekDayLetterPaint)
        }
    }

    private fun addWeekNumbers(canvas: Canvas) {
        val weekNumberPaint = Paint(textPaint)

        for (i in 0 until minOf(filasDelMes, days.size / 7)) {
            val weekDays = days.subList(i * 7, i * 7 + 7)
            weekNumberPaint.color = if (weekDays.any { it.isToday && !isPrintVersion }) primaryColor else textColor

            // fourth day of the week determines the week of the year number
            val weekOfYear = days.getOrNull(i * 7 + 3)?.weekOfYear ?: 1
            val id = "$weekOfYear:"
            val horizontalMarginFactor = 0.5f
            val xPos = horizontalOffset * horizontalMarginFactor
            val yPos = i * dayHeight + weekDaysLetterHeight
            canvas.drawText(id, xPos, yPos + textPaint.textSize, weekNumberPaint)
        }
    }

    // Cuando la lista del mes se acaba, se siguen dibujando las semanas del mes siguiente
    // para que la pantalla no quede vacia por abajo, como en la referencia.
    private fun diaSintetico(indice: Int): DayMonthly? {
        val ultimo = days.lastOrNull() ?: return null
        val fecha = org.fossify.calendar.helpers.Formatter.getDateTimeFromCode(ultimo.code)
        val dia = fecha.plusDays(indice - (days.size - 1))
        // Solo se asoma el mes siguiente; nada de seguir hacia el otro.
        val mesDelMes = days.firstOrNull { it.isThisMonth }?.code?.substring(4, 6)?.toInt() ?: 1
        val mesSiguiente = if (mesDelMes == 12) 1 else mesDelMes + 1
        if (dia.monthOfYear != mesSiguiente) return null
        val codigo = org.fossify.calendar.helpers.Formatter.getDayCodeFromDateTime(dia)
        return DayMonthly(
            value = dia.dayOfMonth,
            isThisMonth = false,
            isToday = codigo == org.fossify.calendar.helpers.Formatter.getTodayCode(),
            code = codigo,
            weekOfYear = dia.weekOfWeekyear,
            dayEvents = arrayListOf(),
            indexOnMonthView = -1 - indice,
            isWeekend = dia.dayOfWeek >= 6
        )
    }

    private val filasDelMes: Int
        get() = if (days.isEmpty()) 0 else (days.size + COLUMN_COUNT - 1) / COLUMN_COUNT

    private fun measureDaySize(canvas: Canvas) {
        dayWidth = (canvas.width - horizontalOffset) / 7f
        // Seis filas siempre, repartidas en el alto de la pantalla: sin desplazamiento
        // y sin franja vacia. Es la rejilla fija de la app del usuario.
        dayHeight = (canvas.height - weekDaysLetterHeight) / ROW_COUNT.toFloat()
        val availableHeightForEvents = dayHeight.toInt() - weekDaysLetterHeight
        maxEventsPerDay = availableHeightForEvents / eventTitleHeight
    }

    private fun drawEvent(event: MonthViewEvent, canvas: Canvas) {
        var verticalOffset = 0
        for (i in 0 until min(event.daysCnt, 7 - event.startDayIndex % 7)) {
            verticalOffset = max(verticalOffset, dayVerticalOffsets[event.startDayIndex + i])
        }
        val xPos = event.startDayIndex % 7 * dayWidth + horizontalOffset
        val yPos = (event.startDayIndex / 7) * dayHeight
        val xPosCenter = xPos + dayWidth / 2

        if (verticalOffset - eventTitleHeight * 2 > dayHeight) {
            val paint = getTextPaint(days[event.startDayIndex])
            paint.color = textColor
            canvas.drawText("...", xPosCenter, yPos + verticalOffset - eventTitleHeight / 2, paint)
            return
        }

        // event background rectangle
        val backgroundY = yPos + verticalOffset
        val bgLeft = xPos + smallPadding
        val bgTop = backgroundY + smallPadding - eventTitleHeight
        var bgRight = xPos - smallPadding + dayWidth * event.daysCnt
        val bgBottom = backgroundY + smallPadding * 2
        if (bgRight > canvas.width.toFloat()) {
            bgRight = canvas.width.toFloat() - smallPadding
            val newStartDayIndex = (event.startDayIndex / 7 + 1) * 7
            if (newStartDayIndex < 42) {
                val newEvent = event.copy(startDayIndex = newStartDayIndex, daysCnt = event.daysCnt - (newStartDayIndex - event.startDayIndex))
                drawEvent(newEvent, canvas)
            }
        }

        bgRectF.set(bgLeft, bgTop, bgRight, bgBottom)
        canvas.drawRoundRect(bgRectF, BG_CORNER_RADIUS, BG_CORNER_RADIUS, getEventBackgroundColor(event))

        val specificEventTitlePaint = getEventTitlePaint(event)
        var taskIconWidth = 0
        if (event.isTask) {
            val taskIcon = resources.getColoredDrawableWithColor(R.drawable.ic_task_vector, specificEventTitlePaint.color).mutate()
            val taskIconY = yPos.toInt() + verticalOffset - eventTitleHeight + smallPadding * 2
            taskIcon.setBounds(xPos.toInt() + smallPadding * 2, taskIconY, xPos.toInt() + eventTitleHeight + smallPadding * 2, taskIconY + eventTitleHeight)
            taskIcon.draw(canvas)
            taskIconWidth += eventTitleHeight + smallPadding
        }

        drawEventTitle(event, canvas, xPos + taskIconWidth, yPos + verticalOffset, bgRight - bgLeft - smallPadding - taskIconWidth, specificEventTitlePaint)

        for (i in 0 until min(event.daysCnt, 7 - event.startDayIndex % 7)) {
            dayVerticalOffsets.put(event.startDayIndex + i, verticalOffset + eventTitleHeight + smallPadding * 2)
        }
    }

    private fun drawEventTitle(event: MonthViewEvent, canvas: Canvas, x: Float, y: Float, availableWidth: Float, paint: Paint) {
        val ellipsized = TextUtils.ellipsize(event.title, eventTitlePaint, availableWidth - smallPadding, TextUtils.TruncateAt.END)
        canvas.drawText(event.title, 0, ellipsized.length, x + smallPadding * 2, y, paint)
    }

    private fun getTextPaint(startDay: DayMonthly): Paint {
        var paintColor = when {
            !isPrintVersion && startDay.isToday -> primaryColor.getContrastColor()
            // Sabado y domingo en gris claro, como en Apple.
            startDay.isWeekend -> textColor.adjustAlpha(0.45f)
            else -> textColor
        }

        // Los dias del mes siguiente se ven igual que los del mes; solo se apagan
        // los del mes anterior, que son los que quedan a la izquierda arriba.

        return getColoredPaint(paintColor)
    }

    private fun getColoredPaint(color: Int): Paint {
        val curPaint = Paint(textPaint)
        curPaint.color = color
        return curPaint
    }

    private fun getEventBackgroundColor(event: MonthViewEvent): Paint {
        var paintColor = event.color

        val adjustAlpha = when {
            event.isTask -> dimCompletedTasks && event.isTaskCompleted
            else -> dimPastEvents && event.isPastEvent && !isPrintVersion
        }

        if (adjustAlpha) {
            paintColor = paintColor.adjustAlpha(MEDIUM_ALPHA)
        }

        return getColoredPaint(paintColor)
    }

    private fun getEventTitlePaint(event: MonthViewEvent): Paint {
        var paintColor = event.color.getContrastColor()
        val adjustAlpha = when {
            event.isTask -> dimCompletedTasks && event.isTaskCompleted
            else -> dimPastEvents && event.isPastEvent && !isPrintVersion
        }

        if (adjustAlpha) {
            paintColor = paintColor.adjustAlpha(HIGHER_ALPHA)
        }

        val curPaint = Paint(eventTitlePaint)
        curPaint.color = paintColor
        curPaint.isStrikeThruText = event.shouldStrikeThrough()
        return curPaint
    }

    private fun getCirclePaint(day: DayMonthly): Paint {
        val curPaint = Paint(textPaint)
        var paintColor = primaryColor
        if (!day.isThisMonth) {
            paintColor = paintColor.adjustAlpha(MEDIUM_ALPHA)
        }
        curPaint.color = paintColor
        return curPaint
    }

    private fun initWeekDayLetters() {
        dayLetters = context.withFirstDayOfWeekToFront(
            context.resources.getStringArray(org.fossify.calendar.R.array.dias_cortos).toList()
        )
    }

    private fun setupCurrentDayOfWeekIndex() {
        if (days.firstOrNull { it.isToday && it.isThisMonth } == null) {
            currDayOfWeek = -1
            return
        }

        currDayOfWeek = context.getProperDayIndexInWeek(DateTime())
    }

    // take into account cases when an event starts on the previous screen, subtract those days
    private fun getEventLastingDaysCount(event: Event): Int {
        val startDateTime = Formatter.getDateTimeFromTS(event.startTS)
        val endDateTime = Formatter.getDateTimeFromTS(event.endTS)
        val code = days.first().code
        val screenStartDateTime = Formatter.getDateTimeFromCode(code).toLocalDate()
        var eventStartDateTime = Formatter.getDateTimeFromTS(startDateTime.seconds()).toLocalDate()
        val eventEndDateTime = Formatter.getDateTimeFromTS(endDateTime.seconds()).toLocalDate()
        val diff = Days.daysBetween(screenStartDateTime, eventStartDateTime).days
        if (diff < 0) {
            eventStartDateTime = screenStartDateTime
        }

        val isMidnight = Formatter.getDateTimeFromTS(endDateTime.seconds()) == Formatter.getDateTimeFromTS(endDateTime.seconds()).withTimeAtStartOfDay()
        val numDays = Days.daysBetween(eventStartDateTime, eventEndDateTime).days
        val daysCnt = if (numDays == 1 && isMidnight) 0 else numDays
        return daysCnt + 1
    }

    private fun isDayValid(event: Event, code: String): Boolean {
        val date = Formatter.getDateTimeFromCode(code)
        return event.startTS != event.endTS && Formatter.getDateTimeFromTS(event.endTS) == Formatter.getDateTimeFromTS(date.seconds()).withTimeAtStartOfDay()
    }

    fun togglePrintMode() {
        isPrintVersion = !isPrintVersion
        textColor = if (isPrintVersion) {
            resources.getColor(org.fossify.commons.R.color.theme_light_text_color, null)
        } else {
            context.getProperTextColor()
        }

        textPaint.color = textColor
        gridPaint.color = textColor.adjustAlpha(LOWER_ALPHA)
        invalidate()
        initWeekDayLetters()
    }

    fun updateCurrentlySelectedDay(x: Int, y: Int) {
        selectedDayCoords = Point(x, y)
        invalidate()
    }
}
