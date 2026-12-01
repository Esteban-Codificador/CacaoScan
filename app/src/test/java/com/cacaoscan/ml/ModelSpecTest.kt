package com.cacaoscan.ml

import com.cacaoscan.domain.model.ClassificationOrigin
import com.cacaoscan.domain.model.PodCondition
import com.cacaoscan.ml.interpretation.OutputInterpreter
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Fija la configuracion del modelo entrenado (MobileNetV3).
 *
 * Estos valores se verificaron sobre el .tflite real. Si alguien los cambia por
 * error, la app no falla: solo empieza a dar diagnosticos equivocados. Estas
 * pruebas convierten ese fallo silencioso en uno visible.
 */
class ModelSpecTest {

    private val spec = ModelSpec.MOBILENETV3_CACAO_V1
    private val interpreter = OutputInterpreter(spec)

    @Test
    fun `el modelo entrenado recibe pixeles 0-255 sin normalizar y sin recorte`() {
        assertEquals(224, spec.inputWidth)
        assertEquals(224, spec.inputHeight)
        assertEquals(InputNormalization.RAW_0_255, spec.normalization)
        assertEquals(ResizeMode.STRETCH, spec.resizeMode)
        assertEquals(OutputFormat.SIGMOID_SINGLE, spec.outputFormat)
    }

    @Test
    fun `el orden de etiquetas es el alfabetico del entrenamiento - afectada 0 y sana 1`() {
        assertEquals(
            listOf(PodCondition.MONILIA_AFFECTED, PodCondition.HEALTHY),
            spec.labelOrder,
        )
    }

    @Test
    fun `una sigmoide alta significa vaina SANA`() {
        val result = interpreter.interpret(
            rawOutput = floatArrayOf(0.92f),
            inferenceTimeMs = 80,
            origin = ClassificationOrigin.TRAINED_MODEL,
            modelVersion = spec.modelVersion,
        )

        assertEquals(PodCondition.HEALTHY, result.condition)
        assertEquals(92, result.confidence.percent)
    }

    @Test
    fun `una sigmoide baja significa vaina con MONILIA`() {
        val result = interpreter.interpret(
            rawOutput = floatArrayOf(0.1f),
            inferenceTimeMs = 80,
            origin = ClassificationOrigin.TRAINED_MODEL,
            modelVersion = spec.modelVersion,
        )

        assertEquals(PodCondition.MONILIA_AFFECTED, result.condition)
        assertEquals(90, result.confidence.percent)
    }
}
