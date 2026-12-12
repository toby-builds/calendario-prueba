package org.fossify.calendar.models

import android.util.Range

data class EventWeeklyView(
    val range: Range<Int>,
    var slot: Int = 0,
    var slotMax: Int = 0,
    var collisions: ArrayList<Long> = ArrayList(),
    /** Cuantos OTROS eventos de ese dia se pisan con este. 0 = va solo. */
    var solapados: Int = 0
)
