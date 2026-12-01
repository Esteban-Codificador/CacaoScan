package com.cacaoscan.agents.core

import com.cacaoscan.agents.core.calidad.AgenteCalidadCaptura
import com.cacaoscan.agents.core.calidad.MotivoRechazo
import com.cacaoscan.agents.core.decision.AgenteDecision
import com.cacaoscan.agents.core.decision.EstadoDecision
import com.cacaoscan.domain.model.PodCondition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OrquestadorAgentesTest {

    private val bitacora = BitacoraEnMemoria()
    private val orquestador = OrquestadorAgentes(bitacora, reloj = { 1_000L })

    @Test
    fun `foto rechazada por calidad - el clasificador NO se invoca`() = runBlocking {
        var invocaciones = 0

        val resultado = orquestador.procesarFoto(imagenOscura(), emptyList()) {
            invocaciones++
            0.9f
        }

        assertEquals(0, invocaciones)
        assertEquals(
            MotivoRechazo.MUY_OSCURA.mensaje,
            (resultado as ResultadoFlujo.CapturaRechazada).mensaje,
        )
        assertEquals(listOf(CodigosDecision.RECHAZAR), bitacora.registros.map { it.decision })
    }

    @Test
    fun `foto buena - pasa por los dos agentes y deja dos registros`() = runBlocking {
        val resultado = orquestador.procesarFoto(imagenNitida(), emptyList()) { 0.9f }

        val estado = (resultado as ResultadoFlujo.Decidido).estado as EstadoDecision.Definitivo
        assertEquals(PodCondition.MONILIA_AFFECTED, estado.condicion)
        assertEquals(
            listOf(AgenteCalidadCaptura.NOMBRE, AgenteDecision.NOMBRE),
            bitacora.registros.map { it.agente },
        )
    }

    @Test
    fun `el monitoreo usa los resultados definitivos guardados en la bitacora`() = runBlocking {
        // Cuatro vainas con monilia ya decididas en sesiones anteriores.
        repeat(4) { orquestador.procesarFoto(imagenNitida(), emptyList()) { 0.95f } }

        val quinta = orquestador.procesarFoto(imagenNitida(), emptyList()) { 0.95f }

        val alerta = (quinta as ResultadoFlujo.Decidido).estado as EstadoDecision.AlertaFoco
        assertEquals("5 de las ultimas 5 vainas con monilia: revisa el lote.", alerta.mensaje)
        assertTrue(bitacora.registros.any { it.decision == CodigosDecision.ALERTA_FOCO })
    }

    @Test
    fun `las fotos en duda o inconclusas no cuentan para el monitoreo`() = runBlocking {
        orquestador.procesarFoto(imagenNitida(), emptyList()) { 0.6f } // pide 2a foto
        orquestador.procesarFoto(imagenNitida(), listOf(0.6f)) { 0.45f } // inconcluso

        assertTrue(bitacora.ultimasClasificacionesDefinitivas(10).isEmpty())
    }

    private fun imagenNitida(): ImagenGris {
        val random = Random(7)
        return ImagenGris(64, 64, IntArray(64 * 64) { random.nextInt(70, 190) })
    }

    private fun imagenOscura(): ImagenGris = ImagenGris(64, 64, IntArray(64 * 64) { 20 })
}

/** Bitacora en memoria con el mismo comportamiento observable que la de Room. */
class BitacoraEnMemoria : BitacoraAgentes {

    val registros = mutableListOf<RegistroAgente>()

    override suspend fun registrar(registros: List<RegistroAgente>) {
        this.registros += registros
    }

    override suspend fun ultimasClasificacionesDefinitivas(limite: Int): List<PodCondition> =
        registros
            .filter { it.agente == AgenteDecision.NOMBRE && it.decision in CodigosDecision.DEFINITIVOS }
            .asReversed()
            .take(limite)
            .mapNotNull { CodigosDecision.condicionDe(it.decision) }
}
