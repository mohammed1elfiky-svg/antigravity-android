package com.antigravity.launcher.network

import com.antigravity.launcher.data.CompactSessionResponse
import com.antigravity.launcher.data.CreateWorkspaceRequest
import com.antigravity.launcher.data.CreateWorkspaceResponse
import com.antigravity.launcher.data.GitHubReposResponse
import com.antigravity.launcher.data.HealthResponse
import com.antigravity.launcher.data.ImportGithubWorkspaceRequest
import com.antigravity.launcher.data.McpListResponse
import com.antigravity.launcher.data.McpPatchRequest
import com.antigravity.launcher.data.McpUpsertRequest
import com.antigravity.launcher.data.ModelsResponse
import com.antigravity.launcher.data.PublishGithubWorkspaceRequest
import com.antigravity.launcher.data.SessionRenameRequest
import com.antigravity.launcher.data.SessionsResponse
import com.antigravity.launcher.data.SkillPatchRequest
import com.antigravity.launcher.data.SkillUpsertRequest
import com.antigravity.launcher.data.SkillsListResponse
import com.antigravity.launcher.data.UploadFileRequest
import com.antigravity.launcher.data.UploadFileResponse
import com.antigravity.launcher.data.UsageResponse
import com.antigravity.launcher.data.WorkspacesResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

object BridgeFormatting {
    private val ANSI_REGEX = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]|\u001B\][^\u0007\u001B]*(\u0007|\u001B\\)""")

    fun stripAnsi(input: String): String = ANSI_REGEX.replace(input, "")

    fun normalizeHost(raw: String): String {
        return raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("ws://")
            .removePrefix("wss://")
            .substringBefore("/")
            .substringBefore(":")
            .trim()
    }

    fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    fun httpBaseUrl(host: String, port: Int): String = "http://${normalizeHost(host)}:$port"

    fun buildEndpointUrl(host: String, port: Int, vararg pathSegments: String): HttpUrl {
        val builder = HttpUrl.Builder()
            .scheme("http")
            .host(normalizeHost(host))
            .port(port)
        for (segment in pathSegments) {
            builder.addPathSegment(segment)
        }
        return builder.build()
    }

    fun wsChatUrl(
        host: String,
        port: Int,
        sessionId: String? = null,
        workspace: String? = null
    ): String {
        val base = "ws://${normalizeHost(host)}:$port/ws/chat"
        val params = mutableListOf<String>()
        if (!sessionId.isNullOrBlank()) {
            params.add("session_id=${encodeQueryParam(sessionId)}")
        }
        if (!workspace.isNullOrBlank()) {
            params.add("workspace=${encodeQueryParam(workspace)}")
        }
        return if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
    }
}

sealed interface BridgeWsEvent {
    data object Opened : BridgeWsEvent
    data class Message(val payload: JsonObject) : BridgeWsEvent
    data class Closed(val code: Int, val reason: String) : BridgeWsEvent
    data class Failure(val message: String, val isAuthError: Boolean = false) : BridgeWsEvent
}

class BridgeClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val longOpHttpClient: OkHttpClient = httpClient.newBuilder()
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeSocket: WebSocket? = null

    suspend fun getHealth(host: String, port: Int, token: String, refresh: Boolean = false): Result<HealthResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/health"
        return getJson(if (refresh) "$base?refresh=true" else base, token)
    }

    suspend fun getWorkspaces(host: String, port: Int, token: String): Result<WorkspacesResponse> =
        getJson("${BridgeFormatting.httpBaseUrl(host, port)}/api/workspaces", token)

    suspend fun createWorkspace(
        host: String,
        port: Int,
        token: String,
        name: String,
        initGit: Boolean = true,
        createGithubRepo: Boolean = false,
        githubPrivate: Boolean = true,
        githubDescription: String = ""
    ): Result<CreateWorkspaceResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                CreateWorkspaceRequest(
                    name = name,
                    initGit = initGit,
                    createGithubRepo = createGithubRepo,
                    githubPrivate = githubPrivate,
                    githubDescription = githubDescription
                )
            ).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "workspaces"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            val client = if (createGithubRepo) longOpHttpClient else httpClient
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                json.decodeFromString<CreateWorkspaceResponse>(text)
            }
        }
    }

    suspend fun getGithubRepos(
        host: String,
        port: Int,
        token: String,
        query: String = ""
    ): Result<GitHubReposResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/github/repos"
        val url = if (query.isNotBlank()) {
            "$base?query=${BridgeFormatting.encodeQueryParam(query.trim())}"
        } else {
            base
        }
        return getJson(url, token)
    }

    suspend fun importGithubWorkspace(
        host: String,
        port: Int,
        token: String,
        repoUrl: String,
        folderName: String? = null,
        branch: String? = null
    ): Result<CreateWorkspaceResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                ImportGithubWorkspaceRequest(
                    repoUrl = repoUrl.trim(),
                    folderName = folderName?.trim()?.ifBlank { null },
                    branch = branch?.trim()?.ifBlank { null }
                )
            ).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "workspaces", "import-github"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            longOpHttpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                json.decodeFromString<CreateWorkspaceResponse>(text)
            }
        }
    }

    suspend fun publishWorkspaceToGithub(
        host: String,
        port: Int,
        token: String,
        workspace: String,
        repoName: String? = null,
        private: Boolean = true,
        description: String = ""
    ): Result<CreateWorkspaceResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                PublishGithubWorkspaceRequest(
                    workspace = workspace.trim(),
                    repoName = repoName?.trim()?.ifBlank { null },
                    private = private,
                    description = description.trim()
                )
            ).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "workspaces", "publish-github"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            longOpHttpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                json.decodeFromString<CreateWorkspaceResponse>(text)
            }
        }
    }

    suspend fun getSessions(
        host: String,
        port: Int,
        token: String,
        workspace: String? = null
    ): Result<SessionsResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/sessions"
        val url = if (!workspace.isNullOrBlank()) {
            "$base?workspace=${BridgeFormatting.encodeQueryParam(workspace)}"
        } else {
            base
        }
        return getJson(url, token)
    }

    suspend fun renameSession(
        host: String,
        port: Int,
        token: String,
        sessionId: String,
        title: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(SessionRenameRequest(title = title)).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "sessions", sessionId))
                .header("Authorization", "Bearer $token")
                .patch(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun deleteSession(
        host: String,
        port: Int,
        token: String,
        sessionId: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "sessions", sessionId))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun compactSession(
        host: String,
        port: Int,
        token: String,
        sessionId: String
    ): Result<CompactSessionResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val emptyBody = "{}".toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "sessions", sessionId, "compact"))
                .header("Authorization", "Bearer $token")
                .post(emptyBody)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                json.decodeFromString<CompactSessionResponse>(text)
            }
        }
    }

    suspend fun uploadAttachment(
        host: String,
        port: Int,
        token: String,
        body: UploadFileRequest
    ): Result<UploadFileResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "uploads"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                json.decodeFromString<UploadFileResponse>(text)
            }
        }
    }

    suspend fun getModels(
        host: String,
        port: Int,
        token: String,
        refresh: Boolean = false
    ): Result<ModelsResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/models"
        val url = if (refresh) "$base?refresh=true" else base
        return getJson(url, token)
    }

    suspend fun getUsage(
        host: String,
        port: Int,
        token: String,
        refresh: Boolean = false,
        model: String? = null
    ): Result<UsageResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/usage"
        val params = mutableListOf<String>()
        if (refresh) params.add("refresh=true")
        if (!model.isNullOrBlank()) params.add("model=${BridgeFormatting.encodeQueryParam(model)}")
        val url = if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
        return getJson(url, token)
    }

    suspend fun getMcpServers(host: String, port: Int, token: String): Result<McpListResponse> =
        getJson("${BridgeFormatting.httpBaseUrl(host, port)}/api/mcp", token)

    suspend fun upsertMcpServer(
        host: String,
        port: Int,
        token: String,
        body: McpUpsertRequest
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "mcp"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun patchMcpServer(
        host: String,
        port: Int,
        token: String,
        name: String,
        body: McpPatchRequest
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "mcp", name))
                .header("Authorization", "Bearer $token")
                .patch(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun deleteMcpServer(
        host: String,
        port: Int,
        token: String,
        name: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "mcp", name))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun getSkills(
        host: String,
        port: Int,
        token: String,
        workspace: String? = null
    ): Result<SkillsListResponse> {
        val base = "${BridgeFormatting.httpBaseUrl(host, port)}/api/skills"
        val url = if (!workspace.isNullOrBlank()) {
            "$base?workspace=${BridgeFormatting.encodeQueryParam(workspace)}"
        } else {
            base
        }
        return getJson(url, token)
    }

    suspend fun upsertSkill(
        host: String,
        port: Int,
        token: String,
        body: SkillUpsertRequest
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "skills"))
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun patchSkill(
        host: String,
        port: Int,
        token: String,
        scope: String,
        name: String,
        body: SkillPatchRequest
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(BridgeFormatting.buildEndpointUrl(host, port, "api", "skills", scope, name))
                .header("Authorization", "Bearer $token")
                .patch(payload)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    suspend fun deleteSkill(
        host: String,
        port: Int,
        token: String,
        scope: String,
        name: String,
        workspace: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val urlBuilder = BridgeFormatting.buildEndpointUrl(host, port, "api", "skills", scope, name)
                .newBuilder()
            if (!workspace.isNullOrBlank()) {
                urlBuilder.addQueryParameter("workspace", workspace)
            }
            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("Authorization", "Bearer $token")
                .delete()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractErrorDetail(text, response.code))
                }
                text
            }
        }
    }

    private suspend inline fun <reified T> getJson(url: String, token: String): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IOException(extractErrorDetail(text, response.code))
                    }
                    json.decodeFromString<T>(text)
                }
            }
        }

    fun connectWebSocket(
        host: String,
        port: Int,
        token: String,
        sessionId: String? = null,
        workspace: String? = null,
        onEvent: (BridgeWsEvent) -> Unit
    ) {
        disconnectWebSocket()
        val request = Request.Builder()
            .url(BridgeFormatting.wsChatUrl(host, port, sessionId, workspace))
            .header("Authorization", "Bearer $token")
            .build()

        val socket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (webSocket !== activeSocket) return
                    onEvent(BridgeWsEvent.Opened)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (webSocket !== activeSocket) return
                    val obj = runCatching { json.decodeFromString<JsonObject>(text) }.getOrNull()
                    if (obj != null) {
                        onEvent(BridgeWsEvent.Message(obj))
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (webSocket !== activeSocket) return
                    activeSocket = null
                    onEvent(BridgeWsEvent.Closed(code, reason))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (webSocket !== activeSocket) return
                    activeSocket = null
                    val isAuth = response?.code == 401 || response?.code == 403
                    val detail = when (response?.code) {
                        401, 403 -> "فشلت المصادقة — تأكد من صحة Auth Token"
                        else -> t.localizedMessage ?: "تعذّر الاتصال بخادم الجسر"
                    }
                    onEvent(BridgeWsEvent.Failure(detail, isAuthError = isAuth))
                }
            }
        )
        activeSocket = socket
    }

    fun sendPrompt(
        prompt: String,
        workspace: String?,
        sessionId: String?,
        model: String? = null,
        thinkingLevel: String? = null
    ): Boolean {
        val payload = buildJsonObject {
            put("type", "prompt")
            put("prompt", prompt)
            if (!workspace.isNullOrBlank()) put("workspace", workspace)
            if (!sessionId.isNullOrBlank()) put("session_id", sessionId)
            if (!model.isNullOrBlank()) put("model", model)
            if (!thinkingLevel.isNullOrBlank()) put("thinking_level", thinkingLevel)
        }
        return activeSocket?.send(payload.toString()) == true
    }

    fun sendAttach(sessionId: String): Boolean {
        val payload = buildJsonObject {
            put("type", "attach")
            put("session_id", sessionId)
        }
        return activeSocket?.send(payload.toString()) == true
    }

    fun sendDetach(): Boolean {
        val payload = buildJsonObject {
            put("type", "detach")
        }
        return activeSocket?.send(payload.toString()) == true
    }

    fun sendCancel(sessionId: String?): Boolean {
        val payload = buildJsonObject {
            put("type", "cancel")
            if (!sessionId.isNullOrBlank()) put("session_id", sessionId)
        }
        return activeSocket?.send(payload.toString()) == true
    }

    fun sendListSessions(workspace: String? = null): Boolean {
        val payload = buildJsonObject {
            put("type", "list_sessions")
            if (!workspace.isNullOrBlank()) put("workspace", workspace)
        }
        return activeSocket?.send(payload.toString()) == true
    }

    fun disconnectWebSocket() {
        val current = activeSocket
        activeSocket = null
        current?.close(1000, "Client closing")
    }

    private fun extractErrorDetail(body: String, statusCode: Int): String {
        if (statusCode == 401) return "رمز المصادقة (AUTH_TOKEN) غير صحيح (401)"
        val parsed = runCatching {
            val obj = json.decodeFromString<JsonObject>(body)
            obj["detail"]?.toString()?.trim('"')
        }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: "خطأ من الخادم (HTTP $statusCode)"
    }
}
