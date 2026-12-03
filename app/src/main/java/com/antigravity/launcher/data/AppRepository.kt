package com.antigravity.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
        val AUTO_LAUNCH = booleanPreferencesKey("auto_launch_on_start")
        val SLASH_COPY_AND_OPEN = booleanPreferencesKey("slash_copy_and_open")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val PREFERRED_BROWSER = stringPreferencesKey("preferred_browser_pkg")
        val SHORTCUTS_JSON = stringPreferencesKey("shortcuts_json")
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
            autoLaunchOnStart = prefs[Keys.AUTO_LAUNCH] ?: false,
            slashCopyAndOpen = prefs[Keys.SLASH_COPY_AND_OPEN] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            preferredBrowserPackage = prefs[Keys.PREFERRED_BROWSER] ?: ""
        )
    }

    val shortcutsFlow: Flow<List<ProjectShortcut>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.SHORTCUTS_JSON]
        if (raw == null) {
            DefaultData.defaultShortcuts
        } else {
            runCatching { json.decodeFromString<List<ProjectShortcut>>(raw) }
                .getOrElse { DefaultData.defaultShortcuts }
        }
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
            prefs[Keys.AUTO_LAUNCH] = updated.autoLaunchOnStart
            prefs[Keys.SLASH_COPY_AND_OPEN] = updated.slashCopyAndOpen
            prefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[Keys.PREFERRED_BROWSER] = updated.preferredBrowserPackage
        }
    }

    suspend fun saveShortcuts(shortcuts: List<ProjectShortcut>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHORTCUTS_JSON] = json.encodeToString(shortcuts)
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
            version = 2,
            settings = currentSettings,
            shortcuts = shortcutsFlow.first(),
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
