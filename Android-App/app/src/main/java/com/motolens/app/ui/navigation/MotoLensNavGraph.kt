package com.motolens.app.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.motolens.app.ui.components.ServerUrlDialog
import com.motolens.app.ui.screens.*
import com.motolens.app.ui.theme.CarbonBlack
import com.motolens.app.ui.theme.CrimsonRedPrimary
import com.motolens.app.ui.theme.SemanticGoodDealText
import com.motolens.app.ui.viewmodel.MotoLensViewModel
import com.motolens.app.ui.viewmodel.ScreenDraftsUiState

object Routes {
    const val CATALOG = "catalog"
    const val DETAIL = "detail"
    const val CAMERA_SCANNER = "camera_scanner"
    const val INSPECTION_FORM = "inspection_form"
    const val INSPECTION_RESULT = "inspection_result"
    const val GARAGE = "garage"
    const val LOGIN = "login"
    const val REGISTER = "register"
}

@Composable
fun MotoLensAppRoot(viewModel: MotoLensViewModel) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draftsState by viewModel.draftsState.collectAsStateWithLifecycle()
    val drafts = (draftsState as ScreenDraftsUiState.Active).drafts
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.CATALOG

    fun navigateTopLevelTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        topBar = {
            val msg = uiState.errorMessage ?: uiState.successMessage
            if (!msg.isNullOrBlank()) {
                val isError = uiState.errorMessage != null
                Surface(
                    color = if (isError) CrimsonRedPrimary else SemanticGoodDealText,
                    contentColor = Color.White,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { viewModel.clearBannerMessages() },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("TUTUP", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (currentRoute != Routes.CAMERA_SCANNER) {
                NavigationBar(
                    containerColor = CarbonBlack,
                    contentColor = Color.White
                ) {
                    NavigationBarItem(
                        selected = currentRoute == Routes.CATALOG || currentRoute == Routes.DETAIL,
                        onClick = { navigateTopLevelTab(Routes.CATALOG) },
                        icon = { Icon(Icons.Default.TwoWheeler, contentDescription = "Showroom") },
                        label = { Text("Showroom", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = CrimsonRedPrimary,
                            indicatorColor = CrimsonRedPrimary,
                            unselectedIconColor = Color(0xFFA1A1AA),
                            unselectedTextColor = Color(0xFFA1A1AA)
                        )
                    )

                    NavigationBarItem(
                        selected = currentRoute == Routes.CAMERA_SCANNER ||
                            currentRoute == Routes.INSPECTION_FORM ||
                            currentRoute == Routes.INSPECTION_RESULT,
                        onClick = {
                            if (!uiState.isAuthenticated) {
                                navigateTopLevelTab(Routes.LOGIN)
                            } else {
                                navController.navigate(Routes.CAMERA_SCANNER) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        icon = { Icon(Icons.Default.CameraAlt, contentDescription = "CameraX AI") },
                        label = { Text("Inspeksi AI", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = CrimsonRedPrimary,
                            indicatorColor = CrimsonRedPrimary,
                            unselectedIconColor = Color(0xFFA1A1AA),
                            unselectedTextColor = Color(0xFFA1A1AA)
                        )
                    )

                    NavigationBarItem(
                        selected = currentRoute == Routes.GARAGE ||
                            currentRoute == Routes.LOGIN ||
                            currentRoute == Routes.REGISTER,
                        onClick = {
                            if (uiState.isAuthenticated) {
                                viewModel.refreshGarageAndActivity()
                                navigateTopLevelTab(Routes.GARAGE)
                            } else {
                                navigateTopLevelTab(Routes.LOGIN)
                            }
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (uiState.unreadNotificationCount > 0) {
                                        Badge(containerColor = CrimsonRedPrimary) {
                                            Text(uiState.unreadNotificationCount.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (uiState.isAuthenticated) Icons.Default.Garage else Icons.Default.Person,
                                    contentDescription = "Garasi"
                                )
                            }
                        },
                        label = {
                            Text(
                                text = if (uiState.isAuthenticated) "Garasi Saya" else "Login",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = CrimsonRedPrimary,
                            indicatorColor = CrimsonRedPrimary,
                            unselectedIconColor = Color(0xFFA1A1AA),
                            unselectedTextColor = Color(0xFFA1A1AA)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.CATALOG,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.CATALOG) {
                HomeCatalogScreen(
                    viewModel = viewModel,
                    onUpdateFilters = { search, brand, priceLabel, grade ->
                        viewModel.updateCatalogFilters(search, brand, priceLabel, grade)
                    },
                    onRefreshCatalog = { viewModel.loadCatalog() },
                    onSelectMotorcycle = { id ->
                        viewModel.loadMotorcycleDetail(id)
                        navController.navigate(Routes.DETAIL) {
                            launchSingleTop = true
                        }
                    },
                    onOpenCameraScanner = {
                        if (uiState.isAuthenticated) {
                            navController.navigate(Routes.CAMERA_SCANNER) {
                                launchSingleTop = true
                            }
                        } else {
                            navigateTopLevelTab(Routes.LOGIN)
                        }
                    },
                    onOpenServerDialog = { viewModel.updateDrafts { it.copy(showServerDialog = true) } }
                )
            }

            composable(Routes.DETAIL) {
                MotorcycleDetailScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onRetry = { viewModel.retryMotorcycleDetail() },
                    onRequireLogin = {
                        navController.navigate(Routes.LOGIN) {
                            launchSingleTop = true
                        }
                    },
                    onToggleFavorite = { id ->
                        if (!uiState.isAuthenticated) {
                            navController.navigate(Routes.LOGIN) {
                                launchSingleTop = true
                            }
                        } else {
                            viewModel.toggleFavorite(id)
                        }
                    },
                    onSubmitInquiry = { id, date, price, notes ->
                        if (!uiState.isAuthenticated) {
                            navController.navigate(Routes.LOGIN) {
                                launchSingleTop = true
                            }
                        } else {
                            viewModel.submitSurveyInquiry(id, date, price, notes)
                        }
                    }
                )
            }

            composable(Routes.CAMERA_SCANNER) {
                CameraInspectionScreen(
                    viewModel = viewModel,
                    onBack = {
                        if (!navController.popBackStack()) {
                            navigateTopLevelTab(Routes.CATALOG)
                        }
                    },
                    onPhotoBytesCaptured = { rawBytes, lat, lng, acc ->
                        viewModel.onCameraPhotoBytesCaptured(rawBytes, lat, lng, acc) {
                            navController.navigate(Routes.INSPECTION_FORM) {
                                launchSingleTop = true
                            }
                        }
                    }
                )
            }

            composable(Routes.INSPECTION_FORM) {
                InspectionFormScreen(
                    viewModel = viewModel,
                    onRetakePhoto = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Routes.CAMERA_SCANNER) {
                                launchSingleTop = true
                            }
                        }
                    },
                    onReloadModels = { viewModel.loadReferenceModels() },
                    onRunInspection = { modelId, brand, modelName, year, odo, tax, sellerPrice ->
                        viewModel.runCameraInspection(
                            motorcycleModelId = modelId,
                            brand = brand,
                            modelName = modelName,
                            year = year,
                            odometerKm = odo,
                            taxStatus = tax,
                            sellerPrice = sellerPrice,
                            onSuccess = {
                                navController.navigate(Routes.INSPECTION_RESULT) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                )
            }

            composable(Routes.INSPECTION_RESULT) {
                InspectionResultScreen(
                    viewModel = viewModel,
                    onBack = {
                        if (!navController.popBackStack()) {
                            navigateTopLevelTab(Routes.CATALOG)
                        }
                    },
                    onReloadModels = { viewModel.loadReferenceModels() },
                    onSubmitFeedback = { id, type, comment ->
                        viewModel.submitInspectionFeedback(id, type, comment)
                    },
                    onPublishListing = { inspectionId, modelId, brand, modelName, title, desc, price, loc ->
                        viewModel.publishListingFromInspection(
                            inspectionId = inspectionId,
                            motorcycleModelId = modelId,
                            brand = brand,
                            modelName = modelName,
                            title = title,
                            description = desc,
                            sellerPrice = price,
                            locationAddress = loc,
                            onPublished = {
                                navController.navigate(Routes.GARAGE) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                )
            }

            composable(Routes.GARAGE) {
                GarageAndActivityScreen(
                    viewModel = viewModel,
                    onRefresh = { viewModel.refreshGarageAndActivity() },
                    onSelectMotorcycle = { id ->
                        viewModel.loadMotorcycleDetail(id)
                        navController.navigate(Routes.DETAIL) {
                            launchSingleTop = true
                        }
                    },
                    onUpdateMotorcycle = { id, price, status ->
                        viewModel.updateMyMotorcycle(id, price, status)
                    },
                    onDeleteMotorcycle = { id ->
                        viewModel.deleteMyMotorcycle(id)
                    },
                    onRespondSellerInquiry = { id, status ->
                        viewModel.respondToSellerInquiry(id, status)
                    },
                    onCancelBuyerInquiry = { id ->
                        viewModel.cancelBuyerInquiry(id)
                    },
                    onMarkAllNotificationsRead = {
                        viewModel.markAllNotificationsRead()
                    },
                    onOpenServerDialog = { viewModel.updateDrafts { it.copy(showServerDialog = true) } },
                    onShowError = { msg -> viewModel.showErrorMessage(msg) },
                    onLogout = {
                        viewModel.logout()
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                inclusive = false
                            }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Routes.LOGIN) {
                LoginScreen(
                    viewModel = viewModel,
                    onLogin = { email, password ->
                        viewModel.login(email, password) {
                            navController.navigate(Routes.CATALOG) {
                                popUpTo(Routes.CATALOG) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    },
                    onNavigateToRegister = {
                        navController.navigate(Routes.REGISTER) {
                            launchSingleTop = true
                        }
                    },
                    onOpenServerDialog = { viewModel.updateDrafts { it.copy(showServerDialog = true) } }
                )
            }

            composable(Routes.REGISTER) {
                RegisterScreen(
                    viewModel = viewModel,
                    onRegister = { name, email, pass, phone ->
                        viewModel.register(name, email, pass, phone) {
                            navController.navigate(Routes.CATALOG) {
                                popUpTo(Routes.CATALOG) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    },
                    onNavigateToLogin = {
                        if (!navController.popBackStack()) {
                            navigateTopLevelTab(Routes.LOGIN)
                        }
                    },
                    onOpenServerDialog = { viewModel.updateDrafts { it.copy(showServerDialog = true) } }
                )
            }
        }
    }

    if (drafts.showServerDialog) {
        ServerUrlDialog(
            currentUrl = uiState.activeBaseUrl,
            healthStatusMessage = uiState.healthCheckMessage,
            isTestingHealth = uiState.isTestingHealth,
            onSaveUrl = { viewModel.saveServerBaseUrl(it) },
            onTestHealth = { viewModel.testServerHealth(it) },
            onDismiss = {
                viewModel.clearHealthCheckMessage()
                viewModel.updateDrafts { it.copy(showServerDialog = false) }
            }
        )
    }
}
