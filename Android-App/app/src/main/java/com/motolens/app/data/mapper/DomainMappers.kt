package com.motolens.app.data.mapper

import com.motolens.app.data.model.DetectionCountsDto
import com.motolens.app.data.model.DetectionItemDto
import com.motolens.app.data.model.ExplainablePriceBreakdownDto
import com.motolens.app.data.model.HealthCheckDataDto
import com.motolens.app.data.model.InquiryItemDto
import com.motolens.app.data.model.InquiryMotorcycleSummaryDto
import com.motolens.app.data.model.InquiryPartyDto
import com.motolens.app.data.model.InspectionCertificateDto
import com.motolens.app.data.model.InspectionSummaryDto
import com.motolens.app.data.model.MotorcycleDetailDto
import com.motolens.app.data.model.MotorcycleInspectionDto
import com.motolens.app.data.model.MotorcycleListItemDto
import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.data.model.NotificationItemDto
import com.motolens.app.data.model.PriceHistoryItemDto
import com.motolens.app.data.model.SellerBasicDto
import com.motolens.app.data.model.UserDto
import com.motolens.app.domain.model.DetectionCounts
import com.motolens.app.domain.model.DetectionItem
import com.motolens.app.domain.model.ExplainablePriceBreakdown
import com.motolens.app.domain.model.HealthCheckData
import com.motolens.app.domain.model.InquiryItem
import com.motolens.app.domain.model.InquiryMotorcycleSummary
import com.motolens.app.domain.model.InquiryParty
import com.motolens.app.domain.model.InspectionCertificate
import com.motolens.app.domain.model.InspectionSummary
import com.motolens.app.domain.model.MotorcycleDetail
import com.motolens.app.domain.model.MotorcycleInspection
import com.motolens.app.domain.model.MotorcycleListItem
import com.motolens.app.domain.model.MotorcycleModelRef
import com.motolens.app.domain.model.NotificationItem
import com.motolens.app.domain.model.PriceHistoryItem
import com.motolens.app.domain.model.SellerBasic
import com.motolens.app.domain.model.UserProfile

fun UserDto.toDomain(): UserProfile = UserProfile(
    id = id,
    name = name,
    email = email,
    phoneWhatsapp = phoneWhatsapp,
    avatarUrl = avatarUrl,
    isActive = isActive,
    roles = roles
)

fun MotorcycleModelRefDto.toDomain(): MotorcycleModelRef = MotorcycleModelRef(
    id = id,
    brand = brand,
    modelName = modelName,
    fullName = fullName,
    category = category,
    engineCc = engineCc,
    standardPrice = standardPrice,
    basePrice = basePrice,
    priceSource = priceSource,
    priceReferenceDate = priceReferenceDate,
    isActive = isActive
)

fun InspectionSummaryDto.toDomain(): InspectionSummary = InspectionSummary(
    scratchCount = scratchCount,
    dentCount = dentCount,
    accidentCount = accidentCount,
    totalDamages = totalDamages,
    damagePenaltyPercent = damagePenaltyPercent
)

fun SellerBasicDto.toDomain(): SellerBasic = SellerBasic(
    id = id,
    name = name,
    phoneWhatsapp = phoneWhatsapp,
    avatarUrl = avatarUrl
)

fun MotorcycleListItemDto.toDomain(): MotorcycleListItem = MotorcycleListItem(
    id = id,
    motorcycleModelId = motorcycleModelId,
    title = title,
    brand = brand,
    modelName = modelName,
    isCustomModel = isCustomModel,
    category = category,
    engineCc = engineCc,
    year = year,
    odometerKm = odometerKm,
    taxStatus = taxStatus,
    sellerPrice = sellerPrice,
    baseDepreciatedPrice = baseDepreciatedPrice,
    mlPredictedPrice = mlPredictedPrice,
    priceLabel = priceLabel,
    conditionGrade = conditionGrade,
    locationAddress = locationAddress,
    status = status,
    moderationStatus = moderationStatus,
    rejectionReason = rejectionReason,
    verificationStatus = verificationStatus,
    sourceType = sourceType,
    isCameraVerified = isCameraVerified,
    isFavorited = isFavorited,
    inspectionSummary = inspectionSummary?.toDomain(),
    mainImageUrl = mainImageUrl,
    seller = seller?.toDomain(),
    createdAt = createdAt
)

fun DetectionCountsDto.toDomain(): DetectionCounts = DetectionCounts(
    scratch = scratch,
    dent = dent,
    accident = accident,
    total = total
)

fun DetectionItemDto.toDomain(): DetectionItem = DetectionItem(
    classId = classId,
    className = className,
    confidence = confidence,
    parsedBbox = parsedBbox
)

fun ExplainablePriceBreakdownDto.toDomain(): ExplainablePriceBreakdown = ExplainablePriceBreakdown(
    standardPrice = standardPrice,
    vehicleYear = vehicleYear,
    vehicleAgeYears = vehicleAgeYears,
    ageDepreciationPercent = ageDepreciationPercent,
    ageDepreciationAmount = ageDepreciationAmount,
    odometerKm = odometerKm,
    odometerPenalty = odometerPenalty,
    taxStatus = taxStatus,
    taxPenalty = taxPenalty,
    baseDepreciatedPrice = baseDepreciatedPrice,
    detectionCounts = detectionCounts?.toDomain(),
    damagePenaltyPercent = damagePenaltyPercent,
    mlPredictedPrice = mlPredictedPrice,
    sellerPrice = sellerPrice,
    priceLabel = priceLabel,
    conditionGrade = conditionGrade,
    confidenceThreshold = confidenceThreshold,
    modelVersion = modelVersion
)

fun InspectionCertificateDto.toDomain(): InspectionCertificate = InspectionCertificate(
    id = id,
    certificateNumber = certificateNumber,
    inspectedAt = inspectedAt,
    modelName = modelName,
    modelVersion = modelVersion,
    modelSha256 = modelSha256,
    confidenceThreshold = confidenceThreshold,
    nmsIouThreshold = nmsIouThreshold,
    sourceType = sourceType,
    verificationStatus = verificationStatus,
    imageWidth = imageWidth,
    imageHeight = imageHeight,
    inferenceTimeMs = inferenceTimeMs,
    annotatedImageUrl = annotatedImageUrl ?: annotatedPhotoUrl,
    rawImageUrl = rawImageUrl ?: rawPhotoUrl,
    allDetections = allDetections.map { it.toDomain() },
    counts = counts?.toDomain()
)

fun PriceHistoryItemDto.toDomain(): PriceHistoryItem = PriceHistoryItem(
    id = id,
    oldPrice = oldPrice,
    newPrice = newPrice,
    createdAt = createdAt
)

fun MotorcycleDetailDto.toDomain(): MotorcycleDetail = MotorcycleDetail(
    id = id,
    motorcycleModelId = motorcycleModelId,
    title = title,
    description = description,
    brand = brand,
    modelName = modelName,
    isCustomModel = isCustomModel,
    category = category,
    engineCc = engineCc,
    year = year,
    odometerKm = odometerKm,
    taxStatus = taxStatus,
    sellerPrice = sellerPrice,
    baseDepreciatedPrice = baseDepreciatedPrice,
    mlPredictedPrice = mlPredictedPrice,
    damagePenaltyPercent = damagePenaltyPercent,
    priceLabel = priceLabel,
    conditionGrade = conditionGrade,
    locationAddress = locationAddress,
    status = status,
    moderationStatus = moderationStatus,
    rejectionReason = rejectionReason,
    verificationStatus = verificationStatus,
    sourceType = sourceType,
    isCameraVerified = isCameraVerified,
    isFavorited = isFavorited,
    mainImageUrl = mainImageUrl,
    seller = seller?.toDomain(),
    priceBreakdown = priceBreakdown?.toDomain(),
    priceHistories = priceHistories?.map { it.toDomain() },
    inspectionCertificate = inspectionCertificate?.toDomain()
)

fun MotorcycleInspectionDto.toDomain(): MotorcycleInspection = MotorcycleInspection(
    id = id,
    certificateNumber = certificateNumber,
    motorcycleId = motorcycleId,
    motorcycleModelId = motorcycleModelId,
    brand = brand,
    vehicleBrand = vehicleBrand,
    vehicleModelName = vehicleModelName,
    isCustomModel = isCustomModel,
    userId = userId,
    modelName = modelName,
    modelVersion = modelVersion,
    modelSha256 = modelSha256,
    confidenceThreshold = confidenceThreshold,
    nmsIouThreshold = nmsIouThreshold,
    sourceType = sourceType,
    inspectionStatus = inspectionStatus,
    verificationStatus = verificationStatus,
    imageWidth = imageWidth,
    imageHeight = imageHeight,
    scratchCount = scratchCount,
    dentCount = dentCount,
    accidentCount = accidentCount,
    totalDamagesDetected = totalDamagesDetected,
    averageConfidence = averageConfidence,
    inferenceTimeMs = inferenceTimeMs,
    baseDepreciatedPrice = baseDepreciatedPrice,
    mlPredictedPrice = mlPredictedPrice,
    damagePenaltyPercent = damagePenaltyPercent,
    annotatedImageUrl = annotatedImageUrl,
    annotatedPhotoUrl = annotatedPhotoUrl,
    rawImageUrl = rawImageUrl,
    rawPhotoUrl = rawPhotoUrl,
    allDetections = allDetections.map { it.toDomain() },
    priceBreakdown = priceBreakdown?.toDomain(),
    inspectedAt = inspectedAt
)

fun InquiryMotorcycleSummaryDto.toDomain(): InquiryMotorcycleSummary = InquiryMotorcycleSummary(
    id = id,
    title = title,
    brand = brand,
    modelName = modelName,
    year = year,
    sellerPrice = sellerPrice,
    locationAddress = locationAddress
)

fun InquiryPartyDto.toDomain(): InquiryParty = InquiryParty(
    id = id,
    name = name,
    phone = phone,
    phoneWhatsapp = phoneWhatsapp
)

fun InquiryItemDto.toDomain(): InquiryItem = InquiryItem(
    id = id,
    motorcycleId = motorcycleId,
    motorcycle = motorcycle?.toDomain(),
    buyer = buyer?.toDomain(),
    seller = seller?.toDomain(),
    appointmentDate = appointmentDate,
    offeredPrice = offeredPrice,
    notes = notes,
    status = status,
    createdAt = createdAt
)

fun NotificationItemDto.toDomain(): NotificationItem = NotificationItem(
    id = id,
    type = type,
    title = title,
    message = message,
    isRead = isRead,
    readAt = readAt,
    createdAt = createdAt
)

fun HealthCheckDataDto.toDomain(): HealthCheckData = HealthCheckData(
    status = status,
    version = version
)
