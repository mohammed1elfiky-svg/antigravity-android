package com.antigravity.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "antigravity_prefs")

class AppRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private object Keys {
        val SERVER_HOST = stringPreferencesKey("server_host")
        val SERVER_PORT = intPreferencesKey("server_port")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val SELECTED_WORKSPACE = stringPreferencesKey("selected_workspace")
        val SELECTED_MODEL = stringPreferencesKey("selected_model")
        val SELECTED_THINKING_LEVEL = stringPreferencesKey("selected_thinking_level")
        val DEFAULT_URL = stringPreferencesKey("default_url")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val CHAT_FONT_SCALE = floatPreferencesKey("chat_font_scale")
        val SHOW_SLASH_BAR = booleanPreferencesKey("show_slash_bar")
        val SHOW_LIVE_ACTIVITY = booleanPreferencesKey("show_live_activity")
        val ECO_MODE = booleanPreferencesKey("eco_mode")
        val CONTEXT_WARN_TOKENS = intPreferencesKey("context_warn_tokens")
        val PREFERRED_BROWSER = stringPreferencesKey("preferred_browser_pkg")
        val PROMPTS_JSON = stringPreferencesKey("prompts_json")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            serverHost = prefs[Keys.SERVER_HOST] ?: "",
            serverPort = prefs[Keys.SERVER_PORT] ?: 8765,
            authToken = prefs[Keys.AUTH_TOKEN] ?: "",
            selectedWorkspace = prefs[Keys.SELECTED_WORKSPACE] ?: "",
            selectedModel = prefs[Keys.SELECTED_MODEL] ?: "",
            selectedThinkingLevel = prefs[Keys.SELECTED_THINKING_LEVEL] ?: "high",
            defaultUrl = prefs[Keys.DEFAULT_URL] ?: DEFAULT_ANTIGRAVITY_URL,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            chatFontScale = prefs[Keys.CHAT_FONT_SCALE] ?: 1.0f,
            showSlashBar = prefs[Keys.SHOW_SLASH_BAR] ?: true,
            showLiveActivity = prefs[Keys.SHOW_LIVE_ACTIVITY] ?: true,
            ecoMode = prefs[Keys.ECO_MODE] ?: false,
            contextWarnTokens = prefs[Keys.CONTEXT_WARN_TOKENS] ?: 60_000,
            preferredBrowserPackage = prefs[Keys.PREFERRED_BROWSER] ?: ""
        )
    }

    val promptsFlow: Flow<List<PromptTemplate>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.PROMPTS_JSON]
        if (raw == null) {
            DefaultData.defaultPrompts
        } else {
            runCatching { json.decodeFromString<List<PromptTemplate>>(raw) }
                .getOrElse { DefaultData.defaultPrompts }
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = settingsFlow.first()
        val updated = transform(current)
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_HOST] = updated.serverHost
            prefs[Keys.SERVER_PORT] = updated.serverPort
            prefs[Keys.AUTH_TOKEN] = updated.authToken
            prefs[Keys.SELECTED_WORKSPACE] = updated.selectedWorkspace
            prefs[Keys.SELECTED_MODEL] = updated.selectedModel
            prefs[Keys.SELECTED_THINKING_LEVEL] = updated.selectedThinkingLevel
            prefs[Keys.DEFAULT_URL] = updated.defaultUrl
            prefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            prefs[Keys.CHAT_FONT_SCALE] = updated.chatFontScale
            prefs[Keys.SHOW_SLASH_BAR] = updated.showSlashBar
            prefs[Keys.SHOW_LIVE_ACTIVITY] = updated.showLiveActivity
            prefs[Keys.ECO_MODE] = updated.ecoMode
            prefs[Keys.CONTEXT_WARN_TOKENS] = updated.contextWarnTokens
            prefs[Keys.PREFERRED_BROWSER] = updated.preferredBrowserPackage
        }
    }

    suspend fun savePrompts(prompts: List<PromptTemplate>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PROMPTS_JSON] = json.encodeToString(prompts)
        }
    }

    suspend fun exportBackupJson(): String {
        val currentSettings = settingsFlow.first().copy(authToken = "") // Never export secret token in plaintext backup
        val backup = AppBackupData(
            version = 3,
            settings = currentSettings,
            prompts = promptsFlow.first()
        )
        return json.encodeToString(backup)
    }

    suspend fun importBackupJson(rawJson: String): Result<AppBackupData> {
        return runCatching {
            val backup = json.decodeFromString<AppBackupData>(rawJson.trim())
            val existing = settingsFlow.first()
            val safeDefaultUrl = UrlUtils.normalizeUrl(backup.settings.defaultUrl) ?: DEFAULT_ANTIGRAVITY_URL
            val cleanSettings = backup.settings.copy(
                defaultUrl = safeDefaultUrl,
                authToken = backup.settings.authToken.ifBlank { existing.authToken }
            )
            updateSettings { cleanSettings }
            if (backup.prompts.isNotEmpty()) {
                savePrompts(backup.prompts)
            }
            backup.copy(settings = cleanSettings)
        }
    }
}
