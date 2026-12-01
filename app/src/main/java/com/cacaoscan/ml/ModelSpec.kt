package com.cacaoscan.ml

import com.cacaoscan.domain.model.PodCondition

/**
 * Forma en que el modelo espera recibir los pixeles.
 *
 * Debe coincidir exactamente con el preprocesamiento usado durante el
 * entrenamiento. Un desajuste aqui no produce un error visible: produce
 * predicciones silenciosamente malas, que es el fallo mas dificil de detectar.
 */
enum class InputNormalization {
    /** Float en [0, 1]: pixel / 255. */
    ZERO_TO_ONE,

    /** Float en [-1, 1]: (pixel / 127.5) - 1. Habitual en MobileNet. */
    MINUS_ONE_TO_ONE,

    /** Entero sin signo [0, 255] sin escalar. Habitual en modelos cuantizados. */
    UINT8_RAW,

    /**
     * Float en [0, 255], SIN escalar. Es lo que espera MobileNetV3 de Keras
     * (include_preprocessing=True): el propio modelo trae la capa de
     * normalizacion, y dividir aqui entre 255 la aplicaria dos veces.
     */
    RAW_0_255,
}

/**
 * Como se lleva la foto al tamano de entrada del modelo.
 */
enum class ResizeMode {
    /** Recorta el cuadrado central y lo reescala. Conserva la proporcion. */
    CENTER_CROP,

    /**
     * Reescala la imagen completa al tamano de entrada, deformandola si no es
     * cuadrada. Es lo que hace image_dataset_from_directory por defecto, de modo
     * que es el modo correcto para modelos entrenados con esa funcion.
     */
    STRETCH,
}

/**
 * Forma de la salida del modelo.
 */
enum class OutputFormat {
    /** Dos valores que ya suman 1 (softmax), en el orden de [ModelSpec.labelOrder]. */
    SOFTMAX_TWO_CLASS,

    /**
     * Un unico valor en [0, 1] (sigmoide) que representa la probabilidad de la
     * SEGUNDA etiqueta de [ModelSpec.labelOrder].
     */
    SIGMOID_SINGLE,
}

/**
 * Contrato del modelo de clasificacion.
 *
 * Los valores por defecto de esta clase son genericos y se conservan para las
 * pruebas y para el modo demostracion. La configuracion del modelo entrenado
 * NO son los valores por defecto: es [MOBILENETV3_CACAO_V1], verificada contra
 * el archivo .tflite real (ver /docs/07-integracion-del-modelo.md):
 *
 *   1. inputWidth / inputHeight  - resolucion de entrada usada al entrenar.
 *   2. normalization             - escalado exacto aplicado a los pixeles.
 *   3. resizeMode                - recorte central o imagen completa estirada.
 *   4. outputFormat              - softmax de dos salidas o sigmoide de una.
 *   5. labelOrder                - orden de las clases en la capa de salida.
 *   6. modelVersion              - identificador del modelo, para trazabilidad.
 */
data class ModelSpec(
    val assetFileName: String = DEFAULT_ASSET_FILE_NAME,
    val inputWidth: Int = 224,
    val inputHeight: Int = 224,
    val normalization: InputNormalization = InputNormalization.ZERO_TO_ONE,
    val resizeMode: ResizeMode = ResizeMode.CENTER_CROP,
    val outputFormat: OutputFormat = OutputFormat.SOFTMAX_TWO_CLASS,
    val labelOrder: List<PodCondition> = PodCondition.CANONICAL_ORDER,
    val modelVersion: String = "sin-modelo",
) {
    init {
        require(inputWidth > 0 && inputHeight > 0) {
            "Las dimensiones de entrada deben ser positivas."
        }
        require(labelOrder.size == PodCondition.entries.size) {
            "labelOrder debe contener exactamente las ${PodCondition.entries.size} categorias."
        }
        require(labelOrder.toSet().size == labelOrder.size) {
            "labelOrder no puede repetir categorias."
        }
    }

    companion object {
        /**
         * Nombre esperado del modelo dentro de app/src/main/assets.
         * Si el archivo no existe, la aplicacion arranca en modo demostracion.
         */
        const val DEFAULT_ASSET_FILE_NAME: String = "cacao_pod_classifier.tflite"

        /**
         * Modelo entrenado: MobileNetV3Large con transferencia de aprendizaje
         * (TensorFlow/Keras, exportado a TensorFlow Lite con cuantizacion de
         * pesos). Valores verificados sobre el archivo .tflite:
         *
         *  - Entrada float32 [1, 224, 224, 3] con pixeles RGB en 0-255: el
         *    modelo normaliza por dentro (include_preprocessing=True).
         *  - Imagen completa redimensionada, sin recorte, igual que
         *    image_dataset_from_directory durante el entrenamiento.
         *  - Salida float32 [1, 1]: sigmoide = probabilidad de la clase 1.
         *  - Clases en orden alfabetico de las carpetas del dataset:
         *    0 = "afectada" (MONILIA_AFFECTED), 1 = "sana" (HEALTHY).
         *    La sigmoide es, por tanto, la probabilidad de que la vaina este SANA.
         */
        val MOBILENETV3_CACAO_V1: ModelSpec = ModelSpec(
            assetFileName = DEFAULT_ASSET_FILE_NAME,
            inputWidth = 224,
            inputHeight = 224,
            normalization = InputNormalization.RAW_0_255,
            resizeMode = ResizeMode.STRETCH,
            outputFormat = OutputFormat.SIGMOID_SINGLE,
            labelOrder = listOf(PodCondition.MONILIA_AFFECTED, PodCondition.HEALTHY),
            modelVersion = "mobilenetv3-large-cacao-v1",
        )
    }
}
