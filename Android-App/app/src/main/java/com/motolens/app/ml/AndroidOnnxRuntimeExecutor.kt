package com.motolens.app.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.motolens.app.core.DefaultDispatcher
import com.motolens.app.domain.repository.OnnxRuntimeExecutor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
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
 * Production ONNX Runtime Android executor (`DEV-06.03`):
 * - Lazily loads `model_manifest.json` and `model.onnx` from APK `assets/` inside `@DefaultDispatcher`
 * - Verifies `model_sha256` before constructing [OrtSession]
 * - Runs inference via [OrtEnvironment], [OrtSession], and [OnnxTensor] with `.use` resource cleanup
 * - Fail-closed: throws [ModelIntegrityException] on any integrity or runtime failure (0 dummy/random scores)
 */
@Singleton
class AndroidOnnxRuntimeExecutor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : OnnxRuntimeExecutor {

    private val sessionMutex = Mutex()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var inputName: String = DEFAULT_INPUT_NAME

    override val isClosed: Boolean
        get() = closed.get()

    private suspend fun getOrCreateSession(): OrtSession {
        session?.let { return it }
        return sessionMutex.withLock {
            session?.let { return@withLock it }
            if (closed.get()) {
                throw ModelIntegrityException("ONNX Runtime executor sudah ditutup.")
            }
            try {
                val manifestJson = context.assets.open(MANIFEST_ASSET_NAME)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val manifest = JSONObject(manifestJson)
                val modelFile = manifest.optString("model_file", DEFAULT_MODEL_ASSET_NAME)
                val expectedSha256 = manifest.optString("model_sha256", "")
                val inputsArray = manifest.optJSONArray("inputs")
                if (inputsArray != null && inputsArray.length() > 0) {
                    inputName = inputsArray.getJSONObject(0).optString("name", DEFAULT_INPUT_NAME)
                }

                val modelBytes = context.assets.open(modelFile).use { it.readBytes() }
                ModelSha256Verifier.verifyOrThrow(modelBytes, expectedSha256)

                val env = OrtEnvironment.getEnvironment()
                val options = OrtSession.SessionOptions()
                val created = env.createSession(modelBytes, options)
                session = created
                created
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModelIntegrityException) {
                throw e
            } catch (e: Exception) {
                throw ModelIntegrityException("Gagal memuat sesi ONNX Runtime dari assets APK.", e)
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
            try {
                val activeSession = getOrCreateSession()
                val env = OrtEnvironment.getEnvironment()
                OnnxTensor.createTensor(env, FloatBuffer.wrap(inputNchwTensor), shape).use { inputTensor ->
                    activeSession.run(mapOf(inputName to inputTensor)).use { result ->
                        val outputTensor = result[0] as? OnnxTensor
                            ?: throw ModelIntegrityException("Output ONNX bukan OnnxTensor yang valid.")
                        extractClassScoresFromYolov8Output(outputTensor.floatBuffer)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModelIntegrityException) {
                throw e
            } catch (e: Exception) {
                throw ModelIntegrityException("Inferensi ONNX Runtime gagal dieksekusi.", e)
            }
        }

    override fun close() {
        closed.set(true)
        try {
            session?.close()
        } catch (_: Exception) {
            // Safe cleanup on shutdown
        } finally {
            session = null
        }
    }

    companion object {
        private const val MANIFEST_ASSET_NAME = "model_manifest.json"
        private const val DEFAULT_MODEL_ASSET_NAME = "model.onnx"
        private const val DEFAULT_INPUT_NAME = "images"
        private const val NUM_CLASSES = 3
        private const val BBOX_CHANNELS = 4
        private const val TOTAL_CHANNELS = BBOX_CHANNELS + NUM_CLASSES
        private const val ANCHORS = 8400

        /**
         * Extracts max class score over anchors for channels `[4, 5, 6]` from YOLOv8 output `[1, 7, 8400]`.
         */
        internal fun extractClassScoresFromYolov8Output(buffer: FloatBuffer): FloatArray {
            val remaining = buffer.remaining()
            if (remaining < TOTAL_CHANNELS * ANCHORS) {
                throw ModelIntegrityException(
                    "Ukuran output ONNX ($remaining) lebih kecil dari kontrak (${TOTAL_CHANNELS * ANCHORS})."
                )
            }
            val data = FloatArray(remaining)
            buffer.get(data)
            val maxScores = FloatArray(NUM_CLASSES) { 0.0f }
            for (c in 0 until NUM_CLASSES) {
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
