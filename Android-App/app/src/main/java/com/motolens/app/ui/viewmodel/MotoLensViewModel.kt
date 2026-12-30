package com.motolens.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motolens.app.BuildConfig
import com.motolens.app.core.BaseUrlValidationResult
import com.motolens.app.core.BaseUrlValidator
import com.motolens.app.domain.model.MotorcycleInspection
import com.motolens.app.domain.repository.InspectionMediaGateway
import com.motolens.app.domain.repository.MotoLensGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MotoLensViewModel @Inject constructor(
    private val repository: MotoLensGateway,
    private val mediaGateway: InspectionMediaGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow<MotoLensUiState>(MotoLensUiState.Ready())
    val uiState: StateFlow<MotoLensUiState> = _uiState.asStateFlow()

    private val _draftsState = MutableStateFlow<ScreenDraftsUiState>(ScreenDraftsUiState.Active())
    val draftsState: StateFlow<ScreenDraftsUiState> = _draftsState.asStateFlow()

    init {
        viewModelScope.launch {
            val activeUrl = repository.getActiveBaseUrl()
            val savedUser = repository.getSavedUser()
            val loggedIn = repository.isLoggedIn()
            updateAppData {
                it.copy(
                    activeBaseUrl = activeUrl,
                    currentUser = savedUser,
                    isAuthenticated = loggedIn
                )
            }
            loadReferenceModels()
            loadCatalog()
            if (loggedIn) {
                refreshGarageAndActivity()
            }
        }
    }

    fun updateDrafts(transform: (ScreenDrafts) -> ScreenDrafts) {
        _draftsState.update { current ->
            val currentDrafts = when (current) {
                is ScreenDraftsUiState.Active -> current.drafts
            }
            ScreenDraftsUiState.Active(transform(currentDrafts))
        }
    }

    private fun updateAppData(
        loading: Boolean? = null,
        errorMessageOverride: String? = null,
        clearError: Boolean = false,
        transform: (MotoLensAppData) -> MotoLensAppData
    ) {
        _uiState.update { current ->
            val updated = transform(current.data).let { next ->
                val resolvedError = when {
                    errorMessageOverride != null -> errorMessageOverride
                    clearError -> null
                    else -> next.errorMessage
                }
                next.copy(
                    isLoading = loading ?: next.isLoading,
                    errorMessage = resolvedError
                )
            }
            when {
                updated.isLoading -> MotoLensUiState.Loading(updated)
                !updated.errorMessage.isNullOrBlank() -> MotoLensUiState.Error(updated.errorMessage, updated)
                else -> MotoLensUiState.Ready(updated)
            }
        }
    }

    fun clearBannerMessages() {
        updateAppData(clearError = true) { it.copy(successMessage = null) }
    }

    fun showErrorMessage(message: String) {
        updateAppData(errorMessageOverride = message) { it.copy(successMessage = null) }
    }

    fun clearHealthCheckMessage() {
        updateAppData { it.copy(healthCheckMessage = null, isTestingHealth = false) }
    }

    // =========================================================================
    // 1. DYNAMIC SERVER BASE URL & HEALTH CHECK
    // =========================================================================

    fun saveServerBaseUrl(newUrl: String) {
        viewModelScope.launch {
            when (val result = repository.updateBaseUrl(newUrl)) {
                is BaseUrlValidationResult.Invalid -> {
                    updateAppData(errorMessageOverride = result.reason) {
                        it.copy(healthCheckMessage = result.reason)
                    }
                }
                is BaseUrlValidationResult.Valid -> {
                    val normalized = repository.getActiveBaseUrl()
                    updateAppData(clearError = true) {
                        it.copy(
                            activeBaseUrl = normalized,
                            successMessage = "Base URL diperbarui ke: $normalized"
                        )
                    }
                    loadReferenceModels()
                    loadCatalog()
                }
            }
        }
    }

    fun testServerHealth(candidateUrl: String) {
        val validated = BaseUrlValidator.validateAndNormalize(candidateUrl, BuildConfig.DEBUG)
        if (validated is BaseUrlValidationResult.Invalid) {
            updateAppData {
                it.copy(
                    isTestingHealth = false,
                    healthCheckMessage = validated.reason
                )
            }
            return
        }
        val normalized = (validated as BaseUrlValidationResult.Valid).normalizedUrl
        updateAppData {
            it.copy(
                isTestingHealth = true,
                healthCheckMessage = "Memeriksa koneksi ke $normalized..."
            )
        }
        viewModelScope.launch {
            repository.checkServerHealthAt(candidateUrl)
                .onSuccess { health ->
                    updateAppData {
                        it.copy(
                            isTestingHealth = false,
                            healthCheckMessage = "Server Online & Healthy (${health.status} • ${health.version ?: "v1.0.0"}). Klik Simpan URL untuk menerapkan."
                        )
                    }
                }
                .onFailure { err ->
                    updateAppData {
                        it.copy(
                            isTestingHealth = false,
                            healthCheckMessage = "Gagal terhubung: ${err.message}"
                        )
                    }
                }
        }
    }

    // =========================================================================
    // 2. AUTHENTICATION (LOGIN, REGISTER, LOGOUT)
    // =========================================================================

    fun login(email: String, password: String, onSuccess: () -> Unit = {}) {
        if (email.isBlank() || password.isBlank()) {
            updateAppData(errorMessageOverride = "Email dan password wajib diisi.") { it }
            return
        }
        updateAppData(loading = true, clearError = true) { it }
        viewModelScope.launch {
            repository.login(email, password)
                .onSuccess { user ->
                    updateAppData(loading = false, clearError = true) {
                        it.copy(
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
                    updateAppData(loading = false, errorMessageOverride = err.message) { it }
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
            updateAppData(
                errorMessageOverride = "Lengkapi seluruh data registrasi (password minimal 8 karakter)."
            ) { it }
            return
        }
        updateAppData(loading = true, clearError = true) { it }
        viewModelScope.launch {
            repository.register(name, email, password, phoneWhatsapp)
                .onSuccess { user ->
                    updateAppData(loading = false, clearError = true) {
                        it.copy(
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
                    updateAppData(loading = false, errorMessageOverride = err.message) { it }
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            updateAppData(clearError = true) {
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
        updateAppData { it.copy(isLoadingModels = true, modelsErrorMessage = null) }
        viewModelScope.launch {
            repository.getMotorcycleModels()
                .onSuccess { models ->
                    updateAppData {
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
                    updateAppData {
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
        updateAppData {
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
        updateAppData(loading = true, clearError = true) { it }
        viewModelScope.launch {
            repository.getCatalog(
                search = state.searchQuery,
                brand = state.selectedBrand,
                priceLabel = state.selectedPriceLabel,
                conditionGrade = state.selectedConditionGrade
            ).onSuccess { list ->
                updateAppData(loading = false) { it.copy(catalogItems = list) }
            }.onFailure { err ->
                updateAppData(loading = false, errorMessageOverride = err.message) { it }
            }
        }
    }

    fun loadMotorcycleDetail(id: Int) {
        updateAppData(loading = true, clearError = true) {
            it.copy(
                selectedDetailId = id,
                selectedDetail = null
            )
        }
        viewModelScope.launch {
            repository.getMotorcycleDetail(id)
                .onSuccess { detail ->
                    updateAppData(loading = false) { it.copy(selectedDetail = detail) }
                }
                .onFailure { err ->
                    updateAppData(loading = false, errorMessageOverride = err.message) { it }
                }
        }
    }

    fun retryMotorcycleDetail() {
        val targetId = _uiState.value.selectedDetailId ?: _uiState.value.selectedDetail?.id ?: return
        loadMotorcycleDetail(targetId)
    }

    fun toggleFavorite(motorcycleId: Int) {
        viewModelScope.launch {
            repository.toggleFavorite(motorcycleId).onSuccess { isFavorited ->
                updateAppData { state ->
                    val updatedDetail = state.selectedDetail?.let {
                        if (it.id == motorcycleId) it.copy(isFavorited = isFavorited) else it
                    }
                    state.copy(
                        selectedDetail = updatedDetail,
                        successMessage = if (isFavorited) "Disimpan ke Favorit" else "Dihapus dari Favorit"
                    )
                }
            }
        }
    }

    // =========================================================================
    // 4. CAMERAX CAPTURE, YOLOv8 ONNX INSPECTION & PUBLISH LISTING
    // =========================================================================

    fun onCameraPhotoBytesCaptured(
        rawJpegBytes: ByteArray,
        latitude: Double? = null,
        longitude: Double? = null,
        accuracyM: Float? = null,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            mediaGateway.saveAndCompressCapturedJpeg(rawJpegBytes)
                .onSuccess { photoRef ->
                    updateDrafts { it.copy(isCapturingPhoto = false, cameraError = null) }
                    updateAppData(clearError = true) {
                        it.copy(
                            capturedPhoto = photoRef,
                            capturedLatitude = latitude,
                            capturedLongitude = longitude,
                            capturedAccuracyM = accuracyM
                        )
                    }
                    onSaved()
                }
                .onFailure { err ->
                    updateDrafts {
                        it.copy(
                            isCapturingPhoto = false,
                            cameraError = "Gagal memproses foto: ${err.localizedMessage}"
                        )
                    }
                }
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
        onSuccess: (MotorcycleInspection) -> Unit
    ) {
        val photoRef = _uiState.value.capturedPhoto
        if (photoRef == null || !photoRef.isValid) {
            updateAppData(
                errorMessageOverride = "Foto kamera belum tersedia. Silakan ambil foto melalui CameraX."
            ) { it }
            return
        }

        val cleanBrand = brand.trim()
        val cleanModel = modelName.trim()
        if (motorcycleModelId == null && (cleanBrand.isEmpty() || cleanModel.isEmpty())) {
            updateAppData(
                errorMessageOverride = "Merek dan tipe/model motor wajib diisi atau dipilih dari daftar."
            ) { it }
            return
        }

        updateAppData(clearError = true) {
            it.copy(
                isInspecting = true,
                inspectedModelId = motorcycleModelId,
                inspectedBrand = cleanBrand,
                inspectedModelName = cleanModel,
                inspectedYear = year
            )
        }
        viewModelScope.launch {
            repository.inspectFromCameraX(
                photoPath = photoRef.storagePath,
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
                updateAppData(clearError = true) {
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
                updateAppData(errorMessageOverride = err.message) {
                    it.copy(isInspecting = false)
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
            updateAppData(errorMessageOverride = "Komentar feedback wajib diisi.") { it }
            return
        }
        viewModelScope.launch {
            repository.submitInspectionFeedback(inspectionId, feedbackType, comment)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Feedback deteksi AI berhasil dikirim ke tim reviewer.")
                    }
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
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
            updateAppData(
                errorMessageOverride = "Merek dan tipe/model motor wajib diisi sebelum menerbitkan iklan."
            ) { it }
            return
        }
        if (title.isBlank() || sellerPrice < 500_000L || locationAddress.isBlank()) {
            updateAppData(
                errorMessageOverride = "Judul, harga jual (>= Rp 500.000), dan lokasi di Bali wajib diisi."
            ) { it }
            return
        }

        updateAppData(clearError = true) { it.copy(isPublishing = true) }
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
                updateAppData(clearError = true) {
                    it.copy(
                        isPublishing = false,
                        capturedPhoto = null,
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
                updateAppData(errorMessageOverride = err.message) {
                    it.copy(isPublishing = false)
                }
            }
        }
    }

    // =========================================================================
    // 5. GARAGE, INQUIRIES & NOTIFICATIONS
    // =========================================================================

    fun refreshGarageAndActivity() {
        viewModelScope.launch {
            if (!repository.isLoggedIn()) return@launch
            repository.getMyMotorcycles().onSuccess { list ->
                updateAppData { it.copy(myMotorcycles = list) }
            }
            repository.getInquiries("seller").onSuccess { list ->
                updateAppData { it.copy(sellerInquiries = list) }
            }
            repository.getInquiries("buyer").onSuccess { list ->
                updateAppData { it.copy(buyerInquiries = list) }
            }
            repository.getNotifications().onSuccess { (items, unread) ->
                updateAppData {
                    it.copy(notifications = items, unreadNotificationCount = unread)
                }
            }
        }
    }

    fun updateMyMotorcycle(id: Int, sellerPrice: Long, status: String) {
        viewModelScope.launch {
            repository.updateMotorcycle(id, sellerPrice, status)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Harga & status motor berhasil diperbarui.")
                    }
                    refreshGarageAndActivity()
                    loadCatalog()
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
                }
        }
    }

    fun deleteMyMotorcycle(id: Int) {
        viewModelScope.launch {
            repository.deleteMotorcycle(id)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Listing motor berhasil diarsipkan.")
                    }
                    refreshGarageAndActivity()
                    loadCatalog()
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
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
            updateAppData(errorMessageOverride = "Tanggal dan jam survei wajib diisi.") { it }
            return
        }
        viewModelScope.launch {
            repository.createInquiry(motorcycleId, appointmentDate, offeredPrice, notes)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Jadwal survei berhasil diajukan ke penjual!")
                    }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
                }
        }
    }

    fun respondToSellerInquiry(inquiryId: Int, status: String) {
        viewModelScope.launch {
            repository.updateInquiryStatus(inquiryId, status)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Status survei diperbarui menjadi '$status'.")
                    }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
                }
        }
    }

    fun cancelBuyerInquiry(inquiryId: Int) {
        viewModelScope.launch {
            repository.cancelInquiry(inquiryId)
                .onSuccess {
                    updateAppData(clearError = true) {
                        it.copy(successMessage = "Pengajuan survei dibatalkan.")
                    }
                    refreshGarageAndActivity()
                }
                .onFailure { err ->
                    updateAppData(errorMessageOverride = err.message) { it }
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
}
