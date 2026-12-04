package com.motolens.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motolens.app.ui.components.*
import com.motolens.app.ui.theme.*
import com.motolens.app.ui.viewmodel.MotoLensUiState
import com.motolens.app.util.Formatters
import com.motolens.app.util.MotorcycleModelMatcher

/**
 * Displays YOLOv8 ONNX Inference Results (`InspectionResultScreen`):
 * - Top Back/Done navigation bar (and actionable empty state)
 * - Proportional `BoundingBoxPhotoCanvas` (`[x1, y1, x2, y2]` scaled to `image_width` & `image_height`)
 * - Detection counts per class (`Scratch`, `Dent`, `Accident`) & inference time (ms)
 * - Explainable Price Breakdown (Bab 4.8)
 * - AI Feedback submission (`POST /api/v1/inspections/{id}/feedback`)
 * - Direct Listing Publication (`POST /api/v1/motorcycles`) with preserved / editable brand & model
 */
@Composable
fun InspectionResultScreen(
    uiState: MotoLensUiState,
    onBack: () -> Unit = {},
    onReloadModels: () -> Unit = {},
    onSubmitFeedback: (inspectionId: Int, feedbackType: String, comment: String) -> Unit,
    onPublishListing: (
        inspectionId: Int,
        modelId: Int?,
        brand: String,
        modelName: String,
        title: String,
        description: String?,
        sellerPrice: Long,
        locationAddress: String
    ) -> Unit
) {
    val inspection = uiState.latestInspection

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
    ) {
        // Top Header Bar with Back / Selesai action
        Surface(
            color = CarbonBlack,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = "Hasil Inspeksi AI & Terbitkan",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                TextButton(onClick = onBack) {
                    Text("Selesai", color = Color(0xFFF87171), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (inspection == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Belum ada hasil inspeksi aktif.",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = ZincTextSecondary
                    )
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                    ) {
                        Text("Kembali ke Showroom", fontWeight = FontWeight.Bold)
                    }
                }
            }
            return
        }

        LaunchedEffect(Unit) {
            if (uiState.motorcycleModels.isEmpty() && !uiState.isLoadingModels) {
                onReloadModels()
            }
        }

        val models = uiState.motorcycleModels
        val initialBrand = inspection.resolvedBrand ?: uiState.inspectedBrand
        val initialModel = inspection.resolvedVehicleModelName ?: uiState.inspectedModelName
        val vehicleYear = inspection.priceBreakdown?.vehicleYear ?: uiState.inspectedYear

        var showBboxOverlay by remember { mutableStateOf(true) }
        var showFeedbackDialog by remember { mutableStateOf(false) }

        var brandInput by remember(inspection.id) { mutableStateOf(initialBrand) }
        var modelInput by remember(inspection.id) { mutableStateOf(initialModel) }

        val resolvedSelection = remember(models, brandInput, modelInput) {
            MotorcycleModelMatcher.resolveSelection(models, brandInput, modelInput)
        }

        val defaultTitle = remember(inspection.id, initialBrand, initialModel, vehicleYear) {
            val label = listOf(initialBrand, initialModel).filter { it.isNotBlank() }.joinToString(" ")
            if (label.isNotBlank()) {
                "$label $vehicleYear — Terverifikasi AI"
            } else {
                "Unit Terverifikasi CameraX #${inspection.certificateNumber}"
            }
        }

        var listingTitle by remember(inspection.id) { mutableStateOf(defaultTitle) }
        var sellerPriceStr by remember(inspection.id, inspection.mlPredictedPrice) {
            mutableStateOf(
                (inspection.priceBreakdown?.sellerPrice ?: inspection.mlPredictedPrice).toString()
            )
        }
        var locationAddress by remember(inspection.id) { mutableStateOf("") }
        var description by remember(inspection.id) {
            mutableStateOf("")
        }
        var publishValidationError by remember { mutableStateOf<String?>(null) }

        val imageModel = uiState.capturedPhotoFile
            ?: Formatters.resolveMediaUrl(
                inspection.rawImageUrl
                    ?: inspection.rawPhotoUrl
                    ?: inspection.annotatedImageUrl
                    ?: inspection.annotatedPhotoUrl,
                uiState.activeBaseUrl
            )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Certificate Header Banner
            Surface(
                color = CarbonBlack,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SERTIFIKAT INSPEKSI AI YOLOv8",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CrimsonRedPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        VerificationBadge(
                            sourceType = inspection.sourceType,
                            isCameraVerified = inspection.sourceType == "android_camera"
                        )
                    }

                    Text(
                        text = inspection.certificateNumber,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )

                    val vehicleLabel = listOf(resolvedSelection.brand, resolvedSelection.modelName)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    if (vehicleLabel.isNotBlank()) {
                        Text(
                            text = "Unit: $vehicleLabel ($vehicleYear)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFDE68A)
                        )
                    }

                    Text(
                        text = "Model AI: ${inspection.modelName} (${inspection.modelVersion}) • Latensi: ${inspection.inferenceTimeMs ?: 0} ms",
                        fontSize = 11.sp,
                        color = Color(0xFFA1A1AA)
                    )
                }
            }

            // 2. Proportional Bounding Box Canvas (PRD Bab 3.5)
            BoundingBoxPhotoCanvas(
                imageModel = imageModel,
                imageWidth = inspection.imageWidth ?: 640,
                imageHeight = inspection.imageHeight ?: 640,
                detections = inspection.allDetections,
                showBoxes = showBboxOverlay
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    DamageSummaryPills(
                        scratchCount = inspection.scratchCount,
                        dentCount = inspection.dentCount,
                        accidentCount = inspection.accidentCount
                    )
                }

                TextButton(onClick = { showBboxOverlay = !showBboxOverlay }) {
                    Text(
                        text = if (showBboxOverlay) "Hide BBox" else "Show BBox",
                        color = CrimsonRedPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 3. Explainable Price Breakdown Card (PRD Bab 4.8)
            inspection.priceBreakdown?.let { breakdown ->
                ExplainablePriceBreakdownCard(breakdown = breakdown)
            }

            // 4. Button to Submit AI Feedback (`POST /api/v1/inspections/{id}/feedback`)
            OutlinedButton(
                onClick = { showFeedbackDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.RateReview, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Kirim Feedback Koreksi Deteksi AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            // 5. Publish Listing Form (`POST /api/v1/motorcycles`)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Terbitkan Listing ke Showroom Marketplace",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = ZincTextPrimary
                    )

                    // Konfirmasi / Edit Merek & Model (Hybrid Dropdown + Ketik Bebas)
                    HybridVehicleModelInput(
                        models = models,
                        brandValue = brandInput,
                        modelValue = modelInput,
                        onBrandChange = {
                            brandInput = it
                            publishValidationError = null
                        },
                        onModelChange = {
                            modelInput = it
                            publishValidationError = null
                        },
                        isLoadingModels = uiState.isLoadingModels,
                        modelsErrorMessage = uiState.modelsErrorMessage,
                        onReloadModels = onReloadModels
                    )

                    OutlinedTextField(
                        value = listingTitle,
                        onValueChange = {
                            listingTitle = it
                            publishValidationError = null
                        },
                        label = { Text("Judul Iklan Motor") },
                        placeholder = { Text("Contoh: Honda Genio 2023 Terawat") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = sellerPriceStr,
                        onValueChange = {
                            sellerPriceStr = it.filter { ch -> ch.isDigit() }
                            publishValidationError = null
                        },
                        label = { Text("Harga Penjual Final (Rp)") },
                        placeholder = { Text("Minimal Rp 500.000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = locationAddress,
                        onValueChange = {
                            locationAddress = it
                            publishValidationError = null
                        },
                        label = { Text("Alamat / Area Lokasi di Bali") },
                        placeholder = { Text("Contoh: Denpasar Barat, Bali") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Deskripsi Tambahan (Opsional)") },
                        placeholder = { Text("Contoh: Servis rutin, surat STNK/BPKB lengkap, ban baru.") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (publishValidationError != null) {
                        Text(
                            text = publishValidationError!!,
                            color = CrimsonRedPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = {
                            val parsedPrice = sellerPriceStr.toLongOrNull()
                            when {
                                resolvedSelection.brand.isBlank() || resolvedSelection.modelName.isBlank() -> {
                                    publishValidationError = "Merek dan tipe/model motor wajib diisi sebelum menerbitkan iklan."
                                    return@Button
                                }
                                listingTitle.isBlank() -> {
                                    publishValidationError = "Judul iklan motor wajib diisi."
                                    return@Button
                                }
                                parsedPrice == null || parsedPrice < 500_000L -> {
                                    publishValidationError = "Masukkan harga jual valid minimal Rp 500.000."
                                    return@Button
                                }
                                locationAddress.isBlank() -> {
                                    publishValidationError = "Alamat / area lokasi motor di Bali wajib diisi."
                                    return@Button
                                }
                            }
                            onPublishListing(
                                inspection.id,
                                resolvedSelection.motorcycleModelId,
                                resolvedSelection.brand,
                                resolvedSelection.modelName,
                                listingTitle.trim(),
                                description.trim().takeIf { it.isNotEmpty() },
                                parsedPrice!!,
                                locationAddress.trim()
                            )
                        },
                        enabled = !uiState.isPublishing,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        if (uiState.isPublishing) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(Icons.Default.Publish, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Terbitkan Listing Sekarang",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }

        if (showFeedbackDialog) {
            var feedbackType by remember { mutableStateOf("false_positive") }
            var comment by remember { mutableStateOf("") }
            var feedbackError by remember { mutableStateOf<String?>(null) }

            AlertDialog(
                onDismissRequest = { showFeedbackDialog = false },
                title = { Text("Feedback Hasil Deteksi AI", fontWeight = FontWeight.Black, fontSize = 16.sp) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "false_positive" to "False Positive",
                                "false_negative" to "Missed",
                                "wrong_class" to "Salah Kelas",
                                "accurate" to "Akurat"
                            ).forEach { (typeKey, label) ->
                                FilterChip(
                                    selected = feedbackType == typeKey,
                                    onClick = {
                                        feedbackType = typeKey
                                        feedbackError = null
                                    },
                                    label = { Text(label, fontSize = 10.sp, maxLines = 1) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = comment,
                            onValueChange = {
                                comment = it
                                feedbackError = null
                            },
                            label = { Text("Catatan Evaluasi Bounding Box") },
                            placeholder = {
                                Text(
                                    when (feedbackType) {
                                        "false_positive" -> "Contoh: Pantulan cahaya terdeteksi sebagai baret."
                                        "false_negative" -> "Contoh: Ada lecet di spakbor yang belum terdeteksi."
                                        "wrong_class" -> "Contoh: Penyok terdeteksi sebagai baret."
                                        else -> "Contoh: Deteksi sudah akurat pada bagian bodi utama."
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (feedbackError != null) {
                            Text(
                                text = feedbackError!!,
                                color = CrimsonRedPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (comment.isBlank()) {
                                feedbackError = "Catatan evaluasi wajib diisi sebelum mengirim feedback."
                                return@Button
                            }
                            onSubmitFeedback(inspection.id, feedbackType, comment.trim())
                            showFeedbackDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                    ) {
                        Text("Kirim Feedback", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFeedbackDialog = false }) {
                        Text("Batal")
                    }
                }
            )
        }
    }
}
