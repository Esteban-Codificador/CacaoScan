package com.cacaoscan.agents.core.decision

import com.cacaoscan.agents.core.Agente
import com.cacaoscan.agents.core.CodigosDecision
import com.cacaoscan.agents.core.RegistroAgente
import com.cacaoscan.agents.core.UmbralesAgentes
import com.cacaoscan.domain.model.PodCondition
import java.util.Locale
import kotlin.math.max

/**
 * Estimulo del agente: lo que le entrega el flujo de escaneo.
 *
 * @param probabilidadMonilia salida del clasificador para la foto actual (0-1).
 * @param probabilidadesPrevias probabilidades de las fotos anteriores de la MISMA
 *   vaina (vacia en la primera foto).
 * @param historialReciente ultimas clasificaciones definitivas, de la mas
 *   reciente a la mas antigua, SIN incluir la actual.
 */
data class EntradaDecision(
    val probabilidadMonilia: Float,
    val probabilidadesPrevias: List<Float> = emptyList(),
    val historialReciente: List<PodCondition> = emptyList(),
)

/** Lo que el agente percibe, ya calculado. */
data class PercepcionDecision(
    /** Probabilidad de la foto actual. */
    val probabilidadFoto: Float,
    /** Promedio de todas las fotos de esta vaina (igual a la actual si es la primera). */
    val probabilidadCombinada: Float,
    /** max(p, 1 - p) sobre la probabilidad combinada. */
    val confianza: Float,
    /** Numero de esta foto para la vaina: 1, 2, ... */
    val numeroFoto: Int,
    val historialReciente: List<PodCondition>,
) {
    val condicion: PodCondition
        get() = if (probabilidadCombinada >= 0.5f) PodCondition.MONILIA_AFFECTED else PodCondition.HEALTHY

    fun resumen(): String = buildString {
        append("p_monilia=").append(probabilidadFoto.f2())
        if (numeroFoto > 1) {
            append("; foto ").append(numeroFoto)
            append("; p_combinada=").append(probabilidadCombinada.f2())
        }
        append("; confianza=").append(confianza.f2())
        append("; historial=").append(historialReciente.size).append(" previas")
    }
}

/** Alerta informativa de posible foco. No recomienda tratamientos. */
data class AlertaFoco(val conMonilia: Int, val revisadas: Int) {
    val mensaje: String
        get() = "$conMonilia de las ultimas $revisadas vainas con monilia: revisa el lote."
}

sealed interface DecisionFinal {
    val percepcion: PercepcionDecision

    data class Definitiva(
        override val percepcion: PercepcionDecision,
        val alerta: AlertaFoco?,
    ) : DecisionFinal

    data class SegundaFoto(override val percepcion: PercepcionDecision) : DecisionFinal

    data class Inconclusa(override val percepcion: PercepcionDecision) : DecisionFinal
}

/** Estado explicito que el agente entrega a la interfaz. */
sealed interface EstadoDecision {

    /** Resultado definitivo para la vaina. */
    data class Definitivo(
        val condicion: PodCondition,
        /** Probabilidad de monilia usada para decidir (combinada si hubo 2 fotos). */
        val probabilidadMonilia: Float,
        val confianza: Float,
    ) : EstadoDecision

    /** Zona de duda: hace falta otra foto de la misma vaina desde otro angulo. */
    data class PedirSegundaFoto(
        /** Probabilidad de esta foto; el flujo la guarda para combinarla. */
        val probabilidadMonilia: Float,
        val mensaje: String,
    ) : EstadoDecision

    /** Ni con la foto extra se alcanzo la confianza minima. */
    data class Inconcluso(val mensaje: String) : EstadoDecision

    /**
     * Resultado definitivo + alerta de posible foco en el lote. La alerta es
     * solo informativa: acompana al resultado, no lo cambia.
     */
    data class AlertaFoco(
        val definitivo: Definitivo,
        val mensaje: String,
    ) : EstadoDecision
}

/** Accion del agente: el estado para la UI y lo que se escribe en agent_log. */
data class AccionDecision(
    val estado: EstadoDecision,
    val registros: List<RegistroAgente>,
)

/**
 * Agente 2 - Decision sobre el resultado del clasificador.
 *
 * El clasificador siempre devuelve un numero, incluso cuando "no esta seguro".
 * Este agente decide que hacer con ese numero:
 *
 *  - Confianza >= CONFIANZA_DEFINITIVA: resultado definitivo.
 *  - Por debajo: zona de duda. Pide UNA foto mas de la misma vaina desde otro
 *    angulo y promedia las probabilidades. Si sigue por debajo, el resultado es
 *    inconcluso: mejor decir "no se" que dar un diagnostico poco fiable.
 *
 * Ademas monitorea el historial: tras cada resultado definitivo revisa las
 * ultimas VENTANA_MONITOREO clasificaciones (incluida la actual) y, si hay al
 * menos MINIMO_PARA_ALERTA y la proporcion de monilia llega a
 * PROPORCION_ALERTA_FOCO, emite una alerta informativa de posible foco.
 *
 * @param ahoraEpochMs momento de la decision, para el registro.
 */
class AgenteDecision(
    private val entrada: EntradaDecision,
    private val ahoraEpochMs: Long,
) : Agente<PercepcionDecision, DecisionFinal, AccionDecision> {

    override val nombre: String = NOMBRE

    override fun percibir(): PercepcionDecision {
        val actual = entrada.probabilidadMonilia.sanear()
        val todas = entrada.probabilidadesPrevias.map { it.sanear() } + actual
        val combinada = todas.average().toFloat()
        return PercepcionDecision(
            probabilidadFoto = actual,
            probabilidadCombinada = combinada,
            confianza = max(combinada, 1f - combinada),
            numeroFoto = todas.size,
            historialReciente = entrada.historialReciente,
        )
    }

    override fun decidir(percepcion: PercepcionDecision): DecisionFinal {
        if (percepcion.confianza >= UmbralesAgentes.CONFIANZA_DEFINITIVA) {
            return DecisionFinal.Definitiva(percepcion, evaluarFoco(percepcion))
        }
        val repeticionesUsadas = percepcion.numeroFoto - 1
        return if (repeticionesUsadas < UmbralesAgentes.MAX_REPETICIONES_POR_VAINA) {
            DecisionFinal.SegundaFoto(percepcion)
        } else {
            DecisionFinal.Inconclusa(percepcion)
        }
    }

    override fun actuar(decision: DecisionFinal): AccionDecision {
        val p = decision.percepcion
        val umbral = UmbralesAgentes.CONFIANZA_DEFINITIVA.f2()

        return when (decision) {
            is DecisionFinal.Definitiva -> {
                val definitivo = EstadoDecision.Definitivo(
                    condicion = p.condicion,
                    probabilidadMonilia = p.probabilidadCombinada,
                    confianza = p.confianza,
                )
                val registros = mutableListOf(
                    registro(
                        p,
                        CodigosDecision.definitivoDe(p.condicion),
                        "Confianza ${p.confianza.f2()} >= $umbral" +
                            if (p.numeroFoto > 1) " tras combinar ${p.numeroFoto} fotos" else "",
                    ),
                )
                val alerta = decision.alerta
                if (alerta == null) {
                    AccionDecision(definitivo, registros)
                } else {
                    registros += registro(
                        p,
                        CodigosDecision.ALERTA_FOCO,
                        "${alerta.conMonilia}/${alerta.revisadas} con monilia >= " +
                            "${(UmbralesAgentes.PROPORCION_ALERTA_FOCO * 100).toInt()}%",
                    )
                    AccionDecision(EstadoDecision.AlertaFoco(definitivo, alerta.mensaje), registros)
                }
            }

            is DecisionFinal.SegundaFoto -> AccionDecision(
                estado = EstadoDecision.PedirSegundaFoto(
                    probabilidadMonilia = p.probabilidadFoto,
                    mensaje = MENSAJE_SEGUNDA_FOTO,
                ),
                registros = listOf(
                    registro(
                        p,
                        CodigosDecision.PEDIR_SEGUNDA_FOTO,
                        "Confianza ${p.confianza.f2()} < $umbral: zona de duda",
                    ),
                ),
            )

            is DecisionFinal.Inconclusa -> AccionDecision(
                estado = EstadoDecision.Inconcluso(MENSAJE_INCONCLUSO),
                registros = listOf(
                    registro(
                        p,
                        CodigosDecision.INCONCLUSO,
                        "Confianza ${p.confianza.f2()} < $umbral tras ${p.numeroFoto} fotos",
                    ),
                ),
            )
        }
    }

    /** Monitoreo: ventana = resultado actual + historial, recortada a VENTANA_MONITOREO. */
    private fun evaluarFoco(p: PercepcionDecision): AlertaFoco? {
        val ventana = (listOf(p.condicion) + p.historialReciente)
            .take(UmbralesAgentes.VENTANA_MONITOREO)
        if (ventana.size < UmbralesAgentes.MINIMO_PARA_ALERTA) return null

        val conMonilia = ventana.count { it == PodCondition.MONILIA_AFFECTED }
        val proporcion = conMonilia.toDouble() / ventana.size
        return if (proporcion >= UmbralesAgentes.PROPORCION_ALERTA_FOCO) {
            AlertaFoco(conMonilia = conMonilia, revisadas = ventana.size)
        } else {
            null
        }
    }

    private fun registro(p: PercepcionDecision, codigo: String, motivo: String) = RegistroAgente(
        fechaEpochMs = ahoraEpochMs,
        agente = nombre,
        entradaResumida = p.resumen(),
        decision = codigo,
        motivo = motivo,
    )

    companion object {
        const val NOMBRE: String = "AgenteDecision"

        const val MENSAJE_SEGUNDA_FOTO: String =
            "No hay suficiente seguridad con esta foto. Toma otra de la MISMA vaina " +
                "desde otro angulo."

        const val MENSAJE_INCONCLUSO: String =
            "Inconcluso: repite con mejor luz o desde otro angulo."
    }
}

/** NaN o valores fuera de rango no deben producir un diagnostico. */
private fun Float.sanear(): Float = if (isNaN()) 0.5f else coerceIn(0f, 1f)

private fun Float.f2(): String = String.format(Locale.ROOT, "%.2f", this)
