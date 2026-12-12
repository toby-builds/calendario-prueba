package org.fossify.calendar.extensions

import android.content.Context
import androidx.core.content.ContextCompat
import org.fossify.calendar.R
import org.fossify.commons.extensions.getProperBackgroundColor

/** Colores de la vista del dia. */
data class PaletaDia(
    val fondo: Int,
    val texto: Int,
    val secundario: Int,
    val linea: Int,
    val tarjeta: Int,
    val oscura: Boolean,
)

fun esColorOscuro(color: Int): Boolean {
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    return (0.299 * r + 0.587 * g + 0.114 * b) < 140
}

/**
 * Elige la paleta del dia por el tema de la APP, no por el modo noche del sistema:
 * asi el crema y su version oscura no dependen de como este configurado el telefono.
 */
fun Context.paletaDia(): PaletaDia {
    val oscura = esColorOscuro(getProperBackgroundColor())
    return if (oscura) {
        PaletaDia(
            ContextCompat.getColor(this, R.color.dia_fondo_noche),
            ContextCompat.getColor(this, R.color.dia_texto_noche),
            ContextCompat.getColor(this, R.color.dia_secundario_noche),
            ContextCompat.getColor(this, R.color.dia_linea_noche),
            ContextCompat.getColor(this, R.color.dia_tarjeta_noche),
            true,
        )
    } else {
        PaletaDia(
            ContextCompat.getColor(this, R.color.dia_fondo),
            ContextCompat.getColor(this, R.color.dia_texto),
            ContextCompat.getColor(this, R.color.dia_secundario),
            ContextCompat.getColor(this, R.color.dia_linea),
            ContextCompat.getColor(this, R.color.dia_tarjeta),
            false,
        )
    }
}

/** Mezcla dos colores: factor 1 deja "encima", 0 deja "base". */
fun mezclarColores(base: Int, encima: Int, factor: Float): Int {
    val f = factor.coerceIn(0f, 1f)
    fun canal(desp: Int): Int {
        val a = (base shr desp) and 0xFF
        val b = (encima shr desp) and 0xFF
        return (a + (b - a) * f).toInt().coerceIn(0, 255)
    }
    return (0xFF shl 24) or (canal(16) shl 16) or (canal(8) shl 8) or canal(0)
}
