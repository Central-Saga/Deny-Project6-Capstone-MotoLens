package com.motolens.app.audit

import com.motolens.app.data.remote.BaseUrlValidationResult
import com.motolens.app.data.remote.BaseUrlValidator
import com.motolens.app.data.remote.CleartextHttpNotAllowedException
import com.motolens.app.data.remote.RetrofitClient
import com.motolens.app.ml.ImageInputValidator
import com.motolens.app.util.AppLogger
import com.motolens.app.util.ErrorSanitizer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.io.IOException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AuditLoggingPrivacyTest {

    private fun resolveMainSourceDir(): File {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("Android-App/app/src/main/java")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("src/main/java not found from ${File(".").absolutePath}")
    }

    @Test
    fun audit_AND_10_08() {
        ShadowLog.clear()
        val sentinel = "MOTOLENS_LOG_SENTINEL_73915"
        AppLogger.i("MotoLensAudit", "Inspecting payload $sentinel at /data/user/0/com.motolens/cache/a.jpg")
        AppLogger.e("MotoLensAudit", "Bearer secret-token-abc $sentinel")

        val emittedLogs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse("Sentinel must never appear in ShadowLog", emittedLogs.contains(sentinel))
        assertFalse("Bearer token must be redacted", emittedLogs.contains("secret-token-abc"))
        assertFalse("Internal path must be redacted", emittedLogs.contains("/data/user/0/"))

        // Verify zero direct Log.* calls outside AppLogger.kt
        val directLogPattern = Regex("""\bLog\.(v|d|i|w|e|wtf)\(""")
        val offenders = resolveMainSourceDir().walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AppLogger.kt" }
            .filter { directLogPattern.containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()
        assertTrue("Direct Log.* calls found outside AppLogger: $offenders", offenders.isEmpty())
    }

    @Test
    fun audit_AND_15_06() {
        val raw = "Auth Bearer tok_999111 for /storage/emulated/0/DCIM/photo.jpg content://media/12"
        val redacted = AppLogger.redact(raw)
        assertFalse(redacted.contains("tok_999111"))
        assertFalse(redacted.contains("/storage/emulated/0/"))
        assertFalse(redacted.contains("content://media/12"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun audit_AND_15_07() {
        assertTrue(ImageInputValidator.MAX_FILE_SIZE_BYTES <= 10L * 1024L * 1024L)
        assertTrue(ImageInputValidator.MAX_DIMENSION_PX <= 4096)
        assertTrue(ImageInputValidator.MIN_DIMENSION_PX >= 32)
    }

    @Test
    fun audit_AND_15_08() {
        val offlineMsg = ErrorSanitizer.toUserMessage(UnknownHostException("api.motolens.id"))
        assertFalse(ErrorSanitizer.containsSensitiveDiagnostics(offlineMsg))
        assertTrue(offlineMsg.contains("koneksi", ignoreCase = true))
    }

    @Test
    fun audit_AND_20_10() {
        val releaseHttp = BaseUrlValidator.validateAndNormalize("http://api.motolens.id/api/v1/", isDebugBuild = false)
        assertTrue(releaseHttp is BaseUrlValidationResult.Invalid)

        val interceptor = RetrofitClient.createSecurityAndAuthInterceptor(
            baseUrlProvider = { "http://api.motolens.id/api/v1/" },
            tokenProvider = { "tok-release-guard" },
            isDebugBuild = false
        )
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        var blocked = false
        try {
            client.newCall(Request.Builder().url("https://api.motolens.id/api/v1/health").build()).execute()
        } catch (e: IOException) {
            blocked = e is CleartextHttpNotAllowedException
        }
        assertTrue("Release interceptor must block cleartext HTTP", blocked)
    }
}
