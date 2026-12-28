package com.motolens.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class MlContractAuditTest {

    private fun resolveRepoRoot(): File {
        val candidates = listOf(
            File(".."),
            File("../.."),
            File(".")
        )
        for (dir in candidates) {
            if (File(dir, "ml-contract/model_manifest.json").isFile) {
                return dir.canonicalFile
            }
        }
        throw AssertionError("Repo root with ml-contract/ not found from cwd=${File(".").absolutePath}")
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
    fun `ml-contract manifest labels normalization and synced Android assets match SHA-256`() {
        val repoRoot = resolveRepoRoot()
        val contractDir = File(repoRoot, "ml-contract")
        val assetsDir = File(repoRoot, "Android-App/app/src/main/assets")

        val modelFile = File(contractDir, "model.onnx")
        val labelsFile = File(contractDir, "labels.txt")
        val normFile = File(contractDir, "normalization.json")
        val manifestFile = File(contractDir, "model_manifest.json")

        assertTrue("ml-contract/model.onnx must exist locally", modelFile.isFile)
        assertTrue("ml-contract/labels.txt must exist", labelsFile.isFile)
        assertTrue("ml-contract/normalization.json must exist", normFile.isFile)
        assertTrue("ml-contract/model_manifest.json must exist", manifestFile.isFile)

        val manifest = JsonParser.parseString(manifestFile.readText(Charsets.UTF_8)).asJsonObject
        val labels = labelsFile.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() }

        assertEquals(3, labels.size)
        assertEquals(labels.size, manifest.get("num_classes").asInt)
        assertEquals(sha256(modelFile), manifest.get("model_sha256").asString)
        assertEquals(sha256(modelFile), manifest.get("labels_model_sha256").asString)
        assertEquals(sha256(labelsFile), manifest.get("labels_sha256").asString)
        assertEquals(sha256(normFile), manifest.get("normalization_sha256").asString)
        assertFalse(manifest.getAsJsonObject("export").get("download_required").asBoolean)

        val syncedFiles = listOf("model.onnx", "labels.txt", "normalization.json", "model_manifest.json")
        for (name in syncedFiles) {
            val synced = File(assetsDir, name)
            assertTrue("Synced Android asset missing: ${synced.absolutePath}", synced.isFile)
            assertEquals(
                "SHA-256 mismatch for synced Android asset $name",
                sha256(File(contractDir, name)),
                sha256(synced)
            )
        }
    }
}
