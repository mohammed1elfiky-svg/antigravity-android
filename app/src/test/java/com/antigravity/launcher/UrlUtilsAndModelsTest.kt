package com.antigravity.launcher

import com.antigravity.launcher.data.AppBackupData
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.network.BridgeFormatting
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsAndModelsTest {

    @Test
    fun normalizeUrl_addsHttpsWhenMissing() {
        assertEquals("https://antigravity.google", UrlUtils.normalizeUrl("antigravity.google"))
        assertEquals("https://antigravity.google/docs", UrlUtils.normalizeUrl("  antigravity.google/docs  "))
    }

    @Test
    fun normalizeUrl_rejectsInvalidOrUnsafeSchemes() {
        assertNull(UrlUtils.normalizeUrl(""))
        assertNull(UrlUtils.normalizeUrl("javascript:alert(1)"))
        assertNull(UrlUtils.normalizeUrl("file:///etc/passwd"))
    }

    @Test
    fun bridgeFormatting_normalizesTailscaleHostAndBuildsUrls() {
        assertEquals("100.64.10.20", BridgeFormatting.normalizeHost("http://100.64.10.20:8765/api/health"))
        assertEquals("http://100.64.10.20:8765", BridgeFormatting.httpBaseUrl("100.64.10.20", 8765))
        assertEquals("ws://100.64.10.20:8765/ws/chat", BridgeFormatting.wsChatUrl("100.64.10.20", 8765))
        assertEquals(
            "ws://100.64.10.20:8765/ws/chat?session_id=abc123",
            BridgeFormatting.wsChatUrl("100.64.10.20", 8765, "abc123")
        )
    }

    @Test
    fun bridgeFormatting_stripsAnsiEscapeSequences() {
        val raw = "\u001B[32mOK\u001B[0m: Build \u001B[1;36msucceeded\u001B[0m"
        assertEquals("OK: Build succeeded", BridgeFormatting.stripAnsi(raw))
    }

    @Test
    fun appSettings_isServerConfiguredValidatesRequiredFields() {
        assertFalse(AppSettings().isServerConfigured)
        assertFalse(AppSettings(serverHost = "100.64.0.1", authToken = "").isServerConfigured)
        assertTrue(
            AppSettings(
                serverHost = "100.64.0.1",
                serverPort = 8765,
                authToken = "secret-token-123456"
            ).isServerConfigured
        )
    }

    @Test
    fun backupJson_roundTripsCleanly() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = AppBackupData(
            version = 2,
            settings = AppSettings(
                serverHost = "100.64.0.5",
                serverPort = 8765,
                defaultUrl = DEFAULT_ANTIGRAVITY_URL
            ),
            prompts = DefaultData.defaultPrompts
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<AppBackupData>(encoded)

        assertEquals("100.64.0.5", decoded.settings.serverHost)
        assertEquals(8765, decoded.settings.serverPort)
        assertTrue(decoded.prompts.isNotEmpty())
    }
}
