package com.motolens.app.core

import android.util.Log
import com.motolens.app.BuildConfig

/**
 * Centralized privacy-safe logging wrapper.
 * All production logging goes through [AppLogger]; sensitive patterns (Bearer tokens,
 * file paths, URIs, email/phone PII, and registered sentinels) are redacted before emission,
 * and verbose/debug/info logs are suppressed in release builds (`!BuildConfig.DEBUG`).
 */
object AppLogger {

    private val bearerRegex = Regex("Bearer\\s+[A-Za-z0-9._\\-|]+", RegexOption.IGNORE_CASE)
    private val uriRegex = Regex("(?:content|file)://\\S+", RegexOption.IGNORE_CASE)
    private val unixPathRegex = Regex("/(?:data|storage|sdcard|Users|home)/\\S+")
    private val winPathRegex = Regex("[A-Za-z]:\\\\\\S+")
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val phoneRegex = Regex("(?:\\+62|08)\\d{8,12}")
    private val sentinelRegex = Regex("MOTOLENS_LOG_SENTINEL_[A-Za-z0-9_]+")

    fun redact(message: String): String {
        return message
            .replace(bearerRegex, "Bearer [REDACTED]")
            .replace(uriRegex, "[REDACTED_URI]")
            .replace(unixPathRegex, "[REDACTED_PATH]")
            .replace(winPathRegex, "[REDACTED_PATH]")
            .replace(emailRegex, "[REDACTED_EMAIL]")
            .replace(phoneRegex, "[REDACTED_PHONE]")
            .replace(sentinelRegex, "[REDACTED_SENTINEL]")
    }

    fun v(tag: String, message: String, isDebugBuild: Boolean = BuildConfig.DEBUG) {
        if (!isDebugBuild) return
        Log.v(tag, redact(message))
    }

    fun d(tag: String, message: String, isDebugBuild: Boolean = BuildConfig.DEBUG) {
        if (!isDebugBuild) return
        Log.d(tag, redact(message))
    }

    fun i(tag: String, message: String, isDebugBuild: Boolean = BuildConfig.DEBUG) {
        if (!isDebugBuild) return
        Log.i(tag, redact(message))
    }

    fun w(tag: String, message: String) {
        Log.w(tag, redact(message))
    }

    fun e(tag: String, message: String) {
        Log.e(tag, redact(message))
    }
}
