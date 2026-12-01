package com.cacaoscan.agents.core.calidad

import com.cacaoscan.agents.core.CodigosDecision
import com.cacaoscan.agents.core.ImagenGris
import com.cacaoscan.agents.core.ejecutarCiclo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Prueba el agente de calidad con imagenes sinteticas: se construyen a mano para
 * que cada una tenga, sin ambiguedad, el defecto que se quiere detectar.
 */
class AgenteCalidadCapturaTest {

    private val ahora = 1_764_000_000_000L

    @Test
    fun `foto buena - textura nitida y brillo medio - se acepta`() {
        val accion = evaluar(texturaAleatoria(minimo = 68, maximo = 188))

        assertTrue(accion is AccionCalidad.Clasificar)
        assertEquals(CodigosDecision.ACEPTAR, accion.registro.decision)
    }

    @Test
    fun `foto borrosa - degradado suave sin bordes - se rechaza por nitidez`() {
        val borrosa = imagen { x, _ -> 100 + x / 4 }

        val accion = evaluar(borrosa)

        assertRechazo(accion, MotivoRechazo.BORROSA)
        assertEquals("Foto borrosa: manten quieto el telefono.", (accion as AccionCalidad.PedirNuevaFoto).mensaje)
    }

    @Test
    fun `foto oscura - brillo medio bajo - se rechaza por luz`() {
        val accion = evaluar(texturaAleatoria(minimo = 12, maximo = 50))

        assertRechazo(accion, MotivoRechazo.MUY_OSCURA)
    }

    @Test
    fun `foto sobreexpuesta - brillo medio alto - se rechaza por reflejo`() {
        val accion = evaluar(texturaAleatoria(minimo = 215, maximo = 255))

        assertRechazo(accion, MotivoRechazo.MUY_BRILLANTE)
    }

    @Test
    fun `reflejo localizado - brillo medio aceptable pero muchos pixeles quemados - se rechaza`() {
        // Mitad izquierda quemada (255), mitad derecha oscura con textura:
        // el brillo medio queda en rango, pero el 50 % de la foto esta saturada.
        val base = texturaAleatoria(minimo = 20, maximo = 80)
        val conReflejo = imagen { x, y -> if (x < ANCHO / 2) 255 else base[x, y] }

        assertRechazo(evaluar(conReflejo), MotivoRechazo.MUY_BRILLANTE)
    }

    @Test
    fun `una foto oscura y sin bordes se reporta como oscura - la luz es lo que la arregla`() {
        val oscuraYPlana = imagen { _, _ -> 25 }

        assertRechazo(evaluar(oscuraYPlana), MotivoRechazo.MUY_OSCURA)
    }

    @Test
    fun `el registro guarda las metricas medidas para poder calibrar`() {
        val accion = evaluar(texturaAleatoria(minimo = 68, maximo = 188))

        assertEquals(AgenteCalidadCaptura.NOMBRE, accion.registro.agente)
        assertEquals(ahora, accion.registro.fechaEpochMs)
        assertTrue(accion.registro.entradaResumida.contains("nitidez="))
        assertTrue(accion.registro.entradaResumida.contains("brillo="))
    }

    @Test
    fun `la varianza del Laplaciano de una imagen constante es cero`() {
        val plana = imagen { _, _ -> 128 }

        assertEquals(0.0, AgenteCalidadCaptura.varianzaDelLaplaciano(plana), 1e-9)
    }

    // ------------------------------------------------------------ ayudas

    private fun evaluar(imagen: ImagenGris): AccionCalidad =
        AgenteCalidadCaptura(imagen, ahora).ejecutarCiclo()

    private fun assertRechazo(accion: AccionCalidad, esperado: MotivoRechazo) {
        assertTrue("Se esperaba rechazo y se obtuvo $accion", accion is AccionCalidad.PedirNuevaFoto)
        assertEquals(esperado.mensaje, (accion as AccionCalidad.PedirNuevaFoto).mensaje)
        assertEquals(CodigosDecision.RECHAZAR, accion.registro.decision)
        assertTrue(accion.registro.motivo.startsWith(esperado.name))
    }

    private fun imagen(valor: (x: Int, y: Int) -> Int): ImagenGris {
        val px = IntArray(ANCHO * ALTO) { i -> valor(i % ANCHO, i / ANCHO).coerceIn(0, 255) }
        return ImagenGris(ANCHO, ALTO, px)
    }

    /** Ruido uniforme: bordes en todas partes, como una foto nitida con textura. */
    private fun texturaAleatoria(minimo: Int, maximo: Int): ImagenGris {
        val random = Random(SEMILLA)
        return imagen { _, _ -> random.nextInt(minimo, maximo + 1) }
    }

    private companion object {
        const val ANCHO = 256
        const val ALTO = 192
        const val SEMILLA = 42
    }
}
