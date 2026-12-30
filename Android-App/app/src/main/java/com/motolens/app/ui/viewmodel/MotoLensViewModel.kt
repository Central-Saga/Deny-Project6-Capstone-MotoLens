package com.motolens.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.motolens.app.BuildConfig
import com.motolens.app.data.model.*
import com.motolens.app.data.remote.BaseUrlValidationResult
import com.motolens.app.data.remote.BaseUrlValidator
import com.motolens.app.data.repository.MotoLensRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class MotoLensUiState(
    val activeBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val healthCheckMessage: String? = null,
    val isTestingHealth: Boolean = false,
    val currentUser: UserDto? = null,
    val isAuthenticated: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,

    // Catalog & Filters
    val catalogItems: List<MotorcycleListItemDto> = emptyList(),
    val motorcycleModels: List<MotorcycleModelRefDto> = emptyList(),
    val isLoadingModels: Boolean = false,
    val modelsErrorMessage: String? = null,
    val searchQuery: String = "",
    val selectedBrand: String = "",
    val selectedPriceLabel: String = "",
    val selectedConditionGrade: String = "",

    // Selected Motorcycle Detail
    val selectedDetailId: Int? = null,
    val selectedDetail: MotorcycleDetailDto? = null,

    // CameraX Live Capture & AI Inspection State
    val capturedPhotoFile: File? = null,
    val capturedLatitude: Double? = null,
    val capturedLongitude: Double? = null,
    val capturedAccuracyM: Float? = null,
    val inspectedModelId: Int? = null,
    val inspectedBrand: String = "",
    val inspectedModelName: String = "",
    val inspectedYear: Int = 2023,
    val latestInspection: MotorcycleInspectionDto? = null,
    val isInspecting: Boolean = false,
    val isPublishing: Boolean = false,

    // Garage, Inquiries & Notifications
    val myMotorcycles: List<MotorcycleListItemDto> = emptyList(),
    val sellerInquiries: List<InquiryItemDto> = emptyList(),
    val buyerInquiries: List<InquiryItemDto> = emptyList(),
    val notifications: List<NotificationItemDto> = emptyList(),
    val unreadNotificationCount: Int = 0
)

class MotoLensViewModel(
    private val repository: MotoLensRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MotoLensUiState(
            activeBaseUrl = repository.getActiveBaseUrl(),
            currentUser = repository.getSavedUser(),
            isAuthenticated = repository.isLoggedIn()
        )
    )
    val uiState: StateFlow<MotoLensUiState> = _uiState.asStateFlow()

    init {
        loadReferenceModels()
        loadCatalog()
        if (repository.isLoggedIn()) {
            refreshGarageAndActivity()
        }
    }

    fun clearBannerMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    fun showErrorMessage(message: String) {
        _uiState.update { it.copy(errorMessage = message, successMessage = null) }
    }

    fun clearHealthCheckMessage() {
        _uiState.update { it.copy(healthCheckMessage = null, isTestingHealth = false) }
    }

    // =========================================================================
    // 1. DYNAMIC SERVER BASE URL & HEALTH CHECK
    // =========================================================================

    fun saveServerBaseUrl(newUrl: String) {
        when (val result = repository.updateBaseUrl(newUrl)) {
            is BaseUrlValidationResult.Invalid -> {
                _uiState.update {
                    it.copy(
                        errorMessage = result.reason,
                        healthCheckMessage = result.reason
                    )
                }
            }
            is BaseUrlValidationResult.Valid -> {
                val normalized = repository.getActiveBaseUrl()
                _uiState.update {
                    it.copy(
                        activeBaseUrl = normalized,
                        errorMessage = null,
                        successMessage = "Base URL diperbarui ke: $normalized"
                    )
                }
                loadReferenceModels()
                loadCatalog()
            }
        }
    }

    fun testServerHealth(candidateUrl: String) {
        val validated = BaseUrlValidator.validateAndNormalize(candidateUrl, BuildConfig.DEBUG)
        if (validated is BaseUrlValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    isTestingHealth = false,
                    healthCheckMessage = validated.reason
                )
            }
            return
        }
        val normalized = (validated as BaseUrlValidationResult.Valid).normalizedUrl
        _uiState.update {
            it.copy(
                isTestingHealth = true,
                healthCheckMessage = "Memeriksa koneksi ke $normalized..."
            )
        }
        viewModelScope.launch {
            repository.checkServerHealthAt(candidateUrl)
                .onSuccess { health ->
                    _uiState.update {
                        it.copy(
                            isTestingHealth = false,
                            healthCheckMessage = "Server Online & Healthy (${health.status} • ${health.version ?: "v1.0.0"}). Klik Simpan URL untuk menerapkan."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isTestingHealth = false,
                            healthCheckMessage = "Gagal terhubung: ${err.message}"
                        )
                    }
                }
        }
    }

    // =========================================================================
    // 2. AUTHENTICATION (LOGIN, REGISTER, DEMO ACCOUNTS, LOGOUT)
    // =========================================================================

    fun login(email: String, password: String, onSuccess: () -> Unit = {}) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Email dan password wajib diisi.") }
            return
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            repository.login(email, password)
                .onSuccess { user ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            currentUser = user,
                            isAuthenticated = true,
                            successMessage = "Selamat datang kembali, ${user.name}!"
                        )
                    }
                    if (_uiState.value.motorcycleModels.isEmpty()) {
                        loadReferenceModels()
                    }
                    refreshGarageAndActivity()
                    onSuccess()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message)
                    }
                }
        }
    }

    fun register(
        name: String,
        email: String,
        password: String,
        phoneWhatsapp: String,
        onSuccess: () -> Unit = {}
    ) {
        val hasMissingFields = name.isBlank() || email.isBlank() || phoneWhatsapp.isBlank()
        if (hasMissingFields || password.length < 8) {
            _uiState.update {
                it.copy(errorMessage = "Lengkapi seluruh data registrasi (password minimal 8 karakter).")
            }
            return
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            repository.register(name, email, password, phoneWhatsapp)
                .onSuccess { user ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            currentUser = user,
                            isAuthenticated = true,
                            successMessage = "Akun ${user.name} berhasil dibuat!"
                        )
                    }
                    if (_uiState.value.motorcycleModels.isEmpty()) {
                        loadReferenceModels()
                    }
                    refreshGarageAndActivity()
                    onSuccess()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message)
                    }
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            _uiState.update {
                it.copy(
                    currentUser = null,
                    isAuthenticated = false,
                    myMotorcycles = emptyList(),
                    sellerInquiries = emptyList(),
                    buyerInquiries = emptyList(),
                    notifications = emptyList(),
                    unreadNotificationCount = 0,
                    successMessage = "Anda telah keluar dari sesi."
                )
            }
        }
    }

    // =========================================================================
    // 3. CATALOG, FILTERS & DETAIL
    // =========================================================================

    fun loadReferenceModels() {
        _uiState.update { it.copy(isLoadingModels = true, modelsErrorMessage = null) }
        viewModelScope.launch {
            repository.getMotorcycleModels()
                .onSuccess { models ->
                    _uiState.update {
                        it.copy(
                            isLoadingModels = false,
                            motorcycleModels = models,
                            modelsErrorMessage = if (models.isEmpty()) {
                                "Daftar model referensi dari server kosong. Anda tetap bisa mengetik manual atau muat ulang."
                            } else {
                                null
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingModels = false,
                            modelsErrorMessage = err.message
                                ?: "Gagal memuat daftar merek & tipe motor dari server."
                        )
                    }
                }
        }
    }

    fun updateCatalogFilters(
        search: String = _uiState.value.searchQuery,
        brand: String = _uiState.value.selectedBrand,
        priceLabel: String = _uiState.value.selectedPriceLabel,
        conditionGrade: String = _uiState.value.selectedConditionGrade
    ) {
        _uiState.update {
            it.copy(
                searchQuery = search,
                selectedBrand = brand,
                selectedPriceLabel = priceLabel,
                selectedConditionGrade = conditionGrade
            )
        }
        loadCatalog()
    }

    fun loadCatalog() {
        val state = _uiState.value
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            repository.getCatalog(
                search = state.searchQuery,
                brand = state.selectedBrand,
                priceLabel = state.selectedPriceLabel,
                conditionGrade = state.selectedConditionGrade
            ).onSuccess { list ->
                _uiState.update { it.copy(isLoading = false, catalogItems = list) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun loadMotorcycleDetail(id: Int) {
        _uiState.update {
            it.copy(
                isLoading = true,
                selectedDetailId = id,
                selectedDetail = null,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            repository.getMotorcycleDetail(id)
                .onSuccess { detail ->
                    _uiState.update { it.copy(isLoading = false, selectedDetail = detail) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    fun retryMotorcycleDetail() {
        val targetId = _uiState.value.selectedDetailId ?: _uiState.value.selectedDetail?.id ?: return
        loadMotorcycleDetail(targetId)
    }

    fun toggleFavorite(motorcycleId: Int) {
        viewModelScope.launch {
            repository.toggleFavorite(motorcycleId).onSuccess { favRes ->
                _uiState.update { state ->
                    val updatedDetail = state.selectedDetail?.let {
                        if (it.id == motorcycleId) it.copy(isFavorited = favRes.isFavorited) else it
                    }
                    state.copy(
                        selectedDetail = updatedDetail,
                        successMessage = if (favRes.isFavorited) "Disimpan ke Favorit" else "Dihapus dari Favorit"
                    )
                }
            }
        }
    }

    // =========================================================================
    // 4. CAMERAX CAPTURE, YOLOv8 ONNX INSPECTION & PUBLISH LISTING
    // =========================================================================

    fun onCameraPhotoCaptured(
        photoFile: File,
        latitude: Double? = null,
        longitude: Double? = null,
        accuracyM: Float? = null
    ) {
        _uiState.update {
            it.copy(
                capturedPhotoFile = photoFile,
                capturedLatitude = latitude,
                capturedLongitude = longitude,
                capturedAccuracyM = accuracyM,
                errorMessage = null
            )
        }
    }

    fun runCameraInspection(
        motorcycleModelId: Int?,
        brand: String,
        modelName: String,
        year: Int,
        odometerKm: Int,
        taxStatus: String,
        sellerPrice: Long?,
        onSuccess: (MotorcycleInspectionDto) -> Unit
    ) {
        val photoFile = _uiState.value.capturedPhotoFile
        if (photoFile == null || !photoFile.exists()) {
            _uiState.update {
                it.copy(errorMessage = "Foto kamera belum tersedia. Silakan ambil foto melalui CameraX.")
            }
            return
        }

        val cleanBrand = brand.trim()
        val cleanModel = modelName.trim()
        if (motorcycleModelId == null && (cleanBrand.isEmpty() || cleanModel.isEmpty())) {
            _uiState.update {
                it.copy(errorMessage = "Merek dan tipe/model motor wajib diisi atau dipilih dari daftar.")
            }
            return
        }

        _uiState.update {
            it.copy(
                isInspecting = true,
                errorMessage = null,
                inspectedModelId = motorcycleModelId,
                inspectedBrand = cleanBrand,
                inspectedModelName = cleanModel,
                inspectedYear = year
            )
        }
        viewModelScope.launch {
            repository.inspectFromCameraX(
                photoFile = photoFile,
                motorcycleModelId = motorcycleModelId,
                brand = cleanBrand.takeIf { it.isNotEmpty() },
                modelName = cleanModel.takeIf { it.isNotEmpty() },
                year = year,
                odometerKm = odometerKm,
                taxStatus = taxStatus,
                sellerPrice = sellerPrice,
                latitude = _uiState.value.capturedLatitude,
                longitude = _uiState.value.capturedLongitude,
                locationAccuracyM = _uiState.value.capturedAccuracyM
            ).onSuccess { inspection ->
                _uiState.update {
                    it.copy(
                        isInspecting = false,
                        latestInspection = inspection,
                        inspectedModelId = inspection.motorcycleModelId ?: motorcycleModelId,
                        inspectedBrand = inspection.resolvedBrand ?: cleanBrand,
                        inspectedModelName = inspection.resolvedVehicleModelName ?: cleanModel,
                        successMessage = "Inspeksi YOLOv8 selesai! Sertifikat ${inspection.certificateNumber} diterbitkan."
                    )
                }
                onSuccess(inspection)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isInspecting = false, errorMessage = err.message)
                }
            }
        }
    }

    fun submitInspectionFeedback(
        inspectionId: Int,
        feedbackType: String,
        comment: String
    ) {
        if (comment.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Komentar feedback wajib diisi.") }
            return
        }
        viewModelScope.launch {
            repository.submitInspectionFeedback(inspectionId, feedbackType, comment)
                .onSuccess {
                    _uiState.update {
                        it.copy(successMessage = "Feedback deteksi AI berhasil dikirim ke tim reviewer.")
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun publishListingFromInspection(
        inspectionId: Int,
        motorcycleModelId: Int?,
        brand: String,
        modelName: String,
        title: String,
        description: String?,
        sellerPrice: Long,
        locationAddress: String,
        onPublished: () -> Unit
    ) {
        val cleanBrand = brand.trim()
        val cleanModel = modelName.trim()
        if (motorcycleModelId == null && (cleanBrand.isEmpty() || cleanModel.isEmpty())) {
            _uiState.update {
                it.copy(errorMessage = "Merek dan tipe/model motor wajib diisi sebelum menerbitkan iklan.")
            }
            return
        }
        if (title.isBlank() || sellerPrice < 500_000L || locationAddress.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Judul, harga jual (>= Rp 500.000), dan lokasi di Bali wajib diisi.")
            }
            return
        }

        _uiState.update { it.copy(isPublishing = true, errorMessage = null) }
        viewModelScope.launch {
            repository.publishMotorcycle(
                inspectionId = inspectionId,
                motorcycleModelId = motorcycleModelId,
                brand = cleanBrand.takeIf { it.isNotEmpty() },
                modelName = cleanModel.takeIf { it.isNotEmpty() },
                title = title,
                description = description,
                sellerPrice = sellerPrice,
                locationAddress = locationAddress,
                latitude = _uiState.value.capturedLatitude,
                longitude = _uiState.value.capturedLongitude
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isPublishing = false,
                        capturedPhotoFile = null,
                        capturedLatitude = null,
                        capturedLongitude = null,
                        capturedAccuracyM = null,
                        inspectedModelId = null,
                        inspectedBrand = "",
                        inspectedModelName = "",
                        inspectedYear = 2023,
                        latestInspection = null,
                        successMessage = "Iklan motor berhasil diterbitkan dan masuk antrean moderasi!"
                    )
                }
                refreshGarageAndActivity()
                loadCatalog()
                onPublished()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isPublishing = false, errorMessage = err.message)
                }
            }
        }
    }

    // =========================================================================
    // 5. GARAGE, INQUIRIES & NOTIFICATIONS
    // =========================================================================

    fun refreshGarageAndActivity() {
        if (!repository.isLoggedIn()) return
        viewModelScope.launch {
            repository.getMyMotorcycles().onSuccess { list ->
                _uiState.update { it.copy(myMotorcycles = list) }
            }
            repository.getInquiries("seller").onSuccess { list ->
                _uiState.update { it.copy(sellerInquiries = list) }
            }
            repository.getInquiries("buyer").onSuccess { list ->
                _uiState.update { it.copy(buyerInquiries = list) }
            }
            repository.getNotifications().onSuccess { (items, unread) ->
                _uiState.update {
                    it.copy(notifications = items, unreadNotificationCount = unread)
                }
            }
        }
    }

    fun updateMyMotorcycle(id: Int, sellerPrice: Long, status: String) {
        viewModelScope.launch {
            repository.updateMotorcycle(id, sellerPrice, status)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Harga & status motor berhasil diperbarui.") }
                    refreshGarageAndActivity()
                    loadCatalog()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun deleteMyMotorcycle(id: Int) {
        viewModelScope.launch {
            repository.deleteMotorcycle(id)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Listing motor berhasil diarsipkan.") }
                    refreshGarageAndActivity()
                    loadCatalog()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun submitSurveyInquiry(
        motorcycleId: Int,
        appointmentDate: String,
        offeredPrice: Long?,
        notes: String?
    ) {
        if (appointmentDate.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Tanggal dan jam survei wajib diisi.") }
            return
        }
        viewModelScope.launch {
            repository.createInquiry(motorcycleId, appointmentDate, offeredPrice, notes)
                .onSuccess {
                    _uiState.update {
                        it.copy(successMessage = "Jadwal survei berhasil diajukan ke penjual!")
                    }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun respondToSellerInquiry(inquiryId: Int, status: String) {
        viewModelScope.launch {
            repository.updateInquiryStatus(inquiryId, status)
                .onSuccess {
                    _uiState.update {
                        it.copy(successMessage = "Status survei diperbarui menjadi '$status'.")
                    }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun cancelBuyerInquiry(inquiryId: Int) {
        viewModelScope.launch {
            repository.cancelInquiry(inquiryId)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Pengajuan survei dibatalkan.") }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead().onSuccess {
                refreshGarageAndActivity()
            }
        }
    }

    class Factory(private val repository: MotoLensRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MotoLensViewModel(repository) as T
        }
    }
}
