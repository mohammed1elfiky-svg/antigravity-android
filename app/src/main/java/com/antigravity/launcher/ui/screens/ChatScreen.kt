package com.antigravity.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.AgyModelFamilyDto
import com.antigravity.launcher.data.AttachmentHelper
import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.WorkspaceDto
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.components.CreateProjectDialog
import com.antigravity.launcher.ui.components.ImportGitHubDialog
import com.antigravity.launcher.ui.components.LiveActivityCard
import com.antigravity.launcher.ui.components.MarkdownContent
import com.antigravity.launcher.ui.components.PublishToGitHubDialog
import com.antigravity.launcher.ui.components.SessionsPickerDialog
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    uiState: MainUiState,
    isImeVisible: Boolean,
    onDraftChange: (String) -> Unit,
    onInsertSlashCommand: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onCompactSession: (String?) -> Unit,
    onSmartHandoff: () -> Unit,
    onSend: () -> Unit,
    onCancelTask: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (
        name: String,
        initGit: Boolean,
        createGithubRepo: Boolean,
        githubPrivate: Boolean,
        githubDescription: String,
        onDone: (Boolean) -> Unit
    ) -> Unit,
    onLoadGithubRepos: (query: String) -> Unit,
    onImportGithubWorkspace: (repoUrl: String, folderName: String?, onDone: (Boolean) -> Unit) -> Unit,
    onPublishWorkspaceToGithub: (
        workspacePath: String,
        repoName: String,
        private: Boolean,
        description: String,
        onDone: (Boolean) -> Unit
    ) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectThinkingLevel: (String) -> Unit,
    onNewSession: () -> Unit,
    onAttachSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onReconnect: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var showControlsSheet by remember { mutableStateOf(false) }
    var showCreateWorkspaceDialog by remember { mutableStateOf(false) }
    var showImportGithubDialog by remember { mutableStateOf(false) }
    var publishTargetWorkspace by remember { mutableStateOf<WorkspaceDto?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showSlashMenu by remember { mutableStateOf(false) }
    var showSessionsDialog by remember { mutableStateOf(false) }
    var dismissedContextWarningForSession by remember { mutableStateOf<String?>(null) }

    val isRunning = uiState.currentSessionStatus == "running"
    val isConnected = uiState.connectionState == ConnectionState.CONNECTED
    val fontScale = uiState.settings.chatFontScale
    val otherRunningCount = uiState.sessions.count { it.status == "running" && it.sessionId != uiState.currentSessionId }
    val showContextWarning = uiState.currentSessionId != null &&
        dismissedContextWarningForSession != uiState.currentSessionId &&
        !isRunning &&
        (uiState.currentSessionInputTokens >= uiState.settings.contextWarnTokens || uiState.currentSessionTurnCount >= 16)

    val activeWorkspace = uiState.workspaces.firstOrNull { it.path == uiState.settings.selectedWorkspace }
        ?: uiState.workspaces.firstOrNull()

    val activeModelId = uiState.settings.selectedModel
    val activeFamily = uiState.modelFamilies.firstOrNull { fam ->
        fam.id == activeModelId || fam.variants.values.contains(activeModelId) || fam.defaultModelId == activeModelId
    }
    val activeModelLabel = activeFamily?.name
        ?: uiState.models.firstOrNull { it.id == activeModelId }?.name
        ?: activeModelId.ifBlank { "الموديل الافتراضي" }

    val availableThinkingLevels = activeFamily?.thinkingLevels?.takeIf { it.isNotEmpty() }
        ?: uiState.thinkingLevels.ifEmpty { listOf("low", "medium", "high", "xhigh", "max") }
    val activeThinkingLevel = uiState.settings.selectedThinkingLevel.ifBlank { "high" }

    val isNearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            if (total <= 1) {
                true
            } else {
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(
        uiState.messages.size,
        uiState.messages.lastOrNull()?.text?.length,
        uiState.liveActivities.size,
        isImeVisible
    ) {
        val totalItems = listState.layoutInfo.totalItemsCount
        if (totalItems > 0 && isNearBottom) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    val statusDotColor = when (uiState.connectionState) {
        ConnectionState.CONNECTED -> CosmicColors.Success
        ConnectionState.CONNECTING -> CosmicColors.Warning
        ConnectionState.ERROR -> CosmicColors.Danger
        ConnectionState.DISCONNECTED -> CosmicColors.Warning
        ConnectionState.UNCONFIGURED -> CosmicColors.TextSecondary
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Ultra-Compact Single-Row Chat Header (~52dp total — maximizes chat space!)
        Surface(
            color = CosmicColors.Surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Tappable Workspace + Model + Connection Pill -> opens BottomSheet
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (uiState.settings.isServerConfigured) {
                                showControlsSheet = true
                            } else {
                                onOpenSettings()
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeWorkspace?.name ?: "Antigravity",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = CosmicColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = "خيارات المشروع والموديل",
                                tint = CosmicColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            if (uiState.settings.ecoMode) {
                                Icon(
                                    imageVector = Icons.Rounded.Eco,
                                    contentDescription = "وضع التوفير",
                                    tint = CosmicColors.Success,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = when (uiState.connectionState) {
                                ConnectionState.CONNECTED -> "$activeModelLabel • ${formatThinkingLabel(activeThinkingLevel)}"
                                ConnectionState.CONNECTING -> "جارٍ الاتصال بالسيرفر..."
                                ConnectionState.ERROR -> uiState.connectionMessage?.take(36) ?: "خطأ في الاتصال — اضغط للإصلاح"
                                ConnectionState.DISCONNECTED -> "غير متصل — اضغط لإعادة الاتصال"
                                ConnectionState.UNCONFIGURED -> "اضغط لربط السيرفر"
                            },
                            fontSize = 11.sp,
                            color = if (uiState.connectionState == ConnectionState.ERROR) {
                                CosmicColors.Danger
                            } else {
                                CosmicColors.TextSecondary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact Action Icons: History + New Chat
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(
                            onClick = { showSessionsDialog = true },
                            enabled = uiState.sessions.isNotEmpty(),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = "محادثات المشروع",
                                tint = if (uiState.sessions.isNotEmpty()) {
                                    CosmicColors.Secondary
                                } else {
                                    CosmicColors.TextSecondary.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        if (otherRunningCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(CosmicColors.Warning)
                            )
                        }
                    }
                    IconButton(
                        onClick = onNewSession,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = "محادثة جديدة",
                            tint = CosmicColors.TextPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        // 2. Main Chat Area (takes ~75%+ of the screen!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!uiState.settings.isServerConfigured) {
                UnconfiguredOnboarding(onOpenSettings = onOpenSettings)
            } else if (uiState.messages.isEmpty() && uiState.liveActivities.isEmpty()) {
                EmptyChatPlaceholder(
                    isConnected = isConnected,
                    workspaceName = activeWorkspace?.name,
                    connectionError = if (uiState.connectionState == ConnectionState.ERROR) uiState.connectionMessage else null,
                    agyAvailable = uiState.health?.agy?.available ?: true,
                    onReconnect = onReconnect,
                    onOpenSettings = onOpenSettings
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ChatBubble(
                            message = msg,
                            fontScale = fontScale,
                            onCopy = { onCopyMessage(msg.text) },
                            onCopyCode = onCopyMessage
                        )
                    }

                    if (uiState.settings.showLiveActivity && uiState.liveActivities.isNotEmpty()) {
                        item(key = "live-activity-card") {
                            LiveActivityCard(
                                activities = uiState.liveActivities,
                                isRunning = isRunning
                            )
                        }
                    }

                    if (isRunning) {
                        item(key = "running-indicator") {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = CosmicColors.Secondary
                                )
                                Text(
                                    text = "Antigravity يعمل على السيرفر...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CosmicColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && uiState.messages.isNotEmpty(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                val target = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                listState.animateScrollToItem(target)
                            }
                        },
                        containerColor = CosmicColors.SurfaceElevated,
                        contentColor = CosmicColors.Secondary
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "الانتقال للأسفل"
                        )
                    }
                }
            }
        }

        // 2.5 Smart Context Bloat Warning Banner (Token-Saver)
        if (showContextWarning) {
            val isHigh = uiState.currentSessionInputTokens >= uiState.settings.contextWarnTokens * 2
            val tokText = if (uiState.currentSessionInputTokens >= 1000) {
                "${uiState.currentSessionInputTokens / 1000}K توكن"
            } else {
                "${uiState.currentSessionTurnCount} رسالة"
            }
            Surface(
                color = if (isHigh) CosmicColors.Danger.copy(alpha = 0.14f) else CosmicColors.Warning.copy(alpha = 0.14f),
                border = BorderStroke(
                    1.dp,
                    if (isHigh) CosmicColors.Danger.copy(alpha = 0.5f) else CosmicColors.Warning.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "السياق أصبح كبيراً ($tokText) — اختصره لتوفير الحصة",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isHigh) CosmicColors.Danger else CosmicColors.Warning,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { dismissedContextWarningForSession = uiState.currentSessionId },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إخفاء",
                                tint = CosmicColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCompactSession(uiState.currentSessionId) },
                            enabled = !uiState.isCompactingSession,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (uiState.isCompactingSession) "جارٍ الضغط..." else "ضغط (/compact)", fontSize = 11.sp)
                        }
                        Button(
                            onClick = onSmartHandoff,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Summarize, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تلخيص + محادثة جديدة", fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // 3. Pending Attachments Preview Strip
        if (uiState.pendingAttachments.isNotEmpty() || uiState.isUploadingAttachments) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CosmicColors.Background)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.isUploadingAttachments) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text("جارٍ رفع المرفقات...", fontSize = 11.sp, color = CosmicColors.Secondary)
                        }
                    }
                }
                items(uiState.pendingAttachments, key = { it.id }) { att ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CosmicColors.SurfaceVariant,
                        border = BorderStroke(1.dp, CosmicColors.Primary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (att.isImage) Icons.Rounded.Image else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = CosmicColors.Secondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${att.filename.take(18)} • ${AttachmentHelper.formatSize(att.sizeBytes)}",
                                fontSize = 11.sp,
                                color = CosmicColors.TextPrimary,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إزالة المرفق",
                                tint = CosmicColors.TextSecondary,
                                modifier = Modifier
                                    .size(15.dp)
                                    .clickable { onRemoveAttachment(att.id) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Compact Composer Bar (Attach + Slash `/` Menu + Input + Send/Stop)
        Surface(
            color = CosmicColors.Surface,
            border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Attach Button
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        enabled = isConnected && !isRunning && !uiState.isUploadingAttachments,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "إرفاق صورة أو ملف",
                            tint = if (isConnected) CosmicColors.Secondary else CosmicColors.TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showAttachMenu,
                        onDismissRequest = { showAttachMenu = false }
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = CosmicColors.Secondary) },
                            text = { Text("إرفاق صورة (مضغوطة لتوفير التوكنز)") },
                            onClick = {
                                showAttachMenu = false
                                onPickImage()
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, tint = CosmicColors.PrimaryLight) },
                            text = { Text("إرفاق ملف (PDF / كود / نص)") },
                            onClick = {
                                showAttachMenu = false
                                onPickFile()
                            }
                        )
                    }
                }

                // Compact Slash Commands Button (`/`)
                if (uiState.settings.showSlashBar) {
                    Box {
                        IconButton(
                            onClick = { showSlashMenu = true },
                            enabled = isConnected,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Text(
                                text = "/",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = if (isConnected) CosmicColors.PrimaryLight else CosmicColors.TextSecondary
                            )
                        }
                        DropdownMenu(
                            expanded = showSlashMenu,
                            onDismissRequest = { showSlashMenu = false }
                        ) {
                            DefaultData.slashCommands.forEach { cmd ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "\u200E${cmd.command.trim()}",
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = CosmicColors.Secondary
                                            )
                                            Text(
                                                text = cmd.title,
                                                fontSize = 11.sp,
                                                color = CosmicColors.TextSecondary
                                            )
                                        }
                                    },
                                    onClick = {
                                        showSlashMenu = false
                                        onInsertSlashCommand(cmd.command)
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.composerDraft,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            text = if (isConnected) "اكتب مهمتك..." else "اتصل بالسيرفر أولاً...",
                            maxLines = 1
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CosmicColors.Background,
                        unfocusedContainerColor = CosmicColors.Background,
                        focusedBorderColor = CosmicColors.Primary,
                        unfocusedBorderColor = CosmicColors.Border
                    ),
                    modifier = Modifier.weight(1f)
                )

                if (isRunning) {
                    FilledIconButton(
                        onClick = onCancelTask,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = CosmicColors.Danger,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "إيقاف المهمة")
                    }
                } else {
                    FilledIconButton(
                        onClick = onSend,
                        enabled = isConnected && !uiState.isUploadingAttachments &&
                            (uiState.composerDraft.isNotBlank() || uiState.pendingAttachments.isNotEmpty()),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = CosmicColors.Primary,
                            contentColor = Color.White,
                            disabledContainerColor = CosmicColors.SurfaceVariant,
                            disabledContentColor = CosmicColors.TextSecondary
                        ),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال")
                    }
                }
            }
        }
    }

    // BottomSheet for Workspace + Model + Thinking Level + Connection Controls
    if (showControlsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showControlsSheet = false },
            sheetState = sheetState,
            containerColor = CosmicColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Connection Status Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = if (isConnected) {
                                "متصل • ${uiState.settings.serverHost}:${uiState.settings.serverPort}"
                            } else {
                                uiState.connectionMessage ?: "غير متصل"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = CosmicColors.TextPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showControlsSheet = false
                            onReconnect()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تحديث", fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = CosmicColors.Border)

                // Workspaces Section + Create New Project & Import GitHub buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("المشروع (Workspace)", style = MaterialTheme.typography.titleSmall, color = CosmicColors.Secondary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = {
                                showControlsSheet = false
                                showImportGithubDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("استيراد GitHub", fontSize = 12.sp)
                        }
                        TextButton(
                            onClick = {
                                showControlsSheet = false
                                showCreateWorkspaceDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مشروع جديد", fontSize = 12.sp)
                        }
                    }
                }
                if (uiState.workspaces.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        uiState.workspaces.forEach { ws: WorkspaceDto ->
                            val selected = ws.path == activeWorkspace?.path
                            val hasRemote = !ws.gitRemoteUrl.isNullOrBlank()
                            val isGithubRemote = ws.gitRemoteUrl?.contains("github.com", ignoreCase = true) == true
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CosmicColors.Primary.copy(alpha = 0.22f) else CosmicColors.SurfaceVariant,
                                border = BorderStroke(1.dp, if (selected) CosmicColors.Primary else CosmicColors.Border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        showControlsSheet = false
                                        onSelectWorkspace(ws.path)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (selected) CosmicColors.Secondary else CosmicColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = ws.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CosmicColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isGithubRemote) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = CosmicColors.Primary.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = "GH",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = CosmicColors.Primary,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (!hasRemote) {
                                        IconButton(
                                            onClick = {
                                                showControlsSheet = false
                                                publishTargetWorkspace = ws
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CloudUpload,
                                                contentDescription = "نشر على GitHub",
                                                tint = CosmicColors.Secondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    if (!ws.gitBranch.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = CosmicColors.Background
                                        ) {
                                            Text(
                                                text = ws.gitBranch,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = CosmicColors.Secondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Models Section
                if (uiState.modelFamilies.isNotEmpty() || uiState.models.isNotEmpty()) {
                    Text("الموديل (Model)", style = MaterialTheme.typography.titleSmall, color = CosmicColors.Secondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (uiState.modelFamilies.isNotEmpty()) {
                            uiState.modelFamilies.forEach { family: AgyModelFamilyDto ->
                                FilterChip(
                                    selected = activeFamily?.id == family.id,
                                    onClick = { onSelectModel(family.id) },
                                    label = { Text(family.name) }
                                )
                            }
                        } else {
                            uiState.models.forEach { m ->
                                FilterChip(
                                    selected = m.id == activeModelId,
                                    onClick = { onSelectModel(m.id) },
                                    label = { Text(m.name) }
                                )
                            }
                        }
                    }
                }

                // Thinking Level Section
                Text("مستوى التفكير (Effort)", style = MaterialTheme.typography.titleSmall, color = CosmicColors.Secondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableThinkingLevels.forEach { level ->
                        FilterChip(
                            selected = level.equals(activeThinkingLevel, ignoreCase = true),
                            onClick = { onSelectThinkingLevel(level) },
                            label = { Text("${formatThinkingLabel(level)} (${thinkingLevelArabicHint(level)})", fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showSessionsDialog) {
        SessionsPickerDialog(
            workspaceName = activeWorkspace?.name ?: "المشروع الحالي",
            sessions = uiState.sessions,
            currentSessionId = uiState.currentSessionId,
            onDismiss = { showSessionsDialog = false },
            onNewSession = {
                showSessionsDialog = false
                onNewSession()
            },
            onSelect = { sid ->
                showSessionsDialog = false
                onAttachSession(sid)
            },
            onCompactSession = { sid -> onCompactSession(sid) },
            onRenameSession = onRenameSession,
            onDeleteSession = onDeleteSession
        )
    }

    if (showCreateWorkspaceDialog) {
        CreateProjectDialog(
            isBusy = uiState.githubBusyAction,
            onDismiss = { showCreateWorkspaceDialog = false },
            onCreate = { cleaned, initGit, createGithubRepo, githubPrivate, githubDescription ->
                onCreateWorkspace(
                    cleaned,
                    initGit,
                    createGithubRepo,
                    githubPrivate,
                    githubDescription
                ) { ok ->
                    if (ok) showCreateWorkspaceDialog = false
                }
            }
        )
    }

    if (showImportGithubDialog) {
        ImportGitHubDialog(
            authenticated = uiState.githubAuthenticated,
            username = uiState.githubUsername,
            repos = uiState.githubRepos,
            isLoading = uiState.githubReposLoading,
            error = uiState.githubReposError,
            isBusy = uiState.githubBusyAction,
            onLoadRepos = onLoadGithubRepos,
            onImportRepo = { repoUrl, folderName ->
                onImportGithubWorkspace(repoUrl, folderName) { ok ->
                    if (ok) showImportGithubDialog = false
                }
            },
            onDismiss = { showImportGithubDialog = false }
        )
    }

    publishTargetWorkspace?.let { targetWs ->
        PublishToGitHubDialog(
            workspace = targetWs,
            isBusy = uiState.githubBusyAction,
            onDismiss = { publishTargetWorkspace = null },
            onPublish = { repoName, isPrivate, description ->
                onPublishWorkspaceToGithub(targetWs.path, repoName, isPrivate, description) { ok ->
                    if (ok) publishTargetWorkspace = null
                }
            }
        )
    }
}

private fun formatThinkingLabel(level: String): String = when (level.lowercase()) {
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "xhigh" -> "XHigh"
    "max" -> "Max"
    else -> level
}

private fun thinkingLevelArabicHint(level: String): String = when (level.lowercase()) {
    "low" -> "سريع"
    "medium" -> "متوازن"
    "high" -> "عميق"
    "xhigh" -> "عميق جداً"
    "max" -> "أقصى تفكير"
    else -> ""
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    fontScale: Float,
    onCopy: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    when (message.role) {
        ChatRole.USER -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 4.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 18.dp
                    ),
                    color = CosmicColors.Primary,
                    modifier = Modifier.widthIn(max = 310.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (14f * fontScale).sp,
                                lineHeight = (22f * fontScale).sp
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        ChatRole.AGENT -> {
            val isStderr = message.stream == "stderr" || message.isError
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isStderr) CosmicColors.Danger.copy(alpha = 0.1f) else CosmicColors.Surface
                ),
                border = BorderStroke(
                    1.dp,
                    if (isStderr) CosmicColors.Danger.copy(alpha = 0.45f) else CosmicColors.Border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isStderr) Icons.Rounded.WarningAmber else Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = if (isStderr) CosmicColors.Warning else CosmicColors.Secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isStderr) "مخرجات النظام (stderr)" else "Antigravity",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isStderr) CosmicColors.Warning else CosmicColors.Secondary
                            )
                        }
                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "نسخ الرد",
                                tint = CosmicColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (isStderr) {
                        SelectionContainer {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                color = CosmicColors.TextPrimary
                            )
                        }
                    } else {
                        MarkdownContent(
                            text = message.text,
                            fontScale = fontScale,
                            onCopyCode = onCopyCode
                        )
                    }
                }
            }
        }

        ChatRole.SYSTEM -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (message.isError) CosmicColors.Danger.copy(alpha = 0.16f) else CosmicColors.SurfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (message.isError) CosmicColors.Danger.copy(alpha = 0.5f) else CosmicColors.Border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message.isError) CosmicColors.Danger else CosmicColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun UnconfiguredOnboarding(onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Terminal,
            contentDescription = null,
            tint = CosmicColors.Secondary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "مرحباً بك في Antigravity Mobile",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "تطبيق أندرويد أصلي (بدون متصفح) يتصل بسيرفرك اللينكس عبر Tailscale.\nشغّل server/install.sh على سيرفرك ثم امسح رمز QR أو أدخل عنوان 100.x.x.x و AUTH_TOKEN في الإعدادات.",
            style = MaterialTheme.typography.bodyMedium,
            color = CosmicColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("إعداد اتصال السيرفر الآن")
        }
    }
}

@Composable
private fun EmptyChatPlaceholder(
    isConnected: Boolean,
    workspaceName: String?,
    connectionError: String?,
    agyAvailable: Boolean,
    onReconnect: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isConnected) {
                if (!workspaceName.isNullOrBlank()) "جاهز في $workspaceName" else "جاهز لاستقبال أوامرك"
            } else {
                "تعذّر الاتصال بالسيرفر"
            },
            style = MaterialTheme.typography.titleLarge,
            color = if (isConnected) CosmicColors.TextPrimary else CosmicColors.Warning
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                !connectionError.isNullOrBlank() -> connectionError
                !agyAvailable -> "السيرفر متصل، لكن أداة agy غير موجودة في PATH على السيرفر."
                isConnected -> "اكتب طلبك بالأسفل أو اختر قالباً جاهزاً. كل مشروع يحتفظ بسجل محادثاته المستقل ومحادثات agy المستمرة."
                else -> "تأكد أن تطبيق Tailscale مفعّل على جوالك وأن خدمة antigravity-bridge تعمل على السيرفر."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = CosmicColors.TextSecondary
        )
        if (!isConnected) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onReconnect, shape = RoundedCornerShape(12.dp)) {
                    Text("إعادة المحاولة")
                }
                OutlinedButton(onClick = onOpenSettings, shape = RoundedCornerShape(12.dp)) {
                    Text("الإعدادات")
                }
            }
        }
    }
}
