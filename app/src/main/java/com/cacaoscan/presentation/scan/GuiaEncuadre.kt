package com.cacaoscan.presentation.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Guia visual de encuadre sobre la vista de la camara.
 *
 * Es un proxy barato de "cuanto ocupa la vaina en la foto": no analiza la imagen
 * ni consume procesamiento, solo invita al usuario a acercarse lo suficiente y a
 * centrar una sola vaina. Oscurece el exterior de un ovalo vertical (la forma
 * alargada de una mazorca) y deja el interior despejado.
 *
 * Limitacion: la vista previa usa FILL_CENTER, de modo que la foto final
 * captura un poco mas de lo que se ve en pantalla por los bordes. La guia es
 * orientativa: el centro coincide, los bordes no exactamente.
 */
@Composable
fun GuiaEncuadre(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val anchoOvalo = size.width * FRACCION_ANCHO
            val altoOvalo = min(size.height * FRACCION_ALTO_MAXIMA, anchoOvalo * PROPORCION_ALTO_ANCHO)
            val ovalo = Rect(
                left = (size.width - anchoOvalo) / 2f,
                top = (size.height - altoOvalo) / 2f,
                right = (size.width + anchoOvalo) / 2f,
                bottom = (size.height + altoOvalo) / 2f,
            )

            // Exterior oscurecido: rectangulo completo menos el ovalo (regla par-impar).
            val exterior = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addOval(ovalo)
            }
            drawPath(path = exterior, color = Color.Black.copy(alpha = OPACIDAD_EXTERIOR))

            drawOval(
                color = Color.White,
                topLeft = ovalo.topLeft,
                size = ovalo.size,
                style = Stroke(
                    width = 3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(14.dp.toPx(), 8.dp.toPx()),
                    ),
                ),
            )
        }

        Text(
            text = "Centra la vaina dentro del ovalo",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** Ancho del ovalo como fraccion del ancho de la vista. */
private const val FRACCION_ANCHO = 0.62f

/** Alto maximo del ovalo como fraccion del alto de la vista. */
private const val FRACCION_ALTO_MAXIMA = 0.78f

/** Una mazorca es aproximadamente el doble de larga que de ancha. */
private const val PROPORCION_ALTO_ANCHO = 1.8f

private const val OPACIDAD_EXTERIOR = 0.45f
