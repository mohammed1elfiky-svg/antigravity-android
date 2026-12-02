package com.antigravity.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Home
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.ui.components.ImportBackupDialog
import com.antigravity.launcher.ui.components.PromptEditorDialog
import com.antigravity.launcher.ui.components.ShortcutEditorDialog
import com.antigravity.launcher.ui.screens.HomeScreen
import com.antigravity.launcher.ui.screens.PromptsScreen
import com.antigravity.launcher.ui.screens.SettingsScreen
import com.antigravity.launcher.ui.screens.ShortcutsScreen
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlinx.coroutines.launch

private enum class AppTab(val title: String, val icon: ImageVector) {
    HOME("الرئيسية", Icons.Rounded.Home),
    SHORTCUTS("المشاريع", Icons.Rounded.Bookmarks),
    PROMPTS("القوالب", Icons.Rounded.AutoAwesome),
    SETTINGS("الإعدادات", Icons.Rounded.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntigravityApp(
    viewModel: MainViewModel,
    onLaunchUrl: (url: String, preferredBrowserPackage: String) -> Result<Unit>
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var showShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<ProjectShortcut?>(null) }
    var prefilledShortcutUrl by remember { mutableStateOf<String?>(null) }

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

    fun openUrl(url: String) {
        val result = onLaunchUrl(url, uiState.settings.preferredBrowserPackage)
        if (result.isFailure) {
            showMessage("تعذّر فتح الرابط — تأكد من تثبيت متصفح على جهازك")
        }
    }

    // Handle URLs shared into the app via Android Share Sheet
    LaunchedEffect(uiState.pendingSharedUrl) {
        val sharedUrl = uiState.pendingSharedUrl ?: return@LaunchedEffect
        editingShortcut = null
        prefilledShortcutUrl = sharedUrl
        showShortcutDialog = true
        currentTab = AppTab.SHORTCUTS
        viewModel.clearPendingSharedUrl()
    }

    Scaffold(
        containerColor = CosmicColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (currentTab) {
                            AppTab.HOME -> "Antigravity"
                            AppTab.SHORTCUTS -> "المشاريع والروابط"
                            AppTab.PROMPTS -> "مكتبة قوالب الأوامر"
                            AppTab.SETTINGS -> "الإعدادات"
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
            when (currentTab) {
                AppTab.SHORTCUTS -> {
                    FloatingActionButton(
                        onClick = {
                            editingShortcut = null
                            prefilledShortcutUrl = null
                            showShortcutDialog = true
                        },
                        containerColor = CosmicColors.Primary,
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "إضافة اختصار")
                    }
                }
                AppTab.PROMPTS -> {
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
                else -> Unit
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
                        onClick = { currentTab = tab },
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
                AppTab.HOME -> {
                    HomeScreen(
                        uiState = uiState,
                        onLaunchUrl = { openUrl(it) },
                        onPasteAndLaunch = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            val extracted = UrlUtils.extractFirstUrl(clipText)
                            if (extracted != null) {
                                openUrl(extracted)
                            } else {
                                showMessage("لا يوجد رابط صالح في الحافظة حالياً")
                            }
                        },
                        onSlashCommandClick = { cmd ->
                            copyToClipboard(cmd.title, cmd.command)
                            if (uiState.settings.slashCopyAndOpen) {
                                showMessage("تم نسخ ${cmd.command.trim()} — جارٍ فتح Antigravity")
                                openUrl(uiState.settings.defaultUrl)
                            } else {
                                showMessage("تم نسخ الأمر ${cmd.command.trim()} إلى الحافظة")
                            }
                        },
                        onToggleSlashAutoOpen = { viewModel.setSlashCopyAndOpen(it) },
                        onCopyPrompt = { prompt, openAfter ->
                            copyToClipboard(prompt.title, prompt.content)
                            if (openAfter) {
                                showMessage("تم نسخ القالب — ألصقه مباشرة في المحادثة")
                                openUrl(uiState.settings.defaultUrl)
                            } else {
                                showMessage("تم نسخ القالب إلى الحافظة")
                            }
                        },
                        onAddShortcutClick = {
                            editingShortcut = null
                            prefilledShortcutUrl = null
                            showShortcutDialog = true
                        },
                        onViewAllShortcuts = { currentTab = AppTab.SHORTCUTS },
                        onViewAllPrompts = { currentTab = AppTab.PROMPTS }
                    )
                }

                AppTab.SHORTCUTS -> {
                    ShortcutsScreen(
                        shortcuts = uiState.shortcuts,
                        onLaunchUrl = { openUrl(it) },
                        onEdit = {
                            editingShortcut = it
                            prefilledShortcutUrl = null
                            showShortcutDialog = true
                        },
                        onTogglePin = {
                            viewModel.toggleShortcutPin(it.id)
                            showMessage(if (it.pinned) "تم إلغاء التثبيت" else "تم التثبيت في الرئيسية")
                        },
                        onShare = { shortcut ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, shortcut.title)
                                putExtra(Intent.EXTRA_TEXT, "${shortcut.title}\n${shortcut.url}")
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "مشاركة الرابط"))
                        },
                        onDelete = {
                            viewModel.deleteShortcut(it.id)
                            showMessage("تم حذف الاختصار")
                        }
                    )
                }

                AppTab.PROMPTS -> {
                    PromptsScreen(
                        prompts = uiState.prompts,
                        onCopyPrompt = { prompt, openAfter ->
                            copyToClipboard(prompt.title, prompt.content)
                            if (openAfter) {
                                showMessage("تم نسخ القالب — جارٍ فتح Antigravity")
                                openUrl(uiState.settings.defaultUrl)
                            } else {
                                showMessage("تم نسخ القالب إلى الحافظة")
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

                AppTab.SETTINGS -> {
                    SettingsScreen(
                        uiState = uiState,
                        onSaveDefaultUrl = { raw ->
                            val saved = viewModel.updateDefaultUrl(raw)
                            if (saved) showMessage("تم حفظ الرابط الافتراضي")
                            saved
                        },
                        onResetDefaultUrl = {
                            viewModel.resetDefaultUrl()
                            showMessage("تمت استعادة الرابط الافتراضي")
                        },
                        onToggleAutoLaunch = { viewModel.setAutoLaunchOnStart(it) },
                        onToggleSlashAutoOpen = { viewModel.setSlashCopyAndOpen(it) },
                        onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                        onSelectBrowser = {
                            viewModel.setPreferredBrowser(it)
                            showMessage("تم تحديث المتصفح المفضل")
                        },
                        onRefreshBrowsers = {
                            viewModel.refreshBrowsers()
                            showMessage("تم تحديث قائمة المتصفحات")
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

    if (showShortcutDialog) {
        ShortcutEditorDialog(
            initial = editingShortcut,
            prefilledUrl = prefilledShortcutUrl,
            onDismiss = {
                showShortcutDialog = false
                editingShortcut = null
                prefilledShortcutUrl = null
            },
            onSave = { shortcut ->
                viewModel.saveShortcut(shortcut)
                showShortcutDialog = false
                editingShortcut = null
                prefilledShortcutUrl = null
                showMessage("تم حفظ الاختصار بنجاح")
            }
        )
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
                    if (success) {
                        showMessage("تمت استعادة النسخة الاحتياطية بنجاح")
                    } else {
                        showMessage("فشل الاستيراد — تأكد من صحة نص JSON")
                    }
                }
            }
        )
    }
}
