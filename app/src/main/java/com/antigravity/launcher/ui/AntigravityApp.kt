package com.antigravity.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.ui.components.ImportBackupDialog
import com.antigravity.launcher.ui.components.PromptEditorDialog
import com.antigravity.launcher.ui.screens.ChatScreen
import com.antigravity.launcher.ui.screens.McpScreen
import com.antigravity.launcher.ui.screens.PromptsScreen
import com.antigravity.launcher.ui.screens.SettingsScreen
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlinx.coroutines.launch

private enum class AppTab(val title: String, val icon: ImageVector) {
    CHAT("المحادثة", Icons.AutoMirrored.Rounded.Chat),
    PROMPTS("القوالب", Icons.Rounded.AutoAwesome),
    MCP("MCP", Icons.Rounded.Extension),
    SETTINGS("الإعدادات", Icons.Rounded.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntigravityApp(
    viewModel: MainViewModel,
    onLaunchWebFallback: (url: String, preferredBrowserPackage: String) -> Result<Unit>
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.CHAT) }
    var showPromptDialog by remember { mutableStateOf(false) }
    var editingPrompt by remember { mutableStateOf<PromptTemplate?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    Scaffold(
        containerColor = CosmicColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (currentTab) {
                            AppTab.CHAT -> "Antigravity"
                            AppTab.PROMPTS -> "قوالب الأوامر"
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
                            if (tab == AppTab.MCP && uiState.settings.isServerConfigured) {
                                viewModel.refreshMcpServers()
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                        label = { Text(tab.title) },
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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                AppTab.CHAT -> {
                    ChatScreen(
                        uiState = uiState,
                        onDraftChange = { viewModel.updateComposerDraft(it) },
                        onInsertSlashCommand = { viewModel.insertIntoComposer(it) },
                        onSend = {
                            if (!viewModel.sendCurrentPrompt()) {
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
                        onSelectModel = {
                            viewModel.selectModel(it)
                        },
                        onSelectThinkingLevel = {
                            viewModel.selectThinkingLevel(it)
                        },
                        onRefreshUsage = {
                            viewModel.refreshUsage(force = true)
                        },
                        onNewSession = {
                            viewModel.startNewSession()
                            showMessage("بدأت محادثة جديدة")
                        },
                        onAttachSession = { sid ->
                            viewModel.attachToSession(sid)
                            showMessage("تم الربط بالجلسة #$sid")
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
                        onCopyPrompt = { prompt ->
                            copyToClipboard(prompt.title, prompt.content)
                            showMessage("تم نسخ القالب إلى الحافظة")
                        },
                        onUseInChat = { prompt ->
                            viewModel.updateComposerDraft(prompt.content)
                            currentTab = AppTab.CHAT
                            showMessage("تم تجهيز القالب في المحادثة — اضغط إرسال")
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

                AppTab.MCP -> {
                    McpScreen(
                        uiState = uiState,
                        onRefresh = { viewModel.refreshMcpServers() },
                        onAddGithubMcp = { token ->
                            viewModel.addGithubMcp(token) { _, msg -> showMessage(msg) }
                        },
                        onAddCustomMcp = { name, cmd, args, url ->
                            viewModel.addCustomMcp(name, cmd, args, url) { _, msg -> showMessage(msg) }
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
                        onRefreshUsage = { viewModel.refreshUsage(force = true) },
                        onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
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
}
