package com.motolens.app

import com.motolens.app.data.remote.BaseUrlValidator
import com.motolens.app.data.remote.CleartextHttpNotAllowedException
import com.motolens.app.data.remote.RetrofitClient
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class RetrofitAuthSecurityTest {

    private class RecordingTransportInterceptor : Interceptor {
        var downstreamCalled: Boolean = false
        var capturedUrl: String? = null
        var capturedScheme: String? = null
        var capturedAuthHeader: String? = null

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            downstreamCalled = true
            capturedUrl = req.url.toString()
            capturedScheme = req.url.scheme
            capturedAuthHeader = req.header("Authorization")

            return Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"success":true}""".toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private fun buildClient(
        baseUrl: String,
        token: String?,
        isDebugBuild: Boolean,
        recorder: RecordingTransportInterceptor
    ): OkHttpClient {
        val securityInterceptor = RetrofitClient.createSecurityAndAuthInterceptor(
            baseUrlProvider = { baseUrl },
            tokenProvider = { token },
            isDebugBuild = isDebugBuild,
            defaultBaseUrl = BaseUrlValidator.defaultBaseUrl(isDebugBuild)
        )
        return OkHttpClient.Builder()
            .addInterceptor(securityInterceptor)
            .addInterceptor(recorder)
            .build()
    }

    @Test
    fun `release blocks public http and never attaches or transmits bearer token`() {
        val recorder = RecordingTransportInterceptor()
        val client = buildClient(
            baseUrl = "http://api.motolens.id/api/v1/",
            token = "secret-sanctum-token-123",
            isDebugBuild = false,
            recorder = recorder
        )

        val request = Request.Builder()
            .url("https://api.motolens.id/api/v1/auth/me")
            .get()
            .build()

        try {
            client.newCall(request).execute()
            fail("Expected IOException / CleartextHttpNotAllowedException for cleartext HTTP in release")
        } catch (e: IOException) {
            assertTrue(e is CleartextHttpNotAllowedException)
        }

        assertFalse("Downstream transport must never be invoked", recorder.downstreamCalled)
        assertNull("Bearer token must never be transmitted over cleartext", recorder.capturedAuthHeader)
    }

    @Test
    fun `release blocks emulator loopback http and never transmits bearer token`() {
        val recorder = RecordingTransportInterceptor()
        val client = buildClient(
            baseUrl = "http://10.0.2.2:8000/api/v1/",
            token = "secret-sanctum-token-123",
            isDebugBuild = false,
            recorder = recorder
        )

        val request = Request.Builder()
            .url("https://api.motolens.id/api/v1/auth/me")
            .get()
            .build()

        try {
            client.newCall(request).execute()
            fail("Expected CleartextHttpNotAllowedException for 10.0.2.2 HTTP in release")
        } catch (e: IOException) {
            assertTrue(e is CleartextHttpNotAllowedException)
        }

        assertFalse(recorder.downstreamCalled)
        assertNull(recorder.capturedAuthHeader)
    }

    @Test
    fun `debug blocks non loopback public http and never transmits bearer token`() {
        val recorder = RecordingTransportInterceptor()
        val client = buildClient(
            baseUrl = "http://api.evil.test/api/v1/",
            token = "secret-sanctum-token-123",
            isDebugBuild = true,
            recorder = recorder
        )

        val request = Request.Builder()
            .url("http://10.0.2.2:8000/api/v1/auth/me")
            .get()
            .build()

        try {
            client.newCall(request).execute()
            fail("Expected CleartextHttpNotAllowedException for non-loopback HTTP in debug")
        } catch (e: IOException) {
            assertTrue(e is CleartextHttpNotAllowedException)
        }

        assertFalse(recorder.downstreamCalled)
        assertNull(recorder.capturedAuthHeader)
    }

    @Test
    fun `debug allows emulator loopback http with bearer token`() {
        val recorder = RecordingTransportInterceptor()
        val client = buildClient(
            baseUrl = "http://10.0.2.2:8000/api/v1/",
            token = "debug-token-456",
            isDebugBuild = true,
            recorder = recorder
        )

        val request = Request.Builder()
            .url("http://10.0.2.2:8000/api/v1/auth/me")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        assertTrue(recorder.downstreamCalled)
        assertEquals("http", recorder.capturedScheme)
        assertEquals("http://10.0.2.2:8000/api/v1/auth/me", recorder.capturedUrl)
        assertEquals("Bearer debug-token-456", recorder.capturedAuthHeader)
    }

    @Test
    fun `release allows https and attaches bearer token accurately`() {
        val recorder = RecordingTransportInterceptor()
        val client = buildClient(
            baseUrl = "https://api.motolens.id/api/v1/",
            token = "prod-token-789",
            isDebugBuild = false,
            recorder = recorder
        )

        val request = Request.Builder()
            .url("https://api.motolens.id/api/v1/auth/me")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        assertTrue(recorder.downstreamCalled)
        assertEquals("https", recorder.capturedScheme)
        assertEquals("https://api.motolens.id/api/v1/auth/me", recorder.capturedUrl)
        assertEquals("Bearer prod-token-789", recorder.capturedAuthHeader)
    }
}
