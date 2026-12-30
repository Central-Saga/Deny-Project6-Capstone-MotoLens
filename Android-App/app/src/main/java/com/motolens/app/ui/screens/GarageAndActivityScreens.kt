package com.motolens.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motolens.app.core.Formatters
import com.motolens.app.domain.model.InquiryItem
import com.motolens.app.ui.theme.*
import com.motolens.app.ui.viewmodel.MotoLensViewModel
import com.motolens.app.ui.viewmodel.ScreenDraftsUiState

@Composable
fun GarageAndActivityScreen(
    viewModel: MotoLensViewModel,
    onRefresh: () -> Unit,
    onSelectMotorcycle: (Int) -> Unit = {},
    onUpdateMotorcycle: (id: Int, price: Long, status: String) -> Unit,
    onDeleteMotorcycle: (id: Int) -> Unit,
    onRespondSellerInquiry: (inquiryId: Int, status: String) -> Unit,
    onCancelBuyerInquiry: (inquiryId: Int) -> Unit,
    onMarkAllNotificationsRead: () -> Unit,
    onOpenServerDialog: () -> Unit,
    onShowError: (String) -> Unit = {},
    onLogout: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val drafts = (draftsState as ScreenDraftsUiState.Active).drafts

    val subTabs = listOf(
        0 to "Motor Saya (${uiState.myMotorcycles.size})",
        1 to "Survei Masuk (${uiState.sellerInquiries.size})",
        2 to "Survei Keluar (${uiState.buyerInquiries.size})",
        3 to "Notifikasi (${uiState.unreadNotificationCount})"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
    ) {
        Surface(
            color = CarbonBlack,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = uiState.currentUser?.name ?: "Member MotoLens",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.currentUser?.email ?: ""} • ${if (uiState.currentUser?.isAdmin == true) "ADMIN" else "MEMBER"}",
                            fontSize = 11.sp,
                            color = Color(0xFFF87171),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row {
                        IconButton(onClick = onOpenServerDialog) {
                            Icon(
                                imageVector = Icons.Default.SettingsEthernet,
                                contentDescription = "Server URL",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Segarkan",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = { viewModel.updateDrafts { it.copy(showLogoutConfirm = true) } }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Logout",
                                tint = CrimsonRedPrimary
                            )
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(subTabs, key = { it.first }) { (idx, title) ->
                        Surface(
                            onClick = { viewModel.updateDrafts { it.copy(garageActiveSubTab = idx) } },
                            color = if (drafts.garageActiveSubTab == idx) CrimsonRedPrimary else CarbonSurface,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp)
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (drafts.garageActiveSubTab) {
                0 -> {
                    if (uiState.myMotorcycles.isEmpty()) {
                        item {
                            EmptyActivityCard("Anda belum memiliki listing motor di garasi.")
                        }
                    } else {
                        items(uiState.myMotorcycles, key = { it.id }) { unit ->
                            Card(
                                onClick = { onSelectMotorcycle(unit.id) },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = unit.title,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Surface(
                                            color = when (unit.moderationStatus) {
                                                "approved" -> SemanticGoodDealBg
                                                "rejected" -> SemanticOverpricedBg
                                                else -> Color(0xFFFEF3C7)
                                            },
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = unit.moderationStatus.uppercase(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black,
                                                color = CarbonBlack,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = "${Formatters.formatRupiah(unit.sellerPrice)} • Status: ${unit.status.uppercase()}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CrimsonRedPrimary
                                    )

                                    if (unit.moderationStatus.equals("rejected", ignoreCase = true) &&
                                        !unit.rejectionReason.isNullOrBlank()
                                    ) {
                                        Surface(
                                            color = Color(0xFFFFF1F2),
                                            border = BorderStroke(1.dp, Color(0xFFFECDD3)),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Alasan Penolakan Admin: ${unit.rejectionReason}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF9F1239),
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.updateDrafts {
                                                    it.copy(
                                                        editingMotorcycle = unit,
                                                        editMotorcyclePrice = unit.sellerPrice.toString(),
                                                        editMotorcycleStatus = unit.status
                                                    )
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Ubah Harga/Status", fontSize = 11.sp, maxLines = 1)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                viewModel.updateDrafts { it.copy(pendingDeleteMotorcycle = unit) }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRedPrimary)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Arsipkan", fontSize = 11.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (uiState.sellerInquiries.isEmpty()) {
                        item { EmptyActivityCard("Belum ada pengajuan jadwal survei masuk.") }
                    } else {
                        items(uiState.sellerInquiries, key = { it.id }) { inq ->
                            InquiryCard(
                                inq = inq,
                                isSellerView = true,
                                onRespondSeller = onRespondSellerInquiry,
                                onCancelBuyer = onCancelBuyerInquiry,
                                onShowError = onShowError
                            )
                        }
                    }
                }

                2 -> {
                    if (uiState.buyerInquiries.isEmpty()) {
                        item { EmptyActivityCard("Anda belum mengajukan jadwal survei ke penjual.") }
                    } else {
                        items(uiState.buyerInquiries, key = { it.id }) { inq ->
                            InquiryCard(
                                inq = inq,
                                isSellerView = false,
                                onRespondSeller = onRespondSellerInquiry,
                                onCancelBuyer = onCancelBuyerInquiry,
                                onShowError = onShowError
                            )
                        }
                    }
                }

                3 -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Notifikasi Sistem (${uiState.unreadNotificationCount} belum dibaca)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.unreadNotificationCount > 0) {
                                TextButton(onClick = onMarkAllNotificationsRead) {
                                    Text("Tandai Semua Dibaca", color = CrimsonRedPrimary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    if (uiState.notifications.isEmpty()) {
                        item { EmptyActivityCard("Belum ada notifikasi baru.") }
                    } else {
                        items(uiState.notifications, key = { it.id }) { notif ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (notif.isRead) CardSurfaceWhite else CrimsonRedLight.copy(alpha = 0.35f)
                                ),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = notif.title,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = notif.message ?: "",
                                        fontSize = 12.sp,
                                        color = ZincTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    drafts.editingMotorcycle?.let { unit ->
        AlertDialog(
            onDismissRequest = { viewModel.updateDrafts { it.copy(editingMotorcycle = null) } },
            title = { Text("Ubah Listing Motor", fontWeight = FontWeight.Black, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = drafts.editMotorcyclePrice,
                        onValueChange = { next ->
                            val clean = next.filter { ch -> ch.isDigit() }
                            viewModel.updateDrafts { it.copy(editMotorcyclePrice = clean) }
                        },
                        label = { Text("Harga Penjual (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("available", "booked", "sold").forEach { st ->
                            FilterChip(
                                selected = drafts.editMotorcycleStatus == st,
                                onClick = { viewModel.updateDrafts { it.copy(editMotorcycleStatus = st) } },
                                label = { Text(st.uppercase(), fontSize = 10.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateMotorcycle(
                            unit.id,
                            drafts.editMotorcyclePrice.toLongOrNull() ?: unit.sellerPrice,
                            drafts.editMotorcycleStatus
                        )
                        viewModel.updateDrafts { it.copy(editingMotorcycle = null) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.updateDrafts { it.copy(editingMotorcycle = null) } }) {
                    Text("Batal")
                }
            }
        )
    }

    drafts.pendingDeleteMotorcycle?.let { unit ->
        AlertDialog(
            onDismissRequest = { viewModel.updateDrafts { it.copy(pendingDeleteMotorcycle = null) } },
            title = { Text("Arsipkan Listing Motor?", fontWeight = FontWeight.Black, fontSize = 16.sp) },
            text = {
                Text(
                    text = "Listing \"${unit.title}\" akan diarsipkan dan tidak lagi tampil di katalog showroom. Lanjutkan?",
                    fontSize = 13.sp,
                    color = ZincTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMotorcycle(unit.id)
                        viewModel.updateDrafts { it.copy(pendingDeleteMotorcycle = null) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                ) {
                    Text("Ya, Arsipkan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.updateDrafts { it.copy(pendingDeleteMotorcycle = null) } }) {
                    Text("Batal")
                }
            }
        )
    }

    if (drafts.showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.updateDrafts { it.copy(showLogoutConfirm = false) } },
            title = { Text("Keluar dari Akun?", fontWeight = FontWeight.Black, fontSize = 16.sp) },
            text = {
                Text(
                    text = "Anda akan keluar dari sesi ${uiState.currentUser?.email ?: "MotoLens"}. Anda perlu login kembali untuk mengakses Garasi & Kamera Inspeksi AI.",
                    fontSize = 13.sp,
                    color = ZincTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateDrafts { it.copy(showLogoutConfirm = false) }
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary)
                ) {
                    Text("Keluar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.updateDrafts { it.copy(showLogoutConfirm = false) } }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun InquiryCard(
    inq: InquiryItem,
    isSellerView: Boolean,
    onRespondSeller: (Int, String) -> Unit,
    onCancelBuyer: (Int) -> Unit,
    onShowError: (String) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val isApprovedStatus = inq.status.equals("accepted", ignoreCase = true) ||
        inq.status.equals("approved", ignoreCase = true)
    val contactPhone = if (isSellerView) {
        inq.buyer?.phone?.takeIf { it.isNotBlank() } ?: inq.buyer?.phoneWhatsapp?.takeIf { it.isNotBlank() }
    } else {
        inq.seller?.phone?.takeIf { it.isNotBlank() } ?: inq.seller?.phoneWhatsapp?.takeIf { it.isNotBlank() }
    }
    val waUrl = Formatters.buildWhatsAppSurveyUrl(
        rawPhone = contactPhone,
        motorTitle = inq.motorcycle?.title ?: "Motor #${inq.motorcycleId}",
        appointmentDate = inq.appointmentDate
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = inq.motorcycle?.title ?: "Motor #${inq.motorcycleId}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                Text(
                    text = inq.status.uppercase(),
                    fontWeight = FontWeight.Black,
                    fontSize = 11.sp,
                    color = CrimsonRedPrimary
                )
            }

            Text(
                text = "Jadwal Survei: ${inq.appointmentDate}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = if (isSellerView) {
                    "Pembeli: ${inq.buyer?.name ?: "-"} (${contactPhone ?: "-"})"
                } else {
                    "Penjual: ${inq.seller?.name ?: "-"} (${contactPhone ?: "-"})"
                },
                fontSize = 11.sp,
                color = ZincTextSecondary
            )

            inq.offeredPrice?.takeIf { it > 0L }?.let { offered ->
                Text(
                    text = "Tawaran Harga: ${Formatters.formatRupiah(offered)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SemanticGoodDealText
                )
            }

            if (!inq.notes.isNullOrBlank()) {
                Text(
                    text = "\"${inq.notes}\"",
                    fontSize = 11.sp,
                    color = ZincTextSecondary
                )
            }

            if (isApprovedStatus && waUrl != null) {
                Button(
                    onClick = {
                        try {
                            uriHandler.openUri(waUrl)
                        } catch (_: Exception) {
                            onShowError("WhatsApp atau browser tidak tersedia untuk membuka kontak (${contactPhone ?: "-"}). ")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Hubungi via WhatsApp",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            if (isSellerView && inq.status == "pending") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRespondSeller(inq.id, "accepted") },
                        colors = ButtonDefaults.buttonColors(containerColor = SemanticGoodDealText),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Terima", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onRespondSeller(inq.id, "rejected") },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Tolak", fontSize = 11.sp, color = CrimsonRedPrimary)
                    }
                }
            } else if (!isSellerView && inq.status == "pending") {
                OutlinedButton(
                    onClick = { onCancelBuyer(inq.id) },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Batalkan Survei", fontSize = 11.sp, color = CrimsonRedPrimary)
                }
            }
        }
    }
}

@Composable
private fun EmptyActivityCard(message: String) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurfaceWhite),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = ZincTextSecondary,
            modifier = Modifier.padding(20.dp)
        )
    }
}
