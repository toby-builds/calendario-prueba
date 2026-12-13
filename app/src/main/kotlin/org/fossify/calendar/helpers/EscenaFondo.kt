package org.fossify.calendar.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Fondo de tarjeta con la ilustracion del evento y un velo del color del calendario encima,
 * para que el titulo y la hora se lean igual sobre la foto.
 */
class EscenaFondo(
    private val bitmap: Bitmap,
    private val velo: Int,
    private val alphaVelo: Int = 165,
    private val radio: Float = 0f
) : Drawable() {

    private val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pincelVelo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val destino = RectF()

    override fun draw(canvas: Canvas) {
        val caja = bounds
        if (caja.isEmpty) {
            return
        }
        // Recorte centrado: la foto llena la tarjeta sin deformarse.
        val escala = maxOf(caja.width().toFloat() / bitmap.width, caja.height().toFloat() / bitmap.height)
        val ancho = bitmap.width * escala
        val alto = bitmap.height * escala
        val izquierda = caja.left + (caja.width() - ancho) / 2f
        val arriba = caja.top + (caja.height() - alto) / 2f
        destino.set(izquierda, arriba, izquierda + ancho, arriba + alto)
        canvas.save()
        if (radio > 0f) {
            val camino = android.graphics.Path()
            camino.addRoundRect(RectF(caja), radio, radio, android.graphics.Path.Direction.CW)
            canvas.clipPath(camino)
        }
        canvas.drawBitmap(bitmap, null, destino, pincel)

        pincelVelo.color = velo
        pincelVelo.alpha = alphaVelo
        canvas.drawRect(caja, pincelVelo)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        pincel.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        pincel.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Cache de las ilustraciones: se decodifican una vez y se reusan. */
object EscenasBitmap {
    private val cache = HashMap<Int, Bitmap>()

    fun de(context: Context, recurso: Int): Bitmap? {
        if (recurso == 0) {
            return null
        }
        cache[recurso]?.let { return it }
        return try {
            val bmp = BitmapFactory.decodeResource(context.resources, recurso)
            if (bmp != null) {
                cache[recurso] = bmp
            }
            bmp
        } catch (t: Throwable) {
            null
        }
    }
}
