package com.motolens.app.ui.viewmodel

import com.motolens.app.BuildConfig
import com.motolens.app.domain.model.CapturedPhotoRef
import com.motolens.app.domain.model.InquiryItem
import com.motolens.app.domain.model.MotorcycleDetail
import com.motolens.app.domain.model.MotorcycleInspection
import com.motolens.app.domain.model.MotorcycleListItem
import com.motolens.app.domain.model.MotorcycleModelRef
import com.motolens.app.domain.model.NotificationItem
import com.motolens.app.domain.model.UserProfile

/**
 * Snapshot of application data carried across sealed [MotoLensUiState] branches.
 */
data class MotoLensAppData(
    val activeBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val healthCheckMessage: String? = null,
    val isTestingHealth: Boolean = false,
    val currentUser: UserProfile? = null,
    val isAuthenticated: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val catalogItems: List<MotorcycleListItem> = emptyList(),
    val motorcycleModels: List<MotorcycleModelRef> = emptyList(),
    val isLoadingModels: Boolean = false,
    val modelsErrorMessage: String? = null,
    val searchQuery: String = "",
    val selectedBrand: String = "",
    val selectedPriceLabel: String = "",
    val selectedConditionGrade: String = "",
    val selectedDetailId: Int? = null,
    val selectedDetail: MotorcycleDetail? = null,
    val capturedPhoto: CapturedPhotoRef? = null,
    val capturedLatitude: Double? = null,
    val capturedLongitude: Double? = null,
    val capturedAccuracyM: Float? = null,
    val inspectedModelId: Int? = null,
    val inspectedBrand: String = "",
    val inspectedModelName: String = "",
    val inspectedYear: Int = 2023,
    val latestInspection: MotorcycleInspection? = null,
    val isInspecting: Boolean = false,
    val isPublishing: Boolean = false,
    val myMotorcycles: List<MotorcycleListItem> = emptyList(),
    val sellerInquiries: List<InquiryItem> = emptyList(),
    val buyerInquiries: List<InquiryItem> = emptyList(),
    val notifications: List<NotificationItem> = emptyList(),
    val unreadNotificationCount: Int = 0
)

/**
 * Sealed UI state contract (`AND-06.02`) for [MotoLensViewModel].
 */
sealed interface MotoLensUiState {
    val data: MotoLensAppData

    data class Loading(override val data: MotoLensAppData = MotoLensAppData(isLoading = true)) : MotoLensUiState
    data class Ready(override val data: MotoLensAppData = MotoLensAppData()) : MotoLensUiState
    data class Error(val message: String, override val data: MotoLensAppData = MotoLensAppData()) : MotoLensUiState

    val activeBaseUrl: String get() = data.activeBaseUrl
    val healthCheckMessage: String? get() = data.healthCheckMessage
    val isTestingHealth: Boolean get() = data.isTestingHealth
    val currentUser: UserProfile? get() = data.currentUser
    val isAuthenticated: Boolean get() = data.isAuthenticated
    val isLoading: Boolean get() = this is Loading || data.isLoading
    val errorMessage: String? get() = (this as? Error)?.message ?: data.errorMessage
    val successMessage: String? get() = data.successMessage
    val catalogItems: List<MotorcycleListItem> get() = data.catalogItems
    val motorcycleModels: List<MotorcycleModelRef> get() = data.motorcycleModels
    val isLoadingModels: Boolean get() = data.isLoadingModels
    val modelsErrorMessage: String? get() = data.modelsErrorMessage
    val searchQuery: String get() = data.searchQuery
    val selectedBrand: String get() = data.selectedBrand
    val selectedPriceLabel: String get() = data.selectedPriceLabel
    val selectedConditionGrade: String get() = data.selectedConditionGrade
    val selectedDetailId: Int? get() = data.selectedDetailId
    val selectedDetail: MotorcycleDetail? get() = data.selectedDetail
    val capturedPhoto: CapturedPhotoRef? get() = data.capturedPhoto
    val capturedLatitude: Double? get() = data.capturedLatitude
    val capturedLongitude: Double? get() = data.capturedLongitude
    val capturedAccuracyM: Float? get() = data.capturedAccuracyM
    val inspectedModelId: Int? get() = data.inspectedModelId
    val inspectedBrand: String get() = data.inspectedBrand
    val inspectedModelName: String get() = data.inspectedModelName
    val inspectedYear: Int get() = data.inspectedYear
    val latestInspection: MotorcycleInspection? get() = data.latestInspection
    val isInspecting: Boolean get() = data.isInspecting
    val isPublishing: Boolean get() = data.isPublishing
    val myMotorcycles: List<MotorcycleListItem> get() = data.myMotorcycles
    val sellerInquiries: List<InquiryItem> get() = data.sellerInquiries
    val buyerInquiries: List<InquiryItem> get() = data.buyerInquiries
    val notifications: List<NotificationItem> get() = data.notifications
    val unreadNotificationCount: Int get() = data.unreadNotificationCount
}

/**
 * ViewModel-managed draft and dialog state for all screens so Composables remain stateless.
 */
data class ScreenDrafts(
    val showServerDialog: Boolean = false,
    // Auth
    val loginEmail: String = "",
    val loginPassword: String = "",
    val loginPasswordVisible: Boolean = false,
    val registerName: String = "",
    val registerEmail: String = "",
    val registerPhone: String = "",
    val registerPassword: String = "",
    val registerPasswordVisible: Boolean = false,
    // Catalog
    val catalogLocalSearch: String = "",
    // Camera
    val hasCameraPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val permissionRequestedOnce: Boolean = false,
    val cameraGpsLat: Double? = null,
    val cameraGpsLng: Double? = null,
    val cameraGpsAcc: Float? = null,
    val isCapturingPhoto: Boolean = false,
    val cameraError: String? = null,
    // Inspection Form
    val formBrand: String = "",
    val formModel: String = "",
    val formYear: String = "2023",
    val formOdometer: String = "",
    val formTaxStatus: String = "active",
    val formSellerPrice: String = "",
    val formValidationError: String? = null,
    // Inspection Result
    val resultInitializedForInspectionId: Int? = null,
    val resultShowBboxOverlay: Boolean = true,
    val resultShowFeedbackDialog: Boolean = false,
    val resultBrand: String = "",
    val resultModel: String = "",
    val resultTitle: String = "",
    val resultSellerPrice: String = "",
    val resultLocationAddress: String = "",
    val resultDescription: String = "",
    val resultPublishError: String? = null,
    val feedbackType: String = "false_positive",
    val feedbackComment: String = "",
    val feedbackError: String? = null,
    // Motorcycle Detail
    val detailShowBoxes: Boolean = true,
    val detailShowInquiryDialog: Boolean = false,
    val inquirySelectedDate: String = "",
    val inquirySelectedTime: String = "10:00:00",
    val inquiryAppointmentDate: String = "",
    val inquiryOfferedPrice: String = "",
    val inquiryNotes: String = "",
    val inquiryFormError: String? = null,
    // Garage & Activity
    val garageActiveSubTab: Int = 0,
    val editingMotorcycle: MotorcycleListItem? = null,
    val editMotorcyclePrice: String = "",
    val editMotorcycleStatus: String = "available",
    val pendingDeleteMotorcycle: MotorcycleListItem? = null,
    val showLogoutConfirm: Boolean = false
)

sealed interface ScreenDraftsUiState {
    data class Active(val drafts: ScreenDrafts = ScreenDrafts()) : ScreenDraftsUiState
}
