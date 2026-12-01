package com.cacaoscan.agents.core

/**
 * Configuracion UNICA de los agentes.
 *
 * Todos los umbrales estan aqui, con nombre, porque son valores iniciales que se
 * deben calibrar con fotos reales tomadas en campo. Para calibrar, revise la
 * tabla agent_log: cada registro del agente de calidad guarda las metricas
 * medidas, de modo que se puede ver en que valores caen las fotos buenas y las
 * malas y mover el umbral con datos, no a ojo.
 */
object UmbralesAgentes {

    // ------------------------------------------------ AgenteCalidadCaptura

    /**
     * Lado mayor (px) al que se reduce la foto antes de medirla. Fijarlo es
     * importante: la varianza del Laplaciano depende de la resolucion, asi que
     * medir siempre a la misma escala hace comparables todas las fotos (de la
     * camara o de la galeria) y mantiene el calculo rapido.
     */
    const val LADO_ANALISIS_PX: Int = 256

    /**
     * Nitidez minima: varianza del Laplaciano medida a [LADO_ANALISIS_PX].
     * Por debajo, la foto se considera borrosa. Valor inicial a calibrar: al
     * reducir la imagen los bordes se concentran y la varianza tiende a subir,
     * por lo que es probable que el valor real termine siendo mayor.
     */
    const val NITIDEZ_MINIMA: Double = 100.0

    /** Brillo medio minimo (luminancia 0-255). Por debajo: muy oscura. */
    const val BRILLO_MINIMO: Double = 60.0

    /** Brillo medio maximo (luminancia 0-255). Por encima: muy brillante. */
    const val BRILLO_MAXIMO: Double = 200.0

    /** Un pixel con luminancia mayor o igual a esto cuenta como saturado (quemado). */
    const val NIVEL_PIXEL_SATURADO: Int = 250

    /** Un pixel con luminancia menor o igual a esto cuenta como negro. */
    const val NIVEL_PIXEL_OSCURO: Int = 10

    /**
     * Fraccion maxima de pixeles saturados. Detecta reflejos fuertes aunque el
     * brillo medio sea aceptable (por ejemplo, un destello sobre la vaina).
     */
    const val FRACCION_MAX_SATURADOS: Double = 0.25

    /** Fraccion maxima de pixeles negros (por ejemplo, sombra que tapa media foto). */
    const val FRACCION_MAX_OSCUROS: Double = 0.50

    // ------------------------------------------------------ AgenteDecision

    /** Confianza minima, max(p, 1 - p), para dar un resultado definitivo. */
    const val CONFIANZA_DEFINITIVA: Float = 0.75f

    /** Cuantas fotos adicionales puede pedir el agente para una misma vaina. */
    const val MAX_REPETICIONES_POR_VAINA: Int = 1

    /** Cuantas clasificaciones definitivas recientes revisa el monitoreo de foco. */
    const val VENTANA_MONITOREO: Int = 10

    /** Minimo de clasificaciones en la ventana para poder emitir una alerta. */
    const val MINIMO_PARA_ALERTA: Int = 5

    /** Proporcion de monilia en la ventana a partir de la cual se alerta. */
    const val PROPORCION_ALERTA_FOCO: Double = 0.40
}
