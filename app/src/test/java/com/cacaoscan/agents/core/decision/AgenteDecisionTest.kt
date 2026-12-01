package com.cacaoscan.agents.core.decision

import com.cacaoscan.agents.core.CodigosDecision
import com.cacaoscan.agents.core.ejecutarCiclo
import com.cacaoscan.domain.model.PodCondition
import com.cacaoscan.domain.model.PodCondition.HEALTHY
import com.cacaoscan.domain.model.PodCondition.MONILIA_AFFECTED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgenteDecisionTest {

    private val ahora = 1_764_000_000_000L

    @Test
    fun `alta confianza sana - resultado definitivo sin pedir mas fotos`() {
        val accion = decidir(probabilidadMonilia = 0.08f)

        val estado = accion.estado as EstadoDecision.Definitivo
        assertEquals(HEALTHY, estado.condicion)
        assertEquals(0.92f, estado.confianza, 0.0001f)
        assertEquals(CodigosDecision.DEFINITIVO_SANA, accion.registros.single().decision)
    }

    @Test
    fun `alta confianza monilia - resultado definitivo`() {
        val accion = decidir(probabilidadMonilia = 0.88f)

        val estado = accion.estado as EstadoDecision.Definitivo
        assertEquals(MONILIA_AFFECTED, estado.condicion)
        assertEquals(0.88f, estado.confianza, 0.0001f)
        assertEquals(CodigosDecision.DEFINITIVO_MONILIA, accion.registros.single().decision)
    }

    @Test
    fun `duda - pide segunda foto - la segunda resuelve con el promedio`() {
        // Foto 1: p = 0.62 -> confianza 0.62 < 0.75 -> segunda foto.
        val primera = decidir(probabilidadMonilia = 0.62f)
        val pedido = primera.estado as EstadoDecision.PedirSegundaFoto
        assertEquals(0.62f, pedido.probabilidadMonilia, 0.0001f)
        assertEquals(CodigosDecision.PEDIR_SEGUNDA_FOTO, primera.registros.single().decision)

        // Foto 2: p = 0.94 -> promedio 0.78 -> definitivo monilia.
        val segunda = decidir(
            probabilidadMonilia = 0.94f,
            previas = listOf(pedido.probabilidadMonilia),
        )

        val estado = segunda.estado as EstadoDecision.Definitivo
        assertEquals(MONILIA_AFFECTED, estado.condicion)
        assertEquals(0.78f, estado.probabilidadMonilia, 0.0001f)
        assertTrue(segunda.registros.single().motivo.contains("combinar 2 fotos"))
    }

    @Test
    fun `duda - segunda foto tambien dudosa - inconcluso y no pide una tercera`() {
        val segunda = decidir(probabilidadMonilia = 0.40f, previas = listOf(0.60f))

        val estado = segunda.estado as EstadoDecision.Inconcluso
        assertEquals(AgenteDecision.MENSAJE_INCONCLUSO, estado.mensaje)
        assertEquals(CodigosDecision.INCONCLUSO, segunda.registros.single().decision)
    }

    @Test
    fun `alerta de foco - 4 de las 9 previas con monilia mas la actual dan 5 de 10`() {
        val historial = List(4) { MONILIA_AFFECTED } + List(5) { HEALTHY }

        val accion = decidir(probabilidadMonilia = 0.90f, historial = historial)

        val alerta = accion.estado as EstadoDecision.AlertaFoco
        assertEquals(MONILIA_AFFECTED, alerta.definitivo.condicion)
        assertEquals("5 de las ultimas 10 vainas con monilia: revisa el lote.", alerta.mensaje)
        assertEquals(
            listOf(CodigosDecision.DEFINITIVO_MONILIA, CodigosDecision.ALERTA_FOCO),
            accion.registros.map { it.decision },
        )
    }

    @Test
    fun `sin alerta con pocos datos - 4 clasificaciones aunque todas sean monilia`() {
        val historial = List(3) { MONILIA_AFFECTED }

        val accion = decidir(probabilidadMonilia = 0.95f, historial = historial)

        assertTrue(accion.estado is EstadoDecision.Definitivo)
        assertEquals(1, accion.registros.size)
    }

    @Test
    fun `sin alerta si la proporcion de monilia esta por debajo del 40 por ciento`() {
        val historial = List(3) { MONILIA_AFFECTED } + List(6) { HEALTHY }

        // Actual sana: 3 de 10 = 30 %.
        val accion = decidir(probabilidadMonilia = 0.05f, historial = historial)

        assertTrue(accion.estado is EstadoDecision.Definitivo)
    }

    @Test
    fun `la ventana del monitoreo solo mira las ultimas 10 clasificaciones`() {
        // Las 9 mas recientes son sanas; las monilias antiguas quedan fuera.
        val historial = List(9) { HEALTHY } + List(20) { MONILIA_AFFECTED }

        val accion = decidir(probabilidadMonilia = 0.9f, historial = historial)

        assertTrue(accion.estado is EstadoDecision.Definitivo)
    }

    @Test
    fun `el umbral es inclusivo - confianza exacta de 0_75 es definitiva`() {
        val accion = decidir(probabilidadMonilia = 0.25f)

        assertEquals(HEALTHY, (accion.estado as EstadoDecision.Definitivo).condicion)
    }

    @Test
    fun `una salida NaN del clasificador nunca produce un resultado definitivo`() {
        val accion = decidir(probabilidadMonilia = Float.NaN)

        assertTrue(accion.estado is EstadoDecision.PedirSegundaFoto)
    }

    private fun decidir(
        probabilidadMonilia: Float,
        previas: List<Float> = emptyList(),
        historial: List<PodCondition> = emptyList(),
    ): AccionDecision = AgenteDecision(
        EntradaDecision(probabilidadMonilia, previas, historial),
        ahora,
    ).ejecutarCiclo()
}
