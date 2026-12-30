package com.motolens.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motolens.app.ui.theme.*
import com.motolens.app.ui.viewmodel.MotoLensViewModel
import com.motolens.app.ui.viewmodel.ScreenDraftsUiState

@Composable
fun LoginScreen(
    viewModel: MotoLensViewModel,
    onLogin: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onOpenServerDialog: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val drafts = (draftsState as ScreenDraftsUiState.Active).drafts

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            color = CarbonBlack,
            contentColor = Color.White,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = CrimsonRedPrimary,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "MOTOLENS ANDROID",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenServerDialog,
                        border = BorderStroke(1.dp, Color(0xFF3F3F46)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SettingsEthernet,
                            contentDescription = "Server URL",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Server URL", fontSize = 11.sp, color = Color.White)
                    }
                }

                Text(
                    text = "Masuk ke Showroom & Scanner AI",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "Gunakan akun Sanctum untuk menjalankan inspeksi kamera lapangan CameraX dan mengelola garasi Anda.",
                    fontSize = 12.sp,
                    color = Color(0xFFA1A1AA)
                )
                Text(
                    text = "Endpoint Aktif: ${uiState.activeBaseUrl}",
                    fontSize = 10.sp,
                    color = Color(0xFFF87171),
                    fontWeight = FontWeight.Bold
                )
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "AKUN DEMO CAPSTONE (SEKALI KLIK)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = CrimsonRedPrimary
                )
                Button(
                    onClick = {
                        viewModel.updateDrafts {
                            it.copy(loginEmail = "user@motolens.id", loginPassword = "Password123!")
                        }
                        onLogin("user@motolens.id", "Password123!")
                    },
                    enabled = !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Demo User (user@motolens.id)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                    text = "Login Kredensial Akun",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                OutlinedTextField(
                    value = drafts.loginEmail,
                    onValueChange = { next -> viewModel.updateDrafts { it.copy(loginEmail = next) } },
                    label = { Text("Email") },
                    placeholder = { Text("user@motolens.id") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = drafts.loginPassword,
                    onValueChange = { next -> viewModel.updateDrafts { it.copy(loginPassword = next) } },
                    label = { Text("Password") },
                    placeholder = { Text("Masukkan kata sandi") },
                    visualTransformation = if (drafts.loginPasswordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                viewModel.updateDrafts {
                                    it.copy(loginPasswordVisible = !it.loginPasswordVisible)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (drafts.loginPasswordVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (drafts.loginPasswordVisible) {
                                    "Sembunyikan Password"
                                } else {
                                    "Tampilkan Password"
                                }
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onLogin(drafts.loginEmail.trim(), drafts.loginPassword) },
                    enabled = !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text("Masuk Sekarang", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                TextButton(
                    onClick = onNavigateToRegister,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "Belum punya akun? Daftar Member Baru",
                        color = CrimsonRedPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun RegisterScreen(
    viewModel: MotoLensViewModel,
    onRegister: (String, String, String, String) -> Unit,
    onNavigateToLogin: () -> Unit,
    onOpenServerDialog: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val drafts = (draftsState as ScreenDraftsUiState.Active).drafts

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ShowroomWhite)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Registrasi Member MotoLens",
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = ZincTextPrimary,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onOpenServerDialog,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SettingsEthernet,
                    contentDescription = "Server URL",
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Server", fontSize = 11.sp)
            }
        }

        Text(
            text = "Pendaftaran publik otomatis menetapkan role 'user' sesuai kebijakan keamanan PRD Bab 11.1.",
            fontSize = 12.sp,
            color = ZincTextSecondary
        )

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
                OutlinedTextField(
                    value = drafts.registerName,
                    onValueChange = { next -> viewModel.updateDrafts { it.copy(registerName = next) } },
                    label = { Text("Nama Lengkap") },
                    placeholder = { Text("Contoh: I Made Pratama") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = drafts.registerEmail,
                    onValueChange = { next -> viewModel.updateDrafts { it.copy(registerEmail = next) } },
                    label = { Text("Alamat Email") },
                    placeholder = { Text("Contoh: nama@email.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = drafts.registerPhone,
                    onValueChange = { next ->
                        val sanitized = next.filter { ch -> ch.isDigit() || ch == '+' }
                        viewModel.updateDrafts { it.copy(registerPhone = sanitized) }
                    },
                    label = { Text("Nomor WhatsApp Aktif") },
                    placeholder = { Text("Contoh: 081234567890") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = drafts.registerPassword,
                    onValueChange = { next -> viewModel.updateDrafts { it.copy(registerPassword = next) } },
                    label = { Text("Password (Min. 8 Karakter)") },
                    placeholder = { Text("Minimal 8 karakter") },
                    visualTransformation = if (drafts.registerPasswordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                viewModel.updateDrafts {
                                    it.copy(registerPasswordVisible = !it.registerPasswordVisible)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (drafts.registerPasswordVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (drafts.registerPasswordVisible) {
                                    "Sembunyikan Password"
                                } else {
                                    "Tampilkan Password"
                                }
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onRegister(
                            drafts.registerName.trim(),
                            drafts.registerEmail.trim(),
                            drafts.registerPassword,
                            drafts.registerPhone.trim()
                        )
                    },
                    enabled = !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRedPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text("Daftar & Masuk", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                TextButton(
                    onClick = onNavigateToLogin,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Sudah punya akun? Kembali ke Login", color = CarbonBlack, fontSize = 12.sp)
                }
            }
        }
    }
}
