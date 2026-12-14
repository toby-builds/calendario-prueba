package org.fossify.calendar.fragments

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.util.Range
import android.view.DragEvent
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.collection.LongSparseArray
import androidx.fragment.app.Fragment
import org.fossify.calendar.R
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.activities.SimpleActivity
import org.fossify.calendar.databinding.AllDayEventsHolderLineBinding
import org.fossify.calendar.databinding.FragmentWeekBinding
import org.fossify.calendar.databinding.TopNavigationBinding
import org.fossify.calendar.databinding.WeekAllDayEventMarkerBinding
import org.fossify.calendar.databinding.WeekEventMarkerBinding
import org.fossify.calendar.databinding.WeekGridItemBinding
import org.fossify.calendar.databinding.WeekNowMarkerBinding
import org.fossify.calendar.databinding.WeeklyViewDayColumnBinding
import org.fossify.calendar.extensions.paletaDia
import org.fossify.calendar.databinding.WeeklyViewDayLetterBinding
import org.fossify.calendar.dialogs.EditRepeatingEventDialog
import org.fossify.calendar.extensions.checkViewStrikeThrough
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.extensions.getWeeklyViewItemHeight
import org.fossify.calendar.extensions.intersects
import org.fossify.calendar.extensions.seconds
import org.fossify.calendar.extensions.shouldStrikeThrough
import org.fossify.calendar.helpers.Config
import org.fossify.calendar.helpers.EDIT_ALL_OCCURRENCES
import org.fossify.calendar.helpers.EDIT_FUTURE_OCCURRENCES
import org.fossify.calendar.helpers.EDIT_SELECTED_OCCURRENCE
import org.fossify.calendar.helpers.EVENT_ID
import org.fossify.calendar.helpers.EVENT_OCCURRENCE_TS
import org.fossify.calendar.helpers.DIAS_FORZADOS
import org.fossify.calendar.helpers.FLAG_ALL_DAY
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.IS_TASK_COMPLETED
import org.fossify.calendar.helpers.NEW_EVENT_SET_HOUR_DURATION
import org.fossify.calendar.helpers.NEW_EVENT_START_TS
import org.fossify.calendar.helpers.TYPE_EVENT
import org.fossify.calendar.helpers.TYPE_TASK
import org.fossify.calendar.helpers.WEEK_START_TIMESTAMP
import org.fossify.calendar.helpers.WeeklyCalendarImpl
import org.fossify.calendar.helpers.getActivityToOpen
import org.fossify.calendar.helpers.isWeekend
import org.fossify.calendar.interfaces.WeekFragmentListener
import org.fossify.calendar.interfaces.WeeklyCalendar
import org.fossify.calendar.models.Event
import org.fossify.calendar.models.EventWeeklyView
import org.fossify.calendar.views.CurrentTimeIndicatorView
import org.fossify.calendar.views.MyScrollView
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.isRTLLayout
import org.fossify.commons.extensions.onGlobalLayout
import org.fossify.commons.extensions.realScreenSize
import org.fossify.commons.extensions.removeBit
import org.fossify.commons.extensions.toInt
import org.fossify.commons.extensions.usableScreenSize
import org.fossify.commons.helpers.HIGHER_ALPHA
import org.fossify.commons.helpers.LOWER_ALPHA
import org.fossify.commons.helpers.MEDIUM_ALPHA
import org.fossify.commons.helpers.WEEK_SECONDS
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isNougatPlus
import org.fossify.commons.models.RadioItem
import org.joda.time.DateTime
import org.joda.time.Days
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class WeekFragment : Fragment(), WeeklyCalendar {
    private val WEEKLY_EVENT_ID_LABEL = "event_id_label"
    private val PLUS_FADEOUT_DELAY = 5000L
    private val MIN_SCALE_FACTOR = 0.3f
    private val MAX_SCALE_FACTOR = 5f
    private val MIN_SCALE_DIFFERENCE = 0.02f
    private val SCALE_RANGE = MAX_SCALE_FACTOR - MIN_SCALE_FACTOR

    var listener: WeekFragmentListener? = null
    private var weekTimestamp = 0L
    private var weekDateTime = DateTime()
    private var rowHeight = 0f
    private var todayColumnIndex = -1
    private var primaryColor = 0
    private var lastHash = 0
    private var prevScaleSpanY = 0f
    private var scaleCenterPercent = 0f
    private var defaultRowHeight = 0f
    private var screenHeight = 0
    private var rowHeightsAtScale = 0f
    private var prevScaleFactor = 0f
    private var gestureScaleFactor = 0f
    private var mWasDestroyed = false
    private var isFragmentVisible = false
    private var wasFragmentInit = false
    private var wasExtraHeightAdded = false
    private var dimPastEvents = true
    private var dimCompletedTasks = true
    private var highlightWeekends = false
    private var wasScaled = false
    private var isPrintVersion = false
    private var selectedGrid: View? = null
    private var currentTimeView: CurrentTimeIndicatorView? = null
    private var fadeOutHandler = Handler()
    private var allDayHolders = ArrayList<RelativeLayout>()
    private var allDayRows = ArrayList<HashSet<Int>>()
    private var allDayEventToRow = LinkedHashMap<Event, Int>()
    private var currEvents = ArrayList<Event>()
    // La rejilla se coloca en su hora una sola vez por fragmento, para no saltar cuando se recargan eventos.
    private var posicionadoEnHora = false
    private var dayColumns = ArrayList<RelativeLayout>()
    private var calendarColors = LongSparseArray<Int>()
    private var eventTimeRanges = LinkedHashMap<String, LinkedHashMap<Long, EventWeeklyView>>()
    private var currentlyDraggedView: View? = null

    private lateinit var binding: FragmentWeekBinding
    private lateinit var scrollView: MyScrollView
    private lateinit var res: Resources
    private lateinit var config: Config
    private lateinit var scaleDetector: ScaleGestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        res = requireContext().resources
        config = requireContext().config
        rowHeight = requireContext().getWeeklyViewItemHeight()
        defaultRowHeight = res.getDimension(R.dimen.weekly_view_row_height)
        weekTimestamp = requireArguments().getLong(WEEK_START_TIMESTAMP)
        weekDateTime = Formatter.getDateTimeFromTS(weekTimestamp)
        dimPastEvents = config.dimPastEvents
        dimCompletedTasks = config.dimCompletedTasks
        highlightWeekends = config.highlightWeekends
        primaryColor = requireContext().getProperPrimaryColor()
        allDayRows.add(HashSet())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val fullHeight = requireContext().getWeeklyViewItemHeight().toInt() * 24
        binding = FragmentWeekBinding.inflate(inflater, container, false).apply {
            scrollView = weekEventsScrollview
            weekHorizontalGridHolder.layoutParams.height = fullHeight
            weekEventsColumnsHolder.layoutParams.height = fullHeight

            scaleDetector = getViewScaleDetector()
            scrollView.setOnTouchListener { _, motionEvent ->
                handleScaleTouch(motionEvent)
            }
        }

        // Cabecera propia de la semana: la misma fila que en dia, con hamburguesa.
        val nav = TopNavigationBinding.bind(binding.root)
        val paleta = requireContext().paletaDia()
        // Un solo fondo en toda la semana, el mismo del mes: fuera el crema y el corte vertical.
        binding.root.background = ColorDrawable(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.fondo_calco))
        nav.cabMenu.imageTintList = android.content.res.ColorStateList.valueOf(paleta.texto)
        nav.cabMenu.setOnClickListener { (activity as? MainActivity)?.abrirCajon() }
        nav.topLeftArrow.beGone()
        nav.topRightArrow.beGone()
        nav.topValue.apply {
            val mes = weekDateTime.monthOfYear()
                .getAsText(java.util.Locale.getDefault())
                .replaceFirstChar { it.uppercase() }
            text = mes
            // El mes va en el acento de la app (vino), no en la tinta: pedido de Toby.
            setTextColor(primaryColor)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            setPadding(
                (44 * resources.displayMetrics.density).toInt(),
                (5 * resources.displayMetrics.density).toInt(),
                paddingRight,
                (5 * resources.displayMetrics.density).toInt()
            )
            val flecha = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_flecha_abajo)?.mutate()
            flecha?.setTint(primaryColor)
            setCompoundDrawablesWithIntrinsicBounds(null, null, flecha, null)
            compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
            (layoutParams as? android.widget.RelativeLayout.LayoutParams)?.let {
                it.width = android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT
                it.marginEnd = (56 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener { (activity as? MainActivity)?.showGoToDateDialog() }
        }

        // El recuadro del dia de hoy, igual que en Mes: tocar y volver a hoy.
        binding.cabCajaDia.text = Formatter.getDateTimeFromCode(Formatter.getTodayCode()).dayOfMonth.toString()
        binding.cabCajaDia.setTextColor(primaryColor)
        binding.cabCajaDia.background = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.caja_dia_fondo)?.mutate()?.apply {
            (this as? android.graphics.drawable.GradientDrawable)?.setStroke((1.5f * resources.displayMetrics.density).toInt(), primaryColor)
        }
        binding.cabCajaDia.setOnClickListener { (activity as? MainActivity)?.irAHoy() }

        // El "+" de evento nuevo: mismo tamaño y mismo destino que el de la vista de Mes.
        binding.cabMas.setTextColor(primaryColor)
        binding.cabMas.setOnClickListener { (activity as? MainActivity)?.openNewEventPublico() }

        addDayColumns()
        scrollView.setOnScrollviewListener(object : MyScrollView.ScrollViewListener {
            override fun onScrollChanged(
                scrollView: MyScrollView,
                x: Int,
                y: Int,
                oldx: Int,
                oldy: Int
            ) {
                checkScrollLimits(y)
            }
        })

        scrollView.onGlobalLayout {
            if (fullHeight < scrollView.height) {
                scrollView.layoutParams.height =
                    fullHeight - res.getDimension(org.fossify.commons.R.dimen.one_dp).toInt()
            }

            // Abre en la hora del primer evento del dia visible; si ese dia no tiene eventos,
            // en la hora actual. Antes abria siempre en la medianoche y se veia la 1 a. m. arriba.
            updateScrollY(max(listener?.getCurrScrollY() ?: 0, alturaInicial()))
        }

        wasFragmentInit = true
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        requireContext().eventsHelper.getCalendars(requireActivity(), false) {
            it.map { calendar ->
                calendarColors.put(calendar.id!!, calendar.color)
            }
        }

        setupDayLabels()
        updateCalendar()

        if (rowHeight != 0f && binding.root.width != 0) {
            addCurrentTimeIndicator()
        }
    }

    override fun onPause() {
        super.onPause()
        wasExtraHeightAdded = true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mWasDestroyed = true
    }

    override fun setMenuVisibility(menuVisible: Boolean) {
        super.setMenuVisibility(menuVisible)
        isFragmentVisible = menuVisible
        if (isFragmentVisible && wasFragmentInit) {
            listener?.updateHoursTopMargin(binding.weekTopHolder.height)
            checkScrollLimits(scrollView.scrollY)

            // fix some glitches like at swiping from a fully scaled out fragment with all-day events to an empty one
            val fullFragmentHeight =
                (listener?.getFullFragmentHeight() ?: 0) - binding.weekTopHolder.height
            if (scrollView.height < fullFragmentHeight) {
                // El alto de la hora de Proton son 60dp y no baja de ahi: el ajuste a la pantalla
                // solo puede agrandar. Antes guardaba 0,41 y dejaba la hora en 24dp.
                val factor = max(1f, fullFragmentHeight / 24f / defaultRowHeight)
                if (Math.abs(config.weeklyViewItemHeightMultiplier - factor) > 0.01f) {
                    config.weeklyViewItemHeightMultiplier = factor
                    updateViewScale()
                    listener?.updateRowHeight(rowHeight.toInt())
                }
            }
        }
    }

    fun updateCalendar() {
        if (context != null) {
            currentlyDraggedView = null
            WeeklyCalendarImpl(this, requireContext()).updateWeeklyCalendar(weekTimestamp)
        }
    }

    // La semana va siempre a siete dias. Antes salia con el numero que tuviera guardado
    // el telefono (13 en el del usuario) y la tira de dias salia repetida.
    private val dias: Int
        get() = 7

    private fun addDayColumns() {
        binding.weekEventsColumnsHolder.removeAllViews()
        (0 until dias).forEach {
            val column = WeeklyViewDayColumnBinding.inflate(
                layoutInflater,
                binding.weekEventsColumnsHolder,
                false
            ).root
            val diaColumna = weekDateTime.plusDays(it)
            column.tag = Formatter.getDayCodeFromDateTime(diaColumna)
            // Sin tinte de fin de semana: el usuario lo vio como otro color. Toda la semana igual.
            binding.weekEventsColumnsHolder.addView(column)
            dayColumns.add(column)
        }
    }

    private fun setupDayLabels() {
        var curDay = weekDateTime
        val todayCode = Formatter.getDayCodeFromDateTime(DateTime())
        val screenWidth = context?.usableScreenSize?.x ?: return
        val dayWidth = screenWidth / dias
        val useLongerDayLabels = dayWidth > res.getDimension(R.dimen.weekly_view_min_day_label)

        binding.weekLettersHolder.removeAllViews()
        for (i in 0 until dias) {
            val dayCode = Formatter.getDayCodeFromDateTime(curDay)
            // Misma cabecera que en el mes: Lu Ma Mi Ju Vi Sá Do.
            val labelIDs = org.fossify.calendar.R.array.dias_cortos

            val dayLetters = res.getStringArray(labelIDs).toMutableList() as ArrayList<String>
            val dayLetter = dayLetters[curDay.dayOfWeek - 1]

            val textColor = when {
                !isPrintVersion && todayCode == dayCode -> primaryColor
                // Sabado y domingo apagados, como en el mes.
                isWeekend(curDay.dayOfWeek) -> requireContext().getProperTextColor().adjustAlpha(0.45f)
                isPrintVersion -> resources.getColor(org.fossify.commons.R.color.theme_light_text_color)
                else -> requireContext().getProperTextColor()
            }

            val label = WeeklyViewDayLetterBinding.inflate(
                layoutInflater,
                binding.weekLettersHolder,
                false
            ).root
            // Proton: la letra del dia a 12sp y el numero a 16sp
            // (fragment_month.xml:111 headerTextSize y :115 dateHeaderTextSize).
            val numeroDia = curDay.dayOfMonth.toString()
            val etiquetaDia = android.text.SpannableString("$dayLetter\n$numeroDia")
            etiquetaDia.setSpan(
                android.text.style.RelativeSizeSpan(16f / 12f),
                dayLetter.length + 1,
                etiquetaDia.length,
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            label.text = etiquetaDia
            label.setTextColor(textColor)
            if (todayCode == dayCode) {
                todayColumnIndex = i
            }
            label.setOnClickListener {
                (activity as MainActivity).openDayFromWeekly(Formatter.getDateTimeFromCode(dayCode))
            }

            binding.weekLettersHolder.addView(label)
            curDay = curDay.plusDays(1)
        }
    }

    private fun checkScrollLimits(y: Int) {
        if (isFragmentVisible) {
            listener?.scrollTo(y)
        }
    }

    private fun initGrid() {
        (0 until dias).mapNotNull { dayColumns.getOrNull(it) }
            .forEachIndexed { index, layout ->
                layout.removeAllViews()
                val gestureDetector = getViewGestureDetector(layout, index)

                layout.setOnTouchListener { _, motionEvent ->
                    handleDayColumnTouch(gestureDetector, motionEvent)
                }

                layout.setOnDragListener { _, dragEvent ->
                    when (dragEvent.action) {
                        DragEvent.ACTION_DRAG_STARTED -> dragEvent.clipDescription.hasMimeType(
                            ClipDescription.MIMETYPE_TEXT_PLAIN
                        )

                        DragEvent.ACTION_DRAG_ENTERED,
                        DragEvent.ACTION_DRAG_EXITED,
                        DragEvent.ACTION_DRAG_LOCATION,
                        DragEvent.ACTION_DRAG_ENDED -> true

                        DragEvent.ACTION_DROP -> {
                            try {
                                val (eventId, originalStartTS, originalEndTS) = dragEvent.clipData.getItemAt(
                                    0
                                ).text.toString().split(";").map { it.toLong() }
                                val startHour = (dragEvent.y / rowHeight).toInt()
                                ensureBackgroundThread {
                                    val event = context?.eventsDB?.getEventOrTaskWithId(eventId)
                                    event?.let {
                                        val currentStartTime =
                                            Formatter.getDateTimeFromTS(event.startTS)
                                        val startTime = weekDateTime.plusDays(index)
                                            .withTime(
                                                startHour,
                                                currentStartTime.minuteOfHour,
                                                currentStartTime.secondOfMinute,
                                                currentStartTime.millisOfSecond
                                            ).seconds()
                                        val currentEventDuration = event.endTS - event.startTS
                                        val endTime = startTime + currentEventDuration
                                        val newEvent = event.copy(
                                            startTS = startTime,
                                            endTS = endTime,
                                            flags = event.flags.removeBit(FLAG_ALL_DAY)
                                        )
                                        if (event.repeatInterval > 0) {
                                            val activity = this.activity as SimpleActivity
                                            activity.runOnUiThread {
                                                EditRepeatingEventDialog(activity) {
                                                    activity.hideKeyboard()
                                                    when (it) {
                                                        null -> {
                                                            revertDraggedEvent()
                                                        }

                                                        EDIT_SELECTED_OCCURRENCE -> {
                                                            context?.eventsHelper?.editSelectedOccurrence(
                                                                newEvent,
                                                                originalStartTS,
                                                                false
                                                            ) {
                                                                updateCalendar()
                                                            }
                                                        }

                                                        EDIT_FUTURE_OCCURRENCES -> {
                                                            context?.eventsHelper?.editFutureOccurrences(
                                                                newEvent,
                                                                originalStartTS,
                                                                false
                                                            ) {
                                                                // we need to refresh all fragments because they can contain future occurrences
                                                                (activity as MainActivity).refreshItems()
                                                            }
                                                        }

                                                        EDIT_ALL_OCCURRENCES -> {
                                                            context?.eventsHelper?.editAllOccurrences(
                                                                newEvent,
                                                                originalStartTS,
                                                                originalEndTS,
                                                                false
                                                            ) {
                                                                (activity as MainActivity).refreshItems()
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            if (event.startTS == newEvent.startTS && event.endTS == newEvent.endTS) {
                                                revertDraggedEvent()
                                            } else {
                                                context?.eventsHelper?.updateEvent(
                                                    newEvent,
                                                    updateAtCalDAV = true,
                                                    showToasts = false
                                                ) {
                                                    updateCalendar()
                                                }
                                            }
                                        }
                                    }
                                }
                                true
                            } catch (ignored: Exception) {
                                false
                            }
                        }

                        else -> false
                    }
                }
            }
    }

    private fun handleDayColumnTouch(
        gestureDetector: GestureDetector,
        motionEvent: MotionEvent
    ): Boolean {
        if (!handleScaleTouch(motionEvent)) {
            gestureDetector.onTouchEvent(motionEvent)
        }
        return true
    }

    private fun revertDraggedEvent() {
        activity?.runOnUiThread {
            currentlyDraggedView?.beVisible()
            currentlyDraggedView = null
        }
    }

    private fun getViewGestureDetector(view: ViewGroup, index: Int): GestureDetector {
        return GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(event: MotionEvent): Boolean {
                selectedGrid?.animation?.cancel()
                selectedGrid?.beGone()

                val hour = (event.y / rowHeight).toInt()
                selectedGrid = WeekGridItemBinding.inflate(layoutInflater).root.apply {
                    view.addView(this)
                    background = ColorDrawable(primaryColor)
                    layoutParams.width = view.width
                    layoutParams.height = rowHeight.toInt()
                    y = hour * rowHeight - hour / 2
                    applyColorFilter(primaryColor.getContrastColor())

                    setOnClickListener {
                        val timestamp =
                            weekDateTime.plusDays(index).withTime(hour, 0, 0, 0).seconds()
                        if (config.allowCreatingTasks) {
                            val items = arrayListOf(
                                RadioItem(TYPE_EVENT, getString(R.string.event)),
                                RadioItem(TYPE_TASK, getString(R.string.task))
                            )

                            RadioGroupDialog(activity!!, items) {
                                launchNewEventIntent(timestamp, it as Int == TYPE_TASK)
                            }
                        } else {
                            launchNewEventIntent(timestamp, false)
                        }
                    }

                    // do not use setStartDelay, it will trigger instantly if the device has disabled animations
                    fadeOutHandler.removeCallbacksAndMessages(null)
                    fadeOutHandler.postDelayed({
                        animate().alpha(0f).withEndAction {
                            beGone()
                        }
                    }, PLUS_FADEOUT_DELAY)
                }
                return super.onSingleTapUp(event)
            }
        })
    }

    private fun launchNewEventIntent(timestamp: Long, isTask: Boolean) {
        Intent(context, getActivityToOpen(isTask)).apply {
            putExtra(NEW_EVENT_START_TS, timestamp)
            putExtra(NEW_EVENT_SET_HOUR_DURATION, true)
            startActivity(this)
        }
    }

    private fun handleScaleTouch(motionEvent: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(motionEvent)
        val action = motionEvent.actionMasked
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && wasScaled) {
            scrollView.isScrollable = true
            wasScaled = false
            return true
        }

        return scaleDetector.isInProgress || wasScaled || motionEvent.pointerCount > 1
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEventScaleTouchListener(view: View) {
        view.setOnTouchListener { _, motionEvent ->
            handleScaleTouch(motionEvent)
        }
    }

    private fun getViewScaleDetector(): ScaleGestureDetector {
        return ScaleGestureDetector(
            requireContext(),
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val percent = (prevScaleSpanY - detector.currentSpanY) / screenHeight
                    prevScaleSpanY = detector.currentSpanY

                    val wantedFactor =
                        gestureScaleFactor - (SCALE_RANGE * percent)
                    var newFactor = max(min(wantedFactor, MAX_SCALE_FACTOR), MIN_SCALE_FACTOR)
                    // Suelo: no se puede alejar mas alla de que el dia entero quepa en pantalla.
                    if (scrollView.height > defaultRowHeight * newFactor * 24) {
                        newFactor = scrollView.height / 24f / defaultRowHeight
                    }
                    // Techo de Proton: su maxHourHeight por defecto son 400 px (ViewStateFactory.kt:241
                    // del codigo de Proton) y el limite se aplica en pixeles, no en factor. Si el suelo
                    // queda por encima del techo, manda el suelo, igual que en Proton (ViewState.kt:443-450).
                    val techoPx = 400f
                    if (defaultRowHeight * newFactor > techoPx) {
                        newFactor = max(techoPx / defaultRowHeight, scrollView.height / 24f / defaultRowHeight)
                    }

                    gestureScaleFactor = newFactor

                    if (Math.abs(newFactor - prevScaleFactor) > MIN_SCALE_DIFFERENCE) {
                        prevScaleFactor = newFactor
                        config.weeklyViewItemHeightMultiplier = newFactor
                        updateViewScale()
                        listener?.updateRowHeight(rowHeight.toInt())

                        val targetY =
                            rowHeightsAtScale * rowHeight - scaleCenterPercent * getVisibleHeight()
                        scrollView.scrollTo(0, targetY.toInt())
                    }
                    return super.onScale(detector)
                }

                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    scaleCenterPercent = detector.focusY / scrollView.height
                    rowHeightsAtScale =
                        (scrollView.scrollY + scaleCenterPercent * getVisibleHeight()) / rowHeight
                    scrollView.isScrollable = false
                    prevScaleSpanY = detector.currentSpanY
                    prevScaleFactor = config.weeklyViewItemHeightMultiplier
                    gestureScaleFactor = prevScaleFactor
                    wasScaled = true
                    screenHeight = context!!.realScreenSize.y
                    return super.onScaleBegin(detector)
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    scrollView.isScrollable = true
                    super.onScaleEnd(detector)
                }
            })
    }

    private fun getVisibleHeight(): Float {
        val fullContentHeight = rowHeight * 24
        val visibleRatio = scrollView.height / fullContentHeight
        return fullContentHeight * visibleRatio
    }

    override fun updateWeeklyCalendar(events: ArrayList<Event>) {
        val newHash = events.hashCode()
        if (newHash == lastHash || mWasDestroyed || context == null) {
            return
        }

        lastHash = newHash

        requireActivity().runOnUiThread {
            if (context != null && activity != null && isAdded) {
                val replaceDescription = config.replaceDescription
                val sorted = events.sortedWith(
                    compareBy<Event> { it.startTS }.thenBy { it.endTS }.thenBy { it.title }
                        .thenBy { if (replaceDescription) it.location else it.description }
                ).toMutableList() as ArrayList<Event>

                currEvents = sorted
                addEvents(sorted)

                // Ya estan los eventos: si la rejilla abrio antes de tenerlos, se coloca ahora
                // en la hora del primer evento. Solo una vez por fragmento.
                if (!posicionadoEnHora && scrollView.height > 0) {
                    posicionadoEnHora = true
                    updateScrollY(alturaInicial())
                }
            }
        }
    }

    private fun updateViewScale() {
        rowHeight = context?.getWeeklyViewItemHeight() ?: return

        val oneDp = res.getDimension(org.fossify.commons.R.dimen.one_dp).toInt()
        val fullHeight = max(rowHeight.toInt() * 24, scrollView.height + oneDp)
        scrollView.layoutParams.height = fullHeight - oneDp
        binding.weekHorizontalGridHolder.layoutParams.height = fullHeight
        binding.weekEventsColumnsHolder.layoutParams.height = fullHeight
        addEvents(currEvents)
    }

    private fun addEvents(events: ArrayList<Event>) {
        initGrid()
        allDayHolders.clear()
        allDayRows.clear()
        eventTimeRanges.clear()
        allDayRows.add(HashSet())
        binding.weekAllDayHolder.removeAllViews()
        addNewLine()
        allDayEventToRow.clear()

        val minuteHeight = rowHeight / 60
        val minimalHeight = res.getDimension(R.dimen.weekly_view_minimal_event_height).toInt()
        val density = res.displayMetrics.density.roundToInt()

        // El mismo evento puede llegar repetido en la lista; se dibuja una sola vez.
        val eventosUnicos = events.distinctBy { "${it.title}|${it.startTS}|${it.endTS}|${it.calendarId}|${it.color}" }

        for (event in eventosUnicos) {
            val startDateTime = Formatter.getDateTimeFromTS(event.startTS)
            val startDayCode = Formatter.getDayCodeFromDateTime(startDateTime)
            val endDateTime = Formatter.getDateTimeFromTS(event.endTS)
            val endDayCode = Formatter.getDayCodeFromDateTime(endDateTime)
            val isAllDay = event.getIsAllDay()

            if (shouldAddEventOnTopBar(isAllDay, startDayCode, endDayCode)) {
                continue
            }

            var currentDateTime = startDateTime
            var currentDayCode = Formatter.getDayCodeFromDateTime(currentDateTime)
            do {
                // all-day events always start at the 0 minutes and end at the end of the day (1440 minutes)
                val startMinutes = when {
                    currentDayCode == startDayCode && !isAllDay -> (startDateTime.minuteOfDay)
                    else -> 0
                }
                val duration = when {
                    currentDayCode == endDayCode && !isAllDay -> (endDateTime.minuteOfDay - startMinutes)
                    else -> 1440
                }

                var endMinutes = startMinutes + duration
                if ((endMinutes - startMinutes) * minuteHeight < minimalHeight) {
                    endMinutes = startMinutes + (minimalHeight / minuteHeight).toInt()
                }

                val range = Range(startMinutes, endMinutes)
                val eventWeekly = EventWeeklyView(range)

                if (!eventTimeRanges.containsKey(currentDayCode)) {
                    eventTimeRanges[currentDayCode] = LinkedHashMap()
                }
                eventTimeRanges[currentDayCode]?.put(event.id!!, eventWeekly)

                currentDateTime = currentDateTime.plusDays(1)
                currentDayCode = Formatter.getDayCodeFromDateTime(currentDateTime)
            } while (currentDayCode.toInt() <= endDayCode.toInt())
        }

        // Reparto de carriles por dia: se agrupan los eventos que se pisan y dentro de cada
        // grupo se asigna el primer carril libre. Antes el calculo marcaba como solapados
        // eventos que no lo estaban y cada bloque acababa con un sexto del ancho.
        for ((_, eventDayList) in eventTimeRanges) {
            val ordenados = eventDayList.entries.sortedBy { it.value.range.lower }
            var i = 0
            while (i < ordenados.size) {
                val grupo = ArrayList<MutableMap.MutableEntry<Long, EventWeeklyView>>()
                grupo.add(ordenados[i])
                var finGrupo = ordenados[i].value.range.upper
                var j = i + 1
                while (j < ordenados.size && ordenados[j].value.range.lower < finGrupo) {
                    grupo.add(ordenados[j])
                    finGrupo = max(finGrupo, ordenados[j].value.range.upper)
                    j++
                }
                val finCarril = ArrayList<Int>()
                for (entrada in grupo) {
                    var carril = -1
                    for (k in finCarril.indices) {
                        if (finCarril[k] <= entrada.value.range.lower) {
                            carril = k
                            break
                        }
                    }
                    if (carril == -1) {
                        finCarril.add(entrada.value.range.upper)
                        carril = finCarril.size - 1
                    } else {
                        finCarril[carril] = entrada.value.range.upper
                    }
                    entrada.value.slot = carril + 1
                }
                for (entrada in grupo) {
                    entrada.value.slotMax = finCarril.size
                    // Los demas del grupo son los que se pisan con este evento.
                    entrada.value.solapados = grupo.size - 1
                }
                i = j
            }
        }

        dayevents@ for (event in eventosUnicos) {
            val startDateTime = Formatter.getDateTimeFromTS(event.startTS)
            val startDayCode = Formatter.getDayCodeFromDateTime(startDateTime)
            val endDateTime = Formatter.getDateTimeFromTS(event.endTS)
            val endDayCode = Formatter.getDayCodeFromDateTime(endDateTime)

            if (shouldAddEventOnTopBar(event.getIsAllDay(), startDayCode, endDayCode)) {
                addAllDayEvent(event)
            } else {
                var currentDateTime = startDateTime
                var currentDayCode = Formatter.getDayCodeFromDateTime(currentDateTime)
                do {
                    val dayOfWeek = dayColumns.indexOfFirst { it.tag == currentDayCode }
                    if (dayOfWeek == -1 || dayOfWeek >= dias) {
                        if (startDayCode != endDayCode) {
                            currentDateTime = currentDateTime.plusDays(1)
                            currentDayCode = Formatter.getDayCodeFromDateTime(currentDateTime)
                            continue
                        } else {
                            continue@dayevents
                        }
                    }

                    val dayColumn = dayColumns[dayOfWeek]
                    WeekEventMarkerBinding.inflate(layoutInflater).apply {
                        var backgroundColor = if (event.color == 0) {
                            calendarColors.get(event.calendarId, primaryColor)
                        } else {
                            event.color
                        }
                        var textColor = backgroundColor.getContrastColor()
                        val currentEventWeeklyView = eventTimeRanges[currentDayCode]!![event.id]

                        val adjustAlpha = if (event.isTask()) {
                            dimCompletedTasks && event.isTaskCompleted()
                        } else {
                            dimPastEvents && event.isPastEvent && !isPrintVersion
                        }

                        if (adjustAlpha) {
                            backgroundColor = backgroundColor.adjustAlpha(MEDIUM_ALPHA)
                            textColor = textColor.adjustAlpha(HIGHER_ALPHA)
                        }

                        root.background = ColorDrawable(backgroundColor)
                        dayColumn.addView(root)
                        root.y = currentEventWeeklyView!!.range.lower * minuteHeight

                        // compensate grid offset
                        root.y -= (currentEventWeeklyView.range.lower / 60) / 2

                        weekEventTaskImage.beVisibleIf(event.isTask())
                        // El bloque va a una sola linea con el titulo: la hora dentro del bloque
                        // no se pinta, asi no hay dos renglones ni restos de la linea anterior.
                        root.findViewById<android.widget.TextView>(R.id.week_event_time)?.beGone()
                        // Contador de eventos que se pisan a esa misma hora: solo si hay mas de uno.
                        val chip = root.findViewById<android.widget.TextView>(R.id.week_event_chip)
                        if (chip != null) {
                            // Un solo contador por grupo, en el primer carril: si los dos eventos
                            // ya se ven lado a lado, no hace falta repetir el numero en cada uno.
                            // El contador de solapes no se pinta en la Semana: con dos carriles
                            // el bloque es tan estrecho que el "+1" solo estorba.
                            chip.beGone()
                        }
                        if (event.isTask()) {
                            weekEventTaskImage.applyColorFilter(textColor)
                        }

                        weekEventLabel.apply {
                            setTextColor(textColor)
                            // Una sola linea, siempre, con puntos suspensivos al final: el bloque
                            // nunca parte el titulo ni deja restos de la linea anterior.
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END

                            text = event.title
                            checkViewStrikeThrough(event.shouldStrikeThrough())
                            contentDescription = text

                            minHeight = if (event.startTS == event.endTS) {
                                minimalHeight
                            } else {
                                ((currentEventWeeklyView.range.upper - currentEventWeeklyView.range.lower) * minuteHeight).toInt() - 1
                            }
                        }

                        (root.layoutParams as RelativeLayout.LayoutParams).apply {
                            // Si la columna aun no esta medida, el ancho salia de 30 px y el texto
                            // se partia letra a letra. Se calcula con el ancho real de la rejilla.
                            val anchoColumna = if (dayColumn.width > 40) {
                                dayColumn.width
                            } else {
                                (binding.weekEventsHolder.width / dias.coerceAtLeast(1)).coerceAtLeast(60)
                            }
                            width = (anchoColumna - 2) / currentEventWeeklyView.slotMax
                            // El alto se fija aqui, no depende de los hijos: el bloque de color
                            // se pinta siempre, aunque el rotulo se quede sin texto.
                            height = (((currentEventWeeklyView.range.upper - currentEventWeeklyView.range.lower)
                                    * minuteHeight).toInt()).coerceAtLeast(1)
                            root.x = (width * (currentEventWeeklyView.slot - 1)).toFloat()
                            if (currentEventWeeklyView.slot > 1) {
                                root.x += density
                                width -= density
                            }
                            // Ningun bloque puede salirse de su dia: si el carril se pasa del
                            // ancho de la columna, se pega al borde derecho de su propio dia.
                            if (root.x + width > anchoColumna) {
                                root.x = (anchoColumna.toFloat() - width).coerceAtLeast(0f)
                            }

                            // Proton no deja el bloque sin texto: baja el tamano de la letra
                            // hasta que cabe (TextFitter.kt:52-57, con adaptiveEventTextSize en
                            // su fragment_month.xml:94). Aqui igual: de 12sp hacia abajo, de uno
                            // en uno, hasta 8sp. Si ni asi cabe una letra, queda la inicial, que
                            // es mejor que un bloque de color mudo.
                            val relleno = resources.getDimension(R.dimen.semana_evento_pad_h) * 2
                            val anchoTexto = width - relleno
                            var tamano = resources.getDimension(R.dimen.semana_evento_texto) / density
                            weekEventLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, tamano)
                            while (tamano > 8f &&
                                weekEventLabel.paint.measureText(event.title.take(5).ifBlank { "MMMMM" }) > anchoTexto
                            ) {
                                tamano -= 1f
                                weekEventLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, tamano)
                            }
                            if (weekEventLabel.paint.measureText(event.title.take(1).ifBlank { "M" }) > anchoTexto) {
                                weekEventLabel.text = event.title.take(1)
                            }
                        }

                        root.setOnClickListener {
                            Intent(context, getActivityToOpen(event.isTask())).apply {
                                putExtra(EVENT_ID, event.id!!)
                                putExtra(EVENT_OCCURRENCE_TS, event.startTS)
                                putExtra(IS_TASK_COMPLETED, event.isTaskCompleted())
                                startActivity(this)
                            }
                        }

                        attachEventScaleTouchListener(root)

                        root.setOnLongClickListener { view ->
                            currentlyDraggedView = view
                            val shadowBuilder = View.DragShadowBuilder(view)
                            val clipData = ClipData.newPlainText(
                                WEEKLY_EVENT_ID_LABEL,
                                "${event.id};${event.startTS};${event.endTS}"
                            )
                            if (isNougatPlus()) {
                                view.startDragAndDrop(clipData, shadowBuilder, null, 0)
                            } else {
                                view.startDrag(clipData, shadowBuilder, null, 0)
                            }
                            true
                        }

                        root.setOnDragListener(DragListener())
                    }

                    currentDateTime = currentDateTime.plusDays(1)
                    currentDayCode = Formatter.getDayCodeFromDateTime(currentDateTime)
                } while (currentDayCode.toInt() <= endDayCode.toInt())
            }
        }

        checkTopHolderHeight()
        addCurrentTimeIndicator()
    }

    private fun addNewLine() {
        val allDaysLine = AllDayEventsHolderLineBinding.inflate(layoutInflater).root
        binding.weekAllDayHolder.addView(allDaysLine)
        allDayHolders.add(allDaysLine)
    }

    private fun addCurrentTimeIndicator() {
        if (todayColumnIndex == -1) {
            return
        }

        val calendar = Calendar.getInstance()
        val minutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        if (todayColumnIndex >= dayColumns.size) {
            currentTimeView?.alpha = 0f
            return
        }

        if (currentTimeView != null) {
            binding.weekEventsHolder.removeView(currentTimeView)
        }

        if (isPrintVersion) {
            return
        }

        currentTimeView = WeekNowMarkerBinding.inflate(layoutInflater).root.apply {
            binding.weekEventsHolder.addView(this)
            val todayColumn = dayColumns[todayColumnIndex]
            val dotSize = res.getDimension(R.dimen.weekly_view_now_dot_size)
            val dotRadius = dotSize / 2f
            val isRtl = requireContext().isRTLLayout
            val leftOverflow = if (isRtl) dotRadius else dotSize
            val rightOverflow = if (isRtl) dotSize else dotRadius
            val markerLeft = (todayColumn.left - leftOverflow).coerceAtLeast(0f)
            val markerRight = (todayColumn.right + rightOverflow).coerceAtMost(binding.weekEventsHolder.width.toFloat())
            val markerHeight = res.getDimensionPixelSize(R.dimen.weekly_view_now_height)
            val minuteHeight = rowHeight / 60
            (layoutParams as RelativeLayout.LayoutParams).apply {
                addRule(RelativeLayout.ALIGN_PARENT_LEFT)
                width = (markerRight - markerLeft).roundToInt()
                height = markerHeight
            }

            x = markerLeft
            y = minutes * minuteHeight - markerHeight / 2
        }
    }

    private fun checkTopHolderHeight() {
        binding.weekTopHolder.onGlobalLayout {
            if (isFragmentVisible && activity != null && !mWasDestroyed) {
                listener?.updateHoursTopMargin(binding.weekTopHolder.height)
            }
        }
    }

    private fun shouldAddEventOnTopBar(
        isAllDay: Boolean,
        startDayCode: String,
        endDayCode: String
    ): Boolean {
        val spansMultipleDays = startDayCode != endDayCode
        return isAllDay || (spansMultipleDays && config.showMidnightSpanningEventsAtTop)
    }

    @SuppressLint("NewApi")
    private fun addAllDayEvent(event: Event) {
        WeekAllDayEventMarkerBinding.inflate(layoutInflater).apply {
            var backgroundColor = if (event.color == 0) {
                calendarColors.get(event.calendarId, primaryColor)
            } else {
                event.color
            }
            var textColor = backgroundColor.getContrastColor()

            val adjustAlpha = if (event.isTask()) {
                dimCompletedTasks && event.isTaskCompleted()
            } else {
                dimPastEvents && event.isPastEvent && !isPrintVersion
            }

            if (adjustAlpha) {
                backgroundColor = backgroundColor.adjustAlpha(LOWER_ALPHA)
                textColor = textColor.adjustAlpha(HIGHER_ALPHA)
            }

            root.background = ColorDrawable(backgroundColor)

            weekEventLabel.apply {
                setTextColor(textColor)
                maxLines = if (event.isTask()) 1 else 2
                text = event.title
                checkViewStrikeThrough(event.shouldStrikeThrough())
                contentDescription = text
            }

            weekEventTaskImage.beVisibleIf(event.isTask())
            if (event.isTask()) {
                weekEventTaskImage.applyColorFilter(textColor)
            }

            val startDateTime = Formatter.getDateTimeFromTS(event.startTS)
            val endDateTime = Formatter.getDateTimeFromTS(event.endTS)
            val eventStartDayStartTime = startDateTime.withTimeAtStartOfDay().seconds()
            val eventEndDayStartTime = endDateTime.withTimeAtStartOfDay().seconds()

            val minTS = max(startDateTime.seconds(), weekTimestamp)
            val maxTS = min(endDateTime.seconds(), weekTimestamp + 2 * WEEK_SECONDS)

            // fix a visual glitch with all-day events or events lasting multiple days starting at midnight on monday, being shown the previous week too
            if (minTS == maxTS && (minTS - weekTimestamp == WEEK_SECONDS.toLong())) {
                return
            }

            val isStartTimeDay =
                Formatter.getDateTimeFromTS(maxTS) == Formatter.getDateTimeFromTS(maxTS)
                    .withTimeAtStartOfDay()
            val numDays = Days.daysBetween(
                Formatter.getDateTimeFromTS(minTS).toLocalDate(),
                Formatter.getDateTimeFromTS(maxTS).toLocalDate()
            ).days
            val daysCnt = if (numDays == 1 && isStartTimeDay) 0 else numDays
            val startDateTimeInWeek = Formatter.getDateTimeFromTS(minTS)
            val firstDayIndex =
                startDateTimeInWeek.dayOfMonth // indices must be unique for the visible range (2 weeks)
            val lastDayIndex = firstDayIndex + daysCnt
            val dayIndices = firstDayIndex..lastDayIndex
            val isAllDayEvent = firstDayIndex == lastDayIndex
            val isRepeatingOverlappingEvent =
                eventEndDayStartTime - eventStartDayStartTime >= event.repeatInterval

            var doesEventFit: Boolean
            var wasEventHandled = false
            var drawAtLine = 0

            for (index in allDayRows.indices) {
                drawAtLine = index

                val row = allDayRows[index]
                doesEventFit = dayIndices.all { !row.contains(it) }

                val firstEvent = allDayEventToRow.keys.firstOrNull { it.id == event.id }
                val lastEvent = allDayEventToRow.keys.lastOrNull { it.id == event.id }
                val firstEventRowIdx = allDayEventToRow[firstEvent]
                val lastEventRowIdx = allDayEventToRow[lastEvent]
                val adjacentEvents = currEvents.filter { event.id == it.id }
                val repeatingEventIndex = adjacentEvents.indexOf(event)
                val isRowValidForEvent =
                    lastEvent == null || firstEventRowIdx!! + repeatingEventIndex == index && lastEventRowIdx!! < index

                if (doesEventFit && (!isRepeatingOverlappingEvent || isAllDayEvent || isRowValidForEvent)) {
                    dayIndices.forEach {
                        row.add(it)
                    }
                    allDayEventToRow[event] = index
                    wasEventHandled = true
                } else {
                    // create new row
                    if (index == allDayRows.lastIndex) {
                        allDayRows.add(HashSet())
                        addNewLine()
                        drawAtLine++
                        val lastRow = allDayRows.last()
                        dayIndices.forEach {
                            lastRow.add(it)
                        }
                        allDayEventToRow[event] = allDayRows.lastIndex
                        wasEventHandled = true
                    }
                }

                if (wasEventHandled) {
                    break
                }
            }

            val dayCodeStart = Formatter.getDayCodeFromDateTime(startDateTime).toInt()
            val dayCodeEnd = Formatter.getDayCodeFromDateTime(endDateTime).toInt()
            val dayOfWeek =
                dayColumns.indexOfFirst { it.tag.toInt() == dayCodeStart || it.tag.toInt() in (dayCodeStart + 1)..dayCodeEnd }
            if (dayOfWeek == -1) {
                return
            }

            allDayHolders[drawAtLine].addView(root)
            val dayWidth = binding.root.width / dias
            (root.layoutParams as RelativeLayout.LayoutParams).apply {
                leftMargin = dayOfWeek * dayWidth
                bottomMargin = 1
                width = (dayWidth) * (daysCnt + 1)
            }

            calculateExtraHeight()

            root.setOnClickListener {
                Intent(context, getActivityToOpen(event.isTask())).apply {
                    putExtra(EVENT_ID, event.id)
                    putExtra(EVENT_OCCURRENCE_TS, event.startTS)
                    putExtra(IS_TASK_COMPLETED, event.isTaskCompleted())
                    startActivity(this)
                }
            }
        }
    }

    private fun calculateExtraHeight() {
        binding.weekTopHolder.onGlobalLayout {
            if (activity != null && !mWasDestroyed) {
                if (isFragmentVisible) {
                    listener?.updateHoursTopMargin(binding.weekTopHolder.height)
                }

                if (!wasExtraHeightAdded) {
                    wasExtraHeightAdded = true
                }
            }
        }
    }

    /**
     * Hora a la que abre la rejilla: la del primer evento con hora del dia visible, o la hora
     * actual si ese dia no tiene ninguno. Los eventos de todo el dia no cuentan para esto.
     */
    private fun alturaInicial(): Int {
        val primerEvento = currEvents
            .filter { !it.getIsAllDay() }
            .minByOrNull { it.startTS }
        val hora = if (primerEvento != null) {
            Formatter.getDateTimeFromTS(primerEvento.startTS).hourOfDay
        } else {
            DateTime().hourOfDay
        }
        return (hora * rowHeight).toInt()
    }

    fun updateScrollY(y: Int) {
        if (wasFragmentInit) {
            scrollView.scrollY = y.coerceAtLeast(0)
        }
    }

    fun updateNotVisibleViewScaleLevel() {
        if (!isFragmentVisible) {
            updateViewScale()
        }
    }

    fun togglePrintMode() {
        isPrintVersion = !isPrintVersion
        updateCalendar()
        setupDayLabels()
        addEvents(currEvents)
    }

    inner class DragListener : View.OnDragListener {
        override fun onDrag(view: View, dragEvent: DragEvent): Boolean {
            return when (dragEvent.action) {
                DragEvent.ACTION_DRAG_STARTED -> currentlyDraggedView == view
                DragEvent.ACTION_DRAG_ENTERED -> {
                    view.beGone()
                    false
                }
                // handle ACTION_DRAG_LOCATION due to https://stackoverflow.com/a/19460338
                DragEvent.ACTION_DRAG_LOCATION -> true
                DragEvent.ACTION_DROP -> {
                    view.beVisible()
                    true
                }

                DragEvent.ACTION_DRAG_ENDED -> {
                    if (!dragEvent.result) {
                        view.beVisible()
                    }
                    true
                }

                else -> false
            }
        }
    }
}
