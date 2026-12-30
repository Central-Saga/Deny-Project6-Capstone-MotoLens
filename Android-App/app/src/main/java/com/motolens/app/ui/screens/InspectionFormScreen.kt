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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.motolens.app.domain.util.MotorcycleModelMatcher
import com.motolens.app.ui.components.HybridVehicleModelInput
import com.motolens.app.ui.theme.*
import com.motolens.app.ui.viewmodel.MotoLensViewModel
import com.motolens.app.ui.viewmodel.ScreenDraftsUiState
import java.util.Calendar

/**
 * Vehicle Specification Form after Live CameraX Capture (`InspectionFormScreen`).
 */
@Composable
fun InspectionFormScreen(
    viewModel: MotoLensViewModel,
    onRetakePhoto: () -> Unit,
    onReloadModels: () -> Unit = {},
    onRunInspection: (
        modelId: Int?,
        brand: String,
        modelName: String,
        year: Int,
        odometerKm: Int,
        taxStatus: String,
        sellerPrice: Long?
    ) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val drafts = (draftsState as ScreenDraftsUiState.Active).drafts

    val models = uiState.motorcycleModels
    LaunchedEffect(Unit) {
        if (uiState.motorcycleModels.isEmpty() && !uiState.isLoadingModels) {
            onReloadModels()
        }
        viewModel.updateDrafts {
            it.copy(
                formBrand = it.formBrand.ifBlank { uiState.inspectedBrand },
                formModel = it.formModel.ifBlank { uiState.inspectedModelName },
                formYear = it.formYear.ifBlank { uiState.inspectedYear.toString() }
            )
        }
    }

    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val resolvedSelection = remember(models, drafts.formBrand, drafts.formModel) {
        MotorcycleModelMatcher.resolveSelection(models, drafts.formBrand, drafts.formModel)
    }
    val photoFile = uiState.capturedPhotoFile
    val hasValidPhoto = photoFile != null && photoFile.exists() && photoFile.length() > 0L
    val fileSizeKb = (photoFile?.length() ?: 0L) / 1024L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Form Spesifikasi & Inferensi YOLOv8",
            fontSize = 20.sp,
            fontWeight = FontWeight.Black,
            color = ZincTextPrimary
        )

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CarbonBlack),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CarbonSurface),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasValidPhoto) {
                        AsyncImage(
                            model = photoFile,
                            contentDescription = "Foto CameraX",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        Surface(
                            color = CrimsonRedPrimary,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(12.dp))
                                Text(
                                    text = "ANDROID_CAMERA (${fileSizeKb} KB <= 2MB)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "Foto kamera belum tersedia. Ambil foto langsung melalui CameraX.",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Button(
                                onClick = onRetakePhoto,
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Buka Kamera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uiState.capturedLatitude != null) {
                            "GPS: ${"%.4f".format(uiState.capturedLatitude)}, ${"%.4f".format(uiState.capturedLongitude)}"
                        } else {
                            "EXIF Normalized • Siap dikirim ke ONNX Runtime"
                        },
                        color = Color(0xFFA1A1AA),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    TextButton(onClick = onRetakePhoto) {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Foto Ulang", color = Color(0xFFF87171), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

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
                    text = "Identitas Merek & Tipe Motor",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ZincTextPrimary
                )

                HybridVehicleModelInput(
                    models = models,
                    brandValue = drafts.formBrand,
                    modelValue = drafts.formModel,
                    onBrandChange = { next ->
                        viewModel.updateDrafts { it.copy(formBrand = next, formValidationError = null) }
                    },
                    onModelChange = { next ->
                        viewModel.updateDrafts { it.copy(formModel = next, formValidationError = null) }
                    },
                    isLoadingModels = uiState.isLoadingModels,
                    modelsErrorMessage = uiState.modelsErrorMessage,
                    onReloadModels = onReloadModels
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = drafts.formYear,
                        onValueChange = { next ->
                            val clean = next.filter { ch -> ch.isDigit() }.take(4)
                            viewModel.updateDrafts { it.copy(formYear = clean, formValidationError = null) }
                        },
                        label = { Text("Tahun", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("Contoh: 2023") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = drafts.formOdometer,
                        onValueChange = { next ->
                            val clean = next.filter { ch -> ch.isDigit() }
                            viewModel.updateDrafts { it.copy(formOdometer = clean, formValidationError = null) }
                        },
                        label = { Text("Odometer (KM)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("Contoh: 14500") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Status Pajak STNK:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = drafts.formTaxStatus == "active",
                        onClick = { viewModel.updateDrafts { it.copy(formTaxStatus = "active") } },
                        label = { Text("Pajak Hidup (Active)", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CarbonBlack,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = drafts.formTaxStatus == "expired",
                        onClick = { viewModel.updateDrafts { it.copy(formTaxStatus = "expired") } },
                        label = { Text("Pajak Mati (Expired)", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CrimsonRedPrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                OutlinedTextField(
                    value = drafts.formSellerPrice,
                    onValueChange = { next ->
                        val clean = next.filter { ch -> ch.isDigit() }
                        viewModel.updateDrafts { it.copy(formSellerPrice = clean, formValidationError = null) }
                    },
                    label = { Text("Rencana Harga Jual Penjual (Rp - Opsional)") },
                    placeholder = { Text("Contoh: 24500000") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                drafts.formValidationError?.let { errText ->
                    Text(
                        text = errText,
                        color = CrimsonRedPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        if (!hasValidPhoto) {
                            viewModel.updateDrafts {
                                it.copy(formValidationError = "Foto kamera belum tersedia. Silakan ambil foto melalui CameraX.")
                            }
                            return@Button
                        }
                        if (resolvedSelection.brand.isBlank() || resolvedSelection.modelName.isBlank()) {
                            viewModel.updateDrafts {
                                it.copy(formValidationError = "Merek dan tipe/model motor wajib diisi atau dipilih terlebih dahulu.")
                            }
                            return@Button
                        }
                        val parsedYear = drafts.formYear.toIntOrNull()
                        if (parsedYear == null || parsedYear !in 1980..(currentYear + 1)) {
                            viewModel.updateDrafts {
                                it.copy(formValidationError = "Masukkan tahun pembuatan yang valid (1980–${currentYear + 1}).")
                            }
                            return@Button
                        }
                        val parsedOdo = drafts.formOdometer.toIntOrNull()
                        if (parsedOdo == null || parsedOdo < 0) {
                            viewModel.updateDrafts {
                                it.copy(formValidationError = "Masukkan angka odometer (KM) motor terlebih dahulu.")
                            }
                            return@Button
                        }
                        onRunInspection(
                            resolvedSelection.motorcycleModelId,
                            resolvedSelection.brand,
                            resolvedSelection.modelName,
                            parsedYear,
                            parsedOdo,
                            drafts.formTaxStatus,
                            drafts.formSellerPrice.toLongOrNull()
                        )
                    },
                    enabled = !uiState.isInspecting && hasValidPhoto,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                ) {
                    if (uiState.isInspecting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Menjalankan Inferensi YOLOv8 ONNX...",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(Icons.Default.Memory, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Jalankan Deteksi AI & Estimasi Harga",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
