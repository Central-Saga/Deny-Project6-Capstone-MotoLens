package com.motolens.app.audit

import android.content.SharedPreferences
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.remote.MotoLensApiService
import com.motolens.app.data.repository.MotoLensRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Behavioral verification for `AND-05.03`:
 * ensures `MotoLensRepository` suspend functions rethrow `CancellationException`
 * instead of swallowing it into `Result.failure(...)`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CoroutineCancellationAuditTest {

    private fun createCancellingApiService(reason: String): MotoLensApiService {
        return Proxy.newProxyInstance(
            MotoLensApiService::class.java.classLoader,
            arrayOf(MotoLensApiService::class.java)
        ) { _, _, _ ->
            throw CancellationException(reason)
        } as MotoLensApiService
    }

    private fun createInMemorySessionManager(): SessionManager {
        val store = mutableMapOf<String, Any?>()
        val editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) store[key] = value
                return this
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) store.remove(key)
                return this
            }

            override fun clear(): SharedPreferences.Editor {
                store.clear()
                return this
            }

            override fun commit(): Boolean = true
            override fun apply() = Unit
        }
        val prefs = object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = store
            override fun getString(key: String?, defValue: String?): String? = store[key] as? String ?: defValue
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String?, defValue: Int): Int = defValue
            override fun getLong(key: String?, defValue: Long): Long = defValue
            override fun getFloat(key: String?, defValue: Float): Float = defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = defValue
            override fun contains(key: String?): Boolean = store.containsKey(key)
            override fun edit(): SharedPreferences.Editor = editor
            override fun registerOnSharedPreferenceChangeListener(
                listener: SharedPreferences.OnSharedPreferenceChangeListener?
            ) = Unit

            override fun unregisterOnSharedPreferenceChangeListener(
                listener: SharedPreferences.OnSharedPreferenceChangeListener?
            ) = Unit
        }
        return SessionManager(prefs = prefs, isDebugBuild = true)
    }

    @Test
    fun repositorySuspendCallsPropagateCancellationExceptionWithoutSwallowing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = MotoLensRepository(
            apiService = createCancellingApiService("AUDIT_CANCEL_PROPAGATION"),
            sessionManager = createInMemorySessionManager(),
            ioDispatcher = dispatcher
        )

        var catalogCancelled = false
        try {
            repo.getCatalog()
        } catch (ce: CancellationException) {
            catalogCancelled = ce.message == "AUDIT_CANCEL_PROPAGATION"
        }
        assertTrue("getCatalog() must rethrow CancellationException", catalogCancelled)

        var deleteCancelled = false
        try {
            repo.deleteMotorcycle(1)
        } catch (ce: CancellationException) {
            deleteCancelled = ce.message == "AUDIT_CANCEL_PROPAGATION"
        }
        assertTrue("deleteMotorcycle() must rethrow CancellationException", deleteCancelled)

        var notificationsCancelled = false
        try {
            repo.getNotifications()
        } catch (ce: CancellationException) {
            notificationsCancelled = ce.message == "AUDIT_CANCEL_PROPAGATION"
        }
        assertTrue("getNotifications() must rethrow CancellationException", notificationsCancelled)

        var logoutCancelled = false
        try {
            repo.logout()
        } catch (ce: CancellationException) {
            logoutCancelled = ce.message == "AUDIT_CANCEL_PROPAGATION"
        }
        assertEquals(true, logoutCancelled)
    }
}
