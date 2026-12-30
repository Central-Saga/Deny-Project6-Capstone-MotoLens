package com.motolens.app.audit

import com.google.gson.JsonParser
import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.ImageValidationResult
import com.motolens.app.domain.model.InspectionPipelineState
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.ml.DamagePostprocessor
import com.motolens.app.ml.ImageInputValidator
import com.motolens.app.ml.ImagePreprocessor
import com.motolens.app.ml.InspectionPipelineController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class AuditMlContractAndImagePipelineTest {

    private fun resolveRepoRoot(): File {
        val candidates = listOf(File(".."), File("../.."), File("."))
        return candidates.firstOrNull { File(it, "ml-contract/model_manifest.json").isFile }?.canonicalFile
            ?: throw AssertionError("Repo root with ml-contract/ not found")
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun audit_AND_19_05() {
        val root = resolveRepoRoot()
        val contractManifest = File(root, "ml-contract/model_manifest.json")
        val assetManifest = File(root, "Android-App/app/src/main/assets/model_manifest.json")
        assertTrue(contractManifest.isFile)
        assertTrue(assetManifest.isFile)
        assertEquals(sha256(contractManifest), sha256(assetManifest))
    }

    @Test
    fun audit_AND_19_06() {
        val root = resolveRepoRoot()
        val modelFile = File(root, "ml-contract/model.onnx")
        val manifest = JsonParser.parseString(File(root, "ml-contract/model_manifest.json").readText()).asJsonObject
        val expectedSha = manifest.get("model_sha256").asString
        assertEquals(64, expectedSha.length)
        assertEquals(expectedSha, sha256(modelFile))
    }

    @Test
    fun audit_AND_19_07() {
        val low = DamagePostprocessor.decodeClassScores("req-low", floatArrayOf(0.15f, 0.20f, 0.10f))
        val high = DamagePostprocessor.decodeClassScores("req-high", floatArrayOf(0.15f, 0.65f, 0.10f))
        assertTrue(low.abstained)
        assertEquals(DamagePostprocessor.ABSTAIN_LABEL, low.label)
        assertNull(low.classIndex)
        assertFalse(high.abstained)
        assertEquals("Dent", high.label)
    }

    @Test
    fun audit_AND_19_08() {
        val pred = DamagePostprocessor.decodeClassScores(
            requestId = "req-ver",
            rawScores = floatArrayOf(0.70f, 0.10f, 0.05f),
            modelVersion = "optimized_v2"
        )
        assertEquals("optimized_v2", pred.modelVersion)
        assertEquals("Accident", pred.label)
    }

    @Test
    fun audit_DEV_02_05() {
        val rgb = ByteArray(2 * 2 * 3) { idx -> if (idx % 3 == 0) 255.toByte() else 0 }
        val tensor = ImagePreprocessor.toNormalizedNchwTensor(rgb, width = 2, height = 2)
        assertEquals(12, tensor.size)
        // Channel 0 (R) is 1.0f, Channel 1 (G) is 0.0f
        assertEquals(1.0f, tensor[0], 0.0001f)
        assertEquals(0.0f, tensor[4], 0.0001f)
    }

    @Test
    fun audit_DEV_02_07() {
        val root = resolveRepoRoot()
        val lines = File(root, "ml-contract/golden/cases.jsonl").readLines().filter { it.isNotBlank() }
        assertTrue(lines.size >= 3)
        for (line in lines) {
            val obj = JsonParser.parseString(line).asJsonObject
            val arr = obj.getAsJsonArray("expected_output")
            assertEquals(3, arr.size())
            for (el in arr) {
                val v = el.asFloat
                assertTrue(v.isFinite())
                assertTrue(v in 0.0f..1.0f)
            }
        }
    }

    @Test
    fun audit_DEV_02_08() {
        val scores = floatArrayOf(0.12f, 0.77f, 0.31f)
        val run1 = DamagePostprocessor.decodeClassScores("det-1", scores)
        val run2 = DamagePostprocessor.decodeClassScores("det-1", scores)
        assertEquals(run1, run2)
        assertEquals(run1.scores, run2.scores)
    }

    @Test
    fun audit_DEV_03_05() {
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.8f, 0.1f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        assertFalse(engine.isClosed)
        engine.close()
        assertTrue(engine.isClosed)
    }

    @Test
    fun audit_DEV_03_06() = runTest {
        var initialized = false
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                initialized = true
                return DamagePostprocessor.decodeClassScores(requestId, floatArrayOf(0.1f, 0.8f, 0.1f))
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        // Lazy init: engine must not run until submit() is invoked
        assertFalse(initialized)
        val hdr = ImageHeaderInfo(640, 480, 20_000L, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
        controller.submit("req-lazy", hdr)
        advanceUntilIdle()
        assertTrue(initialized)
    }

    @Test
    fun audit_DEV_03_09() = runTest {
        val engine = object : DamageInferenceEngine {
            override var isClosed: Boolean = false
            override suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction {
                throw IOException("ORT session error at /native/onnx.so")
            }
            override fun close() { isClosed = true }
        }
        val controller = InspectionPipelineController(engine, this, StandardTestDispatcher(testScheduler))
        val hdr = ImageHeaderInfo(640, 480, 20_000L, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
        controller.submit("req-ort-err", hdr)
        advanceUntilIdle()

        val err = controller.state.value as InspectionPipelineState.Error
        assertEquals("IO_OR_RUNTIME_ERROR", err.code)
        assertFalse(err.message.contains("/native/onnx.so"))
    }

    @Test
    fun audit_DEV_04_04() {
        val root = resolveRepoRoot()
        val manifest = JsonParser.parseString(File(root, "ml-contract/model_manifest.json").readText()).asJsonObject
        val input0 = manifest.getAsJsonArray("inputs").get(0).asJsonObject
        assertEquals("float32", input0.get("dtype").asString)
        assertEquals("NCHW", input0.get("layout").asString)
        val shape = input0.getAsJsonArray("shape").map { it.asInt }
        assertEquals(listOf(1, 3, 640, 640), shape)
    }

    @Test
    fun audit_DEV_04_05() {
        val pred = DamagePostprocessor.decodeClassScores("req-nms", floatArrayOf(0.22f, 0.41f, 0.89f))
        assertEquals(2, pred.classIndex)
        assertEquals("Scratch", pred.label)
        assertEquals(0.89f, pred.confidence, 0.0001f)
    }

    @Test
    fun audit_DEV_04_06() {
        val root = resolveRepoRoot()
        val labels = File(root, "ml-contract/labels.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(DamagePostprocessor.CANONICAL_LABELS, labels)
        assertEquals("Accident", DamagePostprocessor.safeLabelForIndex(0, labels))
        assertEquals("Dent", DamagePostprocessor.safeLabelForIndex(1, labels))
        assertEquals("Scratch", DamagePostprocessor.safeLabelForIndex(2, labels))
    }

    @Test
    fun audit_DEV_04_07() {
        assertEquals(DamagePostprocessor.ABSTAIN_LABEL, DamagePostprocessor.safeLabelForIndex(-1))
        assertEquals(DamagePostprocessor.ABSTAIN_LABEL, DamagePostprocessor.safeLabelForIndex(99))
    }

    @Test
    fun audit_DEV_04_08() {
        val pred = DamagePostprocessor.decodeClassScores(
            "req-nan",
            floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, -0.5f)
        )
        assertTrue(pred.abstained)
        assertTrue(pred.scores.all { it.isFinite() && it in 0.0f..1.0f })
        assertEquals(0.0f, pred.confidence, 0.0001f)
    }

    @Test
    fun audit_DEV_06_09() {
        val root = resolveRepoRoot()
        val manifest = JsonParser.parseString(File(root, "ml-contract/model_manifest.json").readText()).asJsonObject
        val norm = JsonParser.parseString(File(root, "ml-contract/normalization.json").readText()).asJsonObject
        assertEquals(ImagePreprocessor.INPUT_SIZE, norm.get("input_width").asInt)
        assertEquals(ImagePreprocessor.INPUT_SIZE, norm.get("input_height").asInt)
        assertEquals(ImagePreprocessor.PAD_VALUE, norm.get("letterbox_pad_value").asInt)
        assertEquals(DamagePostprocessor.DEFAULT_ABSTAIN_THRESHOLD, manifest.getAsJsonObject("abstain").get("abstain_threshold").asFloat, 0.0001f)
    }

    @Test
    fun audit_IMG_02_05() {
        val geom = ImagePreprocessor.computeLetterbox(srcWidth = 1280, srcHeight = 640)
        assertEquals(640, geom.resizedWidth)
        assertEquals(320, geom.resizedHeight)
        assertEquals(0, geom.padLeft)
        assertEquals(160, geom.padTop)
        assertEquals(114, geom.padValue)
    }

    @Test
    fun audit_IMG_02_06() {
        // Single pixel RGB = (255, 128, 0)
        val tensor = ImagePreprocessor.toNormalizedNchwTensor(
            rgbBytes = byteArrayOf(255.toByte(), 128.toByte(), 0),
            width = 1,
            height = 1
        )
        assertEquals(1.0f, tensor[0], 0.001f)
        assertEquals(128f / 255f, tensor[1], 0.001f)
        assertEquals(0.0f, tensor[2], 0.001f)
    }

    @Test
    fun audit_IMG_02_07() {
        val tensor = ImagePreprocessor.toNormalizedNchwTensor(
            rgbBytes = byteArrayOf(0, 51, 255.toByte()),
            width = 1,
            height = 1
        )
        assertTrue(tensor.all { it in 0.0f..1.0f })
        assertEquals(0.2f, tensor[1], 0.001f)
    }

    @Test
    fun audit_IMG_02_08() {
        assertEquals(0, ImagePreprocessor.exifOrientationToDegrees(1))
        assertEquals(90, ImagePreprocessor.exifOrientationToDegrees(6))
        assertEquals(180, ImagePreprocessor.exifOrientationToDegrees(3))
        assertEquals(270, ImagePreprocessor.exifOrientationToDegrees(8))
    }

    @Test
    fun audit_IMG_03_04() {
        val webpMagic = "RIFF1234WEBP".toByteArray(Charsets.US_ASCII)
        val textMagic = "<html>not-an-image</html>".toByteArray(Charsets.US_ASCII)
        assertEquals("WebP", ImageInputValidator.detectFormat(webpMagic))
        assertNull(ImageInputValidator.detectFormat(textMagic))
    }

    @Test
    fun audit_IMG_03_05() {
        val huge = ImageHeaderInfo(
            width = 8192,
            height = 6144,
            sizeBytes = 3_000_000L,
            magicBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        )
        val res = ImageInputValidator.validateBeforeDecode(huge)
        assertTrue(res is ImageValidationResult.Rejected)
        assertEquals("RESOLUTION_TOO_LARGE", (res as ImageValidationResult.Rejected).code)
    }

    @Test
    fun audit_IMG_03_06() {
        val zeroByte = ImageHeaderInfo(
            width = 0,
            height = 0,
            sizeBytes = 0L,
            magicBytes = ByteArray(0)
        )
        val res = ImageInputValidator.validateBeforeDecode(zeroByte)
        assertTrue(res is ImageValidationResult.Rejected)
        assertEquals("EMPTY_OR_CORRUPT_INPUT", (res as ImageValidationResult.Rejected).code)
    }
}
