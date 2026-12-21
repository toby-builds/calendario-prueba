package org.fossify.calendar.fragments

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import org.fossify.calendar.R
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.activities.SimpleActivity
import org.fossify.calendar.adapters.DayEventsAdapter
import org.fossify.calendar.databinding.FragmentDayBinding
import org.fossify.calendar.databinding.TopNavigationBinding
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.extensions.getViewBitmap
import org.fossify.calendar.extensions.paletaDia
import org.fossify.calendar.extensions.printBitmap
import androidx.core.view.doOnLayout
import org.fossify.calendar.helpers.*
import org.fossify.calendar.interfaces.NavigationListener
import org.fossify.calendar.models.Event
import org.fossify.commons.extensions.*

class DayFragment : Fragment() {
    var mListener: NavigationListener? = null
    private var mTextColor = 0
    private var mDayCode = ""
    private var lastHash = 0

    private lateinit var binding: FragmentDayBinding
    private lateinit var topNavigationBinding: TopNavigationBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentDayBinding.inflate(inflater, container, false)
        topNavigationBinding = TopNavigationBinding.bind(binding.root)
        mDayCode = requireArguments().getString(DAY_CODE)!!
        setupButtons()
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        updateCalendar()
    }

    private fun setupButtons() {
        mTextColor = requireContext().getProperTextColor()

        topNavigationBinding.topLeftArrow.apply {
            applyColorFilter(mTextColor)
            background = null
            setOnClickListener {
                mListener?.goLeft()
            }

            val pointerLeft = requireContext().getDrawable(org.fossify.commons.R.drawable.ic_chevron_left_vector)
            pointerLeft?.isAutoMirrored = true
            setImageDrawable(pointerLeft)
            contentDescription = getString(R.string.accessibility_previous_day)
        }

        topNavigationBinding.topRightArrow.apply {
            applyColorFilter(mTextColor)
            background = null
            setOnClickListener {
                mListener?.goRight()
            }

            val pointerRight = requireContext().getDrawable(org.fossify.commons.R.drawable.ic_chevron_right_vector)
            pointerRight?.isAutoMirrored = true
            setImageDrawable(pointerRight)
            contentDescription = getString(R.string.accessibility_next_day)
        }

        val fecha = Formatter.getDateTimeFromCode(mDayCode)
        val nombreMes = Formatter.getShortMonthName(requireContext(), fecha.monthOfYear)
        val mesCompleto = fecha.monthOfYear().getAsText(java.util.Locale.getDefault())
        val day = mesCompleto.replaceFirstChar { it.uppercase() }
        // El recuadro de hoy tambien en Dia: mismo sitio y mismo toque que en Mes y en Semana.
        binding.cabCajaDia.beVisibleIf(org.fossify.calendar.activities.REJILLA_ACTIVA)
        binding.cabMas.beVisibleIf(org.fossify.calendar.activities.REJILLA_ACTIVA)
        if (org.fossify.calendar.activities.REJILLA_ACTIVA) {
            // El cuadro de la cabecera es siempre HOY: no cambia al moverse por los dias.
            binding.cabCajaDia.text = org.fossify.calendar.helpers.Formatter.getDateTimeFromCode(
                org.fossify.calendar.helpers.Formatter.getTodayCode()
            ).dayOfMonth.toString()
            topNavigationBinding.cabMenu.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().paletaDia().texto)
            topNavigationBinding.cabMenu.setOnClickListener { (activity as MainActivity).abrirCajon() }
            binding.cabCajaDia.setTextColor(requireContext().paletaDia().texto)
            binding.cabMas.setTextColor(requireContext().paletaDia().texto)
            binding.cabCajaDia.setOnClickListener {
                if (mDayCode != org.fossify.calendar.helpers.Formatter.getTodayCode()) {
                    (activity as MainActivity).irAHoy()
                }
            }
            binding.cabMas.setOnClickListener { (activity as MainActivity).openNewEventPublico() }
            binding.cabCajaDia.background = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.caja_dia_fondo)?.mutate()?.apply {
                (this as? android.graphics.drawable.GradientDrawable)?.setStroke((1.5f * resources.displayMetrics.density).toInt(), requireContext().paletaDia().texto)
            }
        }
        topNavigationBinding.topValue.apply {
            text = day
            contentDescription = text
            setOnClickListener {
                (activity as MainActivity).showGoToDateDialog()
            }
            setTextColor(context.getProperTextColor())
            if (org.fossify.calendar.activities.REJILLA_ACTIVA) {
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                textSize = 16f
                setPadding((44 * resources.displayMetrics.density).toInt(), (5 * resources.displayMetrics.density).toInt(), paddingRight, (5 * resources.displayMetrics.density).toInt())
                setTextColor(requireContext().paletaDia().texto)
                // Cabecera estilo Proton: mes en negrita con su flecha para abrir el selector.
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                val flecha = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_flecha_abajo)?.mutate()
                flecha?.setTint(requireContext().paletaDia().texto)
                setCompoundDrawablesWithIntrinsicBounds(null, null, flecha, null)
                compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
                (layoutParams as? android.widget.RelativeLayout.LayoutParams)?.let {
                    it.width = android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT
                    layoutParams = it
                }
                topNavigationBinding.topLeftArrow.beGone()
                topNavigationBinding.topRightArrow.beGone()
            }
        }
    }

    fun updateCalendar() {
        lastHash = -1
        val startTS = Formatter.getDayStartTS(mDayCode)
        val endTS = Formatter.getDayEndTS(mDayCode)
        context?.eventsHelper?.getEvents(startTS, endTS) {
            receivedEvents(it)
        }
    }

    private fun receivedEvents(events: List<Event>) {
        val newHash = events.hashCode()
        if (newHash == lastHash || !isAdded) {
            return
        }
        lastHash = newHash

        val replaceDescription = requireContext().config.replaceDescription
        val sorted = ArrayList(events.sortedWith(compareBy({ !it.getIsAllDay() }, { it.startTS }, { it.endTS }, { it.title }, {
            if (replaceDescription) it.location else it.description
        })))

        activity?.runOnUiThread {
            updateEvents(sorted)
        }
    }

    /**
     * Deja el scroll en [y] y lo vuelve a pedir hasta que quede ahi.
     *
     * El alto de la hora se fija con ajustarA(), que pide otra medida de la rejilla. Si el
     * ScrollView mide justo entre esos dos pasos, su scrollTo se recorta al alto que tenia el
     * hijo en ese instante y el dia se quedaba arriba, en la 1 a. m.: el alto de hora si se
     * aplicaba (57dp) pero el desplazamiento volvia a cero. En el emulador la medida caia
     * despues y por eso ahi si abria bien. Reintentar deja el mismo resultado en los dos casos.
     */
    private fun colocarScroll(y: Int) {
        var intentos = 0
        val asegurar = object : Runnable {
            override fun run() {
                binding.dayGridScroll.scrollTo(0, y)
                val quedo = binding.dayGridScroll.scrollY
                if (quedo != y && intentos < 15) {
                    intentos++
                    binding.dayGridScroll.postDelayed(this, 100)
                } else {
                    android.util.Log.d("CalcoDia", "scroll final=$quedo objetivo=$y alto=${binding.dayGridScroll.height} intentos=$intentos")
                }
            }
        }
        binding.dayGridScroll.post(asegurar)
    }

    private fun updateEvents(events: ArrayList<Event>) {
        if (activity == null)
            return

        val conRejilla = org.fossify.calendar.activities.REJILLA_ACTIVA
        binding.dayGridScroll.beVisibleIf(conRejilla)
        binding.dayEvents.beVisibleIf(!conRejilla)
        if (conRejilla) {
            // Fondo crema de toda la pantalla, como en la maqueta.
            val paleta = requireContext().paletaDia()
            // Mismo fondo que el mes y la semana: fuera el crema.
            binding.root.background = android.graphics.drawable.ColorDrawable(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.fondo_calco))
            val nombres = HashMap<Long, String>()
            try {
                requireContext().calendarsDB.getCalendars().forEach { it.id?.let { id -> nombres[id] = it.getDisplayTitleConIcono() } }
            } catch (ignorado: Exception) {
            }
            // La cabecera tiene que leerse sobre el crema, aunque el telefono este en oscuro.
            val tinta = paleta.texto
            topNavigationBinding.topValue.setTextColor(tinta)
            topNavigationBinding.topLeftArrow.applyColorFilter(tinta)
            topNavigationBinding.topRightArrow.applyColorFilter(tinta)
            try {
                val fecha = org.fossify.calendar.helpers.Formatter.getDateTimeFromCode(mDayCode)
                val lila = requireContext().getColor(R.color.dia_lila)
                val rojoBoton = requireContext().getProperPrimaryColor()
                binding.bandaDia.beVisible()
                binding.bandaLinea.beVisible()
                binding.bandaVie.text = fecha.dayOfWeek().getAsShortText(java.util.Locale.getDefault()).trimEnd('.')
                binding.bandaVie.setTextColor(rojoBoton)
                binding.bandaNumero.text = fecha.dayOfMonth.toString()
                binding.bandaNumero.setTextColor(rojoBoton)
                binding.bandaNumero.background = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.caja_dia_fondo)?.mutate()?.apply {
                    (this as? android.graphics.drawable.GradientDrawable)?.setStroke((1.5f * resources.displayMetrics.density).toInt(), rojoBoton)
                    (this as? android.graphics.drawable.GradientDrawable)?.cornerRadius = 6 * resources.displayMetrics.density
                }
                binding.bandaVacio.setTextColor(requireContext().paletaDia().secundario)
                binding.bandaVacio.text = "No hay eventos"
                binding.bandaVacio.beVisibleIf(events.isEmpty())
                binding.bandaLinea.setBackgroundColor(requireContext().paletaDia().linea)
            } catch (e: Exception) {
            }
            binding.dayGrid.esHoy = mDayCode == org.fossify.calendar.helpers.Formatter.getTodayCode()
            binding.dayGrid.coloresDelTema()
            binding.dayGrid.ponerEventos(events, nombres)
            binding.dayGrid.alTocarEvento = { editEvent(it) }
            binding.dayGrid.alTocarHueco = { minutos ->
                val inicio = org.fossify.calendar.helpers.Formatter.getDayStartTS(mDayCode) + minutos * 60L
                startActivity(android.content.Intent(requireContext(), org.fossify.calendar.activities.EventActivity::class.java).apply {
                    putExtra(org.fossify.calendar.helpers.NEW_EVENT_START_TS, inicio)
                    putExtra(org.fossify.calendar.helpers.NEW_EVENT_SET_HOUR_DURATION, 1)
                })
            }
            // Once horas en la primera pantalla y, al abrir, en la hora del primer evento del dia;
            // si el dia no tiene eventos, en la hora actual.
            val irAlAhora = {
                val alto = binding.dayGridScroll.height
                if (alto > 0) {
                    // Diez horas por pantalla: medido en el Google de su telefono, la fila de hora ocupa 7,8% del alto.
                    binding.dayGrid.ajustarA(11, alto)
                    // Hora entera, no fraccionada: con los minutos dentro la primera fila
                    // salia partida y arriba se veia "p. m." sin el numero.
                    val primerEvento = events.filter { !it.getIsAllDay() }.minByOrNull { it.startTS }
                    val horaActual = if (primerEvento != null) {
                        org.fossify.calendar.helpers.Formatter.getDateTimeFromTS(primerEvento.startTS).hourOfDay.toFloat()
                    } else {
                        org.joda.time.DateTime().hourOfDay.toFloat()
                    }
                    // La etiqueta de la hora va centrada sobre su linea: sin este medio
                    // renglon la primera fila queda partida y arriba se ve "p. m." suelto.
                    // Media fila de aire por encima de la hora, para que la primera linea no
                    // quede pegada al borde, igual que se ve en Semana.
                    val fila = binding.dayGrid.altoDeUnaHora()
                    val y = (horaActual * fila - fila / 2f).toInt().coerceAtLeast(0)
                    colocarScroll(y)
                }
            }
            // Reintenta hasta que la lista tenga altura de verdad: si no, se queda en medianoche.
            var intentos = 0
            val reintento = object : Runnable {
                override fun run() {
                    intentos++
                    irAlAhora()
                    if (binding.dayGridScroll.height <= 0 && intentos < 12) {
                        binding.dayGridScroll.postDelayed(this, 120)
                    } else if (intentos < 3) {
                        binding.dayGridScroll.postDelayed(this, 200)
                    }
                }
            }
            binding.dayGridScroll.post(reintento)
            // Los reintentos se pueden quedar cortos si el fragmento aun no esta medido (ViewPager):
            // en cuanto la vista tenga alto de verdad, se coloca otra vez.
            binding.dayGridScroll.doOnLayout { irAlAhora() }
            return
        }

        DayEventsAdapter(activity as SimpleActivity, events, binding.dayEvents, mDayCode) {
            editEvent(it as Event)
        }.apply {
            binding.dayEvents.adapter = this
        }

        if (requireContext().areSystemAnimationsEnabled) {
            binding.dayEvents.scheduleLayoutAnimation()
        }
    }

    private fun editEvent(event: Event) {
        Intent(context, getActivityToOpen(event.isTask())).apply {
            putExtra(EVENT_ID, event.id)
            putExtra(EVENT_OCCURRENCE_TS, event.startTS)
            putExtra(IS_TASK_COMPLETED, event.isTaskCompleted())
            startActivity(this)
        }
    }

    fun printCurrentView() {
        topNavigationBinding.apply {
            topLeftArrow.beGone()
            topRightArrow.beGone()
            topValue.setTextColor(resources.getColor(org.fossify.commons.R.color.theme_light_text_color))
            (binding.dayEvents.adapter as? DayEventsAdapter)?.togglePrintMode()

            Handler().postDelayed({
                requireContext().printBitmap(binding.dayHolder.getViewBitmap())

                Handler().postDelayed({
                    topLeftArrow.beVisible()
                    topRightArrow.beVisible()
                    topValue.setTextColor(requireContext().getProperTextColor())
                    (binding.dayEvents.adapter as? DayEventsAdapter)?.togglePrintMode()
                }, 1000)
            }, 1000)
        }
    }
}
