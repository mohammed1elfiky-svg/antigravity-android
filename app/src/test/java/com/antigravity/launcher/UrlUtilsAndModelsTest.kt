package com.antigravity.launcher

import com.antigravity.launcher.data.AppBackupData
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.ModelsResponse
import com.antigravity.launcher.data.UsageResponse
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

    @Test
    fun bridgeFormatting_wsChatUrlSupportsWorkspaceQueryParam() {
        assertEquals(
            "ws://100.64.10.20:8765/ws/chat?session_id=abc123&workspace=%2Froot%2Fapp",
            BridgeFormatting.wsChatUrl("100.64.10.20", 8765, "abc123", "/root/app")
        )
    }

    @Test
    fun modelsAndUsageDtos_deserializeServerPayload() {
        val json = Json { ignoreUnknownKeys = true }
        val modelsPayload = """
            {
              "models": [{"id": "gemini-4-neon-high", "name": "Gemini 4 Neon (High)", "family_id": "gemini-4-neon", "family": "Gemini 4 Neon", "thinking_level": "high"}],
              "families": [{"id": "gemini-4-neon", "name": "Gemini 4 Neon", "default_model_id": "gemini-4-neon-high", "thinking_levels": ["low", "high"], "variants": {"low": "gemini-4-neon-low", "high": "gemini-4-neon-high"}}],
              "thinking_levels": ["low", "medium", "high", "xhigh", "max"],
              "default_model": "gemini-4-neon-high"
            }
        """.trimIndent()
        val parsedModels = json.decodeFromString<ModelsResponse>(modelsPayload)
        assertEquals("gemini-4-neon-high", parsedModels.defaultModel)
        assertEquals(1, parsedModels.families.size)

        val usagePayload = """
            {
              "source": "agy_cli",
              "is_live_quota": true,
              "summary": {"group_name": "Gemini Models", "five_hour_remaining_percent": 97.0, "weekly_remaining_percent": 68.0},
              "groups": [],
              "local_tracking": {
                "five_hour_window": {"requests": 3, "total_tokens": 1200},
                "weekly_window": {"requests": 10, "total_tokens": 5000}
              }
            }
        """.trimIndent()
        val parsedUsage = json.decodeFromString<UsageResponse>(usagePayload)
        assertTrue(parsedUsage.isLiveQuota)
        assertEquals(97.0, parsedUsage.summary?.fiveHourRemainingPercent ?: 0.0, 0.01)
        assertEquals(3, parsedUsage.localTracking.fiveHourWindow.requests)
    }
}
