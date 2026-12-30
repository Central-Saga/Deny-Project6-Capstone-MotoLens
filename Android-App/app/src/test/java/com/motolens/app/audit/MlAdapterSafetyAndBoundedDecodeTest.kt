package com.motolens.app.audit

import com.motolens.app.core.ImageCompressor
import com.motolens.app.domain.model.DamageClassificationResult
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.ModelContractConfig
import com.motolens.app.ml.AndroidOnnxRuntimeExecutor
import com.motolens.app.ml.ContractDamageInferenceEngine
import com.motolens.app.ml.ManifestContractParser
import com.motolens.app.ml.ModelIntegrityException
import com.motolens.app.ml.OnnxTensorMetadataHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Behavioral verification for Issue #32 (`AND-04.08`, `DEV-03.01`, `DEV-03.03`, `AND-02.06`, `IMG-03.02`):
 * - Tensor metadata shape resolution (`-1L` dynamic batch -> `1L`), buffer capacity validation, and manifest parsing
 * - Idempotent non-blocking `close()` with fail-closed post-close rejection
 * - `Mutex` serialization proving zero concurrent overlap during execution (deterministic, non-blocking)
 * - Domain sealed `DamageClassificationResult` (`Classified`, `Abstained`, `Failed`)
 * - Bounded image decode checks (`validateSourceSizeBytes`, `validateBoundsBeforeDecode`, power-of-2 `inSampleSize`)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MlAdapterSafetyAndBoundedDecodeTest {

    private fun resolveManifestFile(): File {
        val candidates = listOf(
            File("../ml-contract/model_manifest.json"),
            File("ml-contract/model_manifest.json"),
            File("../../ml-contract/model_manifest.json")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate ml-contract/model_manifest.json from ${File(".").absolutePath}")
    }

    private fun validHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 640,
        height = 480,
        sizeBytes = 64_000L,
        magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    )

    @Test
    fun manifestParserReadsRealConfidenceThresholdAndTensorMetadataHelperValidatesShapes() {
        val manifestJson = resolveManifestFile().readText(Charsets.UTF_8)
        val config = ManifestContractParser.parse(manifestJson)

        assertEquals("model.onnx", config.modelFile)
        assertEquals("images", config.inputName)
        assertEquals(listOf(1L, 3L, 640L, 640L), config.inputShape)
        assertEquals(listOf("Accident", "Dent", "Scratch"), config.labels)
        assertEquals(0.35f, config.confidenceThreshold, 1e-6f)
        assertEquals("NO_DAMAGE_OR_ABSTAIN", config.abstainLabel)

        val resolved = OnnxTensorMetadataHelper.resolveConcreteInputShape(
            rawRuntimeShape = longArrayOf(-1L, 3L, 640L, 640L),
            expectedContractShape = config.inputShape.toLongArray()
        )
        assertArrayEquals(longArrayOf(1L, 3L, 640L, 640L), resolved)

        val expectedCount = OnnxTensorMetadataHelper.computeElementCount(resolved)
        assertEquals(3 * 640 * 640, expectedCount)
        assertEquals(expectedCount, OnnxTensorMetadataHelper.validateInputBufferSize(expectedCount, resolved))

        var mismatchRejected = false
        try {
            OnnxTensorMetadataHelper.validateInputBufferSize(expectedCount - 1, resolved)
        } catch (_: ModelIntegrityException) {
            mismatchRejected = true
        }
        assertTrue("Mismatched buffer capacity must fail closed", mismatchRejected)

        var badDimRejected = false
        try {
            OnnxTensorMetadataHelper.resolveConcreteInputShape(
                rawRuntimeShape = longArrayOf(1L, 3L, 320L, 320L),
                expectedContractShape = config.inputShape.toLongArray()
            )
        } catch (_: ModelIntegrityException) {
            badDimRejected = true
        }
        assertTrue("Mismatched tensor spatial dimensions must fail closed", badDimRejected)
    }

    @Test
    fun adapterCloseIsIdempotentAndFailsClosedOnSubsequentInference() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manifestJson = resolveManifestFile().readText(Charsets.UTF_8)
        val executor = AndroidOnnxRuntimeExecutor(
            manifestLoader = { manifestJson },
            modelAssetLoader = { ByteArray(0) },
            defaultDispatcher = dispatcher,
            customSessionExecutor = { _, _, _ -> floatArrayOf(0.8f, 0.1f, 0.1f) }
        )

        executor.close()
        executor.close()
        assertTrue("Adapter must report isClosed=true after idempotent close()", executor.isClosed)

        var rejectedAfterClose = false
        try {
            executor.runInference(FloatArray(3 * 640 * 640), longArrayOf(1L, 3L, 640L, 640L))
        } catch (_: ModelIntegrityException) {
            rejectedAfterClose = true
        }
        assertTrue("Adapter must fail closed after close()", rejectedAfterClose)
    }

    @Test
    fun adapterMutexSerializesConcurrentInferenceCallsWithZeroOverlap() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val smallManifest = """
            {
              "model_file": "model.onnx",
              "model_sha256": "${"a".repeat(64)}",
              "model_version": "test_v1",
              "inputs": [{"name": "images", "shape": [1, 3, 4, 4]}],
              "class_names": ["Accident", "Dent", "Scratch"],
              "abstain": {"abstain_threshold": 0.35, "abstain_label": "NO_DAMAGE_OR_ABSTAIN"}
            }
        """.trimIndent()

        val activeInFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val callIndex = AtomicInteger(0)

        val executor = AndroidOnnxRuntimeExecutor(
            manifestLoader = { smallManifest },
            modelAssetLoader = { ByteArray(0) },
            defaultDispatcher = dispatcher,
            customSessionExecutor = { _, _, _ ->
                val current = activeInFlight.incrementAndGet()
                maxConcurrent.updateAndGet { prev -> maxOf(prev, current) }
                try {
                    if (callIndex.getAndIncrement() == 0) {
                        firstEntered.complete(Unit)
                        releaseFirst.await()
                    }
                    floatArrayOf(0.82f, 0.10f, 0.08f)
                } finally {
                    activeInFlight.decrementAndGet()
                }
            }
        )

        val tensor = FloatArray(3 * 4 * 4)
        val shape = longArrayOf(-1L, 3L, 4L, 4L)

        val first = async { executor.runInference(tensor, shape) }
        val second = async { executor.runInference(tensor, shape) }
        advanceUntilIdle()
        firstEntered.await()
        assertEquals(1, activeInFlight.get())

        releaseFirst.complete(Unit)
        advanceUntilIdle()

        val out1 = first.await()
        val out2 = second.await()
        assertEquals(1, maxConcurrent.get())
        assertEquals(3, out1.size)
        assertEquals(3, out2.size)
    }

    @Test
    fun classifyResultReturnsAllThreeSealedDomainBranchesUsingManifestThreshold() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manifestConfig = ManifestContractParser.parse(resolveManifestFile().readText(Charsets.UTF_8))

        val classifiedEngine = ContractDamageInferenceEngine(
            defaultDispatcher = dispatcher,
            contractProvider = { manifestConfig },
            scoreRunner = { _, _ -> floatArrayOf(0.12f, 0.78f, 0.10f) }
        )
        val classified = classifiedEngine.classifyResult("req-classified", validHeader())
        assertTrue("High confidence must return Classified", classified is DamageClassificationResult.Classified)
        val classifiedTyped = classified as DamageClassificationResult.Classified
        assertEquals("Dent", classifiedTyped.prediction.label)
        assertEquals(manifestConfig.confidenceThreshold, classifiedTyped.confidenceThreshold, 1e-6f)

        val abstainedEngine = ContractDamageInferenceEngine(
            defaultDispatcher = dispatcher,
            contractProvider = { manifestConfig },
            scoreRunner = { _, _ -> floatArrayOf(0.20f, 0.18f, 0.15f) }
        )
        val abstained = abstainedEngine.classifyResult("req-abstained", validHeader())
        assertTrue("Low confidence must return Abstained", abstained is DamageClassificationResult.Abstained)
        val abstainedTyped = abstained as DamageClassificationResult.Abstained
        assertEquals(manifestConfig.confidenceThreshold, abstainedTyped.confidenceThreshold, 1e-6f)

        val failingEngine = ContractDamageInferenceEngine(
            defaultDispatcher = dispatcher,
            contractProvider = { ModelContractConfig.DEFAULT },
            scoreRunner = { _, _ -> throw ModelIntegrityException("Simulasi gagal runtime") }
        )
        val failed = failingEngine.classifyResult("req-failed", validHeader())
        assertTrue("Runtime error must return Failed", failed is DamageClassificationResult.Failed)
        val failedTyped = failed as DamageClassificationResult.Failed
        assertEquals("INFERENCE_FAILED", failedTyped.errorCode)
    }

    @Test
    fun imageCompressorEnforcesBoundedDecodeLimitsAndPowerOfTwoSampleSize() {
        var emptyRejected = false
        try {
            ImageCompressor.validateSourceSizeBytes(0L)
        } catch (_: IOException) {
            emptyRejected = true
        }
        assertTrue("Zero-byte input must be rejected", emptyRejected)

        var oversizeBytesRejected = false
        try {
            ImageCompressor.validateSourceSizeBytes(ImageCompressor.MAX_SOURCE_FILE_BYTES + 1L)
        } catch (_: IOException) {
            oversizeBytesRejected = true
        }
        assertTrue("Input exceeding MAX_SOURCE_FILE_BYTES must be rejected", oversizeBytesRejected)

        var oversizeDimRejected = false
        try {
            ImageCompressor.validateBoundsBeforeDecode(ImageCompressor.MAX_SOURCE_DIMENSION_PX + 1, 1000)
        } catch (_: IOException) {
            oversizeDimRejected = true
        }
        assertTrue("Input exceeding MAX_SOURCE_DIMENSION_PX must be rejected", oversizeDimRejected)

        var oversizePixelsRejected = false
        try {
            ImageCompressor.validateBoundsBeforeDecode(7000, 7000)
        } catch (_: IOException) {
            oversizePixelsRejected = true
        }
        assertTrue("Input exceeding MAX_SOURCE_PIXELS must be rejected", oversizePixelsRejected)

        assertEquals(1, ImageCompressor.computePowerOfTwoSampleSize(1200, 900, 1600))
        assertEquals(2, ImageCompressor.computePowerOfTwoSampleSize(3200, 2400, 1600))
        assertEquals(4, ImageCompressor.computePowerOfTwoSampleSize(6400, 4800, 1600))
    }
}
