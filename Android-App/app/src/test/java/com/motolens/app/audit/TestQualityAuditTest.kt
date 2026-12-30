package com.motolens.app.audit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TestQualityAuditTest {

    private val expected69AuditIds = setOf(
        "audit_AND_01_10", "audit_AND_02_10", "audit_AND_03_08", "audit_AND_03_09", "audit_AND_03_10",
        "audit_AND_04_10", "audit_AND_05_05", "audit_AND_05_06", "audit_AND_05_07", "audit_AND_05_08",
        "audit_AND_05_09", "audit_AND_05_10", "audit_AND_06_05", "audit_AND_06_06", "audit_AND_06_07",
        "audit_AND_06_08", "audit_AND_06_09", "audit_AND_07_03", "audit_AND_07_04", "audit_AND_07_05",
        "audit_AND_07_06", "audit_AND_07_07", "audit_AND_07_10", "audit_AND_08_02", "audit_AND_09_03",
        "audit_AND_09_04", "audit_AND_09_07", "audit_AND_09_08", "audit_AND_10_06", "audit_AND_10_07",
        "audit_AND_10_08", "audit_AND_10_09", "audit_AND_11_04", "audit_AND_11_05", "audit_AND_11_06",
        "audit_AND_12_04", "audit_AND_12_05", "audit_AND_12_06", "audit_AND_12_07", "audit_AND_12_08",
        "audit_AND_12_09", "audit_AND_13_08", "audit_AND_15_06", "audit_AND_15_07", "audit_AND_15_08",
        "audit_AND_19_05", "audit_AND_19_06", "audit_AND_19_07", "audit_AND_19_08", "audit_AND_20_10",
        "audit_DEV_02_05", "audit_DEV_02_07", "audit_DEV_02_08", "audit_DEV_03_05", "audit_DEV_03_06",
        "audit_DEV_03_09", "audit_DEV_04_04", "audit_DEV_04_05", "audit_DEV_04_06", "audit_DEV_04_07",
        "audit_DEV_04_08", "audit_DEV_06_09", "audit_IMG_02_05", "audit_IMG_02_06", "audit_IMG_02_07",
        "audit_IMG_02_08", "audit_IMG_03_04", "audit_IMG_03_05", "audit_IMG_03_06"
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
    fun auditFunctionsCoverExactly69IssueIndicators() {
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

        val missing = expected69AuditIds - found
        val extra = found - expected69AuditIds

        assertEquals(69, expected69AuditIds.size)
        assertTrue("Missing audit functions: $missing", missing.isEmpty())
        assertTrue("Unexpected extra audit functions: $extra", extra.isEmpty())
        assertEquals(69, found.size)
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
        assertEquals(69, checkedAuditFunctions)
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

    @Test
    fun mvvmViewModelSealedUiStateLifecycleCollectionAndSixPackageBoundariesAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val canonicalPackages = listOf("ui", "domain", "data", "ml", "di", "core")
        for (pkg in canonicalPackages) {
            val dir = File(basePkgDir, pkg)
            val ktCount = dir.walkTopDown().count { it.isFile && it.extension == "kt" }
            assertTrue("Canonical package '$pkg' must exist and be non-empty", dir.isDirectory && ktCount >= 1)
        }

        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val importRegex = Regex("""(?m)^import\s+com\.motolens\.app\.([a-z]+)\.""")

        val forbiddenImports = mapOf(
            "core" to setOf("ui", "domain", "data", "ml", "di"),
            "domain" to setOf("ui", "data", "ml", "di"),
            "data" to setOf("ui", "ml", "di"),
            "ml" to setOf("ui", "data", "di"),
            "di" to setOf("ui"),
            "ui" to setOf("data", "ml", "di")
        )

        val violations = mutableListOf<String>()
        for (file in allMainKt) {
            val rel = file.relativeTo(basePkgDir).path.replace('\\', '/')
            val ownerPkg = rel.substringBefore('/', "")
            val disallowed = forbiddenImports[ownerPkg] ?: continue
            val content = file.readText()
            for (m in importRegex.findAll(content)) {
                val targetPkg = m.groupValues[1]
                if (targetPkg in disallowed) {
                    violations.add("$rel -> $targetPkg")
                }
            }
        }
        assertTrue("Package boundary violations found: $violations", violations.isEmpty())

        // AND-02.01: Zero mutableStateOf in src/main and every *Screen binds MotoLensViewModel
        val mutableStateRegex = Regex("""\bmutable(?:Int|Long|Float|Double)?StateOf\s*\(""")
        val mutableStateOffenders = allMainKt.filter { mutableStateRegex.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("mutableStateOf found in src/main: $mutableStateOffenders", mutableStateOffenders.isEmpty())

        val hiltViewModelCount = allMainKt.count { it.readText().contains("@HiltViewModel") }
        assertTrue("At least one @HiltViewModel must exist", hiltViewModelCount >= 1)

        val screenRegex = Regex("""fun\s+([A-Z][A-Za-z0-9_]*Screen)\s*\(([^)]*)\)""", setOf(RegexOption.DOT_MATCHES_ALL))
        val screensWithoutVm = mutableListOf<String>()
        File(basePkgDir, "ui/screens").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            for (m in screenRegex.findAll(f.readText())) {
                if (!m.groupValues[2].contains("ViewModel")) {
                    screensWithoutVm.add("${f.name}:${m.groupValues[1]}")
                }
            }
        }
        assertTrue("Screens without ViewModel parameter: $screensWithoutVm", screensWithoutVm.isEmpty())

        // AND-06.02: All *UiState declarations must be sealed
        val uiStateDeclRegex = Regex("""(?m)^\s*((?:sealed\s+|data\s+|open\s+|abstract\s+|internal\s+|private\s+|public\s+)*)(?:class|interface)\s+([A-Za-z0-9_]*UiState)\b""")
        val nonSealedUiStates = mutableListOf<String>()
        for (file in allMainKt) {
            for (m in uiStateDeclRegex.findAll(file.readText())) {
                if (!m.groupValues[1].contains("sealed")) {
                    nonSealedUiStates.add("${file.name}:${m.groupValues[2]}")
                }
            }
        }
        assertTrue("Non-sealed *UiState declarations found: $nonSealedUiStates", nonSealedUiStates.isEmpty())

        // AND-06.03: Zero raw collectAsState() and >= 1 collectAsStateWithLifecycle()
        val rawCollectCount = allMainKt.sumOf { Regex("""\.collectAsState\s*\(""").findAll(it.readText()).count() }
        val lifecycleCollectCount = allMainKt.sumOf { Regex("""\.collectAsStateWithLifecycle\s*\(""").findAll(it.readText()).count() }
        assertEquals("Raw collectAsState() must be 0", 0, rawCollectCount)
        assertTrue("collectAsStateWithLifecycle() must be used", lifecycleCollectCount >= 1)
    }

    @Test
    fun repositoryInjectionMainSafetyAndZeroStorageImportsInUiAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val uiDir = File(basePkgDir, "ui")
        val uiFiles = uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

        // AND-03.01 & AND-03.04: Zero direct IO/File/Storage/DTO imports in ui/
        val forbiddenUiImportPattern = listOf(
            """java\.io\.File\w*""",
            """java\.nio\.file\..*""",
            """android\.content\.SharedPreferences""",
            """androidx\.datastore\..*""",
            """androidx\.room\..*""",
            """android\.database\.sqlite\..*""",
            """retrofit2\..*""",
            """okhttp3\..*""",
            """com\.motolens\.app\.(?:data|ml)\..*""",
            """.*\.\w+Dto"""
        ).joinToString("|")
        val forbiddenUiImportRegex = Regex("""(?m)^import\s+(?:$forbiddenUiImportPattern)$""")
        val forbiddenStorageTokens = listOf("cacheDir", "filesDir", "openInputStream")
        val uiIoOffenders = mutableListOf<String>()
        for (file in uiFiles) {
            val content = file.readText()
            val hasForbiddenToken = forbiddenStorageTokens.any { content.contains(it) }
            if (forbiddenUiImportRegex.containsMatchIn(content) || hasForbiddenToken) {
                uiIoOffenders.add(file.name)
            }
        }
        assertTrue("Direct IO/File/Storage/DTO usage found in ui/: $uiIoOffenders", uiIoOffenders.isEmpty())

        // AND-03.03: Every *Repository class has @Inject constructor and zero manual instantiations in src/main
        val repoDir = File(basePkgDir, "data/repository")
        val repoFiles = repoDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val repoClassRegex = Regex("""class\s+([A-Za-z0-9_]*Repository)\b""")
        val injectCtorRegex = Regex("""class\s+[A-Za-z0-9_]*Repository\s+@Inject\s+constructor\s*\(""")
        val repoNames = mutableListOf<String>()
        val reposWithoutInject = mutableListOf<String>()
        for (file in repoFiles) {
            val text = file.readText()
            for (m in repoClassRegex.findAll(text)) {
                repoNames.add(m.groupValues[1])
                if (!injectCtorRegex.containsMatchIn(text)) {
                    reposWithoutInject.add(m.groupValues[1])
                }
            }
        }
        assertTrue("At least one *Repository must exist in data/repository/", repoNames.isNotEmpty())
        assertTrue("Repositories without @Inject constructor: $reposWithoutInject", reposWithoutInject.isEmpty())

        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val manualRepoInstantiations = allMainKt.filter { f ->
            repoNames.any { name -> Regex("""\b$name\s*\(""").containsMatchIn(f.readText()) }
        }.map { it.name }
        assertTrue("Manual repository instantiation found in src/main: $manualRepoInstantiations", manualRepoInstantiations.isEmpty())

        // AND-03.05: Every public function in *Repository is suspend or returns Flow/StateFlow/SharedFlow; zero runBlocking in src/main
        val publicFunRegex = Regex("""(?m)^\s{4}(?:override\s+)?(suspend\s+)?fun\s+(?:<[^>]+>\s+)?([A-Za-z0-9_]+)\s*\([^)]*\)(?:\s*:\s*([^\n={]+))?""")
        val nonMainSafeFuncs = mutableListOf<String>()
        for (file in repoFiles) {
            val text = file.readText()
            for (m in publicFunRegex.findAll(text)) {
                val isSuspend = m.groupValues[1].isNotBlank()
                val fnName = m.groupValues[2]
                val retType = m.groupValues[3]
                val returnsFlow = retType.contains("Flow<")
                if (!isSuspend && !returnsFlow) {
                    nonMainSafeFuncs.add("${file.name}:$fnName")
                }
            }
        }
        assertTrue("Non-main-safe public repository functions found: $nonMainSafeFuncs", nonMainSafeFuncs.isEmpty())

        val runBlockingOffenders = allMainKt.filter { Regex("""\brunBlocking\s*[({]""").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("runBlocking is forbidden in src/main: $runBlockingOffenders", runBlockingOffenders.isEmpty())
    }

    @Test
    fun hiltDiModulesInterfaceBindingsAndDispatcherQualifiersAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")

        // AND-04.01: Clean MotoLensApplication with @HiltAndroidApp and zero manual wiring
        val appText = File(basePkgDir, "MotoLensApplication.kt").readText()
        assertTrue("MotoLensApplication must be annotated with @HiltAndroidApp", appText.contains("@HiltAndroidApp"))
        val manualWiringPatterns = listOf("MotoLensRepository(", "SessionManager(", "RetrofitClient.create")
        assertTrue(
            "MotoLensApplication must have zero manual dependency wiring",
            manualWiringPatterns.none { appText.contains(it) }
        )

        // AND-04.02 & AND-04.03: @Module + @InstallIn(SingletonComponent::class) in di/, @Binds, and all interfaces bound
        val diText = File(basePkgDir, "di")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertTrue("di/ must contain @Module", diText.contains("@Module"))
        assertTrue("di/ must install modules in SingletonComponent", diText.contains("@InstallIn(SingletonComponent::class)"))
        assertTrue("di/ must use @Binds for internal implementations", diText.contains("@Binds"))
        assertTrue("MotoLensApiService must be bound in di/", Regex("""fun\s+\w+\([^)]*\)\s*:\s*MotoLensApiService""").containsMatchIn(diText))

        val interfaceRegex = Regex("""(?m)^\s*interface\s+([A-Za-z0-9_]+)\b""")
        val serviceInterfaces = listOf(File(basePkgDir, "domain"), File(basePkgDir, "data/remote"))
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .flatMap { f -> interfaceRegex.findAll(f.readText()).map { it.groupValues[1] }.toList() }
        val unboundInterfaces = serviceInterfaces.filterNot { iface ->
            Regex("""(?m)^\s*(?:abstract\s+)?fun\s+\w+\([^)]*\)\s*:\s*$iface\b""").containsMatchIn(diText)
        }
        assertTrue("Unbound service interfaces found: $unboundInterfaces", unboundInterfaces.isEmpty())

        // AND-04.06: Both @DefaultDispatcher and @IoDispatcher qualifiers exist in core/ and are injected in ml/ and data/
        val coreText = File(basePkgDir, "core")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertTrue("@DefaultDispatcher qualifier must be defined in core/", coreText.contains("annotation class DefaultDispatcher"))
        assertTrue("@IoDispatcher qualifier must be defined in core/", coreText.contains("annotation class IoDispatcher"))
        assertTrue("di/ must provide Dispatchers.Default with @DefaultDispatcher", diText.contains("@DefaultDispatcher") && diText.contains("Dispatchers.Default"))
        assertTrue("di/ must provide Dispatchers.IO with @IoDispatcher", diText.contains("@IoDispatcher") && diText.contains("Dispatchers.IO"))

        val mlText = File(basePkgDir, "ml").walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        val dataText = File(basePkgDir, "data").walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue("@DefaultDispatcher must be injected in ml/", mlText.contains("DefaultDispatcher"))
        assertTrue("@IoDispatcher must be injected in data/", dataText.contains("IoDispatcher"))

        // AND-04.01: All non-data service classes in data/ and ml/ use @Inject constructor
        val serviceFiles = listOf(
            File(basePkgDir, "data/local/SessionManager.kt"),
            File(basePkgDir, "data/local/LocalInspectionStore.kt"),
            File(basePkgDir, "data/repository/MotoLensRepository.kt"),
            File(basePkgDir, "data/repository/InspectionMediaRepository.kt"),
            File(basePkgDir, "ml/MlContractPipeline.kt")
        )
        val missingInject = serviceFiles.filterNot { it.readText().contains("@Inject") }.map { it.name }
        assertTrue("Service files in data/ or ml/ missing @Inject: $missingInject", missingInject.isEmpty())
    }

    @Test
    fun structuredConcurrencyZeroUnownedScopesAndCancellationRethrowAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

        // Zero GlobalScope, runBlocking, Thread.sleep in src/main
        val globalScopeHits = allMainKt.filter { it.readText().contains("GlobalScope") }.map { it.name }
        val runBlockingHits = allMainKt.filter { Regex("""\brunBlocking\s*[({]""").containsMatchIn(it.readText()) }.map { it.name }
        val threadSleepHits = allMainKt.filter { it.readText().contains("Thread.sleep") }.map { it.name }
        assertTrue("GlobalScope is forbidden in src/main: $globalScopeHits", globalScopeHits.isEmpty())
        assertTrue("runBlocking is forbidden in src/main: $runBlockingHits", runBlockingHits.isEmpty())
        assertTrue("Thread.sleep is forbidden in src/main: $threadSleepHits", threadSleepHits.isEmpty())

        // Zero runCatching in suspend files
        val suspendFiles = allMainKt.filter { it.readText().contains("suspend fun") }
        val runCatchingHits = suspendFiles.filter { Regex("""\brunCatching\s*\{""").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("runCatching in suspend files swallows CancellationException: $runCatchingHits", runCatchingHits.isEmpty())

        // AND-05.03: Every catch(Exception|Throwable) inside a suspend function body must be preceded by catch(CancellationException)
        val suspendRepoAndMlFiles = listOf(
            File(basePkgDir, "data/repository/MotoLensRepository.kt"),
            File(basePkgDir, "data/repository/InspectionMediaRepository.kt"),
            File(basePkgDir, "ml/MlContractPipeline.kt")
        )
        val catchExceptionRegex = Regex("""\}\s*catch\s*\([^)]*:\s*(?:Exception|Throwable)\s*\)\s*\{""")
        val swallowingOffenders = mutableListOf<String>()
        for (file in suspendRepoAndMlFiles) {
            val lines = file.readLines()
            var inSuspend = false
            for (idx in lines.indices) {
                val line = lines[idx]
                if (line.contains("suspend fun ") || line.contains("scope.launch")) {
                    inSuspend = true
                } else if (Regex("""^\s{4}(?:internal\s+|private\s+|public\s+)?fun\s+""").containsMatchIn(line)) {
                    inSuspend = false
                }
                if (inSuspend && catchExceptionRegex.containsMatchIn(line)) {
                    val window = lines.subList(maxOf(0, idx - 15), idx).joinToString("\n")
                    if (!window.contains("CancellationException")) {
                        swallowingOffenders.add("${file.name}:${idx + 1}")
                    }
                }
            }
        }
        assertTrue("Catch blocks swallowing CancellationException: $swallowingOffenders", swallowingOffenders.isEmpty())
    }

    @Test
    fun mlClassifySuspendWithDefaultDispatcherIsEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val mlDir = File(androidRoot, "app/src/main/java/com/motolens/app/ml")
        val mlText = mlDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }

        assertTrue("ml/ must declare suspend fun classify", Regex("""suspend\s+fun\s+classify\s*\(""").containsMatchIn(mlText))
        assertTrue("ml/ must run inference inside withContext(defaultDispatcher)", mlText.contains("withContext(defaultDispatcher)"))
        assertTrue("ml/ must inject @DefaultDispatcher", mlText.contains("@DefaultDispatcher"))

        val concurrencyTestText = File(resolveTestDir(), "com/motolens/app/audit/AuditConcurrencyAndStateTest.kt").readText()
        assertTrue("audit_AND_05_06 must exist in AuditConcurrencyAndStateTest.kt", concurrencyTestText.contains("fun audit_AND_05_06()"))
        assertTrue("AuditConcurrencyAndStateTest must not use Thread.sleep", !concurrencyTestText.contains("Thread.sleep"))
    }

    @Test
    fun leastPrivilegePermissionsZeroCleartextLiteralsAndOfflineMlIsolationAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val manifestText = File(androidRoot, "app/src/main/AndroidManifest.xml").readText()
        assertTrue("AndroidManifest must enforce usesCleartextTraffic=\"false\"", manifestText.contains("android:usesCleartextTraffic=\"false\""))
        assertTrue(
            "AndroidManifest must not request ACCESS_COARSE_LOCATION",
            !Regex("""<uses-permission\s+android:name="android\.permission\.ACCESS_COARSE_LOCATION"\s*/>""").containsMatchIn(manifestText)
        )
        assertTrue(
            "AndroidManifest must not request ACCESS_FINE_LOCATION",
            !Regex("""<uses-permission\s+android:name="android\.permission\.ACCESS_FINE_LOCATION"\s*/>""").containsMatchIn(manifestText)
        )

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

        // AND-19.02: Zero cleartext http:// literals in src/main/java
        val cleartextOffenders = allMainKt.filter { it.readText().contains("http://") }.map { it.name }
        assertTrue("Cleartext http:// literals found in src/main/java: $cleartextOffenders", cleartextOffenders.isEmpty())

        // AND-19.04: Zero network client imports outside data/ and di/
        val networkImportRegex = Regex("""(?m)^import\s+(?:okhttp3|retrofit2|java\.net\.HttpURLConnection|java\.net\.URL)\b""")
        val isolatedPkgs = listOf("ml", "ui", "domain", "core")
        val networkOffenders = mutableListOf<String>()
        for (pkg in isolatedPkgs) {
            File(basePkgDir, pkg).walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
                if (networkImportRegex.containsMatchIn(f.readText())) {
                    networkOffenders.add("$pkg/${f.name}")
                }
            }
        }
        assertTrue("Network client imports found outside data/ & di/: $networkOffenders", networkOffenders.isEmpty())

        // AND-19.04: Model packaging & noCompress configured in app/build.gradle.kts
        val appGradle = File(androidRoot, "app/build.gradle.kts").readText()
        assertTrue("syncMlAssets must be configured in app/build.gradle.kts", appGradle.contains("syncMlAssets"))
        assertTrue("noCompress for onnx must be configured in app/build.gradle.kts", appGradle.contains("noCompress") && appGradle.contains("\"onnx\""))
    }

    @Test
    fun releaseDebugLoggingStrippingAndPrivacyRulesAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val proguardText = File(androidRoot, "app/proguard-rules.pro").readText()
        assertTrue(
            "proguard-rules.pro must strip android.util.Log via -assumenosideeffects",
            proguardText.contains("-assumenosideeffects class android.util.Log")
        )
        val strippedMethods = listOf("int v(...)", "int d(...)", "int i(...)", "int w(...)")
        assertTrue(
            "proguard-rules.pro must strip Log.v/d/i/w",
            strippedMethods.all { proguardText.contains(it) }
        )

        val appLoggerText = File(androidRoot, "app/src/main/java/com/motolens/app/core/AppLogger.kt").readText()
        assertTrue("AppLogger must check BuildConfig.DEBUG", appLoggerText.contains("BuildConfig.DEBUG"))

        val appGradle = File(androidRoot, "app/build.gradle.kts").readText()
        assertTrue("buildConfig must be enabled", appGradle.contains("buildConfig = true"))
        assertTrue("release must enable isMinifyEnabled = true", appGradle.contains("isMinifyEnabled = true"))

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val nonCoreMainKt = basePkgDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.path.replace('\\', '/').contains("/core/") }
            .toList()

        val directLogRegex = Regex("""\bLog\.(?:v|d|i|w|e|wtf)\(|\bprintln\s*\(|\bprintStackTrace\s*\(|System\.(?:out|err)\.""")
        val logOffenders = nonCoreMainKt.filter { directLogRegex.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("Direct Log/println/printStackTrace/System.out found outside core/: $logOffenders", logOffenders.isEmpty())

        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val unsafeHttpLogOffenders = allMainKt.filter {
            val t = it.readText()
            t.contains("HttpLoggingInterceptor.Level.BODY") || t.contains("HttpLoggingInterceptor.Level.HEADERS")
        }.map { it.name }
        assertTrue("HttpLoggingInterceptor BODY/HEADERS logging is forbidden: $unsafeHttpLogOffenders", unsafeHttpLogOffenders.isEmpty())
    }

    @Test
    fun realOnnxRuntimeFailClosedAndApkModelBudgetAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val repoRoot = androidRoot.parentFile!!
        val catalogText = File(androidRoot, "gradle/libs.versions.toml").readText()
        val appGradleText = File(androidRoot, "app/build.gradle.kts").readText()
        assertTrue("onnxruntime-android must be declared in libs.versions.toml", catalogText.contains("com.microsoft.onnxruntime") && catalogText.contains("onnxruntime-android"))
        assertTrue("onnxruntime-android must be applied in app/build.gradle.kts", appGradleText.contains("libs.onnxruntime.android"))

        val mlDir = File(androidRoot, "app/src/main/java/com/motolens/app/ml")
        val mlText = mlDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue("ml/ must use OrtEnvironment", mlText.contains("ai.onnxruntime.OrtEnvironment"))
        assertTrue("ml/ must use OrtSession", mlText.contains("ai.onnxruntime.OrtSession"))
        assertTrue("ml/ must use OnnxTensor", mlText.contains("ai.onnxruntime.OnnxTensor"))
        assertTrue("ml/ must verify model SHA-256", mlText.contains("SHA-256") && mlText.contains("MessageDigest"))
        assertTrue("ml/ must not use Random or Math.random", !mlText.contains("Random") && !mlText.contains("Math.random"))

        val proguardText = File(androidRoot, "app/proguard-rules.pro").readText()
        assertTrue("proguard-rules.pro must keep ai.onnxruntime.**", proguardText.contains("-keep class ai.onnxruntime.**"))

        val contractDir = File(repoRoot, "ml-contract")
        val manifestText = File(contractDir, "model_manifest.json").readText()
        val shaMatch = Regex(""""model_sha256"\s*:\s*"([0-9a-f]{64})"""").find(manifestText)
        assertTrue("model_manifest.json must declare a 64-hex model_sha256", shaMatch != null)

        val modelFile = File(contractDir, "model.onnx")
        assertTrue("ml-contract/model.onnx must exist", modelFile.isFile)
        val modelMb = modelFile.length().toDouble() / (1024.0 * 1024.0)
        assertTrue("model.onnx size ($modelMb MB) must be <= 25.0 MB budget", modelMb <= 25.0)
    }

    @Test
    fun readmeThirdPartyNoticesPinnedRequirementsAndMlEntrypointsArePresent() {
        val repoRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App
            .parentFile!! // repo root

        val readmeText = File(repoRoot, "README.md").readText()
        val headings = readmeText.lines().filter { it.trimStart().startsWith("#") }.map { it.lowercase() }
        val requiredSections = listOf("prasyarat", "build", "test", "demo", "lisensi")
        for (section in requiredSections) {
            assertTrue("README.md must have section heading '$section'", headings.any { it.contains(section) })
        }

        val noticesFile = File(repoRoot, "THIRD_PARTY_NOTICES.md")
        assertTrue("THIRD_PARTY_NOTICES.md must exist", noticesFile.isFile && noticesFile.length() > 100L)

        val reqFile = File(repoRoot, "requirements.txt")
        assertTrue("requirements.txt must exist", reqFile.isFile)
        val reqLines = reqFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        assertTrue("requirements.txt must be non-empty", reqLines.isNotEmpty())
        val pinRegex = Regex("""^[A-Za-z0-9_.-]+==[A-Za-z0-9_.-]+$""")
        assertTrue("All requirements.txt lines must be pinned with ==", reqLines.all { pinRegex.matches(it) })

        val mlEntrypoints = listOf("ml/prepare.py", "ml/train.py", "ml/evaluate.py", "ml/export.py")
        for (ep in mlEntrypoints) {
            assertTrue("ML entrypoint $ep must exist", File(repoRoot, ep).isFile)
        }
    }

    @Test
    fun mlAdapterCloseMutexMetadataSealedResultAndBoundedDecodeAreEnforced() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val basePkgDir = File(androidRoot, "app/src/main/java/com/motolens/app")
        val allMainKt = basePkgDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

        // AND-04.08: Exactly 1 file imports ML runtime, located in ml/, implementing domain interface + close()
        val runtimeImportRegex = Regex("""(?m)^import\s+(?:ai\.onnxruntime|org\.tensorflow\.lite)\b""")
        val runtimeFiles = allMainKt.filter { runtimeImportRegex.containsMatchIn(it.readText()) }
        assertEquals("Exactly 1 file in src/main may import ML runtime", 1, runtimeFiles.size)
        val adapterFile = runtimeFiles.single()
        assertTrue(
            "ML runtime adapter must live under ml/",
            adapterFile.path.replace('\\', '/').contains("/ml/")
        )
        val adapterText = adapterFile.readText()
        assertTrue("Adapter must implement domain interface OnnxRuntimeExecutor", adapterText.contains(": OnnxRuntimeExecutor"))
        assertTrue("Adapter must implement override fun close()", adapterText.contains("override fun close()"))

        // DEV-03.01: Mutex serialization without runBlocking
        assertTrue("Adapter must use kotlinx.coroutines.sync.Mutex", adapterText.contains("kotlinx.coroutines.sync.Mutex"))
        assertTrue("Adapter must serialize access with withLock", adapterText.contains(".withLock"))
        assertTrue("Adapter must not use runBlocking", !Regex("""\brunBlocking\s*[({]""").containsMatchIn(adapterText))

        // DEV-03.03: Tensor shape from metadata + confidence threshold from model_manifest.json
        assertTrue("Adapter must inspect runtime session.inputInfo", adapterText.contains("inputInfo"))
        assertTrue("Adapter must read TensorInfo.shape", adapterText.contains("TensorInfo") && adapterText.contains(".shape"))
        assertTrue("Adapter must parse model_manifest.json threshold", adapterText.contains("model_manifest.json") && adapterText.contains("abstain_threshold"))

        // DEV-01.01: Explicit onnxruntime version in libs.versions.toml without '+'
        val catalogText = File(androidRoot, "gradle/libs.versions.toml").readText()
        val ortVersionMatch = Regex("""(?m)^onnxruntime\s*=\s*"([^"]+)"$""").find(catalogText)
        assertTrue("libs.versions.toml must pin onnxruntime version without '+'", ortVersionMatch != null && !ortVersionMatch.groupValues[1].contains("+"))

        // AND-02.06: Sealed classification result in domain/ with >= 3 branches
        val domainText = File(basePkgDir, "domain/model/DomainModels.kt").readText()
        assertTrue("domain/ must declare sealed interface DamageClassificationResult", domainText.contains("sealed interface DamageClassificationResult"))
        val branches = listOf("data class Classified(", "data class Abstained(", "data class Failed(")
        assertTrue("DamageClassificationResult must define >= 3 branches", branches.all { domainText.contains(it) })

        // IMG-03.02: Every BitmapFactory.decode* call in src/main must be preceded by inJustDecodeBounds = true
        val bitmapDecodeFiles = allMainKt.filter { Regex("""BitmapFactory\.decode|ImageDecoder\.decode""").containsMatchIn(it.readText()) }
        assertTrue("At least one bounded bitmap decode file should exist", bitmapDecodeFiles.isNotEmpty())
        for (file in bitmapDecodeFiles) {
            val content = file.readText()
            assertTrue("${file.name} must check inJustDecodeBounds = true before full decode", content.contains("inJustDecodeBounds = true"))
            assertTrue("${file.name} must validate bounds before full decode", content.contains("validateBoundsBeforeDecode"))
        }
    }

    @Test
    fun backupPolicyDisablesBackupAndExcludesSensitiveStorageDomains() {
        val androidRoot = resolveTestDir().canonicalFile
            .parentFile!! // src/test
            .parentFile!! // src
            .parentFile!! // app
            .parentFile!! // Android-App

        val manifestText = File(androidRoot, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(
            "AndroidManifest must declare android:allowBackup=\"false\"",
            manifestText.contains("android:allowBackup=\"false\"")
        )
        assertTrue(
            "AndroidManifest must declare android:fullBackupContent=\"@xml/backup_rules\"",
            manifestText.contains("android:fullBackupContent=\"@xml/backup_rules\"")
        )
        assertTrue(
            "AndroidManifest must declare android:dataExtractionRules=\"@xml/data_extraction_rules\"",
            manifestText.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\"")
        )

        val requiredDomains = listOf("sharedpref", "database", "file", "root", "external")

        val backupRulesFile = File(androidRoot, "app/src/main/res/xml/backup_rules.xml")
        assertTrue("backup_rules.xml must exist", backupRulesFile.isFile)
        val backupRulesText = backupRulesFile.readText()
        assertTrue("backup_rules.xml must define <full-backup-content>", backupRulesText.contains("<full-backup-content>"))
        assertTrue("backup_rules.xml must not contain <include", !backupRulesText.contains("<include"))
        for (domain in requiredDomains) {
            assertTrue(
                "backup_rules.xml must exclude domain '$domain'",
                backupRulesText.contains("domain=\"$domain\" path=\".\"")
            )
        }

        val extractionRulesFile = File(androidRoot, "app/src/main/res/xml/data_extraction_rules.xml")
        assertTrue("data_extraction_rules.xml must exist", extractionRulesFile.isFile)
        val extractionText = extractionRulesFile.readText()
        assertTrue("data_extraction_rules.xml must define <cloud-backup>", extractionText.contains("<cloud-backup>"))
        assertTrue("data_extraction_rules.xml must define <device-transfer>", extractionText.contains("<device-transfer>"))
        assertTrue("data_extraction_rules.xml must not contain <include", !extractionText.contains("<include"))

        val cloudBlock = extractionText.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferBlock = extractionText.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        for (domain in requiredDomains) {
            assertTrue("cloud-backup must exclude domain '$domain'", cloudBlock.contains("domain=\"$domain\" path=\".\""))
            assertTrue("device-transfer must exclude domain '$domain'", transferBlock.contains("domain=\"$domain\" path=\".\""))
        }
    }
}
