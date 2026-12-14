package org.fossify.calendar.helpers

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import org.fossify.calendar.R
import org.fossify.calendar.models.Event
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tarjeta crema del recordatorio: la misma familia visual que el aviso de evento nuevo,
 * pero con los datos del recordatorio. Tiene version clara y version oscura; los colores
 * viven en values/recordatorio_colors.xml y values-night/recordatorio_colors.xml.
 */
object ReminderCard {

    fun build(context: Context, event: Event, content: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.notification_recordatorio)

        val title = if (event.title.isBlank()) context.getString(R.string.banner_sin_titulo) else event.title
        val whenText = try {
            Formatter.sinPuntosAmPm(SimpleDateFormat("EEE d MMM · h:mm a", Locale.getDefault()).format(Date(event.startTS * 1000L)))
        } catch (t: Throwable) {
            ""
        }

        views.setTextViewText(R.id.rec_titulo, title)
        views.setTextViewText(R.id.rec_cuando, whenText)

        // Mismo corte que la cortinilla: clubes, competicion y estadio; lo de despues no va.
        val lineas = event.description.trim().lines().filter { it.isNotBlank() }
        val corte = lineas.indexOfFirst { it.trimStart().startsWith("🏟") }
        val bloque = if (corte >= 0) {
            lineas.take(corte + 1)
        } else {
            lineas.takeWhile { !it.trimStart().startsWith("🟨") }
        }
        val detalle = bloque.joinToString("\n").ifBlank { content }
        if (detalle.isBlank()) {
            views.setViewVisibility(R.id.rec_detalle, View.GONE)
        } else {
            views.setViewVisibility(R.id.rec_detalle, View.VISIBLE)
            views.setTextViewText(R.id.rec_detalle, detalle)
        }

        views.setInt(R.id.rec_punto, "setColorFilter", event.color)
        return views
    }
}
