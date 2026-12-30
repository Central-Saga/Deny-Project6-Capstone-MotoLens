package com.motolens.app.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.motolens.app.BuildConfig
import com.motolens.app.core.BaseUrlValidationResult
import com.motolens.app.core.BaseUrlValidator
import com.motolens.app.core.CleartextHttpNotAllowedException
import com.motolens.app.core.IoDispatcher
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.mapper.toDomain
import com.motolens.app.data.model.ApiResponse
import com.motolens.app.data.model.CreateInquiryRequestDto
import com.motolens.app.data.model.HealthCheckDataDto
import com.motolens.app.data.model.LoginRequestDto
import com.motolens.app.data.model.PublishMotorcycleRequestDto
import com.motolens.app.data.model.RegisterRequestDto
import com.motolens.app.data.model.SubmitFeedbackRequestDto
import com.motolens.app.data.model.UpdateInquiryStatusRequestDto
import com.motolens.app.data.model.UpdateMotorcycleRequestDto
import com.motolens.app.data.remote.MotoLensApiService
import com.motolens.app.domain.model.HealthCheckData
import com.motolens.app.domain.model.InquiryItem
import com.motolens.app.domain.model.MotorcycleDetail
import com.motolens.app.domain.model.MotorcycleInspection
import com.motolens.app.domain.model.MotorcycleListItem
import com.motolens.app.domain.model.MotorcycleModelRef
import com.motolens.app.domain.model.NotificationItem
import com.motolens.app.domain.model.UserProfile
import com.motolens.app.domain.repository.MotoLensGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MotoLensRepository @Inject constructor(
    private val apiService: MotoLensApiService,
    private val sessionManager: SessionManager,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : MotoLensGateway {
    private val gson = Gson()

    override suspend fun getActiveBaseUrl(): String = withContext(ioDispatcher) {
        sessionManager.getBaseUrl()
    }

    override suspend fun updateBaseUrl(url: String): BaseUrlValidationResult = withContext(ioDispatcher) {
        sessionManager.setBaseUrl(url)
    }

    override suspend fun getSavedUser(): UserProfile? = withContext(ioDispatcher) {
        sessionManager.getSavedUser()?.toDomain()
    }

    override suspend fun isLoggedIn(): Boolean = withContext(ioDispatcher) {
        !sessionManager.getAuthToken().isNullOrBlank()
    }

    suspend fun checkServerHealth(): Result<HealthCheckData> = safeApiCall {
        apiService.getHealth()
    }.map { it.toDomain() }

    /**
     * Menguji konektivitas kandidat Base URL secara sementara TANPA menimpa URL aktif di SessionManager.
     */
    override suspend fun checkServerHealthAt(candidateUrl: String): Result<HealthCheckData> =
        withContext(ioDispatcher) {
            try {
                val validated = BaseUrlValidator.validateAndNormalize(candidateUrl, BuildConfig.DEBUG)
                val normalized = when (validated) {
                    is BaseUrlValidationResult.Invalid ->
                        return@withContext Result.failure(CleartextHttpNotAllowedException(validated.reason))
                    is BaseUrlValidationResult.Valid -> validated.normalizedUrl
                }
                val probeClient = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url("${normalized}health")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && raw.isNotBlank()) {
                        val type = object : TypeToken<ApiResponse<HealthCheckDataDto>>() {}.type
                        val parsed: ApiResponse<HealthCheckDataDto>? = gson.fromJson(raw, type)
                        val healthData = parsed?.data
                        if (parsed?.success == true && healthData != null) {
                            Result.success(healthData.toDomain())
                        } else {
                            Result.failure(
                                Exception(parsed?.message?.ifBlank { "Respons health tidak valid" } ?: "Respons health tidak valid")
                            )
                        }
                    } else {
                        Result.failure(Exception("HTTP ${resp.code}: ${resp.message.ifBlank { "Server tidak merespons" }}"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(Exception(e.localizedMessage ?: "Tidak dapat terhubung ke server."))
            }
        }

    override suspend fun login(email: String, password: String): Result<UserProfile> = withContext(ioDispatcher) {
        val res = safeApiCall {
            apiService.login(LoginRequestDto(email = email.trim(), password = password))
        }
        res.map { authData ->
            sessionManager.saveSession(authData.token, authData.user)
            authData.user.toDomain()
        }
    }

    override suspend fun register(
        name: String,
        email: String,
        password: String,
        phoneWhatsapp: String
    ): Result<UserProfile> = withContext(ioDispatcher) {
        val res = safeApiCall {
            apiService.register(
                RegisterRequestDto(
                    name = name.trim(),
                    email = email.trim(),
                    password = password,
                    passwordConfirmation = password,
                    phoneWhatsapp = phoneWhatsapp.trim()
                )
            )
        }
        res.map { authData ->
            sessionManager.saveSession(authData.token, authData.user)
            authData.user.toDomain()
        }
    }

    override suspend fun logout() {
        withContext(ioDispatcher) {
            try {
                apiService.logout()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Always clear local token even if server is unreachable
            } finally {
                sessionManager.clearSession()
            }
        }
    }

    suspend fun refreshProfile(): Result<UserProfile> = withContext(ioDispatcher) {
        val res = safeApiCall { apiService.getMe() }
        res.onSuccess { user ->
            val currentToken = sessionManager.getAuthToken()
            if (!currentToken.isNullOrBlank()) {
                sessionManager.saveSession(currentToken, user)
            }
        }
        res.map { it.toDomain() }
    }

    override suspend fun getMotorcycleModels(brand: String?): Result<List<MotorcycleModelRef>> =
        safeApiCall {
            apiService.getMotorcycleModels(brand = brand)
        }.map { list -> list.map { it.toDomain() } }

    override suspend fun getCatalog(
        search: String?,
        brand: String?,
        priceLabel: String?,
        conditionGrade: String?,
        sort: String
    ): Result<List<MotorcycleListItem>> = safeApiCall {
        apiService.getCatalog(
            search = search?.takeIf { it.isNotBlank() },
            brand = brand?.takeIf { it.isNotBlank() },
            priceLabel = priceLabel?.takeIf { it.isNotBlank() },
            conditionGrade = conditionGrade?.takeIf { it.isNotBlank() },
            sort = sort
        )
    }.map { list -> list.map { it.toDomain() } }

    override suspend fun getMotorcycleDetail(id: Int): Result<MotorcycleDetail> = safeApiCall {
        apiService.getMotorcycleDetail(id)
    }.map { it.toDomain() }

    override suspend fun getMyMotorcycles(): Result<List<MotorcycleListItem>> = safeApiCall {
        apiService.getMyMotorcycles()
    }.map { list -> list.map { it.toDomain() } }

    /**
     * Sends live CameraX JPEG photo (`source_type = "android_camera"`) to `POST /api/v1/motorcycles/inspect`
     */
    override suspend fun inspectFromCameraX(
        photoPath: String,
        motorcycleModelId: Int?,
        brand: String?,
        modelName: String?,
        year: Int,
        odometerKm: Int,
        taxStatus: String,
        sellerPrice: Long?,
        latitude: Double?,
        longitude: Double?,
        locationAccuracyM: Float?
    ): Result<MotorcycleInspection> = withContext(ioDispatcher) {
        val photoFile = File(photoPath)
        if (!photoFile.exists() || photoFile.length() <= 0L) {
            return@withContext Result.failure(
                IOException("Foto kamera belum tersedia. Silakan ambil foto melalui CameraX.")
            )
        }
        safeApiCall {
            val textPlain = "text/plain".toMediaTypeOrNull()
            val imageJpeg = "image/jpeg".toMediaTypeOrNull()

            val photoPart = MultipartBody.Part.createFormData(
                "photo",
                photoFile.name,
                photoFile.asRequestBody(imageJpeg)
            )

            apiService.inspectMotorcycle(
                photo = photoPart,
                motorcycleModelId = motorcycleModelId?.toString()?.toRequestBody(textPlain),
                brand = brand?.trim()?.takeIf { it.isNotEmpty() }?.toRequestBody(textPlain),
                model = modelName?.trim()?.takeIf { it.isNotEmpty() }?.toRequestBody(textPlain),
                year = year.toString().toRequestBody(textPlain),
                odometerKm = odometerKm.toString().toRequestBody(textPlain),
                taxStatus = taxStatus.toRequestBody(textPlain),
                sourceType = "android_camera".toRequestBody(textPlain),
                sellerPrice = sellerPrice?.toString()?.toRequestBody(textPlain),
                latitude = latitude?.toString()?.toRequestBody(textPlain),
                longitude = longitude?.toString()?.toRequestBody(textPlain),
                locationAccuracyM = locationAccuracyM?.toString()?.toRequestBody(textPlain)
            )
        }.map { it.toDomain() }
    }

    override suspend fun publishMotorcycle(
        inspectionId: Int,
        motorcycleModelId: Int?,
        brand: String?,
        modelName: String?,
        title: String,
        description: String?,
        sellerPrice: Long,
        locationAddress: String,
        latitude: Double?,
        longitude: Double?
    ): Result<MotorcycleDetail> = safeApiCall {
        apiService.publishMotorcycle(
            PublishMotorcycleRequestDto(
                inspectionId = inspectionId,
                motorcycleModelId = motorcycleModelId,
                brand = brand?.trim()?.takeIf { it.isNotEmpty() },
                model = modelName?.trim()?.takeIf { it.isNotEmpty() },
                title = title.trim(),
                description = description?.trim()?.takeIf { it.isNotBlank() },
                sellerPrice = sellerPrice,
                locationAddress = locationAddress.trim(),
                latitude = latitude,
                longitude = longitude
            )
        )
    }.map { it.toDomain() }

    override suspend fun updateMotorcycle(
        id: Int,
        sellerPrice: Long,
        status: String
    ): Result<MotorcycleDetail> = safeApiCall {
        apiService.updateMotorcycle(
            id = id,
            payload = UpdateMotorcycleRequestDto(
                sellerPrice = sellerPrice,
                status = status
            )
        )
    }.map { it.toDomain() }

    override suspend fun deleteMotorcycle(id: Int): Result<Unit> = safeApiCallUnit {
        apiService.deleteMotorcycle(id)
    }

    override suspend fun submitInspectionFeedback(
        inspectionId: Int,
        feedbackType: String,
        comment: String
    ): Result<Unit> = safeApiCall {
        apiService.submitInspectionFeedback(
            inspectionId = inspectionId,
            payload = SubmitFeedbackRequestDto(feedbackType = feedbackType, comment = comment)
        )
    }.map { Unit }

    override suspend fun toggleFavorite(motorcycleId: Int): Result<Boolean> =
        safeApiCall {
            apiService.toggleFavorite(motorcycleId)
        }.map { it.isFavorited }

    override suspend fun getInquiries(role: String): Result<List<InquiryItem>> = safeApiCall {
        apiService.getInquiries(role = role)
    }.map { list -> list.map { it.toDomain() } }

    override suspend fun createInquiry(
        motorcycleId: Int,
        appointmentDate: String,
        offeredPrice: Long?,
        notes: String?
    ): Result<InquiryItem> = safeApiCall {
        apiService.createInquiry(
            CreateInquiryRequestDto(
                motorcycleId = motorcycleId,
                appointmentDate = appointmentDate,
                offeredPrice = offeredPrice,
                notes = notes?.takeIf { it.isNotBlank() }
            )
        )
    }.map { it.toDomain() }

    override suspend fun updateInquiryStatus(inquiryId: Int, status: String): Result<InquiryItem> =
        safeApiCall {
            apiService.updateInquiryStatus(inquiryId, UpdateInquiryStatusRequestDto(status))
        }.map { it.toDomain() }

    override suspend fun cancelInquiry(inquiryId: Int): Result<InquiryItem> = safeApiCall {
        apiService.cancelInquiry(inquiryId)
    }.map { it.toDomain() }

    override suspend fun getNotifications(): Result<Pair<List<NotificationItem>, Int>> = withContext(ioDispatcher) {
        try {
            val response = apiService.getNotifications()
            if (response.isSuccessful && response.body()?.success == true) {
                val items = (response.body()?.data ?: emptyList()).map { it.toDomain() }
                val unread = response.body()?.meta?.unreadCount
                    ?: items.count { !it.isRead }
                Result.success(items to unread)
            } else {
                Result.failure(Exception(parseErrorMessage(response)))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception("Gagal memuat notifikasi: ${e.localizedMessage ?: "Jaringan bermasalah"}"))
        }
    }

    override suspend fun markAllNotificationsRead(): Result<Unit> = safeApiCall {
        apiService.markAllNotificationsRead()
    }.map { Unit }

    private suspend fun <T> safeApiCall(call: suspend () -> Response<ApiResponse<T>>): Result<T> =
        withContext(ioDispatcher) {
            try {
                val response = call()
                val body = response.body()
                val data = body?.takeIf { response.isSuccessful && it.success }?.data
                if (data != null) {
                    Result.success(data)
                } else {
                    Result.failure(Exception(parseErrorMessage(response)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(
                    Exception(
                        "Koneksi ke server API gagal (${sessionManager.getBaseUrl()}). " +
                            "Pastikan container motolens-backend menyala atau cek Pengaturan Server URL. Detail: ${e.localizedMessage}"
                    )
                )
            }
        }

    private suspend fun safeApiCallUnit(call: suspend () -> Response<ApiResponse<Unit>>): Result<Unit> =
        withContext(ioDispatcher) {
            try {
                val response = call()
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception(parseErrorMessage(response)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(Exception(e.localizedMessage ?: "Koneksi gagal"))
            }
        }

    internal fun parseErrorMessage(response: Response<*>): String {
        return try {
            val errorJson = response.errorBody()?.string()
            if (!errorJson.isNullOrBlank()) {
                val type = object : TypeToken<ApiResponse<Any>>() {}.type
                val parsed: ApiResponse<Any>? = gson.fromJson(errorJson, type)
                val firstFieldError = parsed?.errors?.values?.flatten()?.firstOrNull()
                firstFieldError ?: parsed?.message?.takeIf { it.isNotBlank() }
                    ?: "HTTP ${response.code()} Error"
            } else {
                "HTTP ${response.code()}: ${response.message()}"
            }
        } catch (_: Exception) {
            "HTTP ${response.code()} Error"
        }
    }
}
