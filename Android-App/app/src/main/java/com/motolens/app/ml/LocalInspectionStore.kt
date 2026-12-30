package com.motolens.app.ml

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException

/**
 * Typed, atomic, migration-aware local inspection history store and navigation guard
 * used for offline durability, schema migration, cascading artifact cleanup, and safe routing.
 */
data class StoredInspectionRecord(
    val id: String,
    val label: String,
    val confidence: Float,
    val modelVersion: String,
    val artifactPath: String?,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}

sealed class StoreReadResult<out T> {
    data object Empty : StoreReadResult<Nothing>()
    data class Success<T>(val items: List<T>) : StoreReadResult<T>()
    data class Failure(val reason: String, val cause: Throwable? = null) : StoreReadResult<Nothing>()
}

class LocalInspectionStore(
    private val storageFile: File,
    private val maxReadLimit: Int = 50
) {
    private val gson = Gson()

    fun readAll(limit: Int = maxReadLimit): StoreReadResult<StoredInspectionRecord> {
        val effectiveLimit = limit.coerceIn(1, maxReadLimit)
        if (!storageFile.exists()) {
            return StoreReadResult.Empty
        }
        return try {
            val raw = storageFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty() || raw == "[]") {
                return StoreReadResult.Empty
            }
            val parsed = JsonParser.parseString(raw)
            if (!parsed.isJsonArray) {
                return StoreReadResult.Failure("Format penyimpanan lokal tidak valid (bukan JSON array).")
            }
            val records = mutableListOf<StoredInspectionRecord>()
            for (el in parsed.asJsonArray) {
                val obj = el.asJsonObject
                val version = if (obj.has("schemaVersion")) obj.get("schemaVersion").asInt else 1
                val id = obj.get("id")?.asString ?: continue
                val label = obj.get("label")?.asString ?: DamagePostprocessor.ABSTAIN_LABEL
                val confidence = obj.get("confidence")?.asFloat ?: 0.0f
                val modelVersion = if (version < 2) {
                    obj.get("modelVersion")?.asString ?: DamagePostprocessor.DEFAULT_MODEL_VERSION
                } else {
                    obj.get("modelVersion").asString
                }
                val artifactPath = if (obj.has("artifactPath") && !obj.get("artifactPath").isJsonNull) {
                    obj.get("artifactPath").asString
                } else {
                    null
                }
                records.add(
                    StoredInspectionRecord(
                        id = id,
                        label = label,
                        confidence = confidence,
                        modelVersion = modelVersion,
                        artifactPath = artifactPath,
                        schemaVersion = StoredInspectionRecord.CURRENT_SCHEMA_VERSION
                    )
                )
                if (records.size >= effectiveLimit) break
            }
            if (records.isEmpty()) StoreReadResult.Empty else StoreReadResult.Success(records)
        } catch (e: Exception) {
            StoreReadResult.Failure("Gagal membaca riwayat lokal.", e)
        }
    }

    fun saveAtomically(records: List<StoredInspectionRecord>): Result<Unit> {
        return try {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return Result.failure(IOException("Tidak dapat membuat direktori penyimpanan."))
            }
            if (parent != null && !parent.canWrite()) {
                return Result.failure(IOException("Direktori penyimpanan tidak dapat ditulis."))
            }
            val tmpFile = File(parent, "${storageFile.name}.tmp")
            val json = gson.toJson(records, object : TypeToken<List<StoredInspectionRecord>>() {}.type)
            tmpFile.writeText(json, Charsets.UTF_8)
            if (storageFile.exists() && !storageFile.delete()) {
                tmpFile.delete()
                return Result.failure(IOException("Gagal memperbarui berkas penyimpanan secara atomik."))
            }
            if (!tmpFile.renameTo(storageFile)) {
                tmpFile.delete()
                return Result.failure(IOException("Gagal memindahkan berkas sementara ke penyimpanan utama."))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteRecordAndArtifacts(recordId: String): Result<Boolean> {
        val current = when (val read = readAll(maxReadLimit)) {
            is StoreReadResult.Empty -> return Result.success(false)
            is StoreReadResult.Failure -> return Result.failure(IOException(read.reason, read.cause))
            is StoreReadResult.Success -> read.items
        }
        val target = current.firstOrNull { it.id == recordId } ?: return Result.success(false)
        target.artifactPath?.let { path ->
            val artifact = File(path)
            if (artifact.exists()) {
                artifact.delete()
            }
        }
        val remaining = current.filterNot { it.id == recordId }
        return saveAtomically(remaining).map { true }
    }
}

object NavigationGuard {
    private val allowedPublicRoutes = setOf("catalog", "login", "register", "detail")
    private val allowedPrivateRoutes = setOf("garage", "inspect", "notifications", "inquiries")

    fun resolveRoute(requestedRoute: String?, isAuthenticated: Boolean): String {
        val clean = requestedRoute?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty() || clean.contains("..") || clean.contains("://")) {
            return "catalog"
        }
        if (clean in allowedPublicRoutes) return clean
        if (clean in allowedPrivateRoutes) {
            return if (isAuthenticated) clean else "login"
        }
        return "catalog"
    }
}
