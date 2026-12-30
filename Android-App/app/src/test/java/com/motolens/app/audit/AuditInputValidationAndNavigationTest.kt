package com.motolens.app.audit

import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.ImageValidationResult
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.domain.repository.NavigationGuard
import com.motolens.app.ml.DamagePostprocessor
import com.motolens.app.ml.ImageInputValidator
import com.motolens.app.ml.InspectionPipelineController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AuditInputValidationAndNavigationTest {

    private fun validPngHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 800,
        height = 600,
        sizeBytes = 120_000L,
        magicBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    )

    @Test
    fun audit_AND_07_03() = runTest {
        val calls = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                calls.incrementAndGet()
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.8f, 0.1f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        controller.submit("req-empty", null)
        advanceUntilIdle()

        assertEquals(0, calls.get())
        val err = controller.state.value as InspectionPipelineState.Error
        assertEquals("EMPTY_OR_CORRUPT_INPUT", err.code)
        assertTrue(err.message.isNotBlank())
    }

    @Test
    fun audit_AND_07_04() {
        val res = ImageInputValidator.validateBeforeDecode(validPngHeader())
        assertTrue(res is ImageValidationResult.Valid)
        val valid = res as ImageValidationResult.Valid
        assertEquals("PNG", valid.format)
        assertEquals(800, valid.clampedWidth)
    }

    @Test
    fun audit_AND_07_05() {
        val oversize = ImageHeaderInfo(
            width = 1200,
            height = 900,
            sizeBytes = ImageInputValidator.MAX_FILE_SIZE_BYTES + 1L,
            magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        )
        val res = ImageInputValidator.validateBeforeDecode(oversize)
        assertTrue(res is ImageValidationResult.Rejected)
        assertEquals("FILE_TOO_LARGE", (res as ImageValidationResult.Rejected).code)
    }

    @Test
    fun audit_AND_07_06() = runTest {
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.85f, 0.05f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        controller.submit("req-bad", null)
        assertTrue(controller.state.value is InspectionPipelineState.Error)

        controller.submit("req-good", validPngHeader())
        advanceUntilIdle()
        val result = controller.state.value as InspectionPipelineState.Result
        assertEquals("Dent", result.prediction.label)
    }

    @Test
    fun audit_AND_07_07() = runTest {
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.05f, 0.10f, 0.88f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        controller.submit("tap-1", validPngHeader())
        controller.submit("tap-2", validPngHeader())
        advanceUntilIdle()

        val result = controller.state.value as InspectionPipelineState.Result
        assertEquals("tap-2", result.prediction.requestId)
        assertEquals("Scratch", result.prediction.label)
    }

    @Test
    fun audit_AND_07_10() = runTest {
        val decodeInvocations = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                decodeInvocations.incrementAndGet()
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.8f, 0.1f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        val badHeader = ImageHeaderInfo(
            width = 9000,
            height = 9000,
            sizeBytes = 500_000L,
            magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        )
        controller.submit("req-huge-res", badHeader)
        advanceUntilIdle()

        assertEquals(0, decodeInvocations.get())
        val err = controller.state.value as InspectionPipelineState.Error
        assertEquals("RESOLUTION_TOO_LARGE", err.code)
    }

    @Test
    fun audit_AND_09_03() {
        val destAfterBack = NavigationGuard.resolveRoute("catalog", isAuthenticated = true)
        val publicDetail = NavigationGuard.resolveRoute("detail", isAuthenticated = false)
        assertEquals("catalog", destAfterBack)
        assertEquals("detail", publicDetail)
    }

    @Test
    fun audit_AND_09_04() {
        val stack = ArrayDeque(listOf("catalog", "detail", "inspect"))
        val popped = stack.removeLast()
        assertEquals("inspect", popped)
        assertEquals("detail", stack.last())
        assertEquals("catalog", NavigationGuard.resolveRoute(stack.first(), isAuthenticated = false))
    }

    @Test
    fun audit_AND_09_07() {
        assertEquals("catalog", NavigationGuard.resolveRoute("../admin/secret", isAuthenticated = true))
        assertEquals("catalog", NavigationGuard.resolveRoute("javascript://evil", isAuthenticated = true))
        assertEquals("catalog", NavigationGuard.resolveRoute("unknown_route", isAuthenticated = false))
    }

    @Test
    fun audit_AND_09_08() {
        val garageAnon = NavigationGuard.resolveRoute("garage", isAuthenticated = false)
        val inspectAnon = NavigationGuard.resolveRoute("inspect", isAuthenticated = false)
        assertEquals("login", garageAnon)
        assertEquals("login", inspectAnon)
        assertNotEquals("garage", garageAnon)
    }
}
