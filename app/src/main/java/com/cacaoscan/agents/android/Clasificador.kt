package com.cacaoscan.agents.android

import android.graphics.Bitmap
import com.cacaoscan.domain.model.PodCondition
import com.cacaoscan.domain.usecase.ClassifyPodImageUseCase
import kotlinx.coroutines.runBlocking

/**
 * Lo unico que los agentes necesitan saber del modelo de ML: dada una foto,
 * la probabilidad de monilia (0-1).
 *
 * La llamada es bloqueante: invocar siempre fuera del hilo principal.
 */
interface Clasificador {
    fun clasificar(bitmap: Bitmap): Float
}

/**
 * Adaptador al clasificador real de la app (TensorFlow Lite, o el de
 * demostracion si el modelo no esta instalado).
 *
 * Reutiliza [ClassifyPodImageUseCase], que ya valida la imagen y ejecuta la
 * inferencia en el dispatcher de CPU. Lanza ClassificationException si la
 * inferencia falla.
 */
class ClasificadorModelo(
    private val clasificarImagen: ClassifyPodImageUseCase,
) : Clasificador {

    override fun clasificar(bitmap: Bitmap): Float = runBlocking {
        clasificarImagen(bitmap).probabilities.getValue(PodCondition.MONILIA_AFFECTED).fraction
    }
}

/**
 * Clasificador falso para recorrer el flujo de los agentes sin el modelo real.
 *
 * Devuelve las probabilidades de [respuestas] en orden, de forma ciclica. Con
 * los valores por defecto se ven todos los caminos del AgenteDecision:
 * definitivo monilia, definitivo sana, y duda seguida de una segunda foto.
 *
 * Se activa en AgentesModule (USAR_CLASIFICADOR_FALSO).
 */
class FakeClasificador(
    private val respuestas: List<Float> = listOf(0.92f, 0.08f, 0.62f, 0.94f),
) : Clasificador {

    init {
        require(respuestas.isNotEmpty()) { "FakeClasificador necesita al menos una respuesta." }
    }

    private var siguiente = 0

    @Synchronized
    override fun clasificar(bitmap: Bitmap): Float {
        val valor = respuestas[siguiente % respuestas.size]
        siguiente++
        return valor
    }
}
