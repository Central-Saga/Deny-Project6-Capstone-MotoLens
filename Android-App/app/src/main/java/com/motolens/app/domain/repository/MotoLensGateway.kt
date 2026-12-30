package com.motolens.app.domain.repository

import com.motolens.app.core.BaseUrlValidationResult
import com.motolens.app.domain.model.CapturedPhotoRef
import com.motolens.app.domain.model.DamageClassificationResult
import com.motolens.app.domain.model.DamagePrediction
import com.motolens.app.domain.model.HealthCheckData
import com.motolens.app.domain.model.ImageHeaderInfo
import com.motolens.app.domain.model.InquiryItem
import com.motolens.app.domain.model.ModelContractConfig
import com.motolens.app.domain.model.MotorcycleDetail
import com.motolens.app.domain.model.MotorcycleInspection
import com.motolens.app.domain.model.MotorcycleListItem
import com.motolens.app.domain.model.MotorcycleModelRef
import com.motolens.app.domain.model.NotificationItem
import com.motolens.app.domain.model.StoreReadResult
import com.motolens.app.domain.model.StoredInspectionRecord
import com.motolens.app.domain.model.UserProfile
import java.io.Closeable

/**
 * Domain repository gateway implemented by `data/repository/MotoLensRepository`.
 * All methods are main-safe (`suspend`).
 */
interface MotoLensGateway {
    suspend fun getActiveBaseUrl(): String
    suspend fun updateBaseUrl(url: String): BaseUrlValidationResult
    suspend fun getSavedUser(): UserProfile?
    suspend fun isLoggedIn(): Boolean
    suspend fun checkServerHealthAt(candidateUrl: String): Result<HealthCheckData>
    suspend fun login(email: String, password: String): Result<UserProfile>
    suspend fun register(name: String, email: String, password: String, phoneWhatsapp: String): Result<UserProfile>
    suspend fun logout()
    suspend fun getMotorcycleModels(brand: String? = null): Result<List<MotorcycleModelRef>>
    suspend fun getCatalog(
        search: String? = null,
        brand: String? = null,
        priceLabel: String? = null,
        conditionGrade: String? = null,
        sort: String = "newest"
    ): Result<List<MotorcycleListItem>>
    suspend fun getMotorcycleDetail(id: Int): Result<MotorcycleDetail>
    suspend fun getMyMotorcycles(): Result<List<MotorcycleListItem>>
    suspend fun inspectFromCameraX(
        photoPath: String,
        motorcycleModelId: Int?,
        brand: String? = null,
        modelName: String? = null,
        year: Int,
        odometerKm: Int,
        taxStatus: String,
        sellerPrice: Long? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        locationAccuracyM: Float? = null
    ): Result<MotorcycleInspection>
    suspend fun publishMotorcycle(
        inspectionId: Int,
        motorcycleModelId: Int? = null,
        brand: String? = null,
        modelName: String? = null,
        title: String,
        description: String?,
        sellerPrice: Long,
        locationAddress: String,
        latitude: Double? = null,
        longitude: Double? = null
    ): Result<MotorcycleDetail>
    suspend fun updateMotorcycle(id: Int, sellerPrice: Long, status: String): Result<MotorcycleDetail>
    suspend fun deleteMotorcycle(id: Int): Result<Unit>
    suspend fun submitInspectionFeedback(inspectionId: Int, feedbackType: String, comment: String): Result<Unit>
    suspend fun toggleFavorite(motorcycleId: Int): Result<Boolean>
    suspend fun getInquiries(role: String): Result<List<InquiryItem>>
    suspend fun createInquiry(
        motorcycleId: Int,
        appointmentDate: String,
        offeredPrice: Long?,
        notes: String?
    ): Result<InquiryItem>
    suspend fun updateInquiryStatus(inquiryId: Int, status: String): Result<InquiryItem>
    suspend fun cancelInquiry(inquiryId: Int): Result<InquiryItem>
    suspend fun getNotifications(): Result<Pair<List<NotificationItem>, Int>>
    suspend fun markAllNotificationsRead(): Result<Unit>
}

/**
 * Domain gateway for local camera photo persistence & EXIF/JPEG compression.
 */
interface InspectionMediaGateway {
    suspend fun saveAndCompressCapturedJpeg(rawJpegBytes: ByteArray): Result<CapturedPhotoRef>
}

interface DamageInferenceEngine : Closeable {
    val isClosed: Boolean
    suspend fun predict(requestId: String, header: ImageHeaderInfo): DamagePrediction
    suspend fun classify(requestId: String, header: ImageHeaderInfo): DamagePrediction =
        predict(requestId, header)

    suspend fun classifyResult(requestId: String, header: ImageHeaderInfo): DamageClassificationResult {
        val prediction = classify(requestId, header)
        val threshold = ModelContractConfig.DEFAULT.confidenceThreshold
        return if (prediction.abstained) {
            DamageClassificationResult.Abstained(
                reason = "Skor kepercayaan di bawah ambang kontrak.",
                topLabel = prediction.label,
                topConfidence = prediction.confidence,
                confidenceThreshold = threshold
            )
        } else {
            DamageClassificationResult.Classified(
                prediction = prediction,
                confidenceThreshold = threshold
            )
        }
    }
}

interface OnnxRuntimeExecutor : Closeable {
    val isClosed: Boolean
    suspend fun loadContractConfig(): ModelContractConfig = ModelContractConfig.DEFAULT
    suspend fun runInference(inputNchwTensor: FloatArray, shape: LongArray): FloatArray
}

interface InspectionStoreContract {
    fun readAll(limit: Int = 50): StoreReadResult<StoredInspectionRecord>
    fun saveAtomically(records: List<StoredInspectionRecord>): Result<Unit>
    fun deleteRecordAndArtifacts(recordId: String): Result<Boolean>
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
