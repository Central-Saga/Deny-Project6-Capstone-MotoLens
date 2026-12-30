package com.motolens.app.audit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TestQualityAuditTest {

    private val expected68AuditIds = setOf(
        "audit_AND_01_10", "audit_AND_02_10", "audit_AND_03_08", "audit_AND_03_09", "audit_AND_03_10",
        "audit_AND_04_10", "audit_AND_05_05", "audit_AND_05_07", "audit_AND_05_08", "audit_AND_05_09",
        "audit_AND_05_10", "audit_AND_06_05", "audit_AND_06_06", "audit_AND_06_07", "audit_AND_06_08",
        "audit_AND_06_09", "audit_AND_07_03", "audit_AND_07_04", "audit_AND_07_05", "audit_AND_07_06",
        "audit_AND_07_07", "audit_AND_07_10", "audit_AND_08_02", "audit_AND_09_03", "audit_AND_09_04",
        "audit_AND_09_07", "audit_AND_09_08", "audit_AND_10_06", "audit_AND_10_07", "audit_AND_10_08",
        "audit_AND_10_09", "audit_AND_11_04", "audit_AND_11_05", "audit_AND_11_06", "audit_AND_12_04",
        "audit_AND_12_05", "audit_AND_12_06", "audit_AND_12_07", "audit_AND_12_08", "audit_AND_12_09",
        "audit_AND_13_08", "audit_AND_15_06", "audit_AND_15_07", "audit_AND_15_08", "audit_AND_19_05",
        "audit_AND_19_06", "audit_AND_19_07", "audit_AND_19_08", "audit_AND_20_10", "audit_DEV_02_05",
        "audit_DEV_02_07", "audit_DEV_02_08", "audit_DEV_03_05", "audit_DEV_03_06", "audit_DEV_03_09",
        "audit_DEV_04_04", "audit_DEV_04_05", "audit_DEV_04_06", "audit_DEV_04_07", "audit_DEV_04_08",
        "audit_DEV_06_09", "audit_IMG_02_05", "audit_IMG_02_06", "audit_IMG_02_07", "audit_IMG_02_08",
        "audit_IMG_03_04", "audit_IMG_03_05", "audit_IMG_03_06"
    )

    private fun resolveTestDir(): File {
        val candidates = listOf(
            File("src/test/java"),
            File("app/src/test/java"),
            File("Android-App/app/src/test/java")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("src/test/java not found from ${File(".").absolutePath}")
    }

    @Test
    fun auditFunctionsCoverExactly68IssueIndicators() {
        val testDir = resolveTestDir()
        val pattern = Regex("""fun\s+(audit_[A-Z]+_[0-9]+_[0-9]+)\s*\(""")
        val found = mutableSetOf<String>()

        testDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                pattern.findAll(file.readText()).forEach { match ->
                    found.add(match.groupValues[1])
                }
            }

        val missing = expected68AuditIds - found
        val extra = found - expected68AuditIds

        assertEquals(68, expected68AuditIds.size)
        assertTrue("Missing audit functions: $missing", missing.isEmpty())
        assertTrue("Unexpected extra audit functions: $extra", extra.isEmpty())
        assertEquals(68, found.size)
    }

    @Test
    fun noFakeAssertionsIgnoredTestsOrThreadSleepInTestSuite() {
        val testDir = resolveTestDir()
        val sleepRegex = Regex("""(?:Thread|SystemClock)\.sleep\s*\(""")
        val fakeAssertRegex = Regex("""assertTrue\(\s*true\s*\)|assertEquals\(\s*1\s*,\s*1\s*\)""")
        val ignoreRegex = Regex("""@Ignore\b""")
        val assertCallRegex = Regex("""\bassert(?:True|False|Equals|NotEquals|Null|NotNull|Same|ArrayEquals)\s*\(""")

        val auditFiles = testDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "TestQualityAuditTest.kt" }
            .toList()

        assertTrue(auditFiles.isNotEmpty())
        for (file in auditFiles) {
            val text = file.readText()
            assertTrue("sleep() forbidden in ${file.name}", !sleepRegex.containsMatchIn(text))
            assertTrue("Fake assertion forbidden in ${file.name}", !fakeAssertRegex.containsMatchIn(text))
            assertTrue("@Ignore forbidden in ${file.name}", !ignoreRegex.containsMatchIn(text))
        }

        // Verify every audit_* function has >= 2 real assertions
        val auditFnSplit = Regex("""(?=@Test\s+fun\s+audit_[A-Z]+_[0-9]+_[0-9]+)""")
        var checkedAuditFunctions = 0
        for (file in auditFiles) {
            val text = file.readText()
            if (!text.contains("fun audit_")) continue
            val chunks = auditFnSplit.split(text).drop(1)
            for (chunk in chunks) {
                checkedAuditFunctions += 1
                val count = assertCallRegex.findAll(chunk).count()
                assertTrue("Audit test in ${file.name} has < 2 assertions: $count", count >= 2)
            }
        }
        assertEquals(68, checkedAuditFunctions)
    }
}
