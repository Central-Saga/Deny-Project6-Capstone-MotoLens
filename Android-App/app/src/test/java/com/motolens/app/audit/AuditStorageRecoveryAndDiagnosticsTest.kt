package com.motolens.app.audit

import com.motolens.app.core.ErrorSanitizer
import com.motolens.app.data.local.LocalInspectionStore
import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.model.StoreReadResult
import com.motolens.app.domain.model.StoredInspectionRecord
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.ml.DamagePostprocessor
import com.motolens.app.ml.InspectionPipelineController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AuditStorageRecoveryAndDiagnosticsTest {

    private fun validHeader(): ImageHeaderInfo = ImageHeaderInfo(
        width = 640,
        height = 480,
        sizeBytes = 50_000L,
        magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    )

    @Test
    fun audit_AND_03_08() {
        val dir = Files.createTempDirectory("motolens_store_0308").toFile()
        try {
            val file = File(dir, "history.json")
            file.writeText("{corrupted-json", Charsets.UTF_8)
            val store = LocalInspectionStore(file)
            val res = store.readAll()
            assertTrue(res is StoreReadResult.Failure)
            assertFalse(res is StoreReadResult.Success)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_03_09() {
        val dir = Files.createTempDirectory("motolens_store_0309").toFile()
        try {
            val missing = LocalInspectionStore(File(dir, "missing.json")).readAll()
            val corruptFile = File(dir, "corrupt.json").apply { writeText("not-json") }
            val corrupt = LocalInspectionStore(corruptFile).readAll()

            assertTrue(missing is StoreReadResult.Empty)
            assertTrue(corrupt is StoreReadResult.Failure)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_03_10() {
        val dir = Files.createTempDirectory("motolens_store_0310").toFile()
        try {
            val file = File(dir, "bounded.json")
            val store = LocalInspectionStore(file, maxReadLimit = 10)
            val records = (1..25).map { idx ->
                StoredInspectionRecord("rec-$idx", "Dent", 0.75f, "optimized_v2", null)
            }
            assertTrue(store.saveAtomically(records).isSuccess)
            val read = store.readAll(limit = 50) as StoreReadResult.Success
            assertEquals(10, read.items.size)
            assertEquals("rec-1", read.items.first().id)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_10_09() {
        val dir = Files.createTempDirectory("motolens_store_1009").toFile()
        try {
            val artifact = File(dir, "derived_crop.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val storeFile = File(dir, "records.json")
            val store = LocalInspectionStore(storeFile)
            val rec = StoredInspectionRecord("rec-del", "Scratch", 0.82f, "optimized_v2", artifact.absolutePath)
            assertTrue(store.saveAtomically(listOf(rec)).isSuccess)
            assertTrue(artifact.exists())

            val deleted = store.deleteRecordAndArtifacts("rec-del")
            assertTrue(deleted.isSuccess && deleted.getOrDefault(false))
            assertFalse("Derived artifact must be deleted", artifact.exists())
            assertTrue(store.readAll() is StoreReadResult.Empty)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_11_04() {
        val dir = Files.createTempDirectory("motolens_store_1104").toFile()
        try {
            val storeFile = File(dir, "persist.json")
            val writer = LocalInspectionStore(storeFile)
            val rec = StoredInspectionRecord("rec-persist", "Accident", 0.88f, "optimized_v2", null)
            assertTrue(writer.saveAtomically(listOf(rec)).isSuccess)

            // Reopen with fresh store instance
            val reader = LocalInspectionStore(storeFile)
            val loaded = reader.readAll() as StoreReadResult.Success
            assertEquals(1, loaded.items.size)
            assertEquals("Accident", loaded.items.first().label)
            assertEquals("optimized_v2", loaded.items.first().modelVersion)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_11_05() {
        val dir = Files.createTempDirectory("motolens_store_1105").toFile()
        try {
            val storeFile = File(dir, "v1_legacy.json")
            // Legacy v1 schema without schemaVersion and modelVersion
            storeFile.writeText("""[{"id":"legacy-1","label":"Dent","confidence":0.79}]""", Charsets.UTF_8)

            val store = LocalInspectionStore(storeFile)
            val loaded = store.readAll() as StoreReadResult.Success
            val migrated = loaded.items.first()
            assertEquals("legacy-1", migrated.id)
            assertEquals(StoredInspectionRecord.CURRENT_SCHEMA_VERSION, migrated.schemaVersion)
            assertEquals(DamagePostprocessor.DEFAULT_MODEL_VERSION, migrated.modelVersion)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_11_06() {
        val dir = Files.createTempDirectory("motolens_store_1106").toFile()
        try {
            // Point storageFile at a non-empty directory so atomic write fails cleanly without fake success
            val badTarget = File(dir, "occupied_dir").apply {
                mkdirs()
                File(this, "lock.marker").writeText("occupied")
            }
            val store = LocalInspectionStore(badTarget)
            val res = store.saveAtomically(listOf(StoredInspectionRecord("x", "Dent", 0.5f, "optimized_v2", null)))
            assertTrue("Atomic write failure must return Failure", res.isFailure)
            assertFalse(File(dir, "occupied_dir.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audit_AND_12_04() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val attempt = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                if (attempt.incrementAndGet() == 1) {
                    throw IOException("Transient failure")
                }
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.05f, 0.90f, 0.05f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-1", validHeader())
        advanceUntilIdle()
        assertTrue(controller.state.value is InspectionPipelineState.Error)

        controller.submit("req-2", validHeader())
        advanceUntilIdle()
        val result = controller.state.value as InspectionPipelineState.Result
        assertEquals("req-2", result.prediction.requestId)
        assertEquals("Dent", result.prediction.label)
    }

    @Test
    fun audit_AND_12_05() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val attempts = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                val n = attempts.incrementAndGet()
                if (n == 1) throw IOException("First fail")
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.1f, 0.85f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher, maxRetries = 2)
        controller.submit("req-retry-single", validHeader())
        advanceUntilIdle()
        assertEquals(1, attempts.get())

        controller.retryLast()
        advanceUntilIdle()
        assertEquals(2, attempts.get())
        assertTrue(controller.state.value is InspectionPipelineState.Result)
    }

    @Test
    fun audit_AND_12_06() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val attempts = AtomicInteger(0)
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                attempts.incrementAndGet()
                throw IOException("Persistent failure")
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher, maxRetries = 2)
        controller.submit("req-bounded-retry", validHeader())
        advanceUntilIdle()
        controller.retryLast()
        advanceUntilIdle()
        controller.retryLast()
        advanceUntilIdle()
        // Third retry exceeds maxRetries=2 and must not execute engine again
        controller.retryLast()
        advanceUntilIdle()

        assertEquals(3, attempts.get())
        val err = controller.state.value as InspectionPipelineState.Error
        assertTrue(err.retriesExhausted)
        assertEquals("MAX_RETRIES_EXCEEDED", err.code)
    }

    @Test
    fun audit_AND_12_07() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val staleGate = CompletableDeferred<Unit>()
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                if (requestId == "req-slow") {
                    staleGate.await()
                    return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.95f, 0.02f, 0.03f))
                }
                throw SocketTimeoutException("Timeout")
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, dispatcher)
        controller.submit("req-slow", validHeader())
        controller.submit("req-timeout", validHeader())
        staleGate.complete(Unit)
        advanceUntilIdle()

        val err = controller.state.value as InspectionPipelineState.Error
        assertEquals("req-timeout", err.requestId)
        assertTrue(err.message.contains("coba lagi", ignoreCase = true))
    }

    @Test
    fun audit_AND_12_08() {
        val internal = RuntimeException("SQLSTATE[42P01] at com.motolens.app.Foo (/data/user/0/com.motolens/db)")
        val userMsg = ErrorSanitizer.toUserMessage(internal)
        assertFalse(ErrorSanitizer.containsSensitiveDiagnostics(userMsg))
        assertFalse(userMsg.contains("SQLSTATE"))
        assertFalse(userMsg.contains("/data/user/"))
    }

    @Test
    fun audit_AND_12_09() {
        val decoded = DamagePostprocessor.decodeClassScores(
            requestId = "local-path-check",
            rawScores = floatArrayOf(0.84f, 0.12f, 0.04f)
        )
        assertEquals("Accident", decoded.label)
        assertFalse(decoded.abstained)
        assertEquals(DamagePostprocessor.DEFAULT_MODEL_VERSION, decoded.modelVersion)
    }
}
