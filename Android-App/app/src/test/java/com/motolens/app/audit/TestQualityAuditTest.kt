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

    @Test
    fun modernKotlinToolchainHiltKspAndZeroLegacyFilesAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App
        val appGradle = File(androidRoot, "app/build.gradle.kts").readText()
        val versionCatalog = File(androidRoot, "gradle/libs.versions.toml").readText()
        val mainSrc = File(androidRoot, "app/src/main")

        // KOT-01.04: jvmToolchain(17) or (21), Kotlin >= 2.0, AGP >= 8.5, 0 Java / Groovy / XML layout
        assertTrue(
            "app/build.gradle.kts must declare jvmToolchain(17) or jvmToolchain(21)",
            Regex("""jvmToolchain\(\s*(17|21)\s*\)""").containsMatchIn(appGradle)
        )
        assertTrue(versionCatalog.contains("com.google.dagger.hilt.android"))
        assertTrue(versionCatalog.contains("com.google.devtools.ksp"))
        assertTrue(appGradle.contains("libs.plugins.hilt.android"))
        assertTrue(appGradle.contains("libs.plugins.ksp"))
        assertTrue(appGradle.contains("ksp(libs.hilt.compiler)"))
        assertTrue("kapt must never be used", !appGradle.contains("kapt"))

        val javaFiles = mainSrc.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()
        assertTrue("Legacy Java files found: $javaFiles", javaFiles.isEmpty())

        val groovyGradleFiles = androidRoot.walkTopDown()
            .filter { it.isFile && it.extension == "gradle" && !it.path.contains("${File.separator}build${File.separator}") }
            .toList()
        assertTrue("Legacy Groovy .gradle files found: $groovyGradleFiles", groovyGradleFiles.isEmpty())

        val layoutDir = File(mainSrc, "res/layout")
        val xmlLayouts = if (layoutDir.isDirectory) {
            layoutDir.walkTopDown().filter { it.isFile && it.extension == "xml" }.toList()
        } else {
            emptyList()
        }
        assertTrue("Legacy XML layouts found: $xmlLayouts", xmlLayouts.isEmpty())

        // KOT-01.11: real Hilt wiring (@HiltAndroidApp + @AndroidEntryPoint)
        val kotlinSources = File(mainSrc, "java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(kotlinSources.any { it.readText().contains("@HiltAndroidApp") })
        assertTrue(kotlinSources.any { it.readText().contains("@AndroidEntryPoint") })
    }

    @Test
    fun strictKotlinWarningsAsErrorsZeroDoubleBangAndLintPluginsAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App
        val appGradle = File(androidRoot, "app/build.gradle.kts").readText()
        val versionCatalog = File(androidRoot, "gradle/libs.versions.toml").readText()
        val mainJavaDir = File(androidRoot, "app/src/main/java")

        // KOT-01.08: zero !! in src/main
        val doubleBangOffenders = mainJavaDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("!!") }
            .map { it.name }
            .toList()
        assertTrue("Non-null assertion (!!) found in src/main: $doubleBangOffenders", doubleBangOffenders.isEmpty())

        // KOT-01.10: allWarningsAsErrors enabled
        assertTrue("allWarningsAsErrors must be enabled", appGradle.contains("allWarningsAsErrors.set(true)"))

        // KOT-01.06 & KOT-01.07: ktlint + detekt configured via version catalog & zero detekt baseline files
        assertTrue(versionCatalog.contains("org.jlleitschuh.gradle.ktlint"))
        assertTrue(versionCatalog.contains("io.gitlab.arturbosch.detekt"))
        assertTrue(appGradle.contains("libs.plugins.ktlint"))
        assertTrue(appGradle.contains("libs.plugins.detekt"))

        val baselineFiles = androidRoot.walkTopDown()
            .filter { it.isFile && it.name.contains("baseline", ignoreCase = true) && it.extension == "xml" }
            .filter { !it.path.contains("${File.separator}build${File.separator}") }
            .toList()
        assertTrue("Detekt baseline files are forbidden: $baselineFiles", baselineFiles.isEmpty())
    }

    @Test
    fun gradleWrapperSha256AndCleanCheckoutBuildConfigAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val wrapperPropsFile = File(androidRoot, "gradle/wrapper/gradle-wrapper.properties")
        assertTrue("gradle-wrapper.properties must exist", wrapperPropsFile.isFile)
        assertTrue("gradlew must exist", File(androidRoot, "gradlew").isFile)
        assertTrue("gradlew.bat must exist", File(androidRoot, "gradlew.bat").isFile)
        assertTrue("gradle-wrapper.jar must exist", File(androidRoot, "gradle/wrapper/gradle-wrapper.jar").isFile)

        val wrapperProps = wrapperPropsFile.readText()
        assertTrue(
            "distributionUrl must use official HTTPS services.gradle.org",
            Regex("""distributionUrl=https\\://services\.gradle\.org/distributions/gradle-[0-9.]+-(?:bin|all)\.zip""").containsMatchIn(wrapperProps)
        )
        assertTrue(
            "distributionSha256Sum must be set to a valid 64-hex SHA-256",
            Regex("""(?m)^distributionSha256Sum=[0-9a-f]{64}$""").containsMatchIn(wrapperProps)
        )

        val appGradle = File(androidRoot, "app/build.gradle.kts").readText()
        val versionCatalog = File(androidRoot, "gradle/libs.versions.toml").readText()

        val minSdkMatch = Regex("""minSdk\s*=\s*(\d+)""").find(appGradle)
        val targetSdkMatch = Regex("""targetSdk\s*=\s*(\d+)""").find(appGradle)
        assertTrue("minSdk must be >= 24", (minSdkMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 24)
        assertTrue("targetSdk must be >= 34", (targetSdkMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 34)

        val dynamicVersionRegex = Regex("""(?:=\s*"[^"]*\+[^"]*"|latest\.release|latest\.integration)""")
        assertTrue("Dynamic versions are forbidden in libs.versions.toml", !dynamicVersionRegex.containsMatchIn(versionCatalog))
        assertTrue("Dynamic versions are forbidden in app/build.gradle.kts", !dynamicVersionRegex.containsMatchIn(appGradle))
    }
}
