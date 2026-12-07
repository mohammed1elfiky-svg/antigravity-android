package com.antigravity.launcher.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class PromptTemplate(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String,
    val content: String,
    val isFavorite: Boolean = false,
    val usageCount: Int = 0
)

object PromptVariableHelper {
    private val VAR_REGEX = Regex("""\{\{([^{}]+)\}\}|\[([^\[\]\n]{2,48})\]""")

    fun extractPlaceholders(content: String): List<String> {
        val seen = LinkedHashSet<String>()
        for (match in VAR_REGEX.findAll(content)) {
            val raw = (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
            if (raw.isNotEmpty()) seen.add(raw)
        }
        return seen.toList()
    }

    fun applyValues(content: String, values: Map<String, String>): String {
        var result = content
        for ((key, value) in values) {
            val cleaned = value.trim()
            if (cleaned.isNotEmpty()) {
                result = result
                    .replace("{{$key}}", cleaned)
                    .replace("[$key]", cleaned)
            }
        }
        return result
    }
}

data class SlashCommandItem(
    val command: String,
    val title: String,
    val description: String
)

@Serializable
data class AppSettings(
    val serverHost: String = "",
    val serverPort: Int = 8765,
    val authToken: String = "",
    val selectedWorkspace: String = "",
    val selectedModel: String = "",
    val selectedThinkingLevel: String = "high",
    val defaultUrl: String = DEFAULT_ANTIGRAVITY_URL,
    val keepScreenOn: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val chatFontScale: Float = 1.0f,
    val showSlashBar: Boolean = true,
    val showLiveActivity: Boolean = true,
    val ecoMode: Boolean = false,
    val contextWarnTokens: Int = 60_000,
    val preferredBrowserPackage: String = ""
) {
    val isServerConfigured: Boolean
        get() = serverHost.isNotBlank() && authToken.isNotBlank() && serverPort in 1..65535
}

@Serializable
data class AppBackupData(
    val version: Int = 3,
    val settings: AppSettings = AppSettings(),
    val prompts: List<PromptTemplate> = emptyList()
)

data class PairingConfig(
    val host: String,
    val port: Int,
    val token: String
)

// --- Server Bridge API DTOs ---

@Serializable
data class AgyHealthInfo(
    val available: Boolean = false,
    val path: String? = null,
    val version: String? = null
)

@Serializable
data class HealthResponse(
    val status: String = "unknown",
    val version: String = "",
    @SerialName("tailscale_host") val tailscaleHost: String = "",
    val port: Int = 8765,
    @SerialName("uptime_seconds") val uptimeSeconds: Double = 0.0,
    val agy: AgyHealthInfo = AgyHealthInfo(),
    @SerialName("active_tasks") val activeTasks: Int = 0,
    @SerialName("total_sessions") val totalSessions: Int = 0
)

@Serializable
data class WorkspaceDto(
    val name: String,
    val path: String,
    val exists: Boolean = true,
    @SerialName("is_git_repo") val isGitRepo: Boolean = false,
    @SerialName("git_branch") val gitBranch: String? = null,
    @SerialName("git_remote_url") val gitRemoteUrl: String? = null
)

@Serializable
data class WorkspacesResponse(
    val count: Int = 0,
    val workspaces: List<WorkspaceDto> = emptyList()
)

@Serializable
data class CreateWorkspaceRequest(
    val name: String,
    @SerialName("init_git") val initGit: Boolean = true,
    @SerialName("create_github_repo") val createGithubRepo: Boolean = false,
    @SerialName("github_private") val githubPrivate: Boolean = true,
    @SerialName("github_description") val githubDescription: String = ""
)

@Serializable
data class CreateWorkspaceResponse(
    val workspace: WorkspaceDto,
    val workspaces: List<WorkspaceDto> = emptyList(),
    @SerialName("github_url") val githubUrl: String? = null
)

@Serializable
data class GitHubRepoDto(
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("clone_url") val cloneUrl: String = "",
    val private: Boolean = false,
    @SerialName("default_branch") val defaultBranch: String = "main",
    val language: String? = null,
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("already_imported") val alreadyImported: Boolean = false
)

@Serializable
data class GitHubReposResponse(
    val authenticated: Boolean = false,
    val username: String? = null,
    val source: String? = null,
    val count: Int = 0,
    val repos: List<GitHubRepoDto> = emptyList()
)

@Serializable
data class ImportGithubWorkspaceRequest(
    @SerialName("repo_url") val repoUrl: String,
    @SerialName("folder_name") val folderName: String? = null,
    val branch: String? = null
)

@Serializable
data class PublishGithubWorkspaceRequest(
    val workspace: String,
    @SerialName("repo_name") val repoName: String? = null,
    val private: Boolean = true,
    val description: String = ""
)

@Serializable
data class SessionSummaryDto(
    @SerialName("session_id") val sessionId: String,
    val workspace: String,
    val title: String = "",
    val status: String,
    @SerialName("agy_conversation_id") val agyConversationId: String? = null,
    val model: String? = null,
    @SerialName("thinking_level") val thinkingLevel: String? = null,
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    @SerialName("last_exit_code") val lastExitCode: Int? = null,
    @SerialName("last_input_tokens") val lastInputTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0,
    @SerialName("turn_count") val turnCount: Int = 0,
    @SerialName("history_count") val historyCount: Int = 0
)

@Serializable
data class SessionsResponse(
    val workspace: String? = null,
    val sessions: List<SessionSummaryDto> = emptyList()
)

@Serializable
data class SessionRenameRequest(
    val title: String
)

@Serializable
data class UploadFileRequest(
    val filename: String,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("content_base64") val contentBase64: String,
    val workspace: String? = null
)

@Serializable
data class UploadFileResponse(
    val path: String,
    val filename: String,
    @SerialName("size_bytes") val sizeBytes: Int = 0,
    @SerialName("mime_type") val mimeType: String = ""
)

@Serializable
data class CompactSessionResponse(
    val compacted: Boolean = false,
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("last_input_tokens") val lastInputTokens: Int = 0,
    val output: String = ""
)

@Serializable
data class AgyModelDto(
    val id: String,
    val name: String,
    @SerialName("family_id") val familyId: String = "",
    val family: String = "",
    @SerialName("thinking_level") val thinkingLevel: String? = null,
    val provider: String = "gemini"
)

@Serializable
data class AgyModelFamilyDto(
    val id: String,
    val name: String,
    val provider: String = "gemini",
    @SerialName("default_model_id") val defaultModelId: String = "",
    @SerialName("thinking_levels") val thinkingLevels: List<String> = emptyList(),
    val variants: Map<String, String> = emptyMap()
)

@Serializable
data class ModelsResponse(
    val models: List<AgyModelDto> = emptyList(),
    val families: List<AgyModelFamilyDto> = emptyList(),
    @SerialName("thinking_levels") val thinkingLevels: List<String> = listOf("low", "medium", "high", "xhigh", "max"),
    @SerialName("default_model") val defaultModel: String? = null,
    @SerialName("default_thinking_level") val defaultThinkingLevel: String = "high",
    val source: String = "agy_cli",
    val error: String? = null
)

@Serializable
data class QuotaBucketDto(
    val id: String? = null,
    val name: String? = null,
    val window: String? = null,
    val description: String? = null,
    @SerialName("remaining_fraction") val remainingFraction: Double = 1.0,
    @SerialName("remaining_percent") val remainingPercent: Double = 100.0,
    @SerialName("used_percent") val usedPercent: Double = 0.0,
    @SerialName("reset_time") val resetTime: String? = null
)

@Serializable
data class QuotaGroupDto(
    val name: String = "",
    val description: String = "",
    @SerialName("five_hour") val fiveHour: QuotaBucketDto? = null,
    val weekly: QuotaBucketDto? = null
)

@Serializable
data class UsageSummaryDto(
    @SerialName("group_name") val groupName: String? = null,
    @SerialName("five_hour_remaining_percent") val fiveHourRemainingPercent: Double? = null,
    @SerialName("five_hour_used_percent") val fiveHourUsedPercent: Double? = null,
    @SerialName("five_hour_reset_time") val fiveHourResetTime: String? = null,
    @SerialName("five_hour_description") val fiveHourDescription: String? = null,
    @SerialName("weekly_remaining_percent") val weeklyRemainingPercent: Double? = null,
    @SerialName("weekly_used_percent") val weeklyUsedPercent: Double? = null,
    @SerialName("weekly_reset_time") val weeklyResetTime: String? = null,
    @SerialName("weekly_description") val weeklyDescription: String? = null
)

@Serializable
data class LocalWindowUsageDto(
    val requests: Int = 0,
    @SerialName("input_tokens") val inputTokens: Long = 0,
    @SerialName("output_tokens") val outputTokens: Long = 0,
    @SerialName("thinking_tokens") val thinkingTokens: Long = 0,
    @SerialName("cache_read_tokens") val cacheReadTokens: Long = 0,
    @SerialName("total_tokens") val totalTokens: Long = 0
)

@Serializable
data class LocalTrackingDto(
    @SerialName("five_hour_window") val fiveHourWindow: LocalWindowUsageDto = LocalWindowUsageDto(),
    @SerialName("weekly_window") val weeklyWindow: LocalWindowUsageDto = LocalWindowUsageDto()
)

@Serializable
data class UsageResponse(
    val source: String = "local_tracking",
    @SerialName("is_live_quota") val isLiveQuota: Boolean = false,
    @SerialName("fetched_at") val fetchedAt: Double = 0.0,
    val description: String = "",
    val summary: UsageSummaryDto? = null,
    val groups: List<QuotaGroupDto> = emptyList(),
    @SerialName("local_tracking") val localTracking: LocalTrackingDto = LocalTrackingDto(),
    val note: String = ""
)

@Serializable
data class McpServerEntryDto(
    val command: String? = null,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val serverUrl: String? = null,
    val url: String? = null,
    val disabled: Boolean = false
)

@Serializable
data class McpListResponse(
    @SerialName("config_path") val configPath: String = "",
    val exists: Boolean = false,
    @SerialName("backup_path") val backupPath: String? = null,
    val servers: Map<String, McpServerEntryDto> = emptyMap()
)

@Serializable
data class McpUpsertRequest(
    val name: String? = null,
    val template: String? = null,
    val command: String? = null,
    val args: List<String>? = null,
    val env: Map<String, String>? = null,
    val url: String? = null,
    val disabled: Boolean? = null,
    @SerialName("github_token") val githubToken: String? = null
)

@Serializable
data class McpPatchRequest(
    val command: String? = null,
    val args: List<String>? = null,
    val env: Map<String, String>? = null,
    val url: String? = null,
    val disabled: Boolean? = null
)

// --- Antigravity Skills DTOs ---

@Serializable
data class SkillDto(
    val name: String,
    @SerialName("folder_name") val folderName: String = "",
    val description: String = "",
    val content: String = "",
    val scope: String = "global",
    val enabled: Boolean = true,
    val path: String = "",
    @SerialName("updated_at") val updatedAt: Double = 0.0
)

@Serializable
data class SkillTemplateDto(
    val name: String,
    val title: String = "",
    val description: String = "",
    val content: String = ""
)

@Serializable
data class SkillsListResponse(
    @SerialName("global_skills_dir") val globalSkillsDir: String = "",
    @SerialName("workspace_skills_dir") val workspaceSkillsDir: String? = null,
    val skills: List<SkillDto> = emptyList(),
    val templates: Map<String, SkillTemplateDto> = emptyMap()
)

@Serializable
data class SkillUpsertRequest(
    val name: String? = null,
    val template: String? = null,
    val description: String? = null,
    val content: String? = null,
    val scope: String = "global",
    val workspace: String? = null,
    val enabled: Boolean = true
)

@Serializable
data class SkillPatchRequest(
    val description: String? = null,
    val content: String? = null,
    val enabled: Boolean? = null,
    val workspace: String? = null
)

// --- Native Chat UI Models ---

enum class ChatRole {
    USER,
    AGENT,
    SYSTEM
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val stream: String = "stdout",
    val isError: Boolean = false
)

data class LiveActivityItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "tool",
    val label: String,
    val detail: String = "",
    val state: String = "active"
)

enum class ConnectionState {
    UNCONFIGURED,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

const val DEFAULT_ANTIGRAVITY_URL = "https://antigravity.google"

object DefaultData {
    val slashCommands: List<SlashCommandItem> = listOf(
        SlashCommandItem(
            command = "/plan ",
            title = "تخطيط خطوة بخطوة",
            description = "يضع خطة مفصلة قبل كتابة الكود للمهام المعقدة"
        ),
        SlashCommandItem(
            command = "/goal ",
            title = "هدف متكامل",
            description = "يعمل بتركيز عميق ولا يتوقف حتى يكتمل الهدف تماماً"
        ),
        SlashCommandItem(
            command = "/teamwork ",
            title = "فريق وكلاء",
            description = "يشغّل فريقاً من الوكلاء للتعاون على المشاريع الكبيرة"
        ),
        SlashCommandItem(
            command = "/grill-me ",
            title = "نقاش وتدقيق",
            description = "يسألك أسئلة تفاعلية لحسم قرارات التصميم قبل البدء"
        ),
        SlashCommandItem(
            command = "/compact ",
            title = "ضغط السياق",
            description = "يختصر تاريخ المحادثة لتخفيف استهلاك التوكنز"
        )
    )

    val defaultPrompts: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "prompt-plan",
            title = "تخطيط ميزة جديدة",
            category = "تطوير",
            content = "/plan أريد بناء الميزة التالية في المشروع: [اكتب الوصف هنا]. اعرض لي الخطة خطوة بخطوة قبل التعديل."
        ),
        PromptTemplate(
            id = "prompt-bug",
            title = "إصلاح خطأ (Bug Fix)",
            category = "إصلاح",
            content = "لدي خطأ في المشروع:\n- المشكلة: [صف المشكلة]\n- رسالة الخطأ: [الصق الخطأ]\nابحث عن السبب الجذري وأصلحه ثم تحقق من البناء والاختبارات."
        ),
        PromptTemplate(
            id = "prompt-review",
            title = "مراجعة كود وتلخيص",
            category = "مراجعة",
            content = "راجع آخر التعديلات في المشروع ولخص لي باختصار: 1) ما تم إنجازه 2) أي مشاكل محتملة 3) تحسينات مقترحة."
        ),
        PromptTemplate(
            id = "prompt-goal",
            title = "مهمة متكاملة حتى الاكتمال",
            category = "أتمتة",
            content = "/goal أريد تنفيذ المهمة التالية بالكامل مع التأكد من نجاح البناء والاختبارات قبل التوقف:\n"
        ),
        PromptTemplate(
            id = "prompt-git",
            title = "حالة Git وآخر التغييرات",
            category = "Git",
            content = "اعرض لي git status وآخر 5 commits مع ملخص مختصر للتغييرات الحالية."
        ),
        PromptTemplate(
            id = "prompt-tests",
            title = "كتابة اختبارات تلقائية (Unit Tests)",
            category = "اختبارات",
            content = "اكتب اختبارات وحدة شاملة للملف أو الميزة: [اسم الملف أو الميزة] مع تغطية الحالات الحدية، ثم شغّل الاختبارات وتأكد من نجاحها."
        ),
        PromptTemplate(
            id = "prompt-security",
            title = "فحص الأمان والأداء",
            category = "مراجعة",
            content = "افحص [اسم المجلد أو الملف] بحثاً عن ثغرات أمنية أو مشاكل أداء أو تسرب موارد، ورتب النتائج حسب الأولوية مع الحلول المقترحة."
        ),
        PromptTemplate(
            id = "prompt-explain",
            title = "شرح ملف أو معمارية",
            category = "تطوير",
            content = "اشرح لي بشكل مبسط ومنظم كيف يعمل [اسم الملف أو الميزة] وما هي أهم الدوال والعلاقات فيه."
        ),
        PromptTemplate(
            id = "prompt-commit",
            title = "تجهيز Commit احترافي",
            category = "Git",
            content = "راجع git diff الحالي واقترح رسالة commit احترافية بصيغة Conventional Commits مع ملخص التعديلات ثم نفّذ الـ commit بعد تأكيدي."
        )
    )
}
