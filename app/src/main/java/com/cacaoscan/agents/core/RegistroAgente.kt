package com.cacaoscan.agents.core

import com.cacaoscan.domain.model.PodCondition

/**
 * Una decision de un agente, tal como se guarda en la tabla agent_log.
 *
 * @param fechaEpochMs momento de la decision (milisegundos desde epoch, UTC).
 * @param agente nombre del agente que decidio.
 * @param entradaResumida lo que el agente percibio, en una linea legible.
 * @param decision codigo de la decision (ver [CodigosDecision]).
 * @param motivo explicacion en lenguaje natural de por que decidio eso.
 */
data class RegistroAgente(
    val fechaEpochMs: Long,
    val agente: String,
    val entradaResumida: String,
    val decision: String,
    val motivo: String,
)

/** Codigos de decision que se escriben en la columna "decision" de agent_log. */
object CodigosDecision {
    const val ACEPTAR = "ACEPTAR"
    const val RECHAZAR = "RECHAZAR"

    const val DEFINITIVO_SANA = "DEFINITIVO_SANA"
    const val DEFINITIVO_MONILIA = "DEFINITIVO_MONILIA"
    const val PEDIR_SEGUNDA_FOTO = "PEDIR_SEGUNDA_FOTO"
    const val INCONCLUSO = "INCONCLUSO"
    const val ALERTA_FOCO = "ALERTA_FOCO"

    /** Codigos que representan una clasificacion definitiva, para el monitoreo. */
    val DEFINITIVOS: List<String> = listOf(DEFINITIVO_SANA, DEFINITIVO_MONILIA)

    fun definitivoDe(condicion: PodCondition): String = when (condicion) {
        PodCondition.HEALTHY -> DEFINITIVO_SANA
        PodCondition.MONILIA_AFFECTED -> DEFINITIVO_MONILIA
    }

    fun condicionDe(codigo: String): PodCondition? = when (codigo) {
        DEFINITIVO_SANA -> PodCondition.HEALTHY
        DEFINITIVO_MONILIA -> PodCondition.MONILIA_AFFECTED
        else -> null
    }
}

/**
 * Puerto de persistencia de los agentes. La implementacion real usa Room
 * (agents.data.BitacoraRoom); las pruebas usan una version en memoria.
 */
interface BitacoraAgentes {

    suspend fun registrar(registros: List<RegistroAgente>)

    /**
     * Ultimas clasificaciones definitivas del AgenteDecision, de la mas reciente
     * a la mas antigua.
     */
    suspend fun ultimasClasificacionesDefinitivas(limite: Int): List<PodCondition>
}
