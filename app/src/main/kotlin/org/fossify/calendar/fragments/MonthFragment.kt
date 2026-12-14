package org.fossify.calendar.fragments

import android.content.Context
import android.content.res.Resources
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import org.fossify.calendar.R
import org.fossify.calendar.activities.MainActivity
import org.fossify.calendar.databinding.FragmentMonthBinding
import org.fossify.calendar.databinding.TopNavigationBinding
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.getViewBitmap
import org.fossify.calendar.extensions.printBitmap
import org.fossify.calendar.helpers.Config
import org.fossify.calendar.helpers.DAY_CODE
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.MonthlyCalendarImpl
import org.fossify.calendar.interfaces.MonthlyCalendar
import org.fossify.calendar.interfaces.NavigationListener
import org.fossify.calendar.models.DayMonthly
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.getProperTextColor
import org.joda.time.DateTime

class MonthFragment : Fragment(), MonthlyCalendar {
    private var mTextColor = 0
    private var mShowWeekNumbers = false
    private var mDayCode = ""
    private var mPackageName = ""
    private var mLastHash = 0L
    private var mCalendar: MonthlyCalendarImpl? = null

    var listener: NavigationListener? = null

    private lateinit var mRes: Resources
    private lateinit var mConfig: Config
    private lateinit var binding: FragmentMonthBinding
    private lateinit var topNavigationBinding: TopNavigationBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentMonthBinding.inflate(inflater, container, false)
        topNavigationBinding = TopNavigationBinding.bind(binding.root)
        topNavigationBinding.cabMenu.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().getProperTextColor())
        topNavigationBinding.cabMenu.setOnClickListener { (activity as? MainActivity)?.abrirCajon() }
        // Misma cabecera que dia y semana: mes en negrita con flecha, cuadro de hoy y "+".
        val tintaMes = requireContext().getProperTextColor()
        topNavigationBinding.topLeftArrow.beGone()
        topNavigationBinding.topRightArrow.beGone()
        topNavigationBinding.topValue.apply {
            setTextColor(tintaMes)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            setPadding(
                (44 * resources.displayMetrics.density).toInt(),
                (5 * resources.displayMetrics.density).toInt(),
                paddingRight,
                (5 * resources.displayMetrics.density).toInt()
            )
            val flecha = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_flecha_abajo)?.mutate()
            flecha?.setTint(tintaMes)
            setCompoundDrawablesWithIntrinsicBounds(null, null, flecha, null)
            compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
            (layoutParams as? android.widget.RelativeLayout.LayoutParams)?.let {
                it.width = android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT
                layoutParams = it
            }
        }
        binding.cabCajaDia.text = Formatter.getDateTimeFromCode(Formatter.getTodayCode()).dayOfMonth.toString()
        binding.cabCajaDia.setTextColor(tintaMes)
        binding.cabMas.setTextColor(tintaMes)
        binding.cabCajaDia.background = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.caja_dia_fondo)?.mutate()?.apply {
            (this as? android.graphics.drawable.GradientDrawable)?.setStroke((1.5f * resources.displayMetrics.density).toInt(), tintaMes)
        }
        binding.cabCajaDia.setOnClickListener { (activity as? MainActivity)?.irAHoy() }
        binding.cabMas.setOnClickListener { (activity as? MainActivity)?.openNewEventPublico() }
        mRes = resources
        mPackageName = requireActivity().packageName
        mDayCode = requireArguments().getString(DAY_CODE)!!
        mConfig = requireContext().config
        storeStateVariables()

        setupButtons()
        mCalendar = MonthlyCalendarImpl(this, requireContext())

        // La cuadricula baja hasta donde empieza la barra del sistema: se reserva su alto exacto
        // (en el XML quedan 48dp por si no llega el aviso) para que la sexta fila no quede debajo
        // de los botones y tampoco quede franja muerta. Proton tambien deja ~45dp ahi.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { vista, insets ->
            val abajo = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).bottom
            val params = binding.monthViewWrapper.layoutParams as? android.widget.RelativeLayout.LayoutParams
            if (params != null && params.bottomMargin != abajo) {
                params.bottomMargin = abajo
                binding.monthViewWrapper.layoutParams = params
            }
            insets
        }

        return binding.root
    }

    override fun onPause() {
        super.onPause()
        storeStateVariables()
    }

    override fun onResume() {
        super.onResume()
        if (mConfig.showWeekNumbers != mShowWeekNumbers) {
            mLastHash = -1L
        }

        mCalendar!!.apply {
            mTargetDate = Formatter.getDateTimeFromCode(mDayCode)
            getDays(false)    // prefill the screen asap, even if without events
        }

        storeStateVariables()
        updateCalendar()
    }

    private fun storeStateVariables() {
        mConfig.apply {
            mShowWeekNumbers = showWeekNumbers
        }
    }

    fun updateCalendar() {
        mCalendar?.updateMonthlyCalendar(Formatter.getDateTimeFromCode(mDayCode))
    }

    override fun updateMonthlyCalendar(context: Context, month: String, days: ArrayList<DayMonthly>, checkedEvents: Boolean, currTargetDate: DateTime) {
        val newHash = month.hashCode() + days.hashCode().toLong()
        if ((mLastHash != 0L && !checkedEvents) || mLastHash == newHash) {
            return
        }

        mLastHash = newHash

        activity?.runOnUiThread {
            topNavigationBinding.topValue.apply {
                text = month
                contentDescription = text

                if (activity != null) {
                    setTextColor(requireActivity().getProperTextColor())
                }
            }
            updateDays(days)
        }
    }

    private fun setupButtons() {
        mTextColor = requireContext().getProperTextColor()

        topNavigationBinding.topLeftArrow.apply {
            applyColorFilter(mTextColor)
            background = null
            setOnClickListener {
                listener?.goLeft()
            }

            val pointerLeft = requireContext().getDrawable(org.fossify.commons.R.drawable.ic_chevron_left_vector)
            pointerLeft?.isAutoMirrored = true
            setImageDrawable(pointerLeft)
            contentDescription = getString(R.string.accessibility_previous_month)
        }

        topNavigationBinding.topRightArrow.apply {
            applyColorFilter(mTextColor)
            background = null
            setOnClickListener {
                listener?.goRight()
            }

            val pointerRight = requireContext().getDrawable(org.fossify.commons.R.drawable.ic_chevron_right_vector)
            pointerRight?.isAutoMirrored = true
            setImageDrawable(pointerRight)
            contentDescription = getString(R.string.accessibility_next_month)
        }

        topNavigationBinding.topValue.apply {
            setTextColor(requireContext().getProperTextColor())
            setOnClickListener {
                (activity as MainActivity).showGoToDateDialog()
            }
        }
    }

    private fun updateDays(days: ArrayList<DayMonthly>) {
        binding.monthViewWrapper.updateDays(days, true) {
            (activity as MainActivity).openDayFromMonthly(Formatter.getDateTimeFromCode(it.code))
        }
    }

    fun printCurrentView() {
        topNavigationBinding.apply {
            topLeftArrow.beGone()
            topRightArrow.beGone()
            topValue.setTextColor(resources.getColor(org.fossify.commons.R.color.theme_light_text_color))
            binding.monthViewWrapper.togglePrintMode()

            requireContext().printBitmap(binding.monthCalendarHolder.getViewBitmap())

            topLeftArrow.beGone()
            topRightArrow.beGone()
            topValue.setTextColor(requireContext().getProperTextColor())
            binding.monthViewWrapper.togglePrintMode()
        }
    }
}
