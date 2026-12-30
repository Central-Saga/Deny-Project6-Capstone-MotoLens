package com.motolens.app.ml

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ML contract preprocessing, validation, postprocessing, and concurrency pipeline
 * aligned 1:1 with `ml-contract/model_manifest.json`, `labels.txt`, and `normalization.json`.
 */
data class ImageHeaderInfo(
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val magicBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageHeaderInfo) return false
        return width == other.width &&
            height == other.height &&
            sizeBytes == other.sizeBytes &&
            magicBytes.contentEquals(other.magicBytes)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + magicBytes.contentHashCode()
        return result
    }
}

sealed class ImageValidationResult {
    data class Valid(val format: String, val clampedWidth: Int, val clampedHeight: Int) : ImageValidationResult()
    data class Rejected(val code: String, val userMessage: String) : ImageValidationResult()
}

object ImageInputValidator {
    const val MIN_DIMENSION_PX = 32
    const val MAX_DIMENSION_PX = 4096
    const val MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L

    fun detectFormat(magicBytes: ByteArray): String? {
        if (magicBytes.size >= 3 &&
            magicBytes[0] == 0xFF.toByte() &&
            magicBytes[1] == 0xD8.toByte() &&
            magicBytes[2] == 0xFF.toByte()
        ) {
            return "JPEG"
        }
        if (magicBytes.size >= 8 &&
            magicBytes[0] == 0x89.toByte() &&
            magicBytes[1] == 0x50.toByte() &&
            magicBytes[2] == 0x4E.toByte() &&
            magicBytes[3] == 0x47.toByte() &&
            magicBytes[4] == 0x0D.toByte() &&
            magicBytes[5] == 0x0A.toByte() &&
            magicBytes[6] == 0x1A.toByte() &&
            magicBytes[7] == 0x0A.toByte()
        ) {
            return "PNG"
        }
        if (magicBytes.size >= 12 &&
            magicBytes[0] == 'R'.code.toByte() &&
            magicBytes[1] == 'I'.code.toByte() &&
            magicBytes[2] == 'F'.code.toByte() &&
            magicBytes[3] == 'F'.code.toByte() &&
            magicBytes[8] == 'W'.code.toByte() &&
            magicBytes[9] == 'E'.code.toByte() &&
            magicBytes[10] == 'B'.code.toByte() &&
            magicBytes[11] == 'P'.code.toByte()
        ) {
            return "WebP"
        }
        return null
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

data class DamagePrediction(
    val requestId: String,
    val classIndex: Int?,
    val label: String,
    val confidence: Float,
    val abstained: Boolean,
    val scores: List<Float>,
    val modelVersion: String
)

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

    fun safeLabelForIndex(index: Int, labels: List<String> = CANONICAL_LABELS): String {
        return labels.getOrElse(index) { ABSTAIN_LABEL }
    }
}

interface DamageInferenceEngine : AutoCloseable {
    val isClosed: Boolean
    suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction
}

sealed class InspectionPipelineState {
    data object Idle : InspectionPipelineState()
    data class Loading(val requestId: String) : InspectionPipelineState()
    data class Result(val prediction: DamagePrediction) : InspectionPipelineState()
    data class Error(val requestId: String, val code: String, val message: String, val retriesExhausted: Boolean = false) :
        InspectionPipelineState()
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

        val validHeader = header!!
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
                    engine.predict(requestId, header)
                }
                if (screenActive && token == sequence.get()) {
                    _state.value = InspectionPipelineState.Result(prediction)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                if (screenActive && token == sequence.get()) {
                    val safeMsg = com.motolens.app.util.ErrorSanitizer.toUserMessage(e)
                    val code = if (e is IOException) "IO_OR_RUNTIME_ERROR" else "INFERENCE_FAILED"
                    _state.value = InspectionPipelineState.Error(
                        requestId = requestId,
                        code = code,
                        message = safeMsg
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
