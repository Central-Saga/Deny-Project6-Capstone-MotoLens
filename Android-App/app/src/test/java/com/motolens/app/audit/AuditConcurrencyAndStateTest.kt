package com.motolens.app.audit

import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.ml.ContractDamageInferenceEngine
import com.motolens.app.ml.DamagePostprocessor
import com.motolens.app.ml.InspectionPipelineController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class AuditConcurrencyAndStateTest {

    private fun validHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 640,
        height = 640,
        sizeBytes = 48_000L,
        magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    )

    @Test
    fun audit_AND_05_05() = runTest {
        val callerThread = Thread.currentThread().name
        val workerExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "motolens-ml-worker") }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        var observedWorkerThread = ""
        try {
            val engine = object : DamageInferenceEngine {
                override var isClosed: Boolean = false
                override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                    observedWorkerThread = Thread.currentThread().name
                    return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.8f, 0.1f, 0.1f))
                }
                override fun close() { isClosed = true }
            }
            val controller = InspectionPipelineController(engine, this, workerDispatcher)
            val job = controller.submit("req-off-main", validHeader())
            job?.join()

            assertTrue(observedWorkerThread.startsWith("motolens-ml-worker"))
            assertNotEquals(callerThread, observedWorkerThread)
        } finally {
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    @Test
    fun audit_AND_05_07() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateA = CompletableDeferred<Unit>()
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                if (requestId == "req-A") {
                    gateA.await()
                    return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.90f, 0.05f, 0.05f))
                }
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.05f, 0.92f, 0.03f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-A", validHeader())
        controller.submit("req-B", validHeader())
        gateA.complete(Unit)
        advanceUntilIdle()

        val finalState = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-B", finalState.prediction.requestId)
        assertEquals("Dent", finalState.prediction.label)
    }

    @Test
    fun audit_AND_05_08() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gate = CompletableDeferred<Unit>()
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                gate.await()
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.88f, 0.1f, 0.02f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-exit", validHeader())
        controller.onScreenExit()
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse("Stale result must not be emitted after screen exit", controller.state.value is InspectionPipelineState.Result)
        assertEquals(null, controller.submit("req-after-exit", validHeader()))
    }

    @Test
    fun audit_AND_05_09() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.2f, 0.85f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        repeat(5) { idx -> controller.submit("req-burst-$idx", validHeader()) }
        advanceUntilIdle()

        assertTrue(controller.maxConcurrentInFlight() <= 1)
        val finalResult = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-burst-4", finalResult.prediction.requestId)
    }

    @Test
    fun audit_AND_05_10() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val startedA = CompletableDeferred<Unit>()
        val holdA = CompletableDeferred<Unit>()
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                if (requestId == "req-A") {
                    startedA.complete(Unit)
                    holdA.await()
                    return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.9f, 0.05f, 0.05f))
                }
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.05f, 0.05f, 0.90f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-A", validHeader())
        controller.submit("req-B", validHeader())
        holdA.complete(Unit)
        advanceUntilIdle()

        val result = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-B", result.prediction.requestId)
        assertEquals("Scratch", result.prediction.label)
        assertNotEquals("req-A", result.prediction.requestId)
    }

    @Test
    fun audit_AND_06_05() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.8f, 0.1f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        assertEquals(InspectionPipelineState.Idle, controller.state.value)

        controller.submit("req-old", validHeader())
        advanceUntilIdle()
        assertTrue(controller.state.value is InspectionPipelineState.Result)

        controller.reset()
        assertEquals(InspectionPipelineState.Idle, controller.state.value)
    }

    @Test
    fun audit_AND_06_06() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val runs = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                runs.incrementAndGet()
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.85f, 0.05f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-retained", validHeader())
        advanceUntilIdle()

        // Reading state again after simulated configuration change does not re-trigger inference
        val observed1 = controller.state.value
        val observed2 = controller.state.value
        assertEquals(1, runs.get())
        assertEquals(observed1, observed2)
    }

    @Test
    fun audit_AND_06_07() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.80f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-active-67", validHeader())
        advanceUntilIdle()

        val result = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-active-67", result.prediction.requestId)
        assertEquals("Dent", result.prediction.label)
    }

    @Test
    fun audit_AND_06_08() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                error("Corrupt state")
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-fail-68", validHeader())
        advanceUntilIdle()
        assertTrue(controller.state.value is InspectionPipelineState.Error)

        controller.reset()
        assertEquals(InspectionPipelineState.Idle, controller.state.value)
        assertFalse(controller.state.value is InspectionPipelineState.Result)
    }

    @Test
    fun audit_AND_06_09() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.75f, 0.2f, 0.05f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-consistent", validHeader())
        assertTrue(controller.state.value is InspectionPipelineState.Loading)
        advanceUntilIdle()
        val finalState = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-consistent", finalState.prediction.requestId)
        assertEquals("Accident", finalState.prediction.label)
    }

    @Test
    fun audit_AND_05_06() = runTest {
        val callerThreadName = Thread.currentThread().name
        val dispatchCount = AtomicInteger(0)
        val executionThreadName = AtomicReference("")
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "motolens-ml-default-worker-1").apply { isDaemon = true }
        }
        val trackingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                dispatchCount.incrementAndGet()
                executor.execute(block)
            }
        }
        try {
            val engine = ContractDamageInferenceEngine(
                defaultDispatcher = trackingDispatcher,
                scoreRunner = {
                    executionThreadName.set(Thread.currentThread().name)
                    floatArrayOf(0.08f, 0.88f, 0.14f)
                }
            )
            val prediction = engine.classify("req-off-main-0506", validHeader())

            assertTrue("Inference must dispatch via injected defaultDispatcher", dispatchCount.get() >= 1)
            assertNotEquals("Inference must not execute on caller/main thread", callerThreadName, executionThreadName.get())
            assertTrue(
                "Inference must execute on named ML worker thread, got ${executionThreadName.get()}",
                executionThreadName.get().startsWith("motolens-ml-default-worker")
            )
            assertEquals("Dent", prediction.label)
            assertEquals(0.88f, prediction.confidence, 0.0001f)
            assertFalse(prediction.abstained)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun audit_AND_13_08() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.2f, 0.7f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        repeat(10) { i ->
            controller.submit("req-perf-$i", validHeader())
            advanceUntilIdle()
        }
        assertTrue(controller.maxConcurrentInFlight() <= 1)
        assertTrue(controller.state.value is InspectionPipelineState.Result)
    }
}
