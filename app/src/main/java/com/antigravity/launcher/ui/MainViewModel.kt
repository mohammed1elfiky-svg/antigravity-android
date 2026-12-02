package com.antigravity.launcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.antigravity.launcher.browser.CustomTabLauncher
import com.antigravity.launcher.data.AppRepository
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.BrowserOption
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.UrlUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val shortcuts: List<ProjectShortcut> = DefaultData.defaultShortcuts,
    val prompts: List<PromptTemplate> = DefaultData.defaultPrompts,
    val browsers: List<BrowserOption> = emptyList(),
    val pendingSharedUrl: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application.applicationContext)
    private val browserDiscoverer = CustomTabLauncher(application.applicationContext)

    private val browsersFlow = MutableStateFlow<List<BrowserOption>>(emptyList())
    private val pendingSharedUrlFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        repository.settingsFlow,
        repository.shortcutsFlow,
        repository.promptsFlow,
        browsersFlow,
        pendingSharedUrlFlow
    ) { settings, shortcuts, prompts, browsers, sharedUrl ->
        MainUiState(
            isLoaded = true,
            settings = settings,
            shortcuts = shortcuts,
            prompts = prompts,
            browsers = browsers,
            pendingSharedUrl = sharedUrl
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    private val _hasHandledAutoLaunch = MutableStateFlow(false)
    val hasHandledAutoLaunch: StateFlow<Boolean> = _hasHandledAutoLaunch.asStateFlow()

    init {
        refreshBrowsers()
    }

    fun refreshBrowsers() {
        browsersFlow.value = browserDiscoverer.discoverCustomTabBrowsers()
    }

    fun markAutoLaunchHandled() {
        _hasHandledAutoLaunch.value = true
    }

    fun setPendingSharedUrl(rawText: String?) {
        val extracted = UrlUtils.extractFirstUrl(rawText)
        if (extracted != null) {
            pendingSharedUrlFlow.value = extracted
        }
    }

    fun clearPendingSharedUrl() {
        pendingSharedUrlFlow.value = null
    }

    // --- Settings ---

    fun updateDefaultUrl(rawUrl: String): Boolean {
        val normalized = UrlUtils.normalizeUrl(rawUrl) ?: return false
        viewModelScope.launch {
            repository.updateSettings { it.copy(defaultUrl = normalized) }
        }
        return true
    }

    fun resetDefaultUrl() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(defaultUrl = DEFAULT_ANTIGRAVITY_URL) }
        }
    }

    fun setAutoLaunchOnStart(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(autoLaunchOnStart = enabled) }
        }
    }

    fun setSlashCopyAndOpen(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(slashCopyAndOpen = enabled) }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(keepScreenOn = enabled) }
        }
    }

    fun setPreferredBrowser(packageName: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(preferredBrowserPackage = packageName) }
        }
    }

    // --- Shortcuts CRUD ---

    fun saveShortcut(shortcut: ProjectShortcut) {
        val current = uiState.value.shortcuts
        val exists = current.any { it.id == shortcut.id }
        val updated = if (exists) {
            current.map { if (it.id == shortcut.id) shortcut else it }
        } else {
            listOf(shortcut) + current
        }
        viewModelScope.launch {
            repository.saveShortcuts(updated)
        }
    }

    fun toggleShortcutPin(shortcutId: String) {
        val updated = uiState.value.shortcuts.map {
            if (it.id == shortcutId) it.copy(pinned = !it.pinned) else it
        }
        viewModelScope.launch {
            repository.saveShortcuts(updated)
        }
    }

    fun deleteShortcut(shortcutId: String) {
        val updated = uiState.value.shortcuts.filterNot { it.id == shortcutId }
        viewModelScope.launch {
            repository.saveShortcuts(updated)
        }
    }

    // --- Prompts CRUD ---

    fun savePrompt(prompt: PromptTemplate) {
        val current = uiState.value.prompts
        val exists = current.any { it.id == prompt.id }
        val updated = if (exists) {
            current.map { if (it.id == prompt.id) prompt else it }
        } else {
            listOf(prompt) + current
        }
        viewModelScope.launch {
            repository.savePrompts(updated)
        }
    }

    fun deletePrompt(promptId: String) {
        val updated = uiState.value.prompts.filterNot { it.id == promptId }
        viewModelScope.launch {
            repository.savePrompts(updated)
        }
    }

    // --- Backup & Restore ---

    fun exportBackup(onResult: (String) -> Unit) {
        viewModelScope.launch {
            onResult(repository.exportBackupJson())
        }
    }

    fun importBackup(rawJson: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = repository.importBackupJson(rawJson)
            onResult(result.isSuccess)
        }
    }
}
