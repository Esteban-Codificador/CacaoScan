package com.cacaoscan.agents.core.calidad

import com.cacaoscan.agents.core.Agente
import com.cacaoscan.agents.core.CodigosDecision
import com.cacaoscan.agents.core.ImagenGris
import com.cacaoscan.agents.core.RegistroAgente
import com.cacaoscan.agents.core.UmbralesAgentes
import java.util.Locale

/** Lo que el agente mide en la foto. */
data class PercepcionCalidad(
    /** Varianza del Laplaciano: cuanto mas alta, mas bordes definidos (foto nitida). */
    val nitidez: Double,
    /** Luminancia media, 0-255. */
    val brilloMedio: Double,
    /** Fraccion de pixeles quemados (0-1). */
    val fraccionSaturados: Double,
    /** Fraccion de pixeles negros (0-1). */
    val fraccionOscuros: Double,
    val ancho: Int,
    val alto: Int,
) {
    fun resumen(): String = String.format(
        Locale.ROOT,
        "nitidez=%.1f; brillo=%.1f; saturados=%.1f%%; oscuros=%.1f%%; tamano=%dx%d",
        nitidez,
        brilloMedio,
        fraccionSaturados * 100,
        fraccionOscuros * 100,
        ancho,
        alto,
    )
}

/** Por que se rechaza una foto, con el mensaje accionable que vera el usuario. */
enum class MotivoRechazo(val mensaje: String) {
    MUY_OSCURA("Muy oscura: busca mas luz."),
    MUY_BRILLANTE("Muy brillante: evita el reflejo directo."),
    BORROSA("Foto borrosa: manten quieto el telefono."),
}

sealed interface DecisionCalidad {
    val percepcion: PercepcionCalidad
    val motivo: String

    data class Aceptar(
        override val percepcion: PercepcionCalidad,
        override val motivo: String,
    ) : DecisionCalidad

    data class Rechazar(
        override val percepcion: PercepcionCalidad,
        val causa: MotivoRechazo,
        override val motivo: String,
    ) : DecisionCalidad
}

/** Lo que hace la app despues de la decision. */
sealed interface AccionCalidad {
    val registro: RegistroAgente

    /** La foto es apta: se puede invocar al clasificador. */
    data class Clasificar(override val registro: RegistroAgente) : AccionCalidad

    /** La foto no es apta: se muestra el mensaje y NO se invoca al clasificador. */
    data class PedirNuevaFoto(
        val mensaje: String,
        override val registro: RegistroAgente,
    ) : AccionCalidad
}

/**
 * Agente 1 - Calidad de la captura.
 *
 * Revisa la foto ANTES de gastar una inferencia en ella. Un clasificador entrenado
 * con fotos razonables no sabe decir "no veo bien": ante una foto movida o a
 * contraluz igual devuelve una probabilidad, y esa probabilidad no significa
 * nada. Este agente evita ese caso con reglas simples y explicables.
 *
 * Reglas, en orden de prioridad:
 *  1. Muy oscura: brillo medio < BRILLO_MINIMO, o demasiados pixeles negros.
 *  2. Muy brillante: brillo medio > BRILLO_MAXIMO, o demasiados pixeles quemados.
 *  3. Borrosa: varianza del Laplaciano < NITIDEZ_MINIMA.
 *
 * La exposicion se evalua antes que la nitidez a proposito: una foto oscura casi
 * no tiene contraste, asi que tambien "parece" borrosa. Decirle al usuario que
 * busque luz es el consejo que de verdad la arregla.
 *
 * @param imagen foto ya reducida a escala de grises.
 * @param ahoraEpochMs momento de la decision, para el registro.
 */
class AgenteCalidadCaptura(
    private val imagen: ImagenGris,
    private val ahoraEpochMs: Long,
) : Agente<PercepcionCalidad, DecisionCalidad, AccionCalidad> {

    override val nombre: String = NOMBRE

    override fun percibir(): PercepcionCalidad {
        val total = imagen.pixeles.size
        var suma = 0L
        var saturados = 0
        var oscuros = 0
        for (valor in imagen.pixeles) {
            suma += valor
            if (valor >= UmbralesAgentes.NIVEL_PIXEL_SATURADO) saturados++
            if (valor <= UmbralesAgentes.NIVEL_PIXEL_OSCURO) oscuros++
        }

        return PercepcionCalidad(
            nitidez = varianzaDelLaplaciano(imagen),
            brilloMedio = suma.toDouble() / total,
            fraccionSaturados = saturados.toDouble() / total,
            fraccionOscuros = oscuros.toDouble() / total,
            ancho = imagen.ancho,
            alto = imagen.alto,
        )
    }

    override fun decidir(percepcion: PercepcionCalidad): DecisionCalidad {
        val p = percepcion
        return when {
            p.brilloMedio < UmbralesAgentes.BRILLO_MINIMO -> rechazar(
                p,
                MotivoRechazo.MUY_OSCURA,
                "Brillo medio ${p.brilloMedio.f1()} < ${UmbralesAgentes.BRILLO_MINIMO}",
            )

            p.fraccionOscuros > UmbralesAgentes.FRACCION_MAX_OSCUROS -> rechazar(
                p,
                MotivoRechazo.MUY_OSCURA,
                "Pixeles negros ${p.fraccionOscuros.pct()} > " +
                    UmbralesAgentes.FRACCION_MAX_OSCUROS.pct(),
            )

            p.brilloMedio > UmbralesAgentes.BRILLO_MAXIMO -> rechazar(
                p,
                MotivoRechazo.MUY_BRILLANTE,
                "Brillo medio ${p.brilloMedio.f1()} > ${UmbralesAgentes.BRILLO_MAXIMO}",
            )

            p.fraccionSaturados > UmbralesAgentes.FRACCION_MAX_SATURADOS -> rechazar(
                p,
                MotivoRechazo.MUY_BRILLANTE,
                "Pixeles quemados ${p.fraccionSaturados.pct()} > " +
                    UmbralesAgentes.FRACCION_MAX_SATURADOS.pct(),
            )

            p.nitidez < UmbralesAgentes.NITIDEZ_MINIMA -> rechazar(
                p,
                MotivoRechazo.BORROSA,
                "Nitidez ${p.nitidez.f1()} < ${UmbralesAgentes.NITIDEZ_MINIMA}",
            )

            else -> DecisionCalidad.Aceptar(
                percepcion = p,
                motivo = "Exposicion y nitidez dentro de los umbrales",
            )
        }
    }

    override fun actuar(decision: DecisionCalidad): AccionCalidad {
        val registro = RegistroAgente(
            fechaEpochMs = ahoraEpochMs,
            agente = nombre,
            entradaResumida = decision.percepcion.resumen(),
            decision = when (decision) {
                is DecisionCalidad.Aceptar -> CodigosDecision.ACEPTAR
                is DecisionCalidad.Rechazar -> CodigosDecision.RECHAZAR
            },
            motivo = decision.motivo,
        )
        return when (decision) {
            is DecisionCalidad.Aceptar -> AccionCalidad.Clasificar(registro)
            is DecisionCalidad.Rechazar -> AccionCalidad.PedirNuevaFoto(
                mensaje = decision.causa.mensaje,
                registro = registro,
            )
        }
    }

    private fun rechazar(
        percepcion: PercepcionCalidad,
        causa: MotivoRechazo,
        detalle: String,
    ) = DecisionCalidad.Rechazar(
        percepcion = percepcion,
        causa = causa,
        motivo = "${causa.name}: $detalle",
    )

    companion object {
        const val NOMBRE: String = "AgenteCalidadCaptura"

        /**
         * Varianza del Laplaciano, implementada a mano.
         *
         * Aplica el kernel de 4 vecinos
         *
         *      0  1  0
         *      1 -4  1
         *      0  1  0
         *
         * a cada pixel interior y devuelve la varianza de las respuestas. En una
         * foto nitida hay bordes marcados y la respuesta varia mucho; en una foto
         * movida o desenfocada los bordes se suavizan y la varianza cae.
         *
         * El valor depende de la resolucion: por eso la foto siempre se reduce al
         * mismo tamano (UmbralesAgentes.LADO_ANALISIS_PX) antes de medir.
         */
        fun varianzaDelLaplaciano(imagen: ImagenGris): Double {
            val ancho = imagen.ancho
            val px = imagen.pixeles
            var suma = 0.0
            var sumaCuadrados = 0.0
            var n = 0
            for (y in 1 until imagen.alto - 1) {
                val fila = y * ancho
                for (x in 1 until ancho - 1) {
                    val i = fila + x
                    val respuesta =
                        px[i - 1] + px[i + 1] + px[i - ancho] + px[i + ancho] - 4 * px[i]
                    suma += respuesta
                    sumaCuadrados += respuesta.toDouble() * respuesta
                    n++
                }
            }
            val media = suma / n
            return (sumaCuadrados / n - media * media).coerceAtLeast(0.0)
        }

        private fun Double.f1(): String = String.format(Locale.ROOT, "%.1f", this)
        private fun Double.pct(): String = String.format(Locale.ROOT, "%.1f%%", this * 100)
    }
}
