package com.motolens.app.core

import com.motolens.app.BuildConfig
import java.io.IOException
import java.net.URI

/**
 * Thrown by Retrofit security interceptor before any Authorization header is attached or network transport
 * is invoked when a request targets a disallowed cleartext or malformed URL.
 */
class CleartextHttpNotAllowedException(message: String) : IOException(message)

sealed class BaseUrlValidationResult {
    data class Valid(val normalizedUrl: String) : BaseUrlValidationResult()
    data class Invalid(val reason: String) : BaseUrlValidationResult()
}

/**
 * Pure-Kotlin defense-in-depth validator for MotoLens API Base URLs and request URLs.
 *
 * Policy:
 * - HTTPS with a valid non-empty host and no embedded credentials is allowed in both debug & release.
 * - Release (`isDebugBuild = false`): rejects ALL cleartext HTTP URLs (including loopback/emulator) and non-HTTPS schemes.
 * - Debug (`isDebugBuild = true`): allows cleartext HTTP ONLY for loopback/emulator hosts
 *   (`10.0.2.2`, `10.0.3.2`, `127.0.0.1`, `localhost`, `::1`); rejects cleartext HTTP to any non-loopback host.
 * - Always rejects empty/malformed URLs, non-http(s) schemes (`file`, `ftp`, `javascript`, etc.),
 *   and embedded credentials (`user:pass@host`).
 */
object BaseUrlValidator {

    const val RELEASE_DEFAULT_BASE_URL = "https://api.motolens.id/api/v1/"
    const val PRESET_EMULATOR_URL = "https://10.0.2.2:8443/api/v1/"
    const val PRESET_ADB_LOCALHOST_URL = "https://127.0.0.1:8443/api/v1/"

    private val DEBUG_LOOPBACK_HOSTS = setOf(
        "10.0.2.2",
        "10.0.3.2",
        "127.0.0.1",
        "localhost",
        "::1"
    )

    fun defaultBaseUrl(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        val configured = BuildConfig.DEFAULT_API_BASE_URL
        return when (val res = validateAndNormalize(configured, isDebugBuild = isDebugBuild)) {
            is BaseUrlValidationResult.Valid -> res.normalizedUrl
            is BaseUrlValidationResult.Invalid -> RELEASE_DEFAULT_BASE_URL
        }
    }

    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return normalized in DEBUG_LOOPBACK_HOSTS
    }

    fun isAllowedUrl(
        scheme: String,
        host: String,
        hasCredentials: Boolean = false,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): Boolean {
        if (host.isBlank() || hasCredentials) return false

        return when (scheme.lowercase()) {
            "https" -> true
            "http" -> isDebugBuild && isLoopbackHost(host)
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

        val schemeDelimiterIdx = trimmed.indexOf("://")
        val scheme = if (schemeDelimiterIdx > 0) trimmed.substring(0, schemeDelimiterIdx).lowercase() else ""
        if (scheme != "https" && scheme != "http") {
            return BaseUrlValidationResult.Invalid(
                if (isDebugBuild) {
                    "Skema URL tidak valid. Gunakan HTTPS (atau loopback debug lokal)."
                } else {
                    "Skema URL tidak valid. Build release wajib menggunakan HTTPS."
                }
            )
        }

        val afterScheme = trimmed.substring(schemeDelimiterIdx + 3)
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank()) {
            return BaseUrlValidationResult.Invalid("Host Base URL tidak boleh kosong.")
        }
        if (authority.contains('@')) {
            return BaseUrlValidationResult.Invalid("Base URL tidak boleh mengandung kredensial (user:pass@).")
        }

        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return BaseUrlValidationResult.Invalid("Format Base URL tidak valid. Contoh: https://api.motolens.id/api/v1/")
        }

        val host = parsed.host
        if (host.isNullOrBlank()) {
            return BaseUrlValidationResult.Invalid("Host Base URL tidak boleh kosong.")
        }
        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return BaseUrlValidationResult.Invalid("Base URL tidak boleh mengandung kredensial (user:pass@).")
        }

        if (!isAllowedUrl(scheme = scheme, host = host, hasCredentials = false, isDebugBuild = isDebugBuild)) {
            return BaseUrlValidationResult.Invalid(
                if (!isDebugBuild) {
                    "Build release wajib menggunakan HTTPS (cleartext HTTP ditolak)."
                } else {
                    "Cleartext HTTP hanya diizinkan untuk host loopback/emulator (10.0.2.2, 10.0.3.2, 127.0.0.1, localhost). Gunakan HTTPS untuk host lain."
                }
            )
        }

        val rawPath = parsed.rawPath.orEmpty()
        val normalizedPath = when {
            rawPath.isEmpty() || rawPath == "/" -> "/api/v1/"
            rawPath.endsWith("/") -> rawPath
            else -> "$rawPath/"
        }
        val portSuffix = if (parsed.port > 0) ":${parsed.port}" else ""
        val normalizedUrl = "$scheme://$host$portSuffix$normalizedPath"

        return BaseUrlValidationResult.Valid(normalizedUrl = normalizedUrl)
    }
}
