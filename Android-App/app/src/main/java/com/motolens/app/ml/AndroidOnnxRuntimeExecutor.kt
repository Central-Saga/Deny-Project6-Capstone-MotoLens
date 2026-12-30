package com.motolens.app.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.motolens.app.core.DefaultDispatcher
import com.motolens.app.domain.model.ModelContractConfig
import com.motolens.app.domain.repository.OnnxRuntimeExecutor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown when on-device ONNX model assets are missing, corrupted, fail SHA-256 verification,
 * or fail during real ONNX Runtime session execution (strict fail-closed, zero dummy fallback).
 */
class ModelIntegrityException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Verifies ONNX model bytes against the canonical SHA-256 digest declared in `model_manifest.json`.
 */
object ModelSha256Verifier {
    private val sha256HexRegex = Regex("^[0-9a-f]{64}$")

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    fun verifyOrThrow(modelBytes: ByteArray, expectedSha256: String) {
        if (modelBytes.isEmpty()) {
            throw ModelIntegrityException("Berkas model ONNX kosong.")
        }
        val normalizedExpected = expectedSha256.trim().lowercase()
        if (!sha256HexRegex.matches(normalizedExpected)) {
            throw ModelIntegrityException("Format model_sha256 pada manifest tidak valid.")
        }
        val actual = computeSha256Hex(modelBytes)
        if (actual != normalizedExpected) {
            throw ModelIntegrityException(
                "Integritas model ONNX gagal: SHA-256 tidak cocok dengan model_manifest.json."
            )
        }
    }
}

/**
 * Pure-Kotlin parser for `assets/model_manifest.json` so tensor contract shape, labels,
 * and confidence/abstain threshold are read directly from the manifest without magic numbers.
 */
object ManifestContractParser {

    fun parse(manifestJson: String): ModelContractConfig {
        try {
            val root = JsonParser.parseString(manifestJson).asJsonObject
            val modelFile = requireNonBlank(root.get("model_file")?.asString, "model_file")
            val modelSha256 = root.get("model_sha256")?.asString?.trim().orEmpty()
            val modelVersion = root.get("model_version")?.asString?.takeIf { it.isNotBlank() }
                ?: ModelContractConfig.DEFAULT.modelVersion

            val (inputName, inputShape) = parseFirstInputSpec(root)
            val labels = parseLabels(root)
            val (confidenceThreshold, abstainLabel) = parseAbstainConfig(root)

            return ModelContractConfig(
                modelFile = modelFile,
                modelSha256 = modelSha256,
                modelVersion = modelVersion,
                inputName = inputName,
                inputShape = inputShape,
                labels = labels,
                confidenceThreshold = confidenceThreshold,
                abstainLabel = abstainLabel
            )
        } catch (e: ModelIntegrityException) {
            throw e
        } catch (e: Exception) {
            throw ModelIntegrityException("Gagal mem-parsing model_manifest.json.", e)
        }
    }

    private fun requireNonBlank(value: String?, fieldName: String): String {
        return value?.takeIf { it.isNotBlank() }
            ?: throw ModelIntegrityException("$fieldName tidak ditemukan pada model_manifest.json.")
    }

    private fun parseFirstInputSpec(root: JsonObject): Pair<String, List<Long>> {
        val inputsArray = root.getAsJsonArray("inputs")
            ?.takeIf { it.size() > 0 }
            ?: throw ModelIntegrityException("inputs tidak ditemukan atau kosong pada model_manifest.json.")
        val firstInput = inputsArray[0].asJsonObject
        val inputName = firstInput.get("name")?.asString?.takeIf { it.isNotBlank() }
            ?: ModelContractConfig.DEFAULT.inputName
        val inputShape = firstInput.getAsJsonArray("shape")
            ?.map { it.asLong }
            ?.takeIf { it.isNotEmpty() }
            ?: throw ModelIntegrityException("inputs[0].shape tidak ditemukan atau kosong pada model_manifest.json.")
        return inputName to inputShape
    }

    private fun parseLabels(root: JsonObject): List<String> {
        return root.getAsJsonArray("class_names")
            ?.map { it.asString }
            ?.filter { it.isNotBlank() }
            ?.takeIf { it.isNotEmpty() }
            ?: throw ModelIntegrityException("class_names tidak ditemukan atau kosong pada model_manifest.json.")
    }

    private fun parseAbstainConfig(root: JsonObject): Pair<Float, String> {
        val abstainObj = root.getAsJsonObject("abstain")
        val postprocThreshold = root.getAsJsonArray("outputs")
            ?.takeIf { it.size() > 0 }
            ?.get(0)?.asJsonObject
            ?.getAsJsonObject("postprocessing")
            ?.get("confidence_threshold")
            ?.asFloat
        val threshold = abstainObj?.get("abstain_threshold")?.asFloat
            ?: postprocThreshold
            ?: throw ModelIntegrityException("Ambang confidence/abstain tidak ditemukan pada model_manifest.json.")
        if (!threshold.isFinite() || threshold <= 0.0f || threshold >= 1.0f) {
            throw ModelIntegrityException("Ambang confidence/abstain di manifest tidak valid: $threshold")
        }
        val abstainLabel = abstainObj?.get("abstain_label")?.asString?.takeIf { it.isNotBlank() }
            ?: ModelContractConfig.DEFAULT.abstainLabel
        return threshold to abstainLabel
    }
}

/**
 * Computes and validates concrete ONNX input tensor shape and buffer capacity
 * directly from runtime tensor metadata (`TensorInfo.shape`), without magic numbers (`DEV-03.03`).
 */
object OnnxTensorMetadataHelper {

    fun resolveConcreteInputShape(
        rawRuntimeShape: LongArray,
        expectedContractShape: LongArray
    ): LongArray {
        if (rawRuntimeShape.isEmpty() || rawRuntimeShape.size != expectedContractShape.size) {
            throw ModelIntegrityException(
                "Rank tensor input runtime (${rawRuntimeShape.size}) tidak cocok dengan kontrak " +
                    "(${expectedContractShape.size})."
            )
        }
        val resolved = LongArray(rawRuntimeShape.size)
        for (idx in rawRuntimeShape.indices) {
            val rawDim = rawRuntimeShape[idx]
            val concreteDim = if (idx == 0 && rawDim <= 0L) 1L else rawDim
            if (concreteDim <= 0L) {
                throw ModelIntegrityException("Dimensi tensor input pada indeks $idx tidak valid: $rawDim")
            }
            val expectedDim = expectedContractShape[idx]
            if (expectedDim > 0L && concreteDim != expectedDim) {
                throw ModelIntegrityException(
                    "Dimensi tensor input indeks $idx ($concreteDim) tidak cocok dengan kontrak ($expectedDim)."
                )
            }
            resolved[idx] = concreteDim
        }
        return resolved
    }

    fun computeElementCount(concreteShape: LongArray): Int {
        if (concreteShape.isEmpty()) {
            throw ModelIntegrityException("Shape tensor input kosong.")
        }
        var total = 1L
        for (dim in concreteShape) {
            if (dim <= 0L) {
                throw ModelIntegrityException("Dimensi shape tensor tidak positif: $dim")
            }
            if (total > Int.MAX_VALUE.toLong() / dim) {
                throw ModelIntegrityException("Kapasitas buffer tensor melebihi batas aman Int.")
            }
            total *= dim
        }
        return total.toInt()
    }

    fun validateInputBufferSize(actualLength: Int, concreteShape: LongArray): Int {
        val expectedElements = computeElementCount(concreteShape)
        if (actualLength != expectedElements) {
            throw ModelIntegrityException(
                "Ukuran buffer input ($actualLength) tidak cocok dengan kapasitas metadata ($expectedElements)."
            )
        }
        return expectedElements
    }
}

/**
 * Single production ONNX Runtime Android adapter (`AND-04.08`, `DEV-03.01`, `DEV-03.03`, `DEV-06.03`):
 * - Exclusive holder of `ai.onnxruntime.*` imports in `src/main/`
 * - Implements domain interface [OnnxRuntimeExecutor] (`Closeable`) with idempotent non-blocking [close]
 * - Serializes lazy init, tensor metadata inspection, `session.run(...)`, and cleanup with [Mutex] (0 `runBlocking`)
 * - Computes tensor shape & buffer capacity from `session.inputInfo` (`TensorInfo.shape`) and reads
 *   confidence threshold from `assets/model_manifest.json`
 * - Fail-closed: throws [ModelIntegrityException] on any integrity or runtime failure (0 dummy/random scores)
 */
@Singleton
class AndroidOnnxRuntimeExecutor internal constructor(
    private val manifestLoader: () -> String,
    private val modelAssetLoader: (String) -> ByteArray,
    private val defaultDispatcher: CoroutineDispatcher,
    private val customSessionExecutor: (suspend (FloatArray, LongArray, ModelContractConfig) -> FloatArray)?
) : OnnxRuntimeExecutor {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
    ) : this(
        manifestLoader = {
            context.assets.open(MANIFEST_ASSET_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        },
        modelAssetLoader = { modelFile ->
            context.assets.open(modelFile).use { it.readBytes() }
        },
        defaultDispatcher = defaultDispatcher,
        customSessionExecutor = null
    )

    private val engineMutex = Mutex()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var cachedContract: ModelContractConfig? = null

    override val isClosed: Boolean
        get() = closed.get()

    private fun closeSessionLocked() {
        try {
            session?.close()
        } catch (_: Exception) {
            // Safe cleanup on shutdown
        } finally {
            session = null
        }
    }

    private fun loadContractLocked(): ModelContractConfig {
        cachedContract?.let { return it }
        val manifestJson = manifestLoader()
        val parsed = ManifestContractParser.parse(manifestJson)
        cachedContract = parsed
        return parsed
    }

    private fun getOrCreateSessionLocked(contract: ModelContractConfig): OrtSession {
        session?.let { return it }
        if (closed.get()) {
            throw ModelIntegrityException("ONNX Runtime executor sudah ditutup.")
        }
        val modelBytes = modelAssetLoader(contract.modelFile)
        ModelSha256Verifier.verifyOrThrow(modelBytes, contract.modelSha256)

        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions()
        val created = env.createSession(modelBytes, options)
        session = created
        return created
    }

    override suspend fun loadContractConfig(): ModelContractConfig = withContext(defaultDispatcher) {
        engineMutex.withLock {
            try {
                if (closed.get()) {
                    throw ModelIntegrityException("ONNX Runtime executor sudah ditutup.")
                }
                loadContractLocked()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModelIntegrityException) {
                throw e
            } catch (e: Exception) {
                throw ModelIntegrityException("Gagal membaca model_manifest.json dari assets APK.", e)
            } finally {
                if (closed.get()) {
                    closeSessionLocked()
                }
            }
        }
    }

    override suspend fun runInference(inputNchwTensor: FloatArray, shape: LongArray): FloatArray =
        withContext(defaultDispatcher) {
            if (closed.get()) {
                throw ModelIntegrityException("ONNX Runtime executor sudah ditutup.")
            }
            if (inputNchwTensor.isEmpty() || shape.isEmpty()) {
                throw ModelIntegrityException("Tensor input ONNX kosong atau shape tidak valid.")
            }
            engineMutex.withLock {
                try {
                    if (closed.get()) {
                        throw ModelIntegrityException("ONNX Runtime executor sudah ditutup.")
                    }
                    val contract = loadContractLocked()
                    val customRunner = customSessionExecutor
                    if (customRunner != null) {
                        val concreteShape = OnnxTensorMetadataHelper.resolveConcreteInputShape(
                            rawRuntimeShape = shape,
                            expectedContractShape = contract.inputShape.toLongArray()
                        )
                        OnnxTensorMetadataHelper.validateInputBufferSize(
                            actualLength = inputNchwTensor.size,
                            concreteShape = concreteShape
                        )
                        return@withLock customRunner(inputNchwTensor, concreteShape, contract)
                    }

                    val activeSession = getOrCreateSessionLocked(contract)
                    val inputEntry = activeSession.inputInfo.entries.firstOrNull()
                        ?: throw ModelIntegrityException("Metadata inputInfo ONNX Runtime kosong.")
                    val runtimeInputName = inputEntry.key
                    val tensorInfo = inputEntry.value.info as? TensorInfo
                        ?: throw ModelIntegrityException("Metadata input ONNX bukan TensorInfo.")
                    val concreteShape = OnnxTensorMetadataHelper.resolveConcreteInputShape(
                        rawRuntimeShape = tensorInfo.shape,
                        expectedContractShape = contract.inputShape.toLongArray()
                    )
                    OnnxTensorMetadataHelper.validateInputBufferSize(
                        actualLength = inputNchwTensor.size,
                        concreteShape = concreteShape
                    )

                    val env = OrtEnvironment.getEnvironment()
                    val inputBuffer = FloatBuffer.wrap(inputNchwTensor)
                    OnnxTensor.createTensor(env, inputBuffer, concreteShape).use { inputTensor ->
                        activeSession.run(mapOf(runtimeInputName to inputTensor)).use { result ->
                            val outputTensor = result[0] as? OnnxTensor
                                ?: throw ModelIntegrityException("Output ONNX bukan OnnxTensor yang valid.")
                            extractClassScoresFromYolov8Output(outputTensor.floatBuffer, contract.labels.size)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ModelIntegrityException) {
                    throw e
                } catch (e: Exception) {
                    throw ModelIntegrityException("Inferensi ONNX Runtime gagal dieksekusi.", e)
                } finally {
                    if (closed.get()) {
                        closeSessionLocked()
                    }
                }
            }
        }

    override fun close() {
        closed.set(true)
        if (engineMutex.tryLock()) {
            try {
                closeSessionLocked()
            } finally {
                engineMutex.unlock()
            }
        }
    }

    companion object {
        private const val MANIFEST_ASSET_NAME = "model_manifest.json"
        private const val BBOX_CHANNELS = 4
        private const val ANCHORS = 8400

        /**
         * Extracts max class score over anchors for class channels `[4..4+numClasses-1]`
         * from YOLOv8 output `[1, 4 + numClasses, 8400]`.
         */
        internal fun extractClassScoresFromYolov8Output(
            buffer: FloatBuffer,
            numClasses: Int = ModelContractConfig.DEFAULT.labels.size
        ): FloatArray {
            val totalChannels = BBOX_CHANNELS + numClasses
            val remaining = buffer.remaining()
            if (remaining < totalChannels * ANCHORS) {
                throw ModelIntegrityException(
                    "Ukuran output ONNX ($remaining) lebih kecil dari kontrak (${totalChannels * ANCHORS})."
                )
            }
            val data = FloatArray(remaining)
            buffer.get(data)
            val maxScores = FloatArray(numClasses) { 0.0f }
            for (c in 0 until numClasses) {
                val channelOffset = (BBOX_CHANNELS + c) * ANCHORS
                var best = 0.0f
                for (a in 0 until ANCHORS) {
                    val value = data[channelOffset + a]
                    if (value.isFinite() && value > best) {
                        best = value
                    }
                }
                maxScores[c] = best
            }
            return maxScores
        }
    }
}
