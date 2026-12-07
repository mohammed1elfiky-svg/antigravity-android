package com.antigravity.launcher.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.ui.components.ImportBackupDialog
import com.antigravity.launcher.ui.components.PromptEditorDialog
import com.antigravity.launcher.ui.components.QuickPairDialog
import com.antigravity.launcher.ui.screens.ChatScreen
import com.antigravity.launcher.ui.screens.McpScreen
import com.antigravity.launcher.ui.screens.PromptsScreen
import com.antigravity.launcher.ui.screens.SettingsScreen
import com.antigravity.launcher.ui.screens.SkillsScreen
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlinx.coroutines.launch

private enum class AppTab(val title: String, val icon: ImageVector) {
    CHAT("المحادثة", Icons.AutoMirrored.Rounded.Chat),
    PROMPTS("القوالب", Icons.Rounded.AutoAwesome),
    SKILLS("السكيلات", Icons.Rounded.AutoFixHigh),
    MCP("MCP", Icons.Rounded.Extension),
    SETTINGS("الإعدادات", Icons.Rounded.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntigravityApp(
    viewModel: MainViewModel,
    onLaunchWebFallback: (url: String, preferredBrowserPackage: String) -> Result<Unit>,
    onScanPairingQr: (onScanned: (String) -> Unit, onError: (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.CHAT) }
    var showPromptDialog by remember { mutableStateOf(false) }
    var editingPrompt by remember { mutableStateOf<PromptTemplate?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showQuickPairDialog by remember { mutableStateOf(false) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setNotificationsEnabled(true)
            showMessage("تم تفعيل إشعارات اكتمال المهام")
        } else {
            viewModel.setNotificationsEnabled(false)
            showMessage("لم يتم منح إذن الإشعارات من النظام")
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addAttachmentFromUri(uri) { _, msg -> showMessage(msg) }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.addAttachmentFromUri(uri) { _, msg -> showMessage(msg) }
        }
    }

    LaunchedEffect(uiState.pendingNotice) {
        val notice = uiState.pendingNotice
        if (!notice.isNullOrBlank()) {
            showMessage(notice)
            viewModel.consumePendingNotice()
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    // Hide bottom navigation bar while typing in Chat so composer always sits flush above keyboard!
    val showBottomBar = !(currentTab == AppTab.CHAT && isImeVisible)

    Scaffold(
        containerColor = CosmicColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (currentTab != AppTab.CHAT) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (currentTab) {
                                AppTab.CHAT -> "Antigravity"
                                AppTab.PROMPTS -> "قوالب الأوامر"
                                AppTab.SKILLS -> "سكيلات Antigravity"
                                AppTab.MCP -> "خوادم MCP"
                                AppTab.SETTINGS -> "الإعدادات والربط"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = CosmicColors.Background,
                        titleContentColor = CosmicColors.TextPrimary
                    )
                )
            }
        },
        floatingActionButton = {
            if (currentTab == AppTab.PROMPTS) {
                FloatingActionButton(
                    onClick = {
                        editingPrompt = null
                        showPromptDialog = true
                    },
                    containerColor = CosmicColors.Primary,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "إضافة قالب")
                }
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = CosmicColors.Surface,
                    contentColor = CosmicColors.TextPrimary
                ) {
                    AppTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                currentTab = tab
                                if (uiState.settings.isServerConfigured) {
                                    when (tab) {
                                        AppTab.MCP -> viewModel.refreshMcpServers()
                                        AppTab.SKILLS -> viewModel.refreshSkills()
                                        AppTab.SETTINGS -> viewModel.refreshUsage(force = false)
                                        else -> Unit
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title, fontSize = 11.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CosmicColors.Secondary,
                                selectedTextColor = CosmicColors.Secondary,
                                indicatorColor = CosmicColors.Primary.copy(alpha = 0.22f),
                                unselectedIconColor = CosmicColors.TextSecondary,
                                unselectedTextColor = CosmicColors.TextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            when (currentTab) {
                AppTab.CHAT -> {
                    ChatScreen(
                        uiState = uiState,
                        isImeVisible = isImeVisible,
                        onDraftChange = { viewModel.updateComposerDraft(it) },
                        onInsertSlashCommand = { viewModel.insertIntoComposer(it) },
                        onPickImage = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickFile = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        onRemoveAttachment = { viewModel.removeAttachment(it) },
                        onCompactSession = { sid ->
                            viewModel.compactSession(sid) { _, msg -> showMessage(msg) }
                        },
                        onSmartHandoff = {
                            viewModel.startSmartHandoff { _, msg -> showMessage(msg) }
                        },
                        onSend = {
                            val ok = viewModel.sendCurrentPrompt(
                                onError = { err -> showMessage(err) }
                            )
                            if (!ok) {
                                showMessage("تعذّر الإرسال — تحقق من اتصالك بخادم الجسر")
                            }
                        },
                        onCancelTask = {
                            viewModel.cancelCurrentTask()
                            showMessage("جارٍ إيقاف المهمة على السيرفر...")
                        },
                        onSelectWorkspace = {
                            viewModel.selectWorkspace(it)
                            showMessage("تم تبديل المشروع وتحميل آخر محادثاته")
                        },
                        onCreateWorkspace = { name, initGit, createGithubRepo, githubPrivate, githubDescription, onDone ->
                            viewModel.createWorkspace(
                                name = name,
                                initGit = initGit,
                                createGithubRepo = createGithubRepo,
                                githubPrivate = githubPrivate,
                                githubDescription = githubDescription
                            ) { ok, msg ->
                                showMessage(msg)
                                onDone(ok)
                            }
                        },
                        onLoadGithubRepos = { query ->
                            viewModel.loadGithubRepos(query)
                        },
                        onImportGithubWorkspace = { repoUrl, folderName, onDone ->
                            viewModel.importGithubWorkspace(repoUrl, folderName) { ok, msg ->
                                showMessage(msg)
                                onDone(ok)
                            }
                        },
                        onPublishWorkspaceToGithub = { workspacePath, repoName, isPrivate, description, onDone ->
                            viewModel.publishWorkspaceToGithub(
                                workspacePath = workspacePath,
                                repoName = repoName,
                                private = isPrivate,
                                description = description
                            ) { ok, msg ->
                                showMessage(msg)
                                onDone(ok)
                            }
                        },
                        onSelectModel = { viewModel.selectModel(it) },
                        onSelectThinkingLevel = { viewModel.selectThinkingLevel(it) },
                        onNewSession = {
                            viewModel.startNewSession()
                            showMessage("بدأت محادثة جديدة")
                        },
                        onAttachSession = { sid ->
                            viewModel.attachToSession(sid)
                            showMessage("تم الربط بالجلسة #$sid")
                        },
                        onRenameSession = { sid, newTitle ->
                            viewModel.renameSession(sid, newTitle) { _, msg -> showMessage(msg) }
                        },
                        onDeleteSession = { sid ->
                            viewModel.deleteSession(sid) { _, msg -> showMessage(msg) }
                        },
                        onReconnect = {
                            viewModel.connectAndSync { _, msg -> showMessage(msg) }
                        },
                        onOpenSettings = { currentTab = AppTab.SETTINGS },
                        onCopyMessage = { text ->
                            copyToClipboard("Antigravity Output", text)
                            showMessage("تم نسخ النص إلى الحافظة")
                        }
                    )
                }

                AppTab.PROMPTS -> {
                    PromptsScreen(
                        prompts = uiState.prompts,
                        isConnected = uiState.connectionState == ConnectionState.CONNECTED,
                        onCopyPrompt = { prompt ->
                            copyToClipboard(prompt.title, prompt.content)
                            viewModel.incrementPromptUsage(prompt.id)
                            showMessage("تم نسخ القالب إلى الحافظة")
                        },
                        onUseInChat = { promptId, resolvedText ->
                            viewModel.incrementPromptUsage(promptId)
                            viewModel.updateComposerDraft(resolvedText)
                            currentTab = AppTab.CHAT
                            showMessage("تم تجهيز القالب في المحادثة — اضغط إرسال")
                        },
                        onSendDirect = { promptId, resolvedText ->
                            viewModel.incrementPromptUsage(promptId)
                            currentTab = AppTab.CHAT
                            if (viewModel.sendCurrentPrompt(overrideText = resolvedText)) {
                                showMessage("تم إرسال القالب مباشرة إلى Antigravity")
                            } else {
                                viewModel.updateComposerDraft(resolvedText)
                                showMessage("تعذّر الإرسال المباشر — تم وضعه في مربع الكتابة")
                            }
                        },
                        onToggleFavorite = { prompt ->
                            viewModel.togglePromptFavorite(prompt.id)
                        },
                        onDuplicate = { prompt ->
                            viewModel.duplicatePrompt(prompt)
                            showMessage("تم إنشاء نسخة من القالب")
                        },
                        onRestoreDefaults = {
                            viewModel.restoreDefaultPrompts { added ->
                                showMessage(
                                    if (added > 0) "تمت إضافة $added قوالب افتراضية" else "جميع القوالب الافتراضية موجودة بالفعل"
                                )
                            }
                        },
                        onEdit = {
                            editingPrompt = it
                            showPromptDialog = true
                        },
                        onDelete = {
                            viewModel.deletePrompt(it.id)
                            showMessage("تم حذف القالب")
                        }
                    )
                }

                AppTab.SKILLS -> {
                    SkillsScreen(
                        uiState = uiState,
                        onRefresh = { viewModel.refreshSkills() },
                        onInstallTemplate = { templateKey, scope ->
                            viewModel.installSkillTemplate(templateKey, scope) { _, msg -> showMessage(msg) }
                        },
                        onSaveSkill = { name, desc, content, scope, isEdit ->
                            viewModel.saveCustomSkill(name, desc, content, scope, isEdit) { _, msg -> showMessage(msg) }
                        },
                        onToggleSkill = { scope, name, enabled ->
                            viewModel.toggleSkill(scope, name, enabled) { _, msg -> showMessage(msg) }
                        },
                        onDeleteSkill = { scope, name ->
                            viewModel.deleteSkill(scope, name) { _, msg -> showMessage(msg) }
                        },
                        onUseSkillInChat = { skill ->
                            viewModel.insertIntoComposer("استخدم السكيل ${skill.name}: ")
                            currentTab = AppTab.CHAT
                            showMessage("تمت إضافة السكيل '${skill.name}' إلى مربع المحادثة")
                        },
                        onOpenSettings = { currentTab = AppTab.SETTINGS }
                    )
                }

                AppTab.MCP -> {
                    McpScreen(
                        uiState = uiState,
                        onRefresh = { viewModel.refreshMcpServers() },
                        onAddGithubMcp = { token ->
                            viewModel.addGithubMcp(token) { _, msg -> showMessage(msg) }
                        },
                        onSaveCustomMcp = { name, cmd, args, url, isEdit ->
                            viewModel.saveCustomMcp(name, cmd, args, url, isEdit) { _, msg -> showMessage(msg) }
                        },
                        onToggleMcp = { name, disabled ->
                            viewModel.toggleMcpServer(name, disabled) { _, msg -> showMessage(msg) }
                        },
                        onDeleteMcp = { name ->
                            viewModel.deleteMcpServer(name) { _, msg -> showMessage(msg) }
                        },
                        onOpenSettings = { currentTab = AppTab.SETTINGS }
                    )
                }

                AppTab.SETTINGS -> {
                    SettingsScreen(
                        uiState = uiState,
                        onSaveAndConnect = { host, port, token ->
                            viewModel.saveServerConfigAndConnect(host, port, token) { ok, msg ->
                                showMessage(msg)
                                if (ok) {
                                    currentTab = AppTab.CHAT
                                }
                            }
                        },
                        onScanQrPairing = {
                            onScanPairingQr(
                                { rawPayload ->
                                    viewModel.applyPairingPayload(rawPayload) { ok, msg ->
                                        showMessage(msg)
                                        if (ok) currentTab = AppTab.CHAT
                                    }
                                },
                                { err -> showMessage(err) }
                            )
                        },
                        onOpenQuickPairDialog = { showQuickPairDialog = true },
                        onRefreshHealth = {
                            viewModel.refreshHealth { _, msg -> showMessage(msg) }
                        },
                        onRefreshModels = {
                            viewModel.refreshModels(force = true)
                            showMessage("جارٍ تحديث قائمة الموديلات من السيرفر...")
                        },
                        onDisconnect = {
                            viewModel.disconnectServer()
                            showMessage("تم قطع الاتصال بالسيرفر")
                        },
                        onClearServerConfig = {
                            viewModel.clearServerConfig {
                                showMessage("تم مسح بيانات السيرفر")
                            }
                        },
                        onRefreshUsage = { viewModel.refreshUsage(force = true) },
                        onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                        onToggleNotifications = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.setNotificationsEnabled(true)
                                } else {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                viewModel.setNotificationsEnabled(enabled)
                            }
                        },
                        onChangeFontScale = { viewModel.setChatFontScale(it) },
                        onToggleSlashBar = { viewModel.setShowSlashBar(it) },
                        onToggleLiveActivity = { viewModel.setShowLiveActivity(it) },
                        onToggleEcoMode = { viewModel.setEcoMode(it) },
                        onChangeContextWarnTokens = { viewModel.setContextWarnTokens(it) },
                        onOpenWebFallback = { url ->
                            val res = onLaunchWebFallback(url, uiState.settings.preferredBrowserPackage)
                            if (res.isFailure) showMessage("تعذّر فتح المتصفح")
                        },
                        onExportBackup = {
                            viewModel.exportBackup { json ->
                                copyToClipboard("Antigravity Backup", json)
                                showMessage("تم نسخ النسخة الاحتياطية (JSON) إلى الحافظة")
                            }
                        },
                        onOpenImportBackup = { showImportDialog = true }
                    )
                }
            }
        }
    }

    if (showPromptDialog) {
        PromptEditorDialog(
            initial = editingPrompt,
            onDismiss = {
                showPromptDialog = false
                editingPrompt = null
            },
            onSave = { prompt ->
                viewModel.savePrompt(prompt)
                showPromptDialog = false
                editingPrompt = null
                showMessage("تم حفظ القالب بنجاح")
            }
        )
    }

    if (showImportDialog) {
        ImportBackupDialog(
            onDismiss = { showImportDialog = false },
            onImport = { rawJson ->
                viewModel.importBackup(rawJson) { success ->
                    showImportDialog = false
                    showMessage(if (success) "تمت استعادة النسخة الاحتياطية" else "فشل الاستيراد — تأكد من JSON")
                }
            }
        )
    }

    if (showQuickPairDialog) {
        QuickPairDialog(
            onDismiss = { showQuickPairDialog = false },
            onApply = { rawUri ->
                showQuickPairDialog = false
                viewModel.applyPairingPayload(rawUri) { ok, msg ->
                    showMessage(msg)
                    if (ok) currentTab = AppTab.CHAT
                }
            }
        )
    }
}
