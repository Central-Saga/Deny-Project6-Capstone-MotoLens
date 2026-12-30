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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motolens.app.ui.components.*
import com.motolens.app.ui.theme.*
import com.motolens.app.ui.viewmodel.MotoLensUiState
import com.motolens.app.util.Formatters
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun MotorcycleDetailScreen(
    uiState: MotoLensUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit = {},
    onRequireLogin: () -> Unit = {},
    onToggleFavorite: (Int) -> Unit,
    onSubmitInquiry: (motorcycleId: Int, appointmentDate: String, offeredPrice: Long?, notes: String?) -> Unit
) {
    val detail = uiState.selectedDetail
    var showBoxes by remember { mutableStateOf(true) }
    var showInquiryDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
    ) {
        // Top Header Bar
        Surface(
            color = CarbonBlack,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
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
                        text = "Detail & Sertifikat Inspeksi AI",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (detail != null) {
                    IconButton(onClick = { onToggleFavorite(detail.id) }) {
                        Icon(
                            imageVector = if (detail.isFavorited) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorit",
                            tint = if (detail.isFavorited) CrimsonRedPrimary else Color.White
                        )
                    }
                }
            }
        }

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CrimsonRedPrimary)
            }
            return
        }

        if (detail == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = CrimsonRedPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Gagal Memuat Detail Motor",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = ZincTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = uiState.errorMessage
                                ?: "Data unit tidak ditemukan atau koneksi ke server terputus.",
                            fontSize = 12.sp,
                            color = ZincTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onBack) {
                                Text("Kembali", fontSize = 12.sp)
                            }
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Coba Lagi", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            return
        }

        val cert = detail.inspectionCertificate
        val rawPhotoUrl = Formatters.resolveMediaUrl(
            cert?.bestPhotoUrl ?: detail.mainImageUrl,
            uiState.activeBaseUrl
        )
        val isOwner = uiState.currentUser != null &&
            detail.seller != null &&
            uiState.currentUser.id == detail.seller.id

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Photo + Proportional Bounding Box Canvas (PRD Bab 3.5)
            BoundingBoxPhotoCanvas(
                imageModel = rawPhotoUrl,
                imageWidth = cert?.imageWidth ?: 640,
                imageHeight = cert?.imageHeight ?: 640,
                detections = cert?.allDetections ?: emptyList(),
                showBoxes = showBoxes
            )

            // Toggle BBox & Certificate Number Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sertifikat: ${cert?.certificateNumber ?: "MTL-VERIFIED"}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ZincTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                FilterChip(
                    selected = showBoxes,
                    onClick = { showBoxes = !showBoxes },
                    label = {
                        Text(
                            text = if (showBoxes) "Sembunyikan BBox AI" else "Tampilkan BBox AI",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }

            // 2. Main Info Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PriceBadge(label = detail.priceLabel)
                        ConditionBadge(grade = detail.conditionGrade)
                        VerificationBadge(
                            sourceType = detail.sourceType,
                            isCameraVerified = detail.isCameraVerified
                        )
                    }

                    Text(
                        text = if ((detail.engineCc ?: 0) > 0) {
                            "${detail.brand} ${detail.modelName} (${detail.engineCc}cc)"
                        } else {
                            "${detail.brand} ${detail.modelName}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = CrimsonRedPrimary
                    )
                    Text(
                        text = detail.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = ZincTextPrimary
                    )

                    Text(
                        text = Formatters.formatRupiah(detail.sellerPrice),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = CrimsonRedPrimary
                    )

                    Text(
                        text = "Tahun ${detail.year} • ${Formatters.formatNumber(detail.odometerKm)} km • Pajak ${detail.taxStatus.uppercase()} • ${detail.locationAddress}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ZincTextSecondary
                    )

                    if (!detail.description.isNullOrBlank()) {
                        Text(
                            text = detail.description,
                            fontSize = 12.sp,
                            color = ZincTextPrimary
                        )
                    }

                    cert?.counts?.let { counts ->
                        DamageSummaryPills(
                            scratchCount = counts.scratch,
                            dentCount = counts.dent,
                            accidentCount = counts.accident
                        )
                    }
                }
            }

            // 3. Explainable Price Breakdown (Bab 4.8)
            detail.priceBreakdown?.let { breakdown ->
                ExplainablePriceBreakdownCard(breakdown = breakdown)
            }

            // 4. AI Limitation Disclaimer Card (PRD Bab 3.3)
            Surface(
                color = Color(0xFFFFFBEB),
                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "BATASAN INSPEKSI VISUAL AI (BAB 3.3)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF92400E)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Model YOLOv8n ONNX hanya mendeteksi anomali visual bodi luar (Scratch, Dent, Accident). " +
                            "Sistem tidak memeriksa mesin internal, rangka tersembunyi, kelistrikan, atau dokumen STNK/BPKB. " +
                            "Gunakan fitur Booking Survei di bawah untuk pengecekan fisik langsung.",
                        fontSize = 11.sp,
                        color = Color(0xFF78350F)
                    )
                }
            }

            // 5. CTA Booking Survei Fisik (check auth before opening dialog & block owner self-booking)
            Button(
                onClick = {
                    if (!uiState.isAuthenticated) {
                        onRequireLogin()
                    } else {
                        showInquiryDialog = true
                    }
                },
                enabled = detail.status == "available" && !isOwner,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.EventAvailable, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isOwner -> "Ini adalah Listing Motor Anda"
                        detail.status == "available" -> "Ajukan Jadwal Survei Fisik (COD)"
                        else -> "Unit Sudah ${detail.status.uppercase()}"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showInquiryDialog && detail != null) {
        val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }
        val tomorrow = remember { LocalDate.now().plusDays(1) }
        var selectedDate by remember { mutableStateOf(tomorrow.format(dateFmt)) }
        var selectedTime by remember { mutableStateOf("10:00:00") }
        var appointmentDate by remember { mutableStateOf("$selectedDate $selectedTime") }
        var offeredPriceStr by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var formError by remember { mutableStateOf<String?>(null) }

        val dateOptions = remember(tomorrow) {
            listOf(
                "Besok" to tomorrow.format(dateFmt),
                "+2 Hari" to tomorrow.plusDays(1).format(dateFmt),
                "+3 Hari" to tomorrow.plusDays(2).format(dateFmt)
            )
        }
        val timeOptions = remember { listOf("09:00:00" to "09:00", "11:00:00" to "11:00", "14:00:00" to "14:00", "16:00:00" to "16:00") }
        val dateRegex = remember { Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}(:\\d{2})?$") }

        AlertDialog(
            onDismissRequest = { showInquiryDialog = false },
            title = {
                Text("Jadwalkan Survei Fisik", fontWeight = FontWeight.Black, fontSize = 16.sp)
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Pilih Cepat Hari & Jam:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ZincTextSecondary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dateOptions.forEach { (label, isoDate) ->
                            FilterChip(
                                selected = selectedDate == isoDate,
                                onClick = {
                                    selectedDate = isoDate
                                    appointmentDate = "$selectedDate $selectedTime"
                                    formError = null
                                },
                                label = { Text("$label ($isoDate)", fontSize = 10.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        timeOptions.forEach { (timeVal, label) ->
                            FilterChip(
                                selected = selectedTime == timeVal,
                                onClick = {
                                    selectedTime = timeVal
                                    appointmentDate = "$selectedDate $selectedTime"
                                    formError = null
                                },
                                label = { Text("$label WITA", fontSize = 10.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = appointmentDate,
                        onValueChange = {
                            appointmentDate = it
                            formError = null
                        },
                        label = { Text("Tanggal & Jam (YYYY-MM-DD HH:mm:ss)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = offeredPriceStr,
                        onValueChange = { offeredPriceStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Tawaran Harga Opsional (Rp)") },
                        placeholder = { Text("Contoh: ${detail.sellerPrice}") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan untuk Penjual") },
                        placeholder = { Text("Contoh: Cek fisik mesin & STNK/BPKB di lokasi") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    formError?.let { errText ->
                        Text(
                            text = errText,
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
                        val trimmed = appointmentDate.trim()
                        if (!dateRegex.matches(trimmed)) {
                            formError = "Gunakan format tanggal & jam yang valid: YYYY-MM-DD HH:mm:ss"
                            return@Button
                        }
                        val normalized = if (trimmed.length == 16) "$trimmed:00" else trimmed
                        onSubmitInquiry(
                            detail.id,
                            normalized,
                            offeredPriceStr.toLongOrNull(),
                            notes.trim().takeIf { it.isNotEmpty() }
                        )
                        showInquiryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                ) {
                    Text("Kirim Pengajuan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showInquiryDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
