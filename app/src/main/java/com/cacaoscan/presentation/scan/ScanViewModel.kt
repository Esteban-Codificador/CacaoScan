package com.cacaoscan.presentation.scan

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cacaoscan.agents.android.Clasificador
import com.cacaoscan.agents.android.ConversorEscalaGrises
import com.cacaoscan.agents.core.OrquestadorAgentes
import com.cacaoscan.agents.core.ResultadoFlujo
import com.cacaoscan.agents.core.decision.EstadoDecision
import com.cacaoscan.data.local.file.BitmapLoader
import com.cacaoscan.di.DefaultDispatcher
import com.cacaoscan.domain.model.ClassificationOrigin
import com.cacaoscan.domain.model.ClassificationOutput
import com.cacaoscan.domain.model.Confidence
import com.cacaoscan.domain.model.PodCondition
import com.cacaoscan.domain.usecase.SaveScanUseCase
import com.cacaoscan.ml.ClassificationException
import com.cacaoscan.ml.ClassifierMetadata
import com.cacaoscan.ml.PodClassifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Etapa del flujo de escaneo. */
enum class ScanStep {
    /** Esperando a que el usuario tome o elija una foto. */
    CAPTURE,

    /** Hay una imagen y el usuario decide si analizarla o repetirla. */
    PREVIEW,

    /** Control de calidad + inferencia en curso. */
    CLASSIFYING,

    /** Hay resultado definitivo disponible. */
    RESULT,

    /** El AgenteDecision no alcanzo la confianza minima ni con la segunda foto. */
    INCONCLUSIVE,
}

data class ScanUiState(
    val step: ScanStep = ScanStep.CAPTURE,
    val image: Bitmap? = null,
    val result: ClassificationOutput? = null,
    val isSaving: Boolean = false,
    val savedRecordId: Long? = null,
    val errorMessage: String? = null,
    /** true cuando el clasificador activo es el de demostracion. */
    val isSimulatedClassifier: Boolean = true,
    /**
     * AgenteCalidadCaptura rechazo la foto actual. Contiene el mensaje
     * accionable; mientras no sea null la foto no se puede analizar.
     */
    val qualityRejection: String? = null,
    /**
     * AgenteDecision pidio una segunda foto de la misma vaina. Se mantiene hasta
     * que la vaina tenga un resultado definitivo o inconcluso.
     */
    val secondPhotoRequest: String? = null,
    /** Mensaje del resultado inconcluso (step = INCONCLUSIVE). */
    val inconclusiveMessage: String? = null,
    /** Alerta informativa de posible foco, mostrada junto al resultado. */
    val focusAlert: String? = null,
) {
    val canAnalyze: Boolean
        get() = image != null && step == ScanStep.PREVIEW && qualityRejection == null
    val isSaved: Boolean get() = savedRecordId != null
    val isSecondPhoto: Boolean get() = secondPhotoRequest != null
}

/**
 * Estado del flujo de escaneo (RF01 a RF04).
 *
 * Vive en el subgrafo de navegacion, de modo que la pantalla de captura y la de
 * resultado comparten instancia. Sobrevive a los cambios de configuracion, que
 * es lo que evita perder una clasificacion en curso si el telefono gira.
 *
 * El analisis pasa por los agentes (paquete com.cacaoscan.agents):
 *
 *   Captura -> AgenteCalidadCaptura -> Clasificador -> AgenteDecision -> Pantalla
 *
 * El ViewModel no decide nada: traduce el resultado del orquestador a estados
 * de pantalla.
 */
@HiltViewModel
class ScanViewModel @Inject constructor(
    private val saveScan: SaveScanUseCase,
    private val bitmapLoader: BitmapLoader,
    private val clasificador: Clasificador,
    private val orquestador: OrquestadorAgentes,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    classifier: PodClassifier,
) : ViewModel() {

    private val classifierMetadata: ClassifierMetadata = classifier.metadata

    /**
     * Probabilidades de monilia de las fotos anteriores de la vaina en curso.
     * Vacia en la primera foto; el AgenteDecision las combina con la actual.
     */
    private val previousProbabilities = mutableListOf<Float>()

    private val _uiState = MutableStateFlow(
        ScanUiState(isSimulatedClassifier = classifierMetadata.isSimulated),
    )
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    /** Imagen elegida desde la galeria (RF02). */
    fun onImagePicked(uri: Uri) {
        loadImage { bitmapLoader.load(uri) }
    }

    /** Fotografia tomada con la camara (RF01). */
    fun onPhotoCaptured(file: File) {
        loadImage { bitmapLoader.load(file) }
    }

    /**
     * El usuario descarta la imagen y vuelve a capturar. Si habia una segunda
     * foto pendiente, el pedido se conserva: sigue siendo la misma vaina.
     */
    fun onRetake() {
        val previous = _uiState.value.image
        _uiState.update {
            it.copy(
                step = ScanStep.CAPTURE,
                image = null,
                result = null,
                savedRecordId = null,
                errorMessage = null,
                qualityRejection = null,
            )
        }
        previous?.recycle()
    }

    /** Descarta la vaina en curso (por ejemplo, tras un resultado inconcluso). */
    fun onStartOver() {
        previousProbabilities.clear()
        val previous = _uiState.value.image
        _uiState.update {
            it.copy(
                step = ScanStep.CAPTURE,
                image = null,
                result = null,
                savedRecordId = null,
                errorMessage = null,
                qualityRejection = null,
                secondPhotoRequest = null,
                inconclusiveMessage = null,
                focusAlert = null,
            )
        }
        previous?.recycle()
    }

    /** Lanza el analisis de la imagen actual (RF03) a traves de los agentes. */
    fun onAnalyze() {
        val state = _uiState.value
        val bitmap = state.image ?: return
        if (!state.canAnalyze) return

        _uiState.update { it.copy(step = ScanStep.CLASSIFYING, errorMessage = null) }
        viewModelScope.launch {
            try {
                var inferenceTimeMs = 0L
                val outcome = withContext(defaultDispatcher) {
                    val gray = ConversorEscalaGrises.convertir(bitmap)
                    orquestador.procesarFoto(gray, previousProbabilities.toList()) {
                        val start = System.nanoTime()
                        clasificador.clasificar(bitmap).also {
                            inferenceTimeMs = (System.nanoTime() - start) / NANOS_PER_MILLI
                        }
                    }
                }
                when (outcome) {
                    is ResultadoFlujo.CapturaRechazada -> _uiState.update {
                        it.copy(step = ScanStep.PREVIEW, qualityRejection = outcome.mensaje)
                    }

                    is ResultadoFlujo.Decidido -> applyDecision(outcome.estado, inferenceTimeMs)
                }
            } catch (error: ClassificationException) {
                _uiState.update {
                    it.copy(
                        step = ScanStep.PREVIEW,
                        errorMessage = "No se pudo analizar la imagen. Intente con otra fotografia.",
                    )
                }
            }
        }
    }

    /** Guarda el resultado en el historial local (RF06). */
    fun onSave() {
        val state = _uiState.value
        val output = state.result ?: return
        if (state.isSaving || state.isSaved) return

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val id = saveScan(output, state.image)
                _uiState.update { it.copy(isSaving = false, savedRecordId = id) }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = "No se pudo guardar la revision en el historial.",
                    )
                }
            }
        }
    }

    fun onErrorShown() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun applyDecision(decision: EstadoDecision, inferenceTimeMs: Long) {
        when (decision) {
            is EstadoDecision.Definitivo -> showResult(decision, inferenceTimeMs, alert = null)

            is EstadoDecision.AlertaFoco ->
                showResult(decision.definitivo, inferenceTimeMs, alert = decision.mensaje)

            is EstadoDecision.PedirSegundaFoto -> {
                previousProbabilities += decision.probabilidadMonilia
                val firstImage = _uiState.value.image
                _uiState.update {
                    it.copy(
                        step = ScanStep.CAPTURE,
                        image = null,
                        result = null,
                        secondPhotoRequest = decision.mensaje,
                    )
                }
                firstImage?.recycle()
            }

            is EstadoDecision.Inconcluso -> {
                previousProbabilities.clear()
                _uiState.update {
                    it.copy(
                        step = ScanStep.INCONCLUSIVE,
                        result = null,
                        secondPhotoRequest = null,
                        inconclusiveMessage = decision.mensaje,
                    )
                }
            }
        }
    }

    private fun showResult(
        decision: EstadoDecision.Definitivo,
        inferenceTimeMs: Long,
        alert: String?,
    ) {
        previousProbabilities.clear()
        _uiState.update {
            it.copy(
                step = ScanStep.RESULT,
                result = decision.toClassificationOutput(inferenceTimeMs, classifierMetadata),
                secondPhotoRequest = null,
                focusAlert = alert,
            )
        }
    }

    private fun loadImage(source: suspend () -> Bitmap) {
        viewModelScope.launch {
            val previous = _uiState.value.image
            try {
                val bitmap = source()
                _uiState.update {
                    it.copy(
                        step = ScanStep.PREVIEW,
                        image = bitmap,
                        result = null,
                        savedRecordId = null,
                        errorMessage = null,
                        qualityRejection = null,
                    )
                }
                previous?.recycle()
            } catch (error: IOException) {
                _uiState.update {
                    it.copy(errorMessage = "No se pudo abrir la imagen seleccionada.")
                }
            }
        }
    }

    override fun onCleared() {
        _uiState.value.image?.recycle()
        super.onCleared()
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

/**
 * Convierte la decision definitiva del agente al modelo de resultado que ya
 * usan la pantalla de resultado y el historial. Si hubo dos fotos, la
 * probabilidad es la combinada.
 */
private fun EstadoDecision.Definitivo.toClassificationOutput(
    inferenceTimeMs: Long,
    metadata: ClassifierMetadata,
): ClassificationOutput = ClassificationOutput(
    condition = condicion,
    confidence = Confidence.ofFraction(confianza),
    probabilities = mapOf(
        PodCondition.HEALTHY to Confidence.ofFraction(1f - probabilidadMonilia),
        PodCondition.MONILIA_AFFECTED to Confidence.ofFraction(probabilidadMonilia),
    ),
    inferenceTimeMs = inferenceTimeMs,
    origin = if (metadata.isSimulated) {
        ClassificationOrigin.SIMULATION
    } else {
        ClassificationOrigin.TRAINED_MODEL
    },
    modelVersion = metadata.modelVersion,
)
