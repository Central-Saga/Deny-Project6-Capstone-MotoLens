package com.motolens.app.domain.model

import com.motolens.app.core.NormalizedBbox

/**
 * Pure domain models for MotoLens (zero dependencies on data/, ml/, di/, or ui/).
 */
data class UserProfile(
    val id: Int = 0,
    val name: String = "",
    val email: String = "",
    val phoneWhatsapp: String? = null,
    val avatarUrl: String? = null,
    val isActive: Boolean = true,
    val roles: List<String> = emptyList()
) {
    val isAdmin: Boolean
        get() = roles.any { it.equals("admin", ignoreCase = true) }
}

data class MotorcycleModelRef(
    val id: Int = 0,
    val brand: String = "",
    val modelName: String = "",
    val fullName: String? = null,
    val category: String? = "matic",
    val engineCc: Int = 150,
    val standardPrice: Long = 0L,
    val basePrice: Long? = null,
    val priceSource: String? = null,
    val priceReferenceDate: String? = null,
    val isActive: Boolean = true
) {
    val effectiveStandardPrice: Long
        get() = if (standardPrice > 0L) standardPrice else (basePrice ?: 0L)

    val displayTitle: String
        get() = fullName ?: "$brand $modelName (${engineCc}cc)"
}

data class InspectionSummary(
    val scratchCount: Int = 0,
    val dentCount: Int = 0,
    val accidentCount: Int = 0,
    val totalDamages: Int = 0,
    val damagePenaltyPercent: Double = 0.0
)

data class SellerBasic(
    val id: Int = 0,
    val name: String = "",
    val phoneWhatsapp: String? = null,
    val avatarUrl: String? = null
)

data class MotorcycleListItem(
    val id: Int = 0,
    val motorcycleModelId: Int? = null,
    val title: String = "",
    val brand: String = "",
    val modelName: String = "",
    val isCustomModel: Boolean = false,
    val category: String? = "",
    val engineCc: Int? = null,
    val year: Int = 2022,
    val odometerKm: Int = 0,
    val taxStatus: String = "active",
    val sellerPrice: Long = 0L,
    val baseDepreciatedPrice: Long = 0L,
    val mlPredictedPrice: Long = 0L,
    val priceLabel: String? = null,
    val conditionGrade: String? = null,
    val locationAddress: String = "Denpasar, Bali",
    val status: String = "available",
    val moderationStatus: String = "approved",
    val rejectionReason: String? = null,
    val verificationStatus: String = "submitted",
    val sourceType: String? = "android_camera",
    val isCameraVerified: Boolean = false,
    val isFavorited: Boolean = false,
    val inspectionSummary: InspectionSummary? = null,
    val mainImageUrl: String? = null,
    val seller: SellerBasic? = null,
    val createdAt: String? = null
)

data class DetectionCounts(
    val scratch: Int = 0,
    val dent: Int = 0,
    val accident: Int = 0,
    val total: Int = 0
)

data class DetectionItem(
    val classId: Int? = null,
    val className: String = "Scratch",
    val confidence: Float = 0f,
    val parsedBbox: NormalizedBbox? = null
)

data class ExplainablePriceBreakdown(
    val standardPrice: Long = 0L,
    val vehicleYear: Int = 2022,
    val vehicleAgeYears: Int = 0,
    val ageDepreciationPercent: Double = 0.0,
    val ageDepreciationAmount: Long = 0L,
    val odometerKm: Int = 0,
    val odometerPenalty: Long = 0L,
    val taxStatus: String = "active",
    val taxPenalty: Long = 0L,
    val baseDepreciatedPrice: Long = 0L,
    val detectionCounts: DetectionCounts? = null,
    val damagePenaltyPercent: Double = 0.0,
    val mlPredictedPrice: Long = 0L,
    val sellerPrice: Long? = null,
    val priceLabel: String? = null,
    val conditionGrade: String? = null,
    val confidenceThreshold: Double = 0.35,
    val modelVersion: String = "v1.0.0"
)

data class InspectionCertificate(
    val id: Int = 0,
    val certificateNumber: String = "",
    val inspectedAt: String? = null,
    val modelName: String = "YOLOv8n-ONNX",
    val modelVersion: String = "v1.0.0",
    val modelSha256: String? = null,
    val confidenceThreshold: Double = 0.35,
    val nmsIouThreshold: Double = 0.45,
    val sourceType: String = "android_camera",
    val verificationStatus: String = "submitted",
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val inferenceTimeMs: Int? = null,
    val annotatedImageUrl: String? = null,
    val rawImageUrl: String? = null,
    val allDetections: List<DetectionItem> = emptyList(),
    val counts: DetectionCounts? = null
) {
    val bestPhotoUrl: String?
        get() = rawImageUrl ?: annotatedImageUrl
}

data class PriceHistoryItem(
    val id: Int = 0,
    val oldPrice: Long = 0L,
    val newPrice: Long = 0L,
    val createdAt: String = ""
)

data class MotorcycleDetail(
    val id: Int = 0,
    val motorcycleModelId: Int? = null,
    val title: String = "",
    val description: String? = null,
    val brand: String = "",
    val modelName: String = "",
    val isCustomModel: Boolean = false,
    val category: String? = "",
    val engineCc: Int? = null,
    val year: Int = 2022,
    val odometerKm: Int = 0,
    val taxStatus: String = "active",
    val sellerPrice: Long = 0L,
    val baseDepreciatedPrice: Long = 0L,
    val mlPredictedPrice: Long = 0L,
    val damagePenaltyPercent: Double = 0.0,
    val priceLabel: String? = null,
    val conditionGrade: String? = null,
    val locationAddress: String = "",
    val status: String = "available",
    val moderationStatus: String = "approved",
    val rejectionReason: String? = null,
    val verificationStatus: String = "submitted",
    val sourceType: String? = "android_camera",
    val isCameraVerified: Boolean = false,
    val isFavorited: Boolean = false,
    val mainImageUrl: String? = null,
    val seller: SellerBasic? = null,
    val priceBreakdown: ExplainablePriceBreakdown? = null,
    val priceHistories: List<PriceHistoryItem>? = null,
    val inspectionCertificate: InspectionCertificate? = null
)

data class MotorcycleInspection(
    val id: Int = 0,
    val certificateNumber: String = "",
    val motorcycleId: Int? = null,
    val motorcycleModelId: Int? = null,
    val brand: String? = null,
    val vehicleBrand: String? = null,
    val vehicleModelName: String? = null,
    val isCustomModel: Boolean = false,
    val userId: Int = 0,
    val modelName: String = "YOLOv8n-ONNX",
    val modelVersion: String = "v1.0.0",
    val modelSha256: String? = null,
    val confidenceThreshold: Double = 0.35,
    val nmsIouThreshold: Double = 0.45,
    val sourceType: String = "android_camera",
    val inspectionStatus: String = "completed",
    val verificationStatus: String = "submitted",
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val scratchCount: Int = 0,
    val dentCount: Int = 0,
    val accidentCount: Int = 0,
    val totalDamagesDetected: Int = 0,
    val averageConfidence: Double? = null,
    val inferenceTimeMs: Int? = null,
    val baseDepreciatedPrice: Long = 0L,
    val mlPredictedPrice: Long = 0L,
    val damagePenaltyPercent: Double = 0.0,
    val annotatedImageUrl: String? = null,
    val annotatedPhotoUrl: String? = null,
    val rawImageUrl: String? = null,
    val rawPhotoUrl: String? = null,
    val allDetections: List<DetectionItem> = emptyList(),
    val priceBreakdown: ExplainablePriceBreakdown? = null,
    val inspectedAt: String? = null
) {
    val resolvedBrand: String?
        get() = vehicleBrand?.takeIf { it.isNotBlank() } ?: brand?.takeIf { it.isNotBlank() }

    val resolvedVehicleModelName: String?
        get() = vehicleModelName?.takeIf { it.isNotBlank() }
}

data class InquiryMotorcycleSummary(
    val id: Int = 0,
    val title: String = "",
    val brand: String = "",
    val modelName: String = "",
    val year: Int = 2022,
    val sellerPrice: Long = 0L,
    val locationAddress: String = ""
)

data class InquiryParty(
    val id: Int = 0,
    val name: String = "",
    val phone: String? = null,
    val phoneWhatsapp: String? = null
)

data class InquiryItem(
    val id: Int = 0,
    val motorcycleId: Int = 0,
    val motorcycle: InquiryMotorcycleSummary? = null,
    val buyer: InquiryParty? = null,
    val seller: InquiryParty? = null,
    val appointmentDate: String = "",
    val offeredPrice: Long? = null,
    val notes: String? = null,
    val status: String = "pending",
    val createdAt: String? = null
)

data class NotificationItem(
    val id: String = "",
    val type: String = "",
    val title: String = "",
    val message: String? = null,
    val isRead: Boolean = false,
    val readAt: String? = null,
    val createdAt: String? = null
)

data class HealthCheckData(
    val status: String = "unknown",
    val version: String? = null
)

data class CapturedPhotoRef(
    val storagePath: String,
    val sizeBytes: Long
) {
    val isValid: Boolean
        get() = storagePath.isNotBlank() && sizeBytes > 0L

    val sizeKb: Long
        get() = sizeBytes / 1024L
}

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

data class ImageHeaderInfo(
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val magicBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageHeaderInfo) return false
        return width == other.width &&
            height == other.height &&
            sizeBytes == other.sizeBytes &&
            magicBytes.contentEquals(other.magicBytes)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + magicBytes.contentHashCode()
        return result
    }
}

sealed class ImageValidationResult {
    data class Valid(val format: String, val clampedWidth: Int, val clampedHeight: Int) : ImageValidationResult()
    data class Rejected(val code: String, val userMessage: String) : ImageValidationResult()
}

data class DamagePrediction(
    val requestId: String,
    val classIndex: Int?,
    val label: String,
    val confidence: Float,
    val abstained: Boolean,
    val scores: List<Float>,
    val modelVersion: String
)

data class ModelContractConfig(
    val modelFile: String,
    val modelSha256: String,
    val modelVersion: String,
    val inputName: String,
    val inputShape: List<Long>,
    val labels: List<String>,
    val confidenceThreshold: Float,
    val abstainLabel: String
) {
    companion object {
        val DEFAULT = ModelContractConfig(
            modelFile = "model.onnx",
            modelSha256 = "",
            modelVersion = "optimized_v2",
            inputName = "images",
            inputShape = listOf(1L, 3L, 640L, 640L),
            labels = listOf("Accident", "Dent", "Scratch"),
            confidenceThreshold = 0.35f,
            abstainLabel = "NO_DAMAGE_OR_ABSTAIN"
        )
    }
}

sealed interface DamageClassificationResult {
    data class Classified(
        val prediction: DamagePrediction,
        val confidenceThreshold: Float
    ) : DamageClassificationResult

    data class Abstained(
        val reason: String,
        val topLabel: String?,
        val topConfidence: Float,
        val confidenceThreshold: Float
    ) : DamageClassificationResult

    data class Failed(
        val errorCode: String,
        val message: String
    ) : DamageClassificationResult
}

sealed class InspectionPipelineState {
    data object Idle : InspectionPipelineState()
    data class Loading(val requestId: String) : InspectionPipelineState()
    data class Result(val prediction: DamagePrediction) : InspectionPipelineState()
    data class Error(
        val requestId: String,
        val code: String,
        val message: String,
        val retriesExhausted: Boolean = false
    ) : InspectionPipelineState()
}
