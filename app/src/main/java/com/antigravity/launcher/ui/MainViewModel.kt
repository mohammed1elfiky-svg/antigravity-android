package com.antigravity.launcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.antigravity.launcher.browser.CustomTabLauncher
import com.antigravity.launcher.data.AgyModelDto
import com.antigravity.launcher.data.AgyModelFamilyDto
import com.antigravity.launcher.data.AppRepository
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.BrowserOption
import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.HealthResponse
import com.antigravity.launcher.data.McpListResponse
import com.antigravity.launcher.data.McpUpsertRequest
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.data.UsageResponse
import com.antigravity.launcher.data.WorkspaceDto
import com.antigravity.launcher.network.BridgeClient
import com.antigravity.launcher.network.BridgeFormatting
import com.antigravity.launcher.network.BridgeWsEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class MainUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val prompts: List<PromptTemplate> = DefaultData.defaultPrompts,
    val browsers: List<BrowserOption> = emptyList(),
    // Live Bridge state
    val connectionState: ConnectionState = ConnectionState.UNCONFIGURED,
    val connectionMessage: String? = null,
    val health: HealthResponse? = null,
    val workspaces: List<WorkspaceDto> = emptyList(),
    val sessions: List<SessionSummaryDto> = emptyList(),
    val currentSessionId: String? = null,
    val currentSessionStatus: String = "idle",
    val messages: List<ChatMessage> = emptyList(),
    val composerDraft: String = "",
    // Models & Thinking levels
    val models: List<AgyModelDto> = emptyList(),
    val modelFamilies: List<AgyModelFamilyDto> = emptyList(),
    val thinkingLevels: List<String> = listOf("low", "medium", "high", "xhigh", "max"),
    // Quota & Usage (5-hour + Weekly)
    val usage: UsageResponse? = null,
    val usageLoading: Boolean = false,
    // MCP state
    val mcpResponse: McpListResponse? = null,
    val mcpLoading: Boolean = false,
    val mcpError: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application.applicationContext)
    private val browserDiscoverer = CustomTabLauncher(application.applicationContext)
    private val bridgeClient = BridgeClient()
    private val json = Json { ignoreUnknownKeys = true }

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var hasAutoConnectedOnce = false

    init {
        refreshBrowsers()
        observeRepository()
    }

    private fun observeRepository() {
        viewModelScope.launch {
            repository.settingsFlow.collect { settings ->
                val wasLoaded = _uiState.value.isLoaded
                _uiState.update { state ->
                    state.copy(
                        isLoaded = true,
                        settings = settings,
                        connectionState = if (!settings.isServerConfigured) {
                            ConnectionState.UNCONFIGURED
                        } else if (state.connectionState == ConnectionState.UNCONFIGURED) {
                            ConnectionState.DISCONNECTED
                        } else {
                            state.connectionState
                        }
                    )
                }
                if (!wasLoaded && settings.isServerConfigured && !hasAutoConnectedOnce) {
                    hasAutoConnectedOnce = true
                    connectAndSync()
                }
            }
        }
        viewModelScope.launch {
            repository.promptsFlow.collect { prompts ->
                _uiState.update { it.copy(prompts = prompts) }
            }
        }
    }

    fun refreshBrowsers() {
        _uiState.update { it.copy(browsers = browserDiscoverer.discoverCustomTabBrowsers()) }
    }

    // --- Bridge Connection & Sync ---

    fun saveServerConfigAndConnect(
        rawHost: String,
        rawPort: String,
        rawToken: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val cleanHost = BridgeFormatting.normalizeHost(rawHost)
        val parsedPort = rawPort.trim().toIntOrNull()
        val cleanToken = rawToken.trim()

        if (cleanHost.isBlank()) {
            onResult(false, "يرجى إدخال عنوان Tailscale IP الخاص بالسيرفر (مثال: 100.x.x.x)")
            return
        }
        if (cleanHost == "0.0.0.0") {
            onResult(false, "لا يمكن استخدام 0.0.0.0 — أدخل عنوان Tailscale IP مثل 100.x.x.x")
            return
        }
        if (parsedPort == null || parsedPort !in 1..65535) {
            onResult(false, "يرجى إدخال رقم منفذ صحيح (الافتراضي: 8765)")
            return
        }
        if (cleanToken.length < 16) {
            onResult(false, "يرجى إدخال AUTH_TOKEN الصحيح الذي ولّده install.sh")
            return
        }

        viewModelScope.launch {
            repository.updateSettings {
                it.copy(serverHost = cleanHost, serverPort = parsedPort, authToken = cleanToken)
            }
            connectAndSync(onResult = onResult)
        }
    }

    fun connectAndSync(onResult: ((Boolean, String) -> Unit)? = null) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.UNCONFIGURED,
                    connectionMessage = "أدخل بيانات السيرفر في تبويب الإعدادات للبدء"
                )
            }
            onResult?.invoke(false, "بيانات السيرفر غير مكتملة")
            return
        }

        _uiState.update {
            it.copy(connectionState = ConnectionState.CONNECTING, connectionMessage = "جارٍ الاتصال بالسيرفر...")
        }

        viewModelScope.launch {
            val healthResult = bridgeClient.getHealth(settings.serverHost, settings.serverPort, settings.authToken)
            if (healthResult.isFailure) {
                val err = healthResult.exceptionOrNull()?.localizedMessage ?: "تعذّر الوصول للسيرفر"
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        connectionMessage = err,
                        health = null
                    )
                }
                onResult?.invoke(false, err)
                return@launch
            }

            val health = healthResult.getOrThrow()
            _uiState.update { it.copy(health = health) }

            // Fetch workspaces
            val wsRes = bridgeClient.getWorkspaces(settings.serverHost, settings.serverPort, settings.authToken)
            val workspaces = wsRes.getOrNull()?.workspaces.orEmpty()
            val selectedWs = settings.selectedWorkspace.takeIf { sel ->
                sel.isNotBlank() && workspaces.any { it.path == sel }
            } ?: workspaces.firstOrNull { it.exists }?.path ?: workspaces.firstOrNull()?.path.orEmpty()

            if (selectedWs != settings.selectedWorkspace && selectedWs.isNotBlank()) {
                repository.updateSettings { it.copy(selectedWorkspace = selectedWs) }
            }

            // Fetch workspace-scoped sessions only
            val sessionsRes = bridgeClient.getSessions(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                workspace = selectedWs.takeIf { it.isNotBlank() }
            )
            val wsSessions = sessionsRes.getOrNull()?.sessions.orEmpty()
            val currentSid = _uiState.value.currentSessionId
            val targetSessionId = when {
                !currentSid.isNullOrBlank() && wsSessions.any { it.sessionId == currentSid } -> currentSid
                else -> wsSessions.firstOrNull()?.sessionId
            }

            _uiState.update { state ->
                state.copy(
                    workspaces = workspaces,
                    sessions = wsSessions,
                    currentSessionId = targetSessionId,
                    currentSessionStatus = if (targetSessionId == null) "idle" else state.currentSessionStatus,
                    messages = if (targetSessionId == null) emptyList() else state.messages
                )
            }

            // Fetch models, usage, and MCP servers asynchronously
            refreshModels()
            refreshUsage()
            refreshMcpServers()

            // Open WebSocket stream scoped to the selected workspace & latest session
            bridgeClient.connectWebSocket(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                sessionId = targetSessionId,
                workspace = selectedWs.takeIf { it.isNotBlank() },
                onEvent = { event -> handleWsEvent(event) }
            )

            val agySummary = if (health.agy.available) {
                "agy جاهز (${health.agy.version ?: "متوفر"})"
            } else {
                "تنبيه: أداة agy غير مثبتة في PATH"
            }
            onResult?.invoke(true, "متصل بنجاح — $agySummary — ${workspaces.size} مجلدات")
        }
    }

    private fun filterSessionsForActiveWorkspace(raw: List<SessionSummaryDto>): List<SessionSummaryDto> {
        val activeWs = _uiState.value.settings.selectedWorkspace
        if (activeWs.isBlank()) return raw
        return raw.filter { it.workspace == activeWs }
    }

    private fun handleWsEvent(event: BridgeWsEvent) {
        viewModelScope.launch {
            when (event) {
                is BridgeWsEvent.Opened -> {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.CONNECTED,
                            connectionMessage = "متصل عبر Tailscale"
                        )
                    }
                }

                is BridgeWsEvent.Closed -> {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionMessage = if (event.code == 4401) {
                                "تم رفض الاتصال: AUTH_TOKEN غير صحيح"
                            } else {
                                "انقطع الاتصال (المهام الجارية تستمر في السيرفر)"
                            }
                        )
                    }
                }

                is BridgeWsEvent.Failure -> {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            connectionMessage = event.message
                        )
                    }
                }

                is BridgeWsEvent.Message -> handleBridgeJsonMessage(event.payload)
            }
        }
    }

    private fun handleBridgeJsonMessage(obj: JsonObject) {
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return
        val activeWorkspace = _uiState.value.settings.selectedWorkspace.takeIf { it.isNotBlank() }

        when (type) {
            "connected" -> {
                val sessionsArray = obj["sessions"] as? JsonArray
                val parsedSessions = filterSessionsForActiveWorkspace(parseSessionsArray(sessionsArray))
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        sessions = parsedSessions
                    )
                }
            }

            "sessions" -> {
                val sessionsArray = obj["sessions"] as? JsonArray
                val parsedSessions = filterSessionsForActiveWorkspace(parseSessionsArray(sessionsArray))
                _uiState.update { it.copy(sessions = parsedSessions) }
            }

            "session_created" -> {
                val sid = obj["session_id"]?.jsonPrimitive?.contentOrNull
                _uiState.update { it.copy(currentSessionId = sid) }
                bridgeClient.sendListSessions(workspace = activeWorkspace)
            }

            "session_state" -> {
                val sid = obj["session_id"]?.jsonPrimitive?.contentOrNull
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "idle"
                val ws = obj["workspace"]?.jsonPrimitive?.contentOrNull
                val historyArr = obj["history"] as? JsonArray
                val rebuiltMessages = rebuildMessagesFromHistory(historyArr)
                _uiState.update {
                    it.copy(
                        currentSessionId = sid,
                        currentSessionStatus = status,
                        messages = rebuiltMessages
                    )
                }
                if (!ws.isNullOrBlank() && ws != _uiState.value.settings.selectedWorkspace) {
                    viewModelScope.launch {
                        repository.updateSettings { it.copy(selectedWorkspace = ws) }
                    }
                }
            }

            "user_message" -> {
                val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (text.isNotBlank()) {
                    _uiState.update { state ->
                        val lastIsSame = state.messages.lastOrNull()?.let {
                            it.role == ChatRole.USER && it.text == text
                        } == true
                        if (lastIsSame) state else state.copy(
                            messages = state.messages + ChatMessage(role = ChatRole.USER, text = text)
                        )
                    }
                }
            }

            "status" -> {
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "idle"
                _uiState.update { it.copy(currentSessionStatus = status) }
            }

            "chunk" -> {
                val rawText = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val cleanText = BridgeFormatting.stripAnsi(rawText)
                if (cleanText.isNotEmpty()) {
                    _uiState.update { state ->
                        val msgs = state.messages.toMutableList()
                        val last = msgs.lastOrNull()
                        if (last != null && last.role == ChatRole.AGENT && !last.isError) {
                            msgs[msgs.lastIndex] = last.copy(text = last.text + cleanText)
                        } else {
                            msgs.add(ChatMessage(role = ChatRole.AGENT, text = cleanText))
                        }
                        state.copy(messages = msgs, currentSessionStatus = "running")
                    }
                }
            }

            "done" -> {
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "completed"
                val exitCode = obj["exit_code"]?.jsonPrimitive?.intOrNull ?: 0
                _uiState.update { state ->
                    val extra = if (exitCode != 0) {
                        listOf(
                            ChatMessage(
                                role = ChatRole.SYSTEM,
                                text = "انتهت المهمة برمز خروج ($exitCode)",
                                isError = true
                            )
                        )
                    } else {
                        emptyList()
                    }
                    state.copy(
                        currentSessionStatus = status,
                        messages = state.messages + extra
                    )
                }
                bridgeClient.sendListSessions(workspace = activeWorkspace)
                refreshUsage(force = true)
            }

            "cancelled" -> {
                _uiState.update { state ->
                    state.copy(
                        currentSessionStatus = "cancelled",
                        messages = state.messages + ChatMessage(
                            role = ChatRole.SYSTEM,
                            text = "تم إيقاف المهمة بنجاح"
                        )
                    )
                }
                bridgeClient.sendListSessions(workspace = activeWorkspace)
            }

            "error" -> {
                val message = obj["message"]?.jsonPrimitive?.contentOrNull ?: "حدث خطأ غير متوقع"
                _uiState.update { state ->
                    state.copy(
                        currentSessionStatus = "error",
                        messages = state.messages + ChatMessage(
                            role = ChatRole.SYSTEM,
                            text = message,
                            isError = true
                        )
                    )
                }
            }
        }
    }

    private fun parseSessionsArray(arr: JsonArray?): List<SessionSummaryDto> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { elem ->
            runCatching { json.decodeFromString<SessionSummaryDto>(elem.toString()) }.getOrNull()
        }
    }

    private fun rebuildMessagesFromHistory(history: JsonArray?): List<ChatMessage> {
        if (history == null) return emptyList()
        val result = mutableListOf<ChatMessage>()
        for (elem in history) {
            val obj = elem as? JsonObject ?: continue
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "user_message" -> {
                    val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (text.isNotBlank()) {
                        result.add(ChatMessage(role = ChatRole.USER, text = text))
                    }
                }
                "chunk" -> {
                    val clean = BridgeFormatting.stripAnsi(obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    if (clean.isNotEmpty()) {
                        val last = result.lastOrNull()
                        if (last != null && last.role == ChatRole.AGENT && !last.isError) {
                            result[result.lastIndex] = last.copy(text = last.text + clean)
                        } else {
                            result.add(ChatMessage(role = ChatRole.AGENT, text = clean))
                        }
                    }
                }
                "cancelled" -> {
                    result.add(ChatMessage(role = ChatRole.SYSTEM, text = "تم إيقاف المهمة"))
                }
                "error" -> {
                    val msg = obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (msg.isNotBlank()) {
                        result.add(ChatMessage(role = ChatRole.SYSTEM, text = msg, isError = true))
                    }
                }
            }
        }
        return result
    }

    // --- Models, Thinking Levels & Quota Usage ---

    fun refreshModels(force: Boolean = false) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            val res = bridgeClient.getModels(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                refresh = force
            )
            res.onSuccess { catalog ->
                _uiState.update { state ->
                    state.copy(
                        models = catalog.models,
                        modelFamilies = catalog.families,
                        thinkingLevels = catalog.thinkingLevels.ifEmpty { state.thinkingLevels }
                    )
                }
                val currentModel = _uiState.value.settings.selectedModel
                val hasCurrent = currentModel.isNotBlank() && (
                    catalog.models.any { it.id == currentModel } ||
                        catalog.families.any { it.id == currentModel }
                    )
                if (!hasCurrent) {
                    val defaultModel = catalog.defaultModel ?: catalog.models.firstOrNull()?.id.orEmpty()
                    if (defaultModel.isNotBlank()) {
                        repository.updateSettings {
                            it.copy(
                                selectedModel = defaultModel,
                                selectedThinkingLevel = it.selectedThinkingLevel.ifBlank {
                                    catalog.defaultThinkingLevel
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    fun selectModel(modelOrFamilyId: String) {
        val cleanId = modelOrFamilyId.trim()
        if (cleanId.isBlank()) return

        val state = _uiState.value
        val currentLevel = state.settings.selectedThinkingLevel.ifBlank { "high" }
        val family = state.modelFamilies.firstOrNull { fam ->
            fam.id == cleanId || fam.variants.values.contains(cleanId) || fam.defaultModelId == cleanId
        }

        val resolvedLevel: String
        val resolvedModel: String
        if (family != null && family.variants.isNotEmpty()) {
            if (family.variants.containsKey(currentLevel)) {
                resolvedLevel = currentLevel
                resolvedModel = family.variants.getValue(currentLevel)
            } else {
                val matchedEntry = family.variants.entries.firstOrNull { it.value == cleanId }
                    ?: family.variants.entries.firstOrNull { it.key == "high" }
                    ?: family.variants.entries.first()
                resolvedLevel = matchedEntry.key
                resolvedModel = matchedEntry.value
            }
        } else {
            resolvedLevel = currentLevel
            resolvedModel = family?.defaultModelId?.takeIf { it.isNotBlank() } ?: cleanId
        }

        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    selectedModel = resolvedModel,
                    selectedThinkingLevel = resolvedLevel
                )
            )
        }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    selectedModel = resolvedModel,
                    selectedThinkingLevel = resolvedLevel
                )
            }
            refreshUsage(force = false, modelOverride = resolvedModel)
        }
    }

    fun selectThinkingLevel(level: String) {
        val cleanLevel = level.trim().lowercase()
        if (cleanLevel.isBlank()) return

        val state = _uiState.value
        val currentModel = state.settings.selectedModel
        val family = state.modelFamilies.firstOrNull { fam ->
            fam.id == currentModel || fam.variants.values.contains(currentModel) || fam.defaultModelId == currentModel
        }
        val nextModel = family?.variants?.get(cleanLevel) ?: currentModel

        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    selectedModel = nextModel,
                    selectedThinkingLevel = cleanLevel
                )
            )
        }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    selectedModel = nextModel,
                    selectedThinkingLevel = cleanLevel
                )
            }
        }
    }

    fun refreshUsage(force: Boolean = false, modelOverride: String? = null) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            _uiState.update { it.copy(usageLoading = true) }
            val activeModel = modelOverride ?: settings.selectedModel.takeIf { it.isNotBlank() }
            val res = bridgeClient.getUsage(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                refresh = force,
                model = activeModel
            )
            res.fold(
                onSuccess = { usage ->
                    _uiState.update { it.copy(usage = usage, usageLoading = false) }
                },
                onFailure = {
                    _uiState.update { it.copy(usageLoading = false) }
                }
            )
        }
    }

    // --- Chat & Workspace-Scoped Session Actions ---

    fun updateComposerDraft(text: String) {
        _uiState.update { it.copy(composerDraft = text) }
    }

    fun insertIntoComposer(prefix: String) {
        _uiState.update { state ->
            val current = state.composerDraft
            val next = if (current.isBlank()) prefix else "$prefix$current"
            state.copy(composerDraft = next)
        }
    }

    fun selectWorkspace(path: String) {
        val cleanPath = path.trim()
        if (cleanPath.isBlank()) return
        val previous = _uiState.value.settings.selectedWorkspace

        _uiState.update { state ->
            state.copy(settings = state.settings.copy(selectedWorkspace = cleanPath))
        }
        viewModelScope.launch {
            repository.updateSettings { it.copy(selectedWorkspace = cleanPath) }
            if (cleanPath != previous) {
                loadWorkspaceSessionsAndAutoAttach(cleanPath)
            }
        }
    }

    private suspend fun loadWorkspaceSessionsAndAutoAttach(workspacePath: String) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            startNewSession()
            return
        }

        val res = bridgeClient.getSessions(
            host = settings.serverHost,
            port = settings.serverPort,
            token = settings.authToken,
            workspace = workspacePath
        )
        val wsSessions = res.getOrNull()?.sessions.orEmpty()
        _uiState.update { it.copy(sessions = wsSessions) }

        val latest = wsSessions.firstOrNull()
        if (latest != null) {
            if (_uiState.value.connectionState == ConnectionState.CONNECTED) {
                bridgeClient.sendAttach(latest.sessionId)
            } else {
                _uiState.update {
                    it.copy(
                        currentSessionId = latest.sessionId,
                        currentSessionStatus = latest.status
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    currentSessionId = null,
                    currentSessionStatus = "idle",
                    messages = emptyList()
                )
            }
        }
    }

    fun startNewSession() {
        _uiState.update {
            it.copy(
                currentSessionId = null,
                currentSessionStatus = "idle",
                messages = emptyList()
            )
        }
    }

    fun attachToSession(sessionId: String) {
        if (_uiState.value.connectionState != ConnectionState.CONNECTED) {
            _uiState.update { it.copy(currentSessionId = sessionId) }
            connectAndSync()
        } else {
            bridgeClient.sendAttach(sessionId)
        }
    }

    fun sendCurrentPrompt(overrideText: String? = null): Boolean {
        val text = (overrideText ?: _uiState.value.composerDraft).trim()
        if (text.isBlank()) return false
        if (_uiState.value.connectionState != ConnectionState.CONNECTED) {
            return false
        }

        val settings = _uiState.value.settings
        val sent = bridgeClient.sendPrompt(
            prompt = text,
            workspace = settings.selectedWorkspace.takeIf { it.isNotBlank() },
            sessionId = _uiState.value.currentSessionId,
            model = settings.selectedModel.takeIf { it.isNotBlank() },
            thinkingLevel = settings.selectedThinkingLevel.takeIf { it.isNotBlank() }
        )
        if (sent) {
            _uiState.update { it.copy(composerDraft = "") }
        }
        return sent
    }

    fun cancelCurrentTask() {
        bridgeClient.sendCancel(_uiState.value.currentSessionId)
    }

    // --- MCP Management ---

    fun refreshMcpServers() {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            _uiState.update { it.copy(mcpLoading = true, mcpError = null) }
            val res = bridgeClient.getMcpServers(settings.serverHost, settings.serverPort, settings.authToken)
            res.fold(
                onSuccess = { list ->
                    _uiState.update { it.copy(mcpResponse = list, mcpLoading = false, mcpError = null) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            mcpLoading = false,
                            mcpError = err.localizedMessage ?: "تعذّر تحميل خوادم MCP"
                        )
                    }
                }
            )
        }
    }

    fun addGithubMcp(token: String, onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً في الإعدادات")
            return
        }
        viewModelScope.launch {
            val res = bridgeClient.upsertMcpServer(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                body = McpUpsertRequest(
                    name = "github",
                    template = "github",
                    githubToken = token.trim()
                )
            )
            res.fold(
                onSuccess = {
                    refreshMcpServers()
                    onResult(true, "تمت إضافة GitHub MCP مع حفظ نسخة احتياطية (.bak)")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشلت إضافة GitHub MCP")
                }
            )
        }
    }

    fun addCustomMcp(
        name: String,
        command: String?,
        args: List<String>?,
        url: String?,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً في الإعدادات")
            return
        }
        viewModelScope.launch {
            val res = bridgeClient.upsertMcpServer(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                body = McpUpsertRequest(
                    name = name.trim(),
                    command = command?.trim()?.takeIf { it.isNotBlank() },
                    args = args?.takeIf { it.isNotEmpty() },
                    url = url?.trim()?.takeIf { it.isNotBlank() }
                )
            )
            res.fold(
                onSuccess = {
                    refreshMcpServers()
                    onResult(true, "تم حفظ خادم MCP مع نسخة احتياطية (.bak)")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حفظ خادم MCP")
                }
            )
        }
    }

    fun deleteMcpServer(name: String, onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            val res = bridgeClient.deleteMcpServer(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                name = name
            )
            res.fold(
                onSuccess = {
                    refreshMcpServers()
                    onResult(true, "تم حذف $name (وحفظ نسخة .bak)")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حذف $name")
                }
            )
        }
    }

    // --- Prompts CRUD & Settings ---

    fun savePrompt(prompt: PromptTemplate) {
        val current = _uiState.value.prompts
        val exists = current.any { it.id == prompt.id }
        val updated = if (exists) {
            current.map { if (it.id == prompt.id) prompt else it }
        } else {
            listOf(prompt) + current
        }
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun deletePrompt(promptId: String) {
        val updated = _uiState.value.prompts.filterNot { it.id == promptId }
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(keepScreenOn = enabled) } }
    }

    fun exportBackup(onResult: (String) -> Unit) {
        viewModelScope.launch { onResult(repository.exportBackupJson()) }
    }

    fun importBackup(rawJson: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repository.importBackupJson(rawJson).isSuccess) }
    }

    override fun onCleared() {
        super.onCleared()
        bridgeClient.disconnectWebSocket()
    }
}
