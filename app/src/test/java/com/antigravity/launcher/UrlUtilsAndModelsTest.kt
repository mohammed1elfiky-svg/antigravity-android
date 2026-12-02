package com.antigravity.launcher

import com.antigravity.launcher.data.AppBackupData
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.UrlUtils
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun normalizeUrl_preservesValidHttpAndHttps() {
        assertEquals("https://antigravity.google", UrlUtils.normalizeUrl("https://antigravity.google"))
        assertEquals("http://localhost:3000", UrlUtils.normalizeUrl("http://localhost:3000"))
    }

    @Test
    fun normalizeUrl_rejectsInvalidOrUnsafeSchemes() {
        assertNull(UrlUtils.normalizeUrl(""))
        assertNull(UrlUtils.normalizeUrl("   "))
        assertNull(UrlUtils.normalizeUrl("javascript:alert(1)"))
        assertNull(UrlUtils.normalizeUrl("file:///etc/passwd"))
        assertNull(UrlUtils.normalizeUrl("not a url"))
    }

    @Test
    fun extractFirstUrl_findsUrlInsideSharedText() {
        val text = "شوف هذا المشروع الرائع https://antigravity.google/chat/12345."
        assertEquals("https://antigravity.google/chat/12345", UrlUtils.extractFirstUrl(text))
    }

    @Test
    fun extractFirstUrl_handlesBareDomainAndInvalidText() {
        assertEquals("https://antigravity.google", UrlUtils.extractFirstUrl("antigravity.google"))
        assertNull(UrlUtils.extractFirstUrl("مرحبا بدون رابط"))
        assertNull(UrlUtils.extractFirstUrl(null))
    }

    @Test
    fun displayLabel_formatsHostAndPathCleanly() {
        assertEquals("antigravity.google", UrlUtils.displayLabel("https://antigravity.google/"))
        assertEquals("antigravity.google/docs", UrlUtils.displayLabel("https://antigravity.google/docs"))
    }

    @Test
    fun backupJson_roundTripsCleanly() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = AppBackupData(
            version = 1,
            settings = AppSettings(
                defaultUrl = DEFAULT_ANTIGRAVITY_URL,
                autoLaunchOnStart = true,
                slashCopyAndOpen = false
            ),
            shortcuts = listOf(
                ProjectShortcut(id = "1", title = "تطبيقي", url = "https://antigravity.google/p/1")
            ),
            prompts = DefaultData.defaultPrompts
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<AppBackupData>(encoded)

        assertEquals(original.settings, decoded.settings)
        assertEquals(1, decoded.shortcuts.size)
        assertEquals("تطبيقي", decoded.shortcuts.first().title)
        assertTrue(decoded.prompts.isNotEmpty())
        assertNotNull(decoded.prompts.first().content)
    }
}
