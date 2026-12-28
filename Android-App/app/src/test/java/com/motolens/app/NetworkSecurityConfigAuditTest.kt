package com.motolens.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NetworkSecurityConfigAuditTest {

    private fun resolveAppFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromAppModule = File("app/$relativePath")
        if (fromAppModule.exists()) return fromAppModule
        val fromRoot = File("Android-App/app/$relativePath")
        if (fromRoot.exists()) return fromRoot
        throw AssertionError("File tidak ditemukan: $relativePath (cwd=${File(".").absolutePath})")
    }

    @Test
    fun `main AndroidManifest disables cleartext traffic and declares networkSecurityConfig`() {
        val manifest = resolveAppFile("src/main/AndroidManifest.xml").readText()

        assertFalse(
            "AndroidManifest.xml tidak boleh mengaktifkan android:usesCleartextTraffic=\"true\"",
            manifest.contains("usesCleartextTraffic=\"true\"")
        )
        assertTrue(
            "AndroidManifest.xml wajib menyetel android:usesCleartextTraffic=\"false\"",
            manifest.contains("android:usesCleartextTraffic=\"false\"")
        )
        assertTrue(
            "AndroidManifest.xml wajib mempertahankan android:networkSecurityConfig=\"@xml/network_security_config\"",
            manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\"")
        )
    }

    @Test
    fun `main release network_security_config forbids all cleartext traffic`() {
        val releaseNsc = resolveAppFile("src/main/res/xml/network_security_config.xml").readText()

        assertTrue(
            "Main/release network_security_config.xml wajib memiliki base-config cleartextTrafficPermitted=\"false\"",
            releaseNsc.contains("<base-config cleartextTrafficPermitted=\"false\">")
        )
        assertFalse(
            "Main/release network_security_config.xml tidak boleh memiliki cleartextTrafficPermitted=\"true\"",
            releaseNsc.contains("cleartextTrafficPermitted=\"true\"")
        )
    }

    @Test
    fun `debug network_security_config keeps base-config false and restricts cleartext to loopback hosts`() {
        val debugNsc = resolveAppFile("src/debug/res/xml/network_security_config.xml").readText()

        assertTrue(
            "Debug network_security_config.xml wajib menjaga base-config cleartextTrafficPermitted=\"false\"",
            debugNsc.contains("<base-config cleartextTrafficPermitted=\"false\">")
        )
        assertFalse(
            "Debug network_security_config.xml tidak boleh mengizinkan cleartext pada base-config",
            debugNsc.contains("<base-config cleartextTrafficPermitted=\"true\">")
        )

        val allowedDebugDomains = setOf("10.0.2.2", "10.0.3.2", "127.0.0.1", "localhost")
        val domainMatches = Regex("<domain[^>]*>([^<]+)</domain>").findAll(debugNsc)
            .map { it.groupValues[1].trim() }
            .toList()

        assertTrue("Debug network_security_config.xml harus mendefinisikan host loopback", domainMatches.isNotEmpty())
        for (domain in domainMatches) {
            assertTrue(
                "Domain cleartext debug tidak diizinkan: $domain",
                domain in allowedDebugDomains
            )
        }
    }
}
