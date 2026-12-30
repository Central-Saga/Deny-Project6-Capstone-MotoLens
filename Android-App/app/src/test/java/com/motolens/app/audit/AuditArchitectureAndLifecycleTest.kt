package com.motolens.app.audit

import androidx.lifecycle.Lifecycle
import com.motolens.app.MainActivity
import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.ml.DamagePostprocessor
import com.motolens.app.ml.InspectionPipelineController
import com.motolens.app.ui.viewmodel.MotoLensUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AuditArchitectureAndLifecycleTest {

    private fun validJpegHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 640,
        height = 480,
        sizeBytes = 64_000L,
        magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    )

    @Test
    fun audit_AND_01_10() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        assertNotNull(activity.window.decorView)
        controller.pause().stop().destroy()
    }

    @Test
    fun audit_AND_02_10() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeEngine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(
                    requestId = requestId,
                    rawScores = floatArrayOf(0.10f, 0.85f, 0.20f)
                )
            }
            override fun close() { isClosed = true }
        }
        val pipeline = InspectionPipelineController(fakeEngine, this, dispatcher)
        pipeline.submit("req-no-activity", validJpegHeader())
        advanceUntilIdle()

        val state = pipeline.state.value
        assertTrue(state is InspectionPipelineState.Result)
        assertEquals("Dent", (state as InspectionPipelineState.Result).prediction.label)
        assertEquals(0.85f, state.prediction.confidence, 0.0001f)
    }

    @Test
    fun audit_AND_04_10() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sentinel = "FAKE_ENGINE_SENTINEL_410"
        val fakeEngine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePrediction(
                    requestId = requestId,
                    classIndex = 2,
                    label = "Scratch",
                    confidence = 0.91f,
                    abstained = false,
                    scores = listOf(0.05f, 0.12f, 0.91f),
                    modelVersion = sentinel
                )
            }
            override fun close() { isClosed = true }
        }
        val pipeline = InspectionPipelineController(fakeEngine, this, dispatcher)
        pipeline.submit("req-sentinel", validJpegHeader())
        advanceUntilIdle()

        val result = pipeline.state.value as InspectionPipelineState.Result
        assertEquals(sentinel, result.prediction.modelVersion)
        assertEquals("Scratch", result.prediction.label)
    }

    @Test
    fun audit_AND_08_02() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val rootView = controller.get().window.decorView
        assertNotNull(rootView)
        assertTrue(rootView.isAttachedToWindow)
        assertTrue(controller.get().title.isNotBlank())
        controller.pause().stop().destroy()
    }

    @Test
    fun audit_AND_10_06() {
        val uiState: MotoLensUiState = MotoLensUiState.Error(
            message = "Izin kamera diperlukan untuk mengambil foto inspeksi langsung. Buka Pengaturan untuk mengizinkan."
        )
        assertFalse(uiState.isInspecting)
        assertNotNull(uiState.errorMessage)
        assertTrue(uiState.errorMessage!!.contains("kamera", ignoreCase = true))
    }

    @Test
    fun audit_AND_10_07() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var failFirst = true
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                if (failFirst) {
                    failFirst = false
                    throw SecurityException("Camera permission revoked")
                }
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.80f, 0.10f, 0.05f))
            }
            override fun close() { isClosed = true }
        }
        val pipeline = InspectionPipelineController(engine, this, dispatcher)
        pipeline.submit("req-perm-1", validJpegHeader())
        advanceUntilIdle()
        assertTrue(pipeline.state.value is InspectionPipelineState.Error)

        pipeline.submit("req-perm-2", validJpegHeader())
        advanceUntilIdle()
        val recovered = pipeline.state.value as InspectionPipelineState.Result
        assertEquals("Accident", recovered.prediction.label)
    }
}
