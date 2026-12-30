package com.motolens.app.audit

import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.repository.OnnxRuntimeExecutor
import com.motolens.app.ml.ContractDamageInferenceEngine
import com.motolens.app.ml.ModelIntegrityException
import com.motolens.app.ml.ModelSha256Verifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioral verification for `DEV-06.03`:
 * proves SHA-256 verification and ONNX runtime failures fail closed without dummy/random predictions,
 * and CancellationException propagates cleanly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnnxModelIntegrityAndFailClosedTest {

    private fun validHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 640,
        height = 480,
        sizeBytes = 64_000L,
        magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    )

    @Test
    fun sha256VerifierRejectsCorruptOrMismatchedModelBytesAndAcceptsValidDigest() {
        val sampleBytes = "motolens-onnx-integrity-test".toByteArray(Charsets.UTF_8)
        val expectedDigest = ModelSha256Verifier.computeSha256Hex(sampleBytes)
        assertEquals(64, expectedDigest.length)
        ModelSha256Verifier.verifyOrThrow(sampleBytes, expectedDigest)

        var mismatchRejected = false
        try {
            ModelSha256Verifier.verifyOrThrow(sampleBytes, "0".repeat(64))
        } catch (_: ModelIntegrityException) {
            mismatchRejected = true
        }
        assertTrue("Mismatched SHA-256 must throw ModelIntegrityException", mismatchRejected)

        var emptyRejected = false
        try {
            ModelSha256Verifier.verifyOrThrow(ByteArray(0), expectedDigest)
        } catch (_: ModelIntegrityException) {
            emptyRejected = true
        }
        assertTrue("Empty model bytes must throw ModelIntegrityException", emptyRejected)
    }

    @Test
    fun classifyFailsClosedOnOnnxRuntimeFailureAndPropagatesCancellation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val failingExecutor = object : OnnxRuntimeExecutor {
            override val isClosed: Boolean = false
            override suspend fun runInference(inputNchwTensor: FloatArray, shape: LongArray): FloatArray {
                throw ModelIntegrityException("Simulasi aset ONNX korup")
            }
            override fun close() = Unit
        }
        val failingEngine = ContractDamageInferenceEngine(failingExecutor, dispatcher)
        var failedClosed = false
        try {
            failingEngine.classify("req-fail-closed", validHeader())
        } catch (_: ModelIntegrityException) {
            failedClosed = true
        }
        assertTrue("Engine must fail closed when ONNX runtime fails", failedClosed)

        val cancellingExecutor = object : OnnxRuntimeExecutor {
            override val isClosed: Boolean = false
            override suspend fun runInference(inputNchwTensor: FloatArray, shape: LongArray): FloatArray {
                throw CancellationException("ONNX_CANCEL_30")
            }
            override fun close() = Unit
        }
        val cancellingEngine = ContractDamageInferenceEngine(cancellingExecutor, dispatcher)
        var cancelled = false
        try {
            cancellingEngine.classify("req-cancel-onnx", validHeader())
        } catch (ce: CancellationException) {
            cancelled = ce.message == "ONNX_CANCEL_30"
        }
        assertTrue("CancellationException from ONNX runtime must propagate", cancelled)
    }
}
