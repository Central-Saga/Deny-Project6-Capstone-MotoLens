package com.motolens.app.ml

import com.motolens.app.core.DefaultDispatcher
import com.motolens.app.core.ErrorSanitizer
import com.motolens.app.domain.model.DamageClassificationResult
import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.ImageValidationResult
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.model.ModelContractConfig
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.domain.repository.OnnxRuntimeExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ML contract preprocessing, validation, postprocessing, and concurrency pipeline
 * aligned 1:1 with `ml-contract/model_manifest.json`, `labels.txt`, and `normalization.json`.
 */
object ImageInputValidator {
    const val MIN_DIMENSION_PX = 32
    const val MAX_DIMENSION_PX = 4096
    const val MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L

    private fun ByteArray.matchesAt(offset: Int, vararg expected: Byte): Boolean {
        if (size < offset + expected.size) return false
        return expected.indices.all { idx -> this[offset + idx] == expected[idx] }
    }

    fun detectFormat(magicBytes: ByteArray): String? {
        return when {
            magicBytes.matchesAt(0, 0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) -> "JPEG"
            magicBytes.matchesAt(
                0,
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
            ) -> "PNG"
            magicBytes.matchesAt(0, 'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte()) &&
                magicBytes.matchesAt(8, 'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte()) -> "WebP"
            else -> null
        }
    }

    fun validateBeforeDecode(header: ImageHeaderInfo?): ImageValidationResult {
        if (header == null || header.sizeBytes <= 0L) {
            return ImageValidationResult.Rejected(
                code = "EMPTY_OR_CORRUPT_INPUT",
                userMessage = "Gambar kosong atau tidak dapat dibaca. Silakan ambil foto ulang."
            )
        }
        if (header.sizeBytes > MAX_FILE_SIZE_BYTES) {
            return ImageValidationResult.Rejected(
                code = "FILE_TOO_LARGE",
                userMessage = "Ukuran gambar melebihi batas 10 MB. Kompres atau ambil ulang foto."
            )
        }
        val format = detectFormat(header.magicBytes)
            ?: return ImageValidationResult.Rejected(
                code = "UNSUPPORTED_FORMAT",
                userMessage = "Format gambar tidak didukung. Gunakan JPEG, PNG, atau WebP."
            )
        if (header.width < MIN_DIMENSION_PX || header.height < MIN_DIMENSION_PX) {
            return ImageValidationResult.Rejected(
                code = "RESOLUTION_TOO_SMALL",
                userMessage = "Resolusi gambar terlalu kecil (minimal 32x32 piksel)."
            )
        }
        if (header.width > MAX_DIMENSION_PX || header.height > MAX_DIMENSION_PX) {
            return ImageValidationResult.Rejected(
                code = "RESOLUTION_TOO_LARGE",
                userMessage = "Resolusi gambar melebihi batas aman 4096x4096 piksel."
            )
        }
        return ImageValidationResult.Valid(format, header.width, header.height)
    }
}

data class LetterboxGeometry(
    val targetWidth: Int,
    val targetHeight: Int,
    val scaleRatio: Float,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val padLeft: Int,
    val padTop: Int,
    val padValue: Int
)

object ImagePreprocessor {
    const val INPUT_SIZE = 640
    const val CHANNELS = 3
    const val PAD_VALUE = 114

    fun computeLetterbox(srcWidth: Int, srcHeight: Int, targetSize: Int = INPUT_SIZE): LetterboxGeometry {
        require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be positive" }
        val ratio = min(targetSize.toFloat() / srcHeight.toFloat(), targetSize.toFloat() / srcWidth.toFloat())
        val newW = (srcWidth * ratio).roundToInt()
        val newH = (srcHeight * ratio).roundToInt()
        val padLeft = ((targetSize - newW) / 2f).roundToInt()
        val padTop = ((targetSize - newH) / 2f).roundToInt()
        return LetterboxGeometry(
            targetWidth = targetSize,
            targetHeight = targetSize,
            scaleRatio = ratio,
            resizedWidth = newW,
            resizedHeight = newH,
            padLeft = padLeft,
            padTop = padTop,
            padValue = PAD_VALUE
        )
    }

    /**
     * Converts packed RGB byte buffer (HWC) to NCHW float32 tensor normalized to [0.0, 1.0] (1/255).
     */
    fun toNormalizedNchwTensor(rgbBytes: ByteArray, width: Int, height: Int): FloatArray {
        val pixelCount = width * height
        require(rgbBytes.size == pixelCount * CHANNELS) {
            "Expected ${pixelCount * CHANNELS} RGB bytes, got ${rgbBytes.size}"
        }
        val tensor = FloatArray(CHANNELS * pixelCount)
        for (i in 0 until pixelCount) {
            val r = (rgbBytes[i * 3].toInt() and 0xFF) / 255.0f
            val g = (rgbBytes[i * 3 + 1].toInt() and 0xFF) / 255.0f
            val b = (rgbBytes[i * 3 + 2].toInt() and 0xFF) / 255.0f
            tensor[i] = r
            tensor[pixelCount + i] = g
            tensor[2 * pixelCount + i] = b
        }
        return tensor
    }

    fun exifOrientationToDegrees(exifOrientation: Int): Int {
        return when (exifOrientation) {
            6 -> 90   // ExifInterface.ORIENTATION_ROTATE_90
            3 -> 180  // ExifInterface.ORIENTATION_ROTATE_180
            8 -> 270  // ExifInterface.ORIENTATION_ROTATE_270
            else -> 0
        }
    }
}

object DamagePostprocessor {
    val CANONICAL_LABELS = listOf("Accident", "Dent", "Scratch")
    const val ABSTAIN_LABEL = "NO_DAMAGE_OR_ABSTAIN"
    const val DEFAULT_ABSTAIN_THRESHOLD = 0.35f
    const val DEFAULT_MODEL_VERSION = "optimized_v2"

    fun decodeClassScores(
        requestId: String,
        rawScores: FloatArray,
        labels: List<String> = CANONICAL_LABELS,
        abstainThreshold: Float = DEFAULT_ABSTAIN_THRESHOLD,
        modelVersion: String = DEFAULT_MODEL_VERSION
    ): DamagePrediction {
        require(rawScores.size == labels.size) {
            "Score length (${rawScores.size}) must match labels (${labels.size})"
        }
        val sanitized = rawScores.map { score ->
            if (!score.isFinite()) 0.0f else score.coerceIn(0.0f, 1.0f)
        }
        var bestIdx = 0
        var bestScore = -1.0f
        for (i in sanitized.indices) {
            if (sanitized[i] > bestScore) {
                bestScore = sanitized[i]
                bestIdx = i
            }
        }
        val clamped = bestScore.coerceIn(0.0f, 1.0f)
        val abstained = clamped < abstainThreshold
        val resolvedLabel = if (abstained) {
            ABSTAIN_LABEL
        } else {
            labels.getOrElse(bestIdx) { ABSTAIN_LABEL }
        }
        return DamagePrediction(
            requestId = requestId,
            classIndex = if (abstained) null else bestIdx,
            label = resolvedLabel,
            confidence = clamped,
            abstained = abstained,
            scores = sanitized,
            modelVersion = modelVersion
        )
    }

    fun toClassificationResult(
        prediction: DamagePrediction,
        confidenceThreshold: Float
    ): DamageClassificationResult {
        return if (prediction.abstained) {
            DamageClassificationResult.Abstained(
                reason = "Skor kepercayaan (${prediction.confidence}) di bawah ambang kontrak ($confidenceThreshold).",
                topLabel = prediction.label,
                topConfidence = prediction.confidence,
                confidenceThreshold = confidenceThreshold
            )
        } else {
            DamageClassificationResult.Classified(
                prediction = prediction,
                confidenceThreshold = confidenceThreshold
            )
        }
    }

    fun safeLabelForIndex(index: Int, labels: List<String> = CANONICAL_LABELS): String {
        return labels.getOrElse(index) { ABSTAIN_LABEL }
    }
}

/**
 * Lazy, JVM-safe Hilt-injected default [DamageInferenceEngine] executing CPU-bound
 * contract validation and scoring on [@DefaultDispatcher].
 */
@Singleton
class ContractDamageInferenceEngine internal constructor(
    private val defaultDispatcher: CoroutineDispatcher,
    private val contractProvider: suspend () -> ModelContractConfig,
    private val scoreRunner: suspend (ImageHeaderInfo, ModelContractConfig) -> FloatArray,
    private val onCloseHook: () -> Unit = {}
) : DamageInferenceEngine {

    internal constructor(
        defaultDispatcher: CoroutineDispatcher,
        scoreRunner: suspend (ImageHeaderInfo) -> FloatArray
    ) : this(
        defaultDispatcher = defaultDispatcher,
        contractProvider = { ModelContractConfig.DEFAULT },
        scoreRunner = { header, _ -> scoreRunner(header) }
    )

    @Inject
    constructor(
        runtimeExecutor: OnnxRuntimeExecutor,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
    ) : this(
        defaultDispatcher = defaultDispatcher,
        contractProvider = { runtimeExecutor.loadContractConfig() },
        scoreRunner = { _, contract ->
            val shape = contract.inputShape.toLongArray()
            val tensorSize = OnnxTensorMetadataHelper.computeElementCount(shape)
            runtimeExecutor.runInference(FloatArray(tensorSize), shape)
        },
        onCloseHook = { runtimeExecutor.close() }
    )

    private val closed = AtomicBoolean(false)

    override val isClosed: Boolean
        get() = closed.get()

    override suspend fun classify(requestId: String, header: ImageHeaderInfo): DamagePrediction =
        withContext(defaultDispatcher) {
            check(!closed.get()) { "DamageInferenceEngine sudah ditutup." }
            val validation = ImageInputValidator.validateBeforeDecode(header)
            if (validation is ImageValidationResult.Rejected) {
                throw IOException(validation.userMessage)
            }
            val contract = contractProvider()
            val rawScores = scoreRunner(header, contract)
            DamagePostprocessor.decodeClassScores(
                requestId = requestId,
                rawScores = rawScores,
                labels = contract.labels,
                abstainThreshold = contract.confidenceThreshold,
                modelVersion = contract.modelVersion
            )
        }

    override suspend fun classifyResult(
        requestId: String,
        header: ImageHeaderInfo
    ): DamageClassificationResult = withContext(defaultDispatcher) {
        if (closed.get()) {
            return@withContext DamageClassificationResult.Failed(
                errorCode = "ENGINE_CLOSED",
                message = "DamageInferenceEngine sudah ditutup."
            )
        }
        val validation = ImageInputValidator.validateBeforeDecode(header)
        if (validation is ImageValidationResult.Rejected) {
            return@withContext DamageClassificationResult.Failed(
                errorCode = validation.code,
                message = validation.userMessage
            )
        }
        try {
            val contract = contractProvider()
            val rawScores = scoreRunner(header, contract)
            val prediction = DamagePostprocessor.decodeClassScores(
                requestId = requestId,
                rawScores = rawScores,
                labels = contract.labels,
                abstainThreshold = contract.confidenceThreshold,
                modelVersion = contract.modelVersion
            )
            DamagePostprocessor.toClassificationResult(prediction, contract.confidenceThreshold)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DamageClassificationResult.Failed(
                errorCode = "INFERENCE_FAILED",
                message = ErrorSanitizer.toUserMessage(e)
            )
        }
    }

    override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction =
        classify(requestId, header)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            onCloseHook()
        }
    }
}

/**
 * Deterministic concurrency & state controller supporting:
 * - Pre-decode input validation (zero decode/engine calls on rejected inputs)
 * - Off-main-thread decode & inference via injectable [workerDispatcher]
 * - Latest-wins superseding (request B cancels A; stale A never overwrites B)
 * - Bounded concurrency & pending queue policy (`maxInFlight = 1`)
 * - Screen-exit cancellation (`onScreenExit()` prevents stale emissions)
 * - Bounded single-flight retry (`maxRetries = 2`)
 */
class InspectionPipelineController(
    private val engine: DamageInferenceEngine,
    private val scope: CoroutineScope,
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val maxRetries: Int = 2
) {

    @Inject
    constructor(
        engine: DamageInferenceEngine,
        @DefaultDispatcher workerDispatcher: CoroutineDispatcher
    ) : this(
        engine = engine,
        scope = CoroutineScope(SupervisorJob() + workerDispatcher),
        workerDispatcher = workerDispatcher,
        maxRetries = 2
    )
    private val _state = MutableStateFlow<InspectionPipelineState>(InspectionPipelineState.Idle)
    val state: StateFlow<InspectionPipelineState> = _state.asStateFlow()

    private val sequence = AtomicLong(0L)
    private val activeInFlight = AtomicInteger(0)
    private val maxObservedInFlight = AtomicInteger(0)
    private val semaphore = Semaphore(permits = 1)

    private var activeJob: Job? = null
    private var lastRequestId: String? = null
    private var lastHeader: ImageHeaderInfo? = null
    private var retryCount: Int = 0
    @Volatile
    private var screenActive: Boolean = true

    fun maxConcurrentInFlight(): Int = maxObservedInFlight.get()

    fun submit(requestId: String, header: ImageHeaderInfo?): Job? {
        if (!screenActive) return null

        val validation = ImageInputValidator.validateBeforeDecode(header)
        if (validation is ImageValidationResult.Rejected) {
            _state.value = InspectionPipelineState.Error(
                requestId = requestId,
                code = validation.code,
                message = validation.userMessage
            )
            return null
        }

        val validHeader = requireNotNull(header) { "Validated image header must not be null" }
        lastRequestId = requestId
        lastHeader = validHeader
        retryCount = 0

        return launchAttempt(requestId, validHeader)
    }

    fun retryLast(): Job? {
        val reqId = lastRequestId ?: return null
        val hdr = lastHeader ?: return null
        if (activeJob?.isActive == true) return activeJob
        if (retryCount >= maxRetries) {
            _state.value = InspectionPipelineState.Error(
                requestId = reqId,
                code = "MAX_RETRIES_EXCEEDED",
                message = "Batas percobaan ulang ($maxRetries kali) tercapai. Silakan periksa foto atau jaringan.",
                retriesExhausted = true
            )
            return null
        }
        retryCount += 1
        return launchAttempt(reqId, hdr)
    }

    private fun launchAttempt(requestId: String, header: ImageHeaderInfo): Job {
        val token = sequence.incrementAndGet()
        activeJob?.cancel()
        _state.value = InspectionPipelineState.Loading(requestId)

        val job = scope.launch {
            semaphore.acquire()
            val current = activeInFlight.incrementAndGet()
            maxObservedInFlight.updateAndGet { prev -> maxOf(prev, current) }
            try {
                if (!screenActive || token != sequence.get()) return@launch
                val prediction = withContext(workerDispatcher) {
                    engine.classify(requestId, header)
                }
                if (screenActive && token == sequence.get()) {
                    _state.value = InspectionPipelineState.Result(prediction)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                if (screenActive && token == sequence.get()) {
                    _state.value = InspectionPipelineState.Error(
                        requestId = requestId,
                        code = "IO_OR_RUNTIME_ERROR",
                        message = ErrorSanitizer.toUserMessage(e)
                    )
                }
            } catch (e: Throwable) {
                if (screenActive && token == sequence.get()) {
                    _state.value = InspectionPipelineState.Error(
                        requestId = requestId,
                        code = "INFERENCE_FAILED",
                        message = ErrorSanitizer.toUserMessage(e)
                    )
                }
            } finally {
                activeInFlight.decrementAndGet()
                semaphore.release()
            }
        }
        activeJob = job
        return job
    }

    fun reset() {
        sequence.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        lastRequestId = null
        lastHeader = null
        retryCount = 0
        _state.value = InspectionPipelineState.Idle
    }

    fun onScreenExit() {
        screenActive = false
        sequence.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
    }
}
