package com.motolens.app.util

import com.motolens.app.data.remote.CleartextHttpNotAllowedException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Maps internal exceptions into safe user-facing messages without ever leaking
 * stack traces, internal class/package names, or local filesystem paths.
 */
object ErrorSanitizer {

    fun toUserMessage(throwable: Throwable?): String {
        if (throwable == null) {
            return "Terjadi kesalahan. Silakan coba lagi."
        }
        return when (throwable) {
            is CleartextHttpNotAllowedException ->
                "Koneksi tidak aman diblokir. Gunakan endpoint HTTPS yang valid."
            is SocketTimeoutException ->
                "Waktu koneksi habis. Periksa jaringan Anda lalu coba lagi."
            is UnknownHostException ->
                "Server tidak dapat dijangkau. Periksa koneksi internet Anda."
            is IOException ->
                "Gagal memproses data atau jaringan. Silakan coba lagi."
            is IllegalArgumentException ->
                "Input tidak valid. Periksa kembali data yang dimasukkan."
            else ->
                "Terjadi gangguan internal sementara. Silakan coba lagi."
        }
    }

    fun containsSensitiveDiagnostics(text: String): Boolean {
        val lower = text.lowercase()
        val forbidden = listOf(
            "exception",
            "at com.",
            "at java.",
            "at android.",
            "stacktrace",
            "/data/user/",
            "/data/data/",
            "/storage/emulated/",
            "c:\\users\\",
            "sqlstate"
        )
        return forbidden.any { lower.contains(it) }
    }
}
