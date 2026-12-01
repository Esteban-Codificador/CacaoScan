package com.cacaoscan.agents.android

import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.cacaoscan.agents.core.ImagenGris
import com.cacaoscan.agents.core.UmbralesAgentes
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Sensor del agente de calidad: convierte el Bitmap en una [ImagenGris] pequena.
 *
 * Reducir a ~256 px de lado tiene dos fines: que el analisis tarde pocos
 * milisegundos y que todas las fotos se midan a la misma escala, porque la
 * varianza del Laplaciano cambia con la resolucion.
 */
object ConversorEscalaGrises {

    fun convertir(
        bitmap: Bitmap,
        ladoMaximo: Int = UmbralesAgentes.LADO_ANALISIS_PX,
    ): ImagenGris {
        val factor = ladoMaximo.toFloat() / max(bitmap.width, bitmap.height)
        val reducida = if (factor < 1f) {
            bitmap.scale(
                (bitmap.width * factor).roundToInt().coerceAtLeast(ImagenGris.LADO_MINIMO),
                (bitmap.height * factor).roundToInt().coerceAtLeast(ImagenGris.LADO_MINIMO),
            )
        } else {
            bitmap
        }

        val argb = IntArray(reducida.width * reducida.height)
        reducida.getPixels(argb, 0, reducida.width, 0, 0, reducida.width, reducida.height)
        val imagen = ImagenGris.desdeArgb(reducida.width, reducida.height, argb)

        if (reducida !== bitmap) reducida.recycle()
        return imagen
    }
}
