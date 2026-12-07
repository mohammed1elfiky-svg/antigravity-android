package com.antigravity.launcher.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.antigravity.launcher.data.AgyModelDto
import com.antigravity.launcher.data.AgyModelFamilyDto
import com.antigravity.launcher.data.AppRepository
import com.antigravity.launcher.data.AppSettings
import com.antigravity.launcher.data.AttachmentHelper
import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.GitHubRepoDto
import com.antigravity.launcher.data.HealthResponse
import com.antigravity.launcher.data.LiveActivityItem
import com.antigravity.launcher.data.McpListResponse
import com.antigravity.launcher.data.McpPatchRequest
import com.antigravity.launcher.data.McpUpsertRequest
import com.antigravity.launcher.data.PendingAttachment
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.data.SkillPatchRequest
import com.antigravity.launcher.data.SkillUpsertRequest
import com.antigravity.launcher.data.SkillsListResponse
import com.antigravity.launcher.data.UploadFileRequest
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.data.UsageResponse
import com.antigravity.launcher.data.WorkspaceDto
import java.util.UUID
import com.antigravity.launcher.network.BridgeClient
import com.antigravity.launcher.network.BridgeFormatting
import com.antigravity.launcher.network.BridgeWsEvent
import com.antigravity.launcher.notifications.TaskNotifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class MainUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val prompts: List<PromptTemplate> = DefaultData.defaultPrompts,
    // Live Bridge state
    val connectionState: ConnectionState = ConnectionState.UNCONFIGURED,
    val connectionMessage: String? = null,
    val health: HealthResponse? = null,
    val workspaces: List<WorkspaceDto> = emptyList(),
    val sessions: List<SessionSummaryDto> = emptyList(),
    val currentSessionId: String? = null,
    val currentSessionStatus: String = "idle",
    val currentSessionInputTokens: Int = 0,
    val currentSessionTurnCount: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val liveActivities: List<LiveActivityItem> = emptyList(),
    val pendingAttachments: List<PendingAttachment> = emptyList(),
    val isUploadingAttachments: Boolean = false,
    val isCompactingSession: Boolean = false,
    val handoffPending: Boolean = false,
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
    val mcpError: String? = null,
    // Skills state
    val skillsResponse: SkillsListResponse? = null,
    val skillsLoading: Boolean = false,
    val skillsError: String? = null,
    // GitHub projects state
    val githubAuthenticated: Boolean = false,
    val githubUsername: String? = null,
    val githubRepos: List<GitHubRepoDto> = emptyList(),
    val githubReposLoading: Boolean = false,
    val githubReposError: String? = null,
    val githubBusyAction: Boolean = false,
    // One-shot banner/toast from external intents (deep links / share)
    val pendingNotice: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application.applicationContext)
    private val bridgeClient = BridgeClient()
    private val taskNotifier = TaskNotifier(application.applicationContext)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var hasAutoConnectedOnce = false
    private var isAppInForeground = true
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var awaitingNewSessionFromPrompt = false

    init {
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

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            val state = _uiState.value
            if (state.settings.isServerConfigured &&
                state.connectionState != ConnectionState.CONNECTED &&
                state.connectionState != ConnectionState.CONNECTING
            ) {
                reconnectAttempt = 0
                connectAndSync(silent = true)
            }
        }
    }

    fun consumePendingNotice() {
        _uiState.update { it.copy(pendingNotice = null) }
    }

    fun handleIncomingSharedText(sharedText: String) {
        val trimmed = sharedText.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { state ->
            val nextDraft = if (state.composerDraft.isBlank()) trimmed else "${state.composerDraft}\n$trimmed"
            state.copy(
                composerDraft = nextDraft,
                pendingNotice = "تم استلام النص المشترك في مربع المحادثة"
            )
        }
    }

    fun applyPairingPayload(rawPayload: String, onResult: ((Boolean, String) -> Unit)? = null) {
        val parsed = UrlUtils.parsePairingPayload(rawPayload)
        if (parsed == null) {
            val msg = "تعذّر قراءة بيانات الربط — تأكد من مسح رمز QR أو لصق رابط antigravity://connect الصحيح"
            if (onResult != null) onResult(false, msg) else _uiState.update { it.copy(pendingNotice = msg) }
            return
        }
        saveServerConfigAndConnect(
            rawHost = parsed.host,
            rawPort = parsed.port.toString(),
            rawToken = parsed.token
        ) { ok, msg ->
            if (onResult != null) {
                onResult(ok, msg)
            } else {
                _uiState.update { it.copy(pendingNotice = msg) }
            }
        }
    }

    // --- Bridge Connection, Auto-Reconnect & Sync ---

    private fun cancelScheduledReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun scheduleAutoReconnect() {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        if (reconnectJob?.isActive == true) return

        val backoffSeconds = when (reconnectAttempt) {
            0 -> 2L
            1 -> 4L
            2 -> 8L
            3 -> 16L
            else -> 30L
        }
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(5)

        reconnectJob = viewModelScope.launch {
            delay(backoffSeconds * 1000L)
            val current = _uiState.value
            if (current.settings.isServerConfigured &&
                current.connectionState != ConnectionState.CONNECTED &&
                current.connectionState != ConnectionState.CONNECTING
            ) {
                connectAndSync(silent = true)
            }
        }
    }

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

        cancelScheduledReconnect()
        reconnectAttempt = 0
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(serverHost = cleanHost, serverPort = parsedPort, authToken = cleanToken)
            }
            connectAndSync(onResult = onResult)
        }
    }

    fun connectAndSync(
        silent: Boolean = false,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        cancelScheduledReconnect()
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
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                connectionMessage = if (silent) "جارٍ إعادة الاتصال تلقائياً..." else "جارٍ الاتصال بالسيرفر..."
            )
        }

        viewModelScope.launch {
            val healthResult = bridgeClient.getHealth(settings.serverHost, settings.serverPort, settings.authToken)
            if (healthResult.isFailure) {
                val err = healthResult.exceptionOrNull()?.localizedMessage ?: "تعذّر الوصول للسيرفر"
                val isAuthErr = err.contains("401")
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        connectionMessage = err,
                        health = null
                    )
                }
                if (!isAuthErr) {
                    scheduleAutoReconnect()
                }
                onResult?.invoke(false, err)
                return@launch
            }

            val health = healthResult.getOrThrow()
            _uiState.update { it.copy(health = health) }

            val wsRes = bridgeClient.getWorkspaces(settings.serverHost, settings.serverPort, settings.authToken)
            val workspaces = wsRes.getOrNull()?.workspaces.orEmpty()
            val selectedWs = settings.selectedWorkspace.takeIf { sel ->
                sel.isNotBlank() && workspaces.any { it.path == sel }
            } ?: workspaces.firstOrNull { it.exists }?.path ?: workspaces.firstOrNull()?.path.orEmpty()

            if (selectedWs != settings.selectedWorkspace && selectedWs.isNotBlank()) {
                repository.updateSettings { it.copy(selectedWorkspace = selectedWs) }
            }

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
                    messages = if (targetSessionId == null) emptyList() else state.messages,
                    liveActivities = if (targetSessionId == null) emptyList() else state.liveActivities
                )
            }

            refreshModels()
            refreshUsage()
            refreshMcpServers()
            refreshSkills()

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

    private fun matchesActiveSession(eventSessionId: String?): Boolean {
        val currentSid = _uiState.value.currentSessionId
        if (eventSessionId.isNullOrBlank()) return currentSid != null
        return currentSid != null && currentSid == eventSessionId
    }

    private fun handleWsEvent(event: BridgeWsEvent) {
        viewModelScope.launch {
            when (event) {
                is BridgeWsEvent.Opened -> {
                    cancelScheduledReconnect()
                    reconnectAttempt = 0
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.CONNECTED,
                            connectionMessage = "متصل عبر Tailscale"
                        )
                    }
                }

                is BridgeWsEvent.Closed -> {
                    val isAuthErr = event.code == 4401
                    _uiState.update {
                        it.copy(
                            connectionState = if (isAuthErr) ConnectionState.ERROR else ConnectionState.DISCONNECTED,
                            connectionMessage = if (isAuthErr) {
                                "تم رفض الاتصال: AUTH_TOKEN غير صحيح"
                            } else {
                                "انقطع الاتصال — جارٍ إعادة المحاولة تلقائياً..."
                            }
                        )
                    }
                    if (!isAuthErr && event.code != 1000) {
                        scheduleAutoReconnect()
                    }
                }

                is BridgeWsEvent.Failure -> {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            connectionMessage = event.message
                        )
                    }
                    if (!event.isAuthError) {
                        scheduleAutoReconnect()
                    }
                }

                is BridgeWsEvent.Message -> handleBridgeJsonMessage(event.payload)
            }
        }
    }

    private fun handleBridgeJsonMessage(obj: JsonObject) {
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return
        val eventSid = obj["session_id"]?.jsonPrimitive?.contentOrNull
        val activeWorkspace = _uiState.value.settings.selectedWorkspace.takeIf { it.isNotBlank() }

        when (type) {
            "connected" -> {
                val sessionsArray = obj["sessions"] as? JsonArray
                val parsedSessions = filterSessionsForActiveWorkspace(WsEventParser.parseSessionsArray(sessionsArray))
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        sessions = parsedSessions
                    )
                }
            }

            "sessions" -> {
                val sessionsArray = obj["sessions"] as? JsonArray
                val parsedSessions = filterSessionsForActiveWorkspace(WsEventParser.parseSessionsArray(sessionsArray))
                _uiState.update { it.copy(sessions = parsedSessions) }
            }

            "detached" -> {
                // Server confirmed clean detach from previous session
            }

            "session_created" -> {
                val sid = eventSid ?: return
                awaitingNewSessionFromPrompt = false
                _uiState.update {
                    it.copy(
                        currentSessionId = sid,
                        liveActivities = emptyList()
                    )
                }
                bridgeClient.sendListSessions(workspace = activeWorkspace)
            }

            "session_state" -> {
                val sid = eventSid
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "idle"
                val ws = obj["workspace"]?.jsonPrimitive?.contentOrNull
                val lastInTokens = obj["last_input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                val turns = obj["turn_count"]?.jsonPrimitive?.intOrNull ?: 0
                val historyArr = obj["history"] as? JsonArray
                val rebuilt = WsEventParser.rebuildHistory(historyArr)
                _uiState.update {
                    it.copy(
                        currentSessionId = sid,
                        currentSessionStatus = status,
                        currentSessionInputTokens = lastInTokens,
                        currentSessionTurnCount = turns,
                        messages = rebuilt.messages,
                        liveActivities = rebuilt.activities
                    )
                }
                if (!ws.isNullOrBlank() && ws != _uiState.value.settings.selectedWorkspace) {
                    viewModelScope.launch {
                        repository.updateSettings { it.copy(selectedWorkspace = ws) }
                    }
                }
            }

            "user_message" -> {
                if (!matchesActiveSession(eventSid) && !awaitingNewSessionFromPrompt) return
                val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (text.isNotBlank()) {
                    _uiState.update { state ->
                        val lastIsSame = state.messages.lastOrNull()?.let {
                            it.role == ChatRole.USER && it.text == text
                        } == true
                        state.copy(
                            liveActivities = emptyList(),
                            messages = if (lastIsSame) state.messages else state.messages + ChatMessage(
                                role = ChatRole.USER,
                                text = text
                            )
                        )
                    }
                }
            }

            "status" -> {
                if (!matchesActiveSession(eventSid)) return
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "idle"
                _uiState.update { it.copy(currentSessionStatus = status) }
            }

            "activity" -> {
                if (!matchesActiveSession(eventSid)) return
                val item = WsEventParser.parseActivity(obj) ?: return
                _uiState.update { state ->
                    state.copy(
                        liveActivities = WsEventParser.appendActivity(state.liveActivities, item),
                        currentSessionStatus = "running"
                    )
                }
            }

            "chunk" -> {
                if (!matchesActiveSession(eventSid)) return
                val rawText = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val stream = obj["stream"]?.jsonPrimitive?.contentOrNull ?: "stdout"
                _uiState.update { state ->
                    state.copy(
                        messages = WsEventParser.appendChunk(state.messages, rawText, stream),
                        currentSessionStatus = "running"
                    )
                }
            }

            "done" -> {
                if (!matchesActiveSession(eventSid)) {
                    bridgeClient.sendListSessions(workspace = activeWorkspace)
                    return
                }
                val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "completed"
                val exitCode = obj["exit_code"]?.jsonPrimitive?.intOrNull ?: 0
                val lastInTokens = obj["last_input_tokens"]?.jsonPrimitive?.intOrNull
                val turns = obj["turn_count"]?.jsonPrimitive?.intOrNull
                val activeTitle = _uiState.value.sessions.firstOrNull { it.sessionId == eventSid }?.title.orEmpty()
                val wasHandoff = _uiState.value.handoffPending
                val lastAgentReply = _uiState.value.messages
                    .lastOrNull { it.role == ChatRole.AGENT && it.stream == "stdout" }
                    ?.text
                    ?.trim()
                    .orEmpty()

                _uiState.update { state ->
                    val completedActivities = state.liveActivities.map { it.copy(state = "completed") }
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
                        currentSessionInputTokens = lastInTokens ?: state.currentSessionInputTokens,
                        currentSessionTurnCount = turns ?: state.currentSessionTurnCount,
                        handoffPending = false,
                        liveActivities = completedActivities,
                        messages = state.messages + extra
                    )
                }
                if (wasHandoff && exitCode == 0 && lastAgentReply.isNotBlank()) {
                    startNewSession()
                    val handoffDraft = "أكمل العمل بناءً على هذا الملخص المختصر للمحادثة السابقة:\n\n$lastAgentReply\n\nالخطوة التالية: "
                    _uiState.update {
                        it.copy(
                            composerDraft = handoffDraft,
                            pendingNotice = "تم التلخيص وفتح محادثة جديدة خفيفة التوكنز — عدّل الخطوة التالية وأرسل!"
                        )
                    }
                }
                if (!isAppInForeground && _uiState.value.settings.notificationsEnabled) {
                    taskNotifier.notifyTaskFinished(
                        sessionTitle = activeTitle,
                        isError = exitCode != 0,
                        detail = if (exitCode == 0) "النتيجة جاهزة للمراجعة" else "رمز الخروج: $exitCode"
                    )
                }
                bridgeClient.sendListSessions(workspace = activeWorkspace)
                refreshUsage(force = true)
            }

            "cancelled" -> {
                if (!matchesActiveSession(eventSid)) {
                    bridgeClient.sendListSessions(workspace = activeWorkspace)
                    return
                }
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
                awaitingNewSessionFromPrompt = false
                val affectsCurrentSession = eventSid == null && _uiState.value.currentSessionStatus != "running" ||
                    (eventSid != null && matchesActiveSession(eventSid))
                _uiState.update { state ->
                    state.copy(
                        currentSessionStatus = if (affectsCurrentSession) "error" else state.currentSessionStatus,
                        messages = state.messages + ChatMessage(
                            role = ChatRole.SYSTEM,
                            text = message,
                            isError = true
                        )
                    )
                }
                if (affectsCurrentSession && !isAppInForeground && _uiState.value.settings.notificationsEnabled) {
                    taskNotifier.notifyTaskFinished(
                        sessionTitle = "Antigravity",
                        isError = true,
                        detail = message
                    )
                }
            }
        }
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
                refreshSkills()
            }
        }
    }

    fun createWorkspace(
        name: String,
        initGit: Boolean,
        createGithubRepo: Boolean = false,
        githubPrivate: Boolean = true,
        githubDescription: String = "",
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        val trimmed = name.trim()
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً")
            return
        }
        if (trimmed.isBlank()) {
            onResult(false, "أدخل اسم المشروع")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(githubBusyAction = true) }
            val res = bridgeClient.createWorkspace(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                name = trimmed,
                initGit = initGit,
                createGithubRepo = createGithubRepo,
                githubPrivate = githubPrivate,
                githubDescription = githubDescription
            )
            _uiState.update { it.copy(githubBusyAction = false) }
            res.fold(
                onSuccess = { created ->
                    _uiState.update { state ->
                        state.copy(
                            workspaces = created.workspaces.ifEmpty { state.workspaces + created.workspace },
                            settings = state.settings.copy(selectedWorkspace = created.workspace.path)
                        )
                    }
                    repository.updateSettings { it.copy(selectedWorkspace = created.workspace.path) }
                    startNewSession()
                    refreshSkills()
                    val msg = if (!created.githubUrl.isNullOrBlank()) {
                        "تم إنشاء المشروع '${created.workspace.name}' ورفعه إلى GitHub بنجاح"
                    } else {
                        "تم إنشاء المشروع '${created.workspace.name}' وفتحه بنجاح"
                    }
                    onResult(true, msg)
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل إنشاء المشروع")
                }
            )
        }
    }

    fun loadGithubRepos(query: String = "") {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            _uiState.update { it.copy(githubReposError = "اضبط اتصال السيرفر أولاً", githubReposLoading = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(githubReposLoading = true, githubReposError = null) }
            val res = bridgeClient.getGithubRepos(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                query = query
            )
            res.fold(
                onSuccess = { payload ->
                    _uiState.update { state ->
                        state.copy(
                            githubAuthenticated = payload.authenticated,
                            githubUsername = payload.username,
                            githubRepos = payload.repos,
                            githubReposLoading = false,
                            githubReposError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            githubReposLoading = false,
                            githubReposError = err.localizedMessage ?: "تعذّر جلب مستودعات GitHub"
                        )
                    }
                }
            )
        }
    }

    fun importGithubWorkspace(
        repoUrl: String,
        folderName: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        val trimmedUrl = repoUrl.trim()
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً")
            return
        }
        if (trimmedUrl.isBlank()) {
            onResult(false, "أدخل رابط مستودع GitHub أو اختر مستودعاً")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(githubBusyAction = true) }
            val res = bridgeClient.importGithubWorkspace(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                repoUrl = trimmedUrl,
                folderName = folderName
            )
            _uiState.update { it.copy(githubBusyAction = false) }
            res.fold(
                onSuccess = { imported ->
                    _uiState.update { state ->
                        state.copy(
                            workspaces = imported.workspaces.ifEmpty { state.workspaces + imported.workspace },
                            settings = state.settings.copy(selectedWorkspace = imported.workspace.path)
                        )
                    }
                    repository.updateSettings { it.copy(selectedWorkspace = imported.workspace.path) }
                    startNewSession()
                    refreshSkills()
                    onResult(true, "تم استيراد '${imported.workspace.name}' من GitHub وفتحه بنجاح")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل استيراد المشروع من GitHub")
                }
            )
        }
    }

    fun publishWorkspaceToGithub(
        workspacePath: String,
        repoName: String?,
        private: Boolean,
        description: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(githubBusyAction = true) }
            val res = bridgeClient.publishWorkspaceToGithub(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                workspace = workspacePath,
                repoName = repoName,
                private = private,
                description = description
            )
            _uiState.update { it.copy(githubBusyAction = false) }
            res.fold(
                onSuccess = { published ->
                    _uiState.update { state ->
                        state.copy(
                            workspaces = published.workspaces.ifEmpty { state.workspaces }
                        )
                    }
                    val urlSuffix = published.githubUrl?.let { " ($it)" } ?: ""
                    onResult(true, "تم رفع المشروع '${published.workspace.name}' إلى GitHub بنجاح$urlSuffix")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل رفع المشروع إلى GitHub")
                }
            )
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
            startNewSession()
        }
    }

    fun startNewSession() {
        awaitingNewSessionFromPrompt = false
        if (_uiState.value.connectionState == ConnectionState.CONNECTED) {
            bridgeClient.sendDetach()
        }
        _uiState.update {
            it.copy(
                currentSessionId = null,
                currentSessionStatus = "idle",
                currentSessionInputTokens = 0,
                currentSessionTurnCount = 0,
                handoffPending = false,
                messages = emptyList(),
                liveActivities = emptyList()
            )
        }
    }

    // --- Attachments (Images compressed automatically + Files) ---

    fun addAttachmentFromUri(uri: Uri, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val res = AttachmentHelper.loadFromUri(getApplication(), uri)
            res.fold(
                onSuccess = { att ->
                    _uiState.update { state ->
                        val next = (state.pendingAttachments + att).takeLast(5)
                        state.copy(
                            pendingAttachments = next,
                            pendingNotice = if (onResult == null) "تم إرفاق ${att.filename} (${AttachmentHelper.formatSize(att.sizeBytes)})" else state.pendingNotice
                        )
                    }
                    onResult?.invoke(
                        true,
                        if (att.isImage) {
                            "تم إرفاق الصورة مضغوطة (${AttachmentHelper.formatSize(att.sizeBytes)}) لتوفير التوكنز"
                        } else {
                            "تم إرفاق ${att.filename} (${AttachmentHelper.formatSize(att.sizeBytes)})"
                        }
                    )
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "تعذّر قراءة الملف المرفق"
                    if (onResult != null) onResult(false, msg) else _uiState.update { it.copy(pendingNotice = msg) }
                }
            )
        }
    }

    fun removeAttachment(id: String) {
        _uiState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.id == id })
        }
    }

    // --- Token-Saver: Compact & Smart Handoff ---

    fun compactSession(sessionId: String? = _uiState.value.currentSessionId, onResult: (Boolean, String) -> Unit) {
        val sid = sessionId?.takeIf { it.isNotBlank() }
        val settings = _uiState.value.settings
        if (sid == null || !settings.isServerConfigured) {
            onResult(false, "لا توجد جلسة نشطة لضغطها")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCompactingSession = true) }
            val res = bridgeClient.compactSession(settings.serverHost, settings.serverPort, settings.authToken, sid)
            res.fold(
                onSuccess = { compact ->
                    _uiState.update { state ->
                        state.copy(
                            isCompactingSession = false,
                            currentSessionInputTokens = if (state.currentSessionId == sid) compact.lastInputTokens else state.currentSessionInputTokens,
                            sessions = state.sessions.map { s ->
                                if (s.sessionId == sid) s.copy(lastInputTokens = compact.lastInputTokens) else s
                            }
                        )
                    }
                    onResult(true, "تم ضغط سياق المحادثة بنجاح لتوفير التوكنز")
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isCompactingSession = false) }
                    onResult(false, err.localizedMessage ?: "تعذّر ضغط المحادثة — جرّب إرسال /compact")
                }
            )
        }
    }

    fun startSmartHandoff(onResult: (Boolean, String) -> Unit) {
        if (_uiState.value.connectionState != ConnectionState.CONNECTED) {
            onResult(false, "تحقق من اتصالك بالسيرفر أولاً")
            return
        }
        if (_uiState.value.currentSessionStatus == "running") {
            onResult(false, "انتظر انتهاء المهمة الحالية أولاً")
            return
        }
        _uiState.update { it.copy(handoffPending = true) }
        val summaryPrompt = "لخّص حالة العمل الحالية في هذه المحادثة في نقاط قصيرة جداً (أقل من 10 أسطر): 1) ما تم إنجازه 2) أهم الملفات المعدّلة 3) الخطوة التالية مباشرة. بدون أي شرح إضافي."
        val ok = sendCurrentPrompt(overrideText = summaryPrompt)
        if (ok) {
            onResult(true, "جارٍ توليد ملخص مضغوط وفتح محادثة جديدة...")
        } else {
            _uiState.update { it.copy(handoffPending = false) }
            onResult(false, "تعذّر بدء التلخيص")
        }
    }

    fun attachToSession(sessionId: String) {
        awaitingNewSessionFromPrompt = false
        if (_uiState.value.connectionState != ConnectionState.CONNECTED) {
            _uiState.update { it.copy(currentSessionId = sessionId) }
            connectAndSync()
        } else {
            bridgeClient.sendAttach(sessionId)
        }
    }

    fun renameSession(sessionId: String, newTitle: String, onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        val trimmed = newTitle.trim()
        if (!settings.isServerConfigured || trimmed.isBlank()) {
            onResult(false, "يرجى إدخال عنوان صالح للجلسة")
            return
        }
        viewModelScope.launch {
            val res = bridgeClient.renameSession(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                sessionId = sessionId,
                title = trimmed
            )
            res.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            sessions = state.sessions.map { s ->
                                if (s.sessionId == sessionId) s.copy(title = trimmed) else s
                            }
                        )
                    }
                    onResult(true, "تمت إعادة تسمية المحادثة")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشلت إعادة التسمية")
                }
            )
        }
    }

    fun deleteSession(sessionId: String, onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            val res = bridgeClient.deleteSession(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                sessionId = sessionId
            )
            res.fold(
                onSuccess = {
                    val wasCurrent = _uiState.value.currentSessionId == sessionId
                    if (wasCurrent) {
                        startNewSession()
                    }
                    _uiState.update { state ->
                        state.copy(sessions = state.sessions.filterNot { it.sessionId == sessionId })
                    }
                    onResult(true, "تم حذف المحادثة بنجاح")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حذف المحادثة")
                }
            )
        }
    }

    fun sendCurrentPrompt(overrideText: String? = null, onError: ((String) -> Unit)? = null): Boolean {
        val rawText = (overrideText ?: _uiState.value.composerDraft).trim()
        val attachments = if (overrideText == null) _uiState.value.pendingAttachments else emptyList()
        if (rawText.isBlank() && attachments.isEmpty()) return false
        if (_uiState.value.connectionState != ConnectionState.CONNECTED) {
            return false
        }

        val settings = _uiState.value.settings

        if (attachments.isNotEmpty()) {
            viewModelScope.launch {
                _uiState.update { it.copy(isUploadingAttachments = true) }
                val uploadedPaths = mutableListOf<String>()
                for (att in attachments) {
                    val up = bridgeClient.uploadAttachment(
                        host = settings.serverHost,
                        port = settings.serverPort,
                        token = settings.authToken,
                        body = UploadFileRequest(
                            filename = att.filename,
                            mimeType = att.mimeType,
                            contentBase64 = att.contentBase64,
                            workspace = settings.selectedWorkspace.takeIf { it.isNotBlank() }
                        )
                    )
                    if (up.isFailure) {
                        _uiState.update { it.copy(isUploadingAttachments = false) }
                        onError?.invoke(up.exceptionOrNull()?.localizedMessage ?: "فشل رفع الملف ${att.filename}")
                        return@launch
                    }
                    uploadedPaths.add(up.getOrThrow().path)
                }
                _uiState.update { it.copy(isUploadingAttachments = false, pendingAttachments = emptyList()) }
                val prefix = uploadedPaths.joinToString("\n") { "[ملف مرفق على السيرفر: $it]" }
                val combined = if (rawText.isBlank()) {
                    "$prefix\nافحص الملف المرفق وأخبرني بملاحظاتك."
                } else {
                    "$prefix\n\n$rawText"
                }
                dispatchPromptToSocket(combined)
            }
            _uiState.update { it.copy(composerDraft = "") }
            return true
        }

        val sent = dispatchPromptToSocket(rawText)
        if (sent && overrideText == null) {
            _uiState.update { it.copy(composerDraft = "") }
        }
        return sent
    }

    private fun dispatchPromptToSocket(text: String): Boolean {
        val settings = _uiState.value.settings
        val currentSid = _uiState.value.currentSessionId
        if (currentSid == null) {
            awaitingNewSessionFromPrompt = true
        }
        val finalPrompt = if (settings.ecoMode && !text.startsWith("/")) {
            "$text\n(أجب باختصار شديد ومباشر لتوفير التوكنز بدون تكرار الكود كاملاً)"
        } else {
            text
        }
        val sent = bridgeClient.sendPrompt(
            prompt = finalPrompt,
            workspace = settings.selectedWorkspace.takeIf { it.isNotBlank() },
            sessionId = currentSid,
            model = settings.selectedModel.takeIf { it.isNotBlank() },
            thinkingLevel = settings.selectedThinkingLevel.takeIf { it.isNotBlank() }
        )
        if (sent) {
            _uiState.update { it.copy(liveActivities = emptyList()) }
        } else {
            awaitingNewSessionFromPrompt = false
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

    fun saveCustomMcp(
        name: String,
        command: String?,
        args: List<String>?,
        url: String?,
        isEdit: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً في الإعدادات")
            return
        }
        viewModelScope.launch {
            val res = if (isEdit) {
                bridgeClient.patchMcpServer(
                    host = settings.serverHost,
                    port = settings.serverPort,
                    token = settings.authToken,
                    name = name.trim(),
                    body = McpPatchRequest(
                        command = command?.trim()?.takeIf { it.isNotBlank() },
                        args = args,
                        url = url?.trim()?.takeIf { it.isNotBlank() }
                    )
                )
            } else {
                bridgeClient.upsertMcpServer(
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
            }
            res.fold(
                onSuccess = {
                    refreshMcpServers()
                    onResult(
                        true,
                        if (isEdit) "تم تحديث خادم MCP بنجاح (مع نسخة .bak)" else "تم حفظ خادم MCP مع نسخة احتياطية (.bak)"
                    )
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حفظ خادم MCP")
                }
            )
        }
    }

    fun toggleMcpServer(name: String, disabled: Boolean, onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            val res = bridgeClient.patchMcpServer(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                name = name,
                body = McpPatchRequest(disabled = disabled)
            )
            res.fold(
                onSuccess = {
                    refreshMcpServers()
                    onResult(true, if (disabled) "تم تعطيل $name" else "تم تفعيل $name")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "تعذّر تحديث حالة $name")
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

    // --- Skills Management ---

    fun refreshSkills() {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        viewModelScope.launch {
            _uiState.update { it.copy(skillsLoading = true, skillsError = null) }
            val res = bridgeClient.getSkills(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                workspace = settings.selectedWorkspace.takeIf { it.isNotBlank() }
            )
            res.fold(
                onSuccess = { data ->
                    _uiState.update { it.copy(skillsResponse = data, skillsLoading = false, skillsError = null) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            skillsLoading = false,
                            skillsError = err.localizedMessage ?: "تعذّر تحميل السكيلات"
                        )
                    }
                }
            )
        }
    }

    fun installSkillTemplate(
        templateKey: String,
        scope: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً في الإعدادات")
            return
        }
        viewModelScope.launch {
            val res = bridgeClient.upsertSkill(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                body = SkillUpsertRequest(
                    template = templateKey,
                    scope = scope,
                    workspace = if (scope == "workspace") settings.selectedWorkspace.takeIf { it.isNotBlank() } else null
                )
            )
            res.fold(
                onSuccess = {
                    refreshSkills()
                    onResult(true, "تم تثبيت السكيل '$templateKey' بنجاح")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل تثبيت السكيل")
                }
            )
        }
    }

    fun saveCustomSkill(
        name: String,
        description: String,
        content: String,
        scope: String,
        isEdit: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "اضبط اتصال السيرفر أولاً في الإعدادات")
            return
        }
        val ws = if (scope == "workspace") settings.selectedWorkspace.takeIf { it.isNotBlank() } else null
        viewModelScope.launch {
            val res = if (isEdit) {
                bridgeClient.patchSkill(
                    host = settings.serverHost,
                    port = settings.serverPort,
                    token = settings.authToken,
                    scope = scope,
                    name = name.trim(),
                    body = SkillPatchRequest(
                        description = description.trim(),
                        content = content.trim(),
                        workspace = ws
                    )
                )
            } else {
                bridgeClient.upsertSkill(
                    host = settings.serverHost,
                    port = settings.serverPort,
                    token = settings.authToken,
                    body = SkillUpsertRequest(
                        name = name.trim(),
                        description = description.trim(),
                        content = content.trim(),
                        scope = scope,
                        workspace = ws
                    )
                )
            }
            res.fold(
                onSuccess = {
                    refreshSkills()
                    onResult(true, if (isEdit) "تم تحديث السكيل بنجاح" else "تم إنشاء السكيل وحفظه على السيرفر")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حفظ السكيل")
                }
            )
        }
    }

    fun toggleSkill(
        scope: String,
        name: String,
        enabled: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        val ws = if (scope == "workspace") settings.selectedWorkspace.takeIf { it.isNotBlank() } else null
        viewModelScope.launch {
            val res = bridgeClient.patchSkill(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                scope = scope,
                name = name,
                body = SkillPatchRequest(enabled = enabled, workspace = ws)
            )
            res.fold(
                onSuccess = {
                    refreshSkills()
                    onResult(true, if (enabled) "تم تفعيل السكيل $name" else "تم تعطيل السكيل $name")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "تعذّر تحديث حالة السكيل")
                }
            )
        }
    }

    fun deleteSkill(
        scope: String,
        name: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) return
        val ws = if (scope == "workspace") settings.selectedWorkspace.takeIf { it.isNotBlank() } else null
        viewModelScope.launch {
            val res = bridgeClient.deleteSkill(
                host = settings.serverHost,
                port = settings.serverPort,
                token = settings.authToken,
                scope = scope,
                name = name,
                workspace = ws
            )
            res.fold(
                onSuccess = {
                    refreshSkills()
                    onResult(true, "تم حذف السكيل $name")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "فشل حذف السكيل")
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

    fun togglePromptFavorite(promptId: String) {
        val updated = _uiState.value.prompts.map { p ->
            if (p.id == promptId) p.copy(isFavorite = !p.isFavorite) else p
        }
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun incrementPromptUsage(promptId: String) {
        val updated = _uiState.value.prompts.map { p ->
            if (p.id == promptId) p.copy(usageCount = p.usageCount + 1) else p
        }
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun duplicatePrompt(prompt: PromptTemplate) {
        val copy = prompt.copy(
            id = UUID.randomUUID().toString(),
            title = "${prompt.title} (نسخة)",
            isFavorite = false,
            usageCount = 0
        )
        val updated = listOf(copy) + _uiState.value.prompts
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun restoreDefaultPrompts(onResult: (Int) -> Unit) {
        val current = _uiState.value.prompts
        val existingIds = current.map { it.id }.toSet()
        val missing = DefaultData.defaultPrompts.filter { it.id !in existingIds }
        if (missing.isEmpty()) {
            onResult(0)
            return
        }
        viewModelScope.launch {
            repository.savePrompts(current + missing)
            onResult(missing.size)
        }
    }

    fun deletePrompt(promptId: String) {
        val updated = _uiState.value.prompts.filterNot { it.id == promptId }
        viewModelScope.launch { repository.savePrompts(updated) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(keepScreenOn = enabled) } }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(notificationsEnabled = enabled) } }
    }

    fun setChatFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.3f)
        viewModelScope.launch { repository.updateSettings { it.copy(chatFontScale = clamped) } }
    }

    fun setShowSlashBar(visible: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showSlashBar = visible) } }
    }

    fun setShowLiveActivity(visible: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showLiveActivity = visible) } }
    }

    fun setEcoMode(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(ecoMode = enabled) } }
    }

    fun setContextWarnTokens(threshold: Int) {
        val safe = threshold.coerceIn(20_000, 300_000)
        viewModelScope.launch { repository.updateSettings { it.copy(contextWarnTokens = safe) } }
    }

    fun refreshHealth(onResult: (Boolean, String) -> Unit) {
        val settings = _uiState.value.settings
        if (!settings.isServerConfigured) {
            onResult(false, "بيانات السيرفر غير مكتملة")
            return
        }
        viewModelScope.launch {
            val res = bridgeClient.getHealth(settings.serverHost, settings.serverPort, settings.authToken, refresh = true)
            res.fold(
                onSuccess = { health ->
                    _uiState.update { it.copy(health = health) }
                    onResult(true, "السيرفر نشط (v${health.version}) • مهام نشطة: ${health.activeTasks}")
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "تعذّر الوصول للسيرفر")
                }
            )
        }
    }

    fun disconnectServer() {
        cancelScheduledReconnect()
        bridgeClient.disconnectWebSocket()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                connectionMessage = "تم قطع الاتصال يدوياً"
            )
        }
    }

    fun clearServerConfig(onDone: () -> Unit) {
        cancelScheduledReconnect()
        bridgeClient.disconnectWebSocket()
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    serverHost = "",
                    serverPort = 8765,
                    authToken = "",
                    selectedWorkspace = "",
                    selectedModel = ""
                )
            }
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.UNCONFIGURED,
                    connectionMessage = null,
                    health = null,
                    workspaces = emptyList(),
                    sessions = emptyList(),
                    currentSessionId = null,
                    currentSessionStatus = "idle",
                    messages = emptyList(),
                    liveActivities = emptyList(),
                    usage = null,
                    mcpResponse = null,
                    skillsResponse = null
                )
            }
            onDone()
        }
    }

    fun exportBackup(onResult: (String) -> Unit) {
        viewModelScope.launch { onResult(repository.exportBackupJson()) }
    }

    fun importBackup(rawJson: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repository.importBackupJson(rawJson).isSuccess) }
    }

    override fun onCleared() {
        super.onCleared()
        cancelScheduledReconnect()
        bridgeClient.disconnectWebSocket()
    }
}
