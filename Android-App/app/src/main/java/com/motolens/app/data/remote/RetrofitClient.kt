package com.motolens.app.data.remote

import com.motolens.app.BuildConfig
import com.motolens.app.core.BaseUrlValidator
import com.motolens.app.core.CleartextHttpNotAllowedException
import com.motolens.app.data.local.SessionManager
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {

    /**
     * Dynamically rewrites the request URL host/port/prefix according to [baseUrlProvider],
     * enforces [BaseUrlValidator] BEFORE touching [tokenProvider] or calling `chain.proceed(...)`,
     * and attaches the Sanctum Bearer token only when the final URL is allowed.
     */
    fun createSecurityAndAuthInterceptor(
        baseUrlProvider: () -> String,
        tokenProvider: () -> String?,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
        defaultBaseUrl: String = BaseUrlValidator.defaultBaseUrl(isDebugBuild)
    ): Interceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        val rawConfiguredBase = baseUrlProvider().trim()

        val targetUrl = if (rawConfiguredBase.isNotEmpty()) {
            val configuredBaseUrl = rawConfiguredBase.toHttpUrlOrNull()
                ?: throw CleartextHttpNotAllowedException("Base URL tidak valid: $rawConfiguredBase")

            val defaultBase = defaultBaseUrl.toHttpUrlOrNull()
            val relativePath = if (defaultBase != null) {
                originalRequest.url.encodedPath.removePrefix(defaultBase.encodedPath)
            } else {
                originalRequest.url.encodedPath
            }

            val cleanBasePath = configuredBaseUrl.encodedPath.trimEnd('/')
            val cleanRelPath = relativePath.trimStart('/')

            originalRequest.url.newBuilder()
                .scheme(configuredBaseUrl.scheme)
                .host(configuredBaseUrl.host)
                .port(configuredBaseUrl.port)
                .username(configuredBaseUrl.username)
                .password(configuredBaseUrl.password)
                .encodedPath("$cleanBasePath/$cleanRelPath")
                .build()
        } else {
            originalRequest.url
        }

        // Strict fail-closed gate: validate target URL BEFORE reading token or calling chain.proceed
        val hasCredentials = targetUrl.username.isNotEmpty() || targetUrl.password.isNotEmpty()
        if (!BaseUrlValidator.isAllowedUrl(targetUrl.scheme, targetUrl.host, hasCredentials, isDebugBuild)) {
            throw CleartextHttpNotAllowedException(
                "Permintaan ke ${targetUrl.scheme}://${targetUrl.host} diblokir karena melanggar kebijakan HTTPS."
            )
        }

        val requestBuilder = originalRequest.newBuilder()
            .url(targetUrl)
            .header("Accept", "application/json")

        val token = tokenProvider()
        if (!token.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer $token")
        }

        chain.proceed(requestBuilder.build())
    }

    /**
     * Builds [MotoLensApiService] backed by [createSecurityAndAuthInterceptor] so Bearer tokens
     * are never transmitted over disallowed cleartext HTTP endpoints.
     */
    fun createApiService(sessionManager: SessionManager): MotoLensApiService {
        val dynamicInterceptor = createSecurityAndAuthInterceptor(
            baseUrlProvider = { sessionManager.getBaseUrl() },
            tokenProvider = { sessionManager.getAuthToken() },
            isDebugBuild = BuildConfig.DEBUG,
            defaultBaseUrl = BaseUrlValidator.defaultBaseUrl(BuildConfig.DEBUG)
        )

        // Security rule (PRD Bab 9.3): Never log Authorization header or sensitive tokens
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(dynamicInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(45, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(BaseUrlValidator.defaultBaseUrl(BuildConfig.DEBUG))
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MotoLensApiService::class.java)
    }
}
