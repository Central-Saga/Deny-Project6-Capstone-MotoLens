package com.motolens.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motolens.app.BuildConfig
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.remote.BaseUrlValidationResult
import com.motolens.app.data.remote.BaseUrlValidator
import com.motolens.app.ui.theme.CarbonBlack
import com.motolens.app.ui.theme.CrimsonRedPrimary
import com.motolens.app.ui.theme.SemanticGoodDealText
import com.motolens.app.ui.theme.ZincTextSecondary

/**
 * Dynamic Server API URL Dialog (No APK Rebuild Needed — PRD Bab 9 & Bab 12).
 * "Tes Koneksi" probes the candidate URL transiently without overwriting the saved URL
 * unless the user explicitly taps "Simpan URL".
 */
@Composable
fun ServerUrlDialog(
    currentUrl: String,
    healthStatusMessage: String?,
    isTestingHealth: Boolean = false,
    onSaveUrl: (String) -> Unit,
    onTestHealth: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var inputUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var validationError by remember(currentUrl) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Pengaturan Server API (Base URL)",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "Ubah endpoint backend Laravel tanpa build ulang APK",
                    fontSize = 11.sp,
                    color = ZincTextSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (BuildConfig.DEBUG) {
                    Text(
                        text = "Preset Cepat (Debug / Emulator):",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                inputUrl = SessionManager.PRESET_EMULATOR_URL
                                validationError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Emulator (10.0.2.2)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                inputUrl = SessionManager.PRESET_ADB_LOCALHOST_URL
                                validationError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "ADB (127.0.0.1)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = {
                        inputUrl = it
                        validationError = null
                    },
                    isError = validationError != null,
                    label = { Text("Base URL (/api/v1/)", fontSize = 12.sp) },
                    placeholder = { Text("https://api.motolens.id/api/v1/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                validationError?.takeIf { it.isNotBlank() }?.let { errText ->
                    Text(
                        text = errText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonRedPrimary
                    )
                }

                Text(
                    text = if (BuildConfig.DEBUG) {
                        "Tips: Gunakan URL HTTPS (misal Cloudflare Tunnel) atau loopback emulator/ADB (10.0.2.2 / 127.0.0.1) pada build debug."
                    } else {
                        "Keamanan: Build release wajib menggunakan endpoint HTTPS yang valid."
                    },
                    fontSize = 11.sp,
                    color = ZincTextSecondary
                )

                if (!healthStatusMessage.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFFF1F5F9),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = healthStatusMessage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (healthStatusMessage.contains("Healthy", ignoreCase = true) ||
                                healthStatusMessage.contains("Online", ignoreCase = true)
                            ) SemanticGoodDealText else CrimsonRedPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        when (val res = BaseUrlValidator.validateAndNormalize(inputUrl, BuildConfig.DEBUG)) {
                            is BaseUrlValidationResult.Invalid -> validationError = res.reason
                            is BaseUrlValidationResult.Valid -> {
                                validationError = null
                                onTestHealth(res.normalizedUrl)
                            }
                        }
                    },
                    enabled = !isTestingHealth && inputUrl.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (isTestingHealth) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Text("Tes Koneksi", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Button(
                    onClick = {
                        when (val res = BaseUrlValidator.validateAndNormalize(inputUrl, BuildConfig.DEBUG)) {
                            is BaseUrlValidationResult.Invalid -> validationError = res.reason
                            is BaseUrlValidationResult.Valid -> {
                                validationError = null
                                onSaveUrl(res.normalizedUrl)
                                onDismiss()
                            }
                        }
                    },
                    enabled = inputUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("Simpan URL", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = CarbonBlack)
            }
        }
    )
}
