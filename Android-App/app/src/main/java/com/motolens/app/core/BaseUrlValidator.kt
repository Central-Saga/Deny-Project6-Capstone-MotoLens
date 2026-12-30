package com.motolens.app.core

import com.motolens.app.BuildConfig
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

/**
 * Thrown by [RetrofitClient] before any Authorization header is attached or network transport
 * is invoked when a request targets a disallowed cleartext HTTP or malformed URL.
 */
class CleartextHttpNotAllowedException(message: String) : IOException(message)

sealed class BaseUrlValidationResult {
    data class Valid(val normalizedUrl: String, val httpUrl: HttpUrl) : BaseUrlValidationResult()
    data class Invalid(val reason: String) : BaseUrlValidationResult()
}

/**
 * Pure-Kotlin defense-in-depth validator for MotoLens API Base URLs and OkHttp request URLs.
 *
 * Policy:
 * - HTTPS (`https://`) with a valid non-empty host and no embedded credentials is allowed in both debug & release.
 * - Release (`isDebugBuild = false`): rejects ALL `http://` URLs (including loopback/emulator) and non-HTTPS schemes.
 * - Debug (`isDebugBuild = true`): allows `http://` ONLY for loopback/emulator hosts
 *   (`10.0.2.2`, `10.0.3.2`, `127.0.0.1`, `localhost`, `::1`); rejects `http://` to any non-loopback host.
 * - Always rejects empty/malformed URLs, non-http(s) schemes (`file://`, `ftp://`, `javascript:`, etc.),
 *   and embedded credentials (`user:pass@host`).
 */
object BaseUrlValidator {

    const val RELEASE_DEFAULT_BASE_URL = "https://api.motolens.id/api/v1/"
    const val DEBUG_DEFAULT_BASE_URL = "http://10.0.2.2:8000/api/v1/"
    const val PRESET_EMULATOR_URL = "http://10.0.2.2:8000/api/v1/"
    const val PRESET_ADB_LOCALHOST_URL = "http://127.0.0.1:8000/api/v1/"

    private val DEBUG_LOOPBACK_HOSTS = setOf(
        "10.0.2.2",
        "10.0.3.2",
        "127.0.0.1",
        "localhost",
        "::1"
    )

    fun defaultBaseUrl(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        return if (isDebugBuild) {
            val configured = BuildConfig.DEFAULT_API_BASE_URL
            when (val res = validateAndNormalize(configured, isDebugBuild = true)) {
                is BaseUrlValidationResult.Valid -> res.normalizedUrl
                is BaseUrlValidationResult.Invalid -> DEBUG_DEFAULT_BASE_URL
            }
        } else {
            val configured = BuildConfig.DEFAULT_API_BASE_URL
            when (val res = validateAndNormalize(configured, isDebugBuild = false)) {
                is BaseUrlValidationResult.Valid -> res.normalizedUrl
                is BaseUrlValidationResult.Invalid -> RELEASE_DEFAULT_BASE_URL
            }
        }
    }

    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return normalized in DEBUG_LOOPBACK_HOSTS
    }

    fun isAllowedUrl(url: HttpUrl, isDebugBuild: Boolean = BuildConfig.DEBUG): Boolean {
        if (url.host.isBlank()) return false
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false

        return when (url.scheme.lowercase()) {
            "https" -> true
            "http" -> isDebugBuild && isLoopbackHost(url.host)
            else -> false
        }
    }

    fun validateAndNormalize(
        rawUrl: String,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): BaseUrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return BaseUrlValidationResult.Invalid("Base URL tidak boleh kosong.")
        }

        val lower = trimmed.lowercase()
        val hasHttpScheme = lower.startsWith("http://") || lower.startsWith("https://")
        if (!hasHttpScheme) {
            return BaseUrlValidationResult.Invalid(
                if (isDebugBuild) {
                    "Skema URL tidak valid. Gunakan https:// (atau http:// khusus host emulator/loopback di debug)."
                } else {
                    "Skema URL tidak valid. Build release wajib menggunakan https://."
                }
            )
        }

        // Guard against missing authority (e.g. https:///no-host) and embedded credentials (user:pass@)
        val afterScheme = trimmed.substringAfter("://")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank()) {
            return BaseUrlValidationResult.Invalid("Host Base URL tidak boleh kosong.")
        }
        if (authority.contains('@')) {
            return BaseUrlValidationResult.Invalid("Base URL tidak boleh mengandung kredensial (user:pass@).")
        }

        val parsed = trimmed.toHttpUrlOrNull()
            ?: return BaseUrlValidationResult.Invalid("Format Base URL tidak valid. Contoh: https://api.motolens.id/api/v1/")

        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return BaseUrlValidationResult.Invalid("Base URL tidak boleh mengandung kredensial (user:pass@).")
        }

        if (parsed.host.isBlank()) {
            return BaseUrlValidationResult.Invalid("Host Base URL tidak boleh kosong.")
        }

        if (!isAllowedUrl(parsed, isDebugBuild)) {
            return BaseUrlValidationResult.Invalid(
                if (!isDebugBuild) {
                    "Build release wajib menggunakan HTTPS (cleartext HTTP ditolak)."
                } else {
                    "Cleartext HTTP hanya diizinkan untuk host loopback/emulator (10.0.2.2, 10.0.3.2, 127.0.0.1, localhost). Gunakan HTTPS untuk host lain."
                }
            )
        }

        val normalizedBuilder = parsed.newBuilder()
            .query(null)
            .fragment(null)

        val currentEncodedPath = parsed.encodedPath
        val normalizedPath = when {
            currentEncodedPath.isEmpty() || currentEncodedPath == "/" -> "/api/v1/"
            currentEncodedPath.endsWith("/") -> currentEncodedPath
            else -> "$currentEncodedPath/"
        }

        val normalizedHttpUrl = normalizedBuilder
            .encodedPath(normalizedPath)
            .build()

        return BaseUrlValidationResult.Valid(
            normalizedUrl = normalizedHttpUrl.toString(),
            httpUrl = normalizedHttpUrl
        )
    }
}
