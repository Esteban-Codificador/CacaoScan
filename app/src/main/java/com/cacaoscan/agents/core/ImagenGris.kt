package com.cacaoscan.agents.core

/**
 * Imagen en escala de grises, independiente de Android.
 *
 * Es la "retina" del agente de calidad: el Bitmap se convierte a esto en la capa
 * de Android (ver agents.android.ConversorEscalaGrises) y toda la medicion se
 * hace sobre un IntArray, lo que permite probarla en la JVM con imagenes
 * sinteticas.
 *
 * @param pixeles luminancia de cada pixel (0-255), fila por fila.
 */
class ImagenGris(
    val ancho: Int,
    val alto: Int,
    val pixeles: IntArray,
) {
    init {
        require(ancho >= LADO_MINIMO && alto >= LADO_MINIMO) {
            "La imagen debe medir al menos ${LADO_MINIMO}x$LADO_MINIMO px (es ${ancho}x$alto)."
        }
        require(pixeles.size == ancho * alto) {
            "Se esperaban ${ancho * alto} pixeles y hay ${pixeles.size}."
        }
    }

    operator fun get(x: Int, y: Int): Int = pixeles[y * ancho + x]

    companion object {
        /** El Laplaciano usa los vecinos de cada pixel: hacen falta al menos 3x3. */
        const val LADO_MINIMO: Int = 3

        /**
         * Construye la imagen a partir de pixeles ARGB empaquetados (el formato
         * de Bitmap.getPixels). Luminancia segun ITU-R BT.601, en aritmetica
         * entera para que sea rapida.
         */
        fun desdeArgb(ancho: Int, alto: Int, argb: IntArray): ImagenGris {
            val gris = IntArray(argb.size) { i ->
                val p = argb[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                (299 * r + 587 * g + 114 * b) / 1000
            }
            return ImagenGris(ancho, alto, gris)
        }
    }
}
