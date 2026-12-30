package com.motolens.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.motolens.app.BuildConfig
import com.motolens.app.core.BaseUrlValidationResult
import com.motolens.app.core.BaseUrlValidator
import com.motolens.app.data.model.UserDto
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionManager internal constructor(
    private val prefs: SharedPreferences,
    private val isDebugBuild: Boolean = BuildConfig.DEBUG
) {

    private val gson = Gson()

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        prefs = createSharedPreferences(context),
        isDebugBuild = BuildConfig.DEBUG
    )

    fun getBaseUrl(): String {
        val saved = prefs.getString(KEY_BASE_URL, null)
        if (saved.isNullOrBlank()) {
            return BaseUrlValidator.defaultBaseUrl(isDebugBuild)
        }
        return when (val result = BaseUrlValidator.validateAndNormalize(saved, isDebugBuild)) {
            is BaseUrlValidationResult.Valid -> result.normalizedUrl
            is BaseUrlValidationResult.Invalid -> BaseUrlValidator.defaultBaseUrl(isDebugBuild)
        }
    }

    fun setBaseUrl(url: String): BaseUrlValidationResult {
        val result = BaseUrlValidator.validateAndNormalize(url, isDebugBuild)
        if (result is BaseUrlValidationResult.Valid) {
            prefs.edit().putString(KEY_BASE_URL, result.normalizedUrl).apply()
        }
        return result
    }

    fun getAuthToken(): String? {
        return prefs.getString(KEY_AUTH_TOKEN, null)
    }

    fun saveSession(token: String, user: UserDto) {
        prefs.edit()
            .putString(KEY_AUTH_TOKEN, token)
            .putString(KEY_USER_JSON, gson.toJson(user))
            .apply()
    }

    fun getSavedUser(): UserDto? {
        val json = prefs.getString(KEY_USER_JSON, null) ?: return null
        return try {
            gson.fromJson(json, UserDto::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_USER_JSON)
            .apply()
    }

    companion object {
        private const val PREF_NAME_ENCRYPTED = "motolens_secure_prefs"
        private const val PREF_NAME_FALLBACK = "motolens_fallback_prefs"
        private const val KEY_BASE_URL = "api_base_url"
        private const val KEY_AUTH_TOKEN = "sanctum_token"
        private const val KEY_USER_JSON = "user_profile_json"

        const val PRESET_EMULATOR_URL = "http://10.0.2.2:8000/api/v1/"
        const val PRESET_ADB_LOCALHOST_URL = "http://127.0.0.1:8000/api/v1/"

        private fun createSharedPreferences(context: Context): SharedPreferences {
            return try {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()

                EncryptedSharedPreferences.create(
                    context,
                    PREF_NAME_ENCRYPTED,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Exception) {
                // Safe fallback on devices/emulators with hardware Keystore anomalies
                context.getSharedPreferences(PREF_NAME_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }
}
