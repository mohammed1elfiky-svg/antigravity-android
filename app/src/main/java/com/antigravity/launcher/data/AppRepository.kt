package com.antigravity.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
            defaultUrl = prefs[Keys.DEFAULT_URL] ?: DEFAULT_ANTIGRAVITY_URL,
            autoLaunchOnStart = prefs[Keys.AUTO_LAUNCH] ?: false,
            slashCopyAndOpen = prefs[Keys.SLASH_COPY_AND_OPEN] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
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
        val backup = AppBackupData(
            version = 1,
            settings = settingsFlow.first(),
            shortcuts = shortcutsFlow.first(),
            prompts = promptsFlow.first()
        )
        return json.encodeToString(backup)
    }

    suspend fun importBackupJson(rawJson: String): Result<AppBackupData> {
        return runCatching {
            val backup = json.decodeFromString<AppBackupData>(rawJson.trim())
            val safeDefaultUrl = UrlUtils.normalizeUrl(backup.settings.defaultUrl) ?: DEFAULT_ANTIGRAVITY_URL
            val cleanSettings = backup.settings.copy(defaultUrl = safeDefaultUrl)
            val cleanShortcuts = backup.shortcuts.mapNotNull { item ->
                val safeUrl = UrlUtils.normalizeUrl(item.url) ?: return@mapNotNull null
                item.copy(url = safeUrl)
            }
            updateSettings { cleanSettings }
            if (cleanShortcuts.isNotEmpty()) {
                saveShortcuts(cleanShortcuts)
            }
            if (backup.prompts.isNotEmpty()) {
                savePrompts(backup.prompts)
            }
            backup.copy(settings = cleanSettings, shortcuts = cleanShortcuts)
        }
    }
}
