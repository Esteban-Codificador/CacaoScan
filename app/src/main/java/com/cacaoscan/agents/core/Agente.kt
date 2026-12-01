package com.cacaoscan.agents.core

/**
 * Agente inteligente reactivo basado en reglas.
 *
 * Sigue el ciclo clasico percibir -> decidir -> actuar:
 *
 *  - [percibir] lee el entorno (la foto, la salida del clasificador, el
 *    historial) y lo resume en una percepcion medible.
 *  - [decidir] aplica reglas fijas sobre la percepcion. No hay aprendizaje ni
 *    modelos: los umbrales viven en [UmbralesAgentes].
 *  - [actuar] traduce la decision en algo que el resto de la app puede usar
 *    (un estado para la interfaz) y en los registros para la tabla agent_log.
 *
 * Son agentes REACTIVOS: no guardan estado interno entre ciclos. Cada instancia
 * se crea con el estimulo que debe procesar y se descarta despues; todo lo que
 * "recuerdan" (el historial) les llega como parte de la percepcion. Eso los hace
 * deterministas y faciles de probar.
 *
 * Este paquete es Kotlin puro: no depende de Android.
 *
 * @param P tipo de la percepcion.
 * @param D tipo de la decision.
 * @param A tipo de la accion.
 */
interface Agente<P, D, A> {

    /** Nombre con el que el agente firma sus registros en agent_log. */
    val nombre: String

    fun percibir(): P

    fun decidir(percepcion: P): D

    fun actuar(decision: D): A
}

/** Ejecuta un ciclo completo percibir -> decidir -> actuar. */
fun <P, D, A> Agente<P, D, A>.ejecutarCiclo(): A = actuar(decidir(percibir()))
