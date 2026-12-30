package com.motolens.app

import android.content.SharedPreferences
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.remote.BaseUrlValidationResult
import com.motolens.app.data.remote.BaseUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseUrlValidatorTest {

    @Test
    fun `accepts https base url in both release and debug`() {
        val releaseRes = BaseUrlValidator.validateAndNormalize(
            "https://api.motolens.id/api/",
            isDebugBuild = false
        )
        assertTrue(releaseRes is BaseUrlValidationResult.Valid)
        assertEquals(
            "https://api.motolens.id/api/",
            (releaseRes as BaseUrlValidationResult.Valid).normalizedUrl
        )

        val debugRes = BaseUrlValidator.validateAndNormalize(
            "https://api.motolens.id/api",
            isDebugBuild = true
        )
        assertTrue(debugRes is BaseUrlValidationResult.Valid)
        assertEquals(
            "https://api.motolens.id/api/",
            (debugRes as BaseUrlValidationResult.Valid).normalizedUrl
        )
    }

    @Test
    fun `rejects non loopback http in both release and debug`() {
        val releaseRes = BaseUrlValidator.validateAndNormalize(
            "http://api.motolens.id/api/",
            isDebugBuild = false
        )
        assertTrue(releaseRes is BaseUrlValidationResult.Invalid)

        val debugRes = BaseUrlValidator.validateAndNormalize(
            "http://api.motolens.id/api/",
            isDebugBuild = true
        )
        assertTrue(debugRes is BaseUrlValidationResult.Invalid)

        val debugLanRes = BaseUrlValidator.validateAndNormalize(
            "http://192.168.1.10:8000/api/v1/",
            isDebugBuild = true
        )
        assertTrue(debugLanRes is BaseUrlValidationResult.Invalid)
    }

    @Test
    fun `rejects loopback and emulator http in release`() {
        val urls = listOf(
            "http://10.0.2.2:8000/api/",
            "http://10.0.3.2:8000/api/",
            "http://localhost:8000/api/",
            "http://127.0.0.1:8000/api/"
        )
        for (url in urls) {
            val res = BaseUrlValidator.validateAndNormalize(url, isDebugBuild = false)
            assertTrue("Expected release to reject $url", res is BaseUrlValidationResult.Invalid)
        }
    }

    @Test
    fun `allows loopback and emulator http only in debug`() {
        val urls = listOf(
            "http://10.0.2.2:8000/api/",
            "http://10.0.3.2:8000/api/",
            "http://127.0.0.1:8000/api/",
            "http://localhost:8000/api/"
        )
        for (url in urls) {
            val res = BaseUrlValidator.validateAndNormalize(url, isDebugBuild = true)
            assertTrue("Expected debug to allow $url", res is BaseUrlValidationResult.Valid)
        }
    }

    @Test
    fun `rejects dangerous schemes empty url and embedded credentials`() {
        val invalidUrls = listOf(
            "",
            "   ",
            "ftp://api.motolens.id/api/",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "https://user:pass@api.motolens.id/api/",
            "https://token@api.motolens.id/api/",
            "https:///no-host"
        )
        for (url in invalidUrls) {
            assertTrue(
                "Expected release to reject '$url'",
                BaseUrlValidator.validateAndNormalize(url, isDebugBuild = false) is BaseUrlValidationResult.Invalid
            )
            assertTrue(
                "Expected debug to reject '$url'",
                BaseUrlValidator.validateAndNormalize(url, isDebugBuild = true) is BaseUrlValidationResult.Invalid
            )
        }
    }

    @Test
    fun `session manager rejects cleartext save in release and falls back safely when reading legacy http`() {
        val prefs = InMemorySharedPreferences()
        // Simulate legacy cleartext URL persisted before hardening
        prefs.edit().putString("api_base_url", "http://10.0.2.2:8000/api/v1/").apply()

        val releaseSession = SessionManager(prefs = prefs, isDebugBuild = false)
        // Reading legacy cleartext URL in release must fall back to HTTPS default
        assertEquals(BaseUrlValidator.RELEASE_DEFAULT_BASE_URL, releaseSession.getBaseUrl())

        // Attempting to save cleartext HTTP in release must fail and not persist
        val saveRejected = releaseSession.setBaseUrl("http://api.motolens.id/api/v1/")
        assertTrue(saveRejected is BaseUrlValidationResult.Invalid)
        assertEquals(BaseUrlValidator.RELEASE_DEFAULT_BASE_URL, releaseSession.getBaseUrl())

        // Saving valid HTTPS in release succeeds
        val saveAllowed = releaseSession.setBaseUrl("https://staging.motolens.id/api/v1")
        assertTrue(saveAllowed is BaseUrlValidationResult.Valid)
        assertEquals("https://staging.motolens.id/api/v1/", releaseSession.getBaseUrl())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals.add(key) }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                removals.forEach { map.remove(it) }
                map.putAll(pending)
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            // In-memory test double does not dispatch listener callbacks
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            // In-memory test double does not dispatch listener callbacks
        }
    }
}
