package com.cacaoscan.agents.core

import com.cacaoscan.agents.core.calidad.AccionCalidad
import com.cacaoscan.agents.core.calidad.AgenteCalidadCaptura
import com.cacaoscan.agents.core.decision.AgenteDecision
import com.cacaoscan.agents.core.decision.EntradaDecision
import com.cacaoscan.agents.core.decision.EstadoDecision

/** Resultado de procesar una foto con todo el flujo de agentes. */
sealed interface ResultadoFlujo {

    /** El agente de calidad rechazo la foto; el clasificador NO se invoco. */
    data class CapturaRechazada(val mensaje: String) : ResultadoFlujo

    /** La foto paso el control de calidad y el agente de decision decidio. */
    data class Decidido(val estado: EstadoDecision) : ResultadoFlujo
}

/**
 * Coordina el flujo:
 *
 *   Captura -> AgenteCalidadCaptura -> Clasificador -> AgenteDecision -> Pantalla
 *
 * y escribe cada decision en la bitacora (tabla agent_log).
 *
 * Es Kotlin puro: la foto llega ya convertida a [ImagenGris] y el clasificador
 * llega como una funcion. Asi el flujo completo se prueba en la JVM sin
 * dispositivo, y se comprueba, por ejemplo, que una foto rechazada nunca llega
 * al clasificador.
 *
 * @param reloj fuente de la hora para los registros (epoch ms).
 */
class OrquestadorAgentes(
    private val bitacora: BitacoraAgentes,
    private val reloj: () -> Long,
) {

    /**
     * Procesa una foto. Llamar fuera del hilo principal: [clasificar] ejecuta
     * la inferencia de forma bloqueante.
     *
     * @param imagen la foto en escala de grises, para el agente de calidad.
     * @param probabilidadesPrevias probabilidades de las fotos anteriores de la
     *   misma vaina (vacia en la primera foto).
     * @param clasificar invoca al clasificador y devuelve la probabilidad de
     *   monilia. Solo se llama si la foto pasa el control de calidad.
     */
    suspend fun procesarFoto(
        imagen: ImagenGris,
        probabilidadesPrevias: List<Float>,
        clasificar: () -> Float,
    ): ResultadoFlujo {
        val calidad = AgenteCalidadCaptura(imagen, reloj()).ejecutarCiclo()
        bitacora.registrar(listOf(calidad.registro))

        if (calidad is AccionCalidad.PedirNuevaFoto) {
            return ResultadoFlujo.CapturaRechazada(calidad.mensaje)
        }

        val probabilidadMonilia = clasificar()
        val historial = bitacora.ultimasClasificacionesDefinitivas(
            limite = UmbralesAgentes.VENTANA_MONITOREO - 1,
        )
        val decision = AgenteDecision(
            entrada = EntradaDecision(
                probabilidadMonilia = probabilidadMonilia,
                probabilidadesPrevias = probabilidadesPrevias,
                historialReciente = historial,
            ),
            ahoraEpochMs = reloj(),
        ).ejecutarCiclo()
        bitacora.registrar(decision.registros)

        return ResultadoFlujo.Decidido(decision.estado)
    }
}
