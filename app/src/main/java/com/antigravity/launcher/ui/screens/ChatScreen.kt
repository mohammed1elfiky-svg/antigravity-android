package com.antigravity.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.QuotaBucketDto
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.data.UsageResponse
import com.antigravity.launcher.data.WorkspaceDto
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlin.math.roundToInt

@Composable
fun ChatScreen(
    uiState: MainUiState,
    onDraftChange: (String) -> Unit,
    onInsertSlashCommand: (String) -> Unit,
    onSend: () -> Unit,
    onCancelTask: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectThinkingLevel: (String) -> Unit,
    onRefreshUsage: () -> Unit,
    onNewSession: () -> Unit,
    onAttachSession: (String) -> Unit,
    onReconnect: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()
    var showWorkspaceMenu by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showThinkingMenu by remember { mutableStateOf(false) }
    var showSessionsDialog by remember { mutableStateOf(false) }
    var showUsageDialog by remember { mutableStateOf(false) }

    val isRunning = uiState.currentSessionStatus == "running"
    val isConnected = uiState.connectionState == ConnectionState.CONNECTED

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

    // Auto-scroll smoothly as streaming chunks arrive
    LaunchedEffect(uiState.messages.size, uiState.messages.lastOrNull()?.text?.length) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Connection, Quota, Workspace, Model & Thinking Header Bar
        Surface(
            color = CosmicColors.Surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ConnectionBadge(
                        state = uiState.connectionState,
                        host = uiState.settings.serverHost,
                        port = uiState.settings.serverPort,
                        message = uiState.connectionMessage
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showSessionsDialog = true },
                            enabled = uiState.sessions.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = "محادثات المشروع",
                                tint = if (uiState.sessions.isNotEmpty()) {
                                    CosmicColors.Secondary
                                } else {
                                    CosmicColors.TextSecondary.copy(alpha = 0.4f)
                                }
                            )
                        }
                        IconButton(onClick = onNewSession) {
                            Icon(
                                imageVector = Icons.Rounded.AddComment,
                                contentDescription = "محادثة جديدة",
                                tint = CosmicColors.TextPrimary
                            )
                        }
                        IconButton(onClick = onReconnect) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "إعادة الاتصال",
                                tint = CosmicColors.TextPrimary
                            )
                        }
                    }
                }

                // Compact Usage Quota Strip (5-Hour + Weekly)
                if (uiState.settings.isServerConfigured && uiState.usage != null) {
                    CompactUsageStrip(
                        usage = uiState.usage,
                        isLoading = uiState.usageLoading,
                        onOpenDetails = { showUsageDialog = true },
                        onRefresh = onRefreshUsage
                    )
                }

                // Workspace Selector Row
                if (uiState.workspaces.isNotEmpty() && activeWorkspace != null) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CosmicColors.SurfaceVariant,
                            border = BorderStroke(1.dp, CosmicColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showWorkspaceMenu = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = CosmicColors.Secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = activeWorkspace.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CosmicColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!activeWorkspace.gitBranch.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = CosmicColors.Primary.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            text = activeWorkspace.gitBranch,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = CosmicColors.Secondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = CosmicColors.SurfaceElevated
                                ) {
                                    Text(
                                        text = if (uiState.currentSessionId != null) {
                                            "#${uiState.currentSessionId.take(6)}"
                                        } else {
                                            "${uiState.sessions.size} محادثة"
                                        },
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = CosmicColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    tint = CosmicColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showWorkspaceMenu,
                            onDismissRequest = { showWorkspaceMenu = false }
                        ) {
                            uiState.workspaces.forEach { ws: WorkspaceDto ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(ws.name, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = ws.path,
                                                fontSize = 11.sp,
                                                color = CosmicColors.TextSecondary
                                            )
                                        }
                                    },
                                    onClick = {
                                        showWorkspaceMenu = false
                                        onSelectWorkspace(ws.path)
                                    }
                                )
                            }
                        }
                    }
                }

                // Model & Thinking Level Selector Row
                if (uiState.settings.isServerConfigured) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Model Picker
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CosmicColors.SurfaceVariant,
                                border = BorderStroke(1.dp, CosmicColors.Border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showModelMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = CosmicColors.Tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = activeModelLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CosmicColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = null,
                                        tint = CosmicColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showModelMenu,
                                onDismissRequest = { showModelMenu = false }
                            ) {
                                if (uiState.modelFamilies.isNotEmpty()) {
                                    uiState.modelFamilies.forEach { family: AgyModelFamilyDto ->
                                        val selected = activeFamily?.id == family.id
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = family.name,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) CosmicColors.Secondary else CosmicColors.TextPrimary
                                                    )
                                                    val levelsText = if (family.variants.isNotEmpty()) {
                                                        family.thinkingLevels.joinToString(" • ") { formatThinkingLabel(it) }
                                                    } else {
                                                        family.defaultModelId
                                                    }
                                                    Text(
                                                        text = levelsText,
                                                        fontSize = 11.sp,
                                                        color = CosmicColors.TextSecondary
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showModelMenu = false
                                                onSelectModel(family.id)
                                            }
                                        )
                                    }
                                } else if (uiState.models.isNotEmpty()) {
                                    uiState.models.forEach { model ->
                                        DropdownMenuItem(
                                            text = { Text(model.name) },
                                            onClick = {
                                                showModelMenu = false
                                                onSelectModel(model.id)
                                            }
                                        )
                                    }
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("جارٍ تحميل الموديلات...") },
                                        onClick = { showModelMenu = false }
                                    )
                                }
                            }
                        }

                        // Thinking Level Picker
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CosmicColors.Primary.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, CosmicColors.Primary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showThinkingMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = CosmicColors.PrimaryLight,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = formatThinkingLabel(activeThinkingLevel),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CosmicColors.TextPrimary,
                                        maxLines = 1
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = null,
                                        tint = CosmicColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showThinkingMenu,
                                onDismissRequest = { showThinkingMenu = false }
                            ) {
                                availableThinkingLevels.forEach { level ->
                                    val selected = level.equals(activeThinkingLevel, ignoreCase = true)
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = formatThinkingLabel(level),
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (selected) CosmicColors.Secondary else CosmicColors.TextPrimary
                                                )
                                                Text(
                                                    text = thinkingLevelArabicHint(level),
                                                    fontSize = 11.sp,
                                                    color = CosmicColors.TextSecondary
                                                )
                                            }
                                        },
                                        onClick = {
                                            showThinkingMenu = false
                                            onSelectThinkingLevel(level)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Main Chat Area / Onboarding
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!uiState.settings.isServerConfigured) {
                UnconfiguredOnboarding(onOpenSettings = onOpenSettings)
            } else if (uiState.messages.isEmpty()) {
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ChatBubble(
                            message = msg,
                            onCopy = { onCopyMessage(msg.text) }
                        )
                    }

                    if (isRunning) {
                        item {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = CosmicColors.Secondary
                                )
                                Text(
                                    text = "Antigravity يعمل على السيرفر... (يستمر في الخلفية حتى لو أغلقت الشاشة)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CosmicColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Slash Commands Strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(CosmicColors.Background)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(DefaultData.slashCommands, key = { it.command }) { cmd ->
                AssistChip(
                    onClick = { onInsertSlashCommand(cmd.command) },
                    label = {
                        Text(
                            text = cmd.command.trim(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = CosmicColors.Surface,
                        labelColor = CosmicColors.Secondary
                    ),
                    border = BorderStroke(1.dp, CosmicColors.Border)
                )
            }
        }

        // 4. Composer Bar
        Surface(
            color = CosmicColors.Surface,
            border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.composerDraft,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            text = if (isConnected) "اكتب مهمتك لـ Antigravity..." else "اتصل بالسيرفر أولاً...",
                            maxLines = 1
                        )
                    },
                    maxLines = 5,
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
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "إيقاف المهمة")
                    }
                } else {
                    FilledIconButton(
                        onClick = onSend,
                        enabled = isConnected && uiState.composerDraft.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = CosmicColors.Primary,
                            contentColor = Color.White,
                            disabledContainerColor = CosmicColors.SurfaceVariant,
                            disabledContentColor = CosmicColors.TextSecondary
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال")
                    }
                }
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
            }
        )
    }

    if (showUsageDialog && uiState.usage != null) {
        UsageDetailsDialog(
            usage = uiState.usage,
            isLoading = uiState.usageLoading,
            onRefresh = onRefreshUsage,
            onDismiss = { showUsageDialog = false }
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
    "low" -> "سريع وخفيف"
    "medium" -> "متوازن"
    "high" -> "تفكير عميق"
    "xhigh" -> "عميق جداً"
    "max" -> "أقصى تفكير"
    else -> ""
}

private fun quotaColor(remainingPercent: Double): Color = when {
    remainingPercent >= 50.0 -> CosmicColors.Success
    remainingPercent >= 20.0 -> CosmicColors.Warning
    else -> CosmicColors.Danger
}

@Composable
private fun CompactUsageStrip(
    usage: UsageResponse,
    isLoading: Boolean,
    onOpenDetails: () -> Unit,
    onRefresh: () -> Unit
) {
    val summary = usage.summary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CosmicColors.Background.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onOpenDetails() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DataUsage,
                contentDescription = null,
                tint = CosmicColors.Secondary,
                modifier = Modifier.size(15.dp)
            )

            if (usage.isLiveQuota && summary != null) {
                val fiveH = summary.fiveHourRemainingPercent ?: 100.0
                val weekly = summary.weeklyRemainingPercent ?: 100.0

                UsageMiniPill(
                    label = "5س",
                    percent = fiveH,
                    modifier = Modifier.weight(1f)
                )
                UsageMiniPill(
                    label = "أسبوعي",
                    percent = weekly,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val fiveReq = usage.localTracking.fiveHourWindow.requests
                val weekReq = usage.localTracking.weeklyWindow.requests
                Text(
                    text = "تتبع محلي • 5س: $fiveReq طلب • أسبوعي: $weekReq طلب",
                    style = MaterialTheme.typography.labelSmall,
                    color = CosmicColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = CosmicColors.Secondary
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "تحديث الحصة",
                    tint = CosmicColors.TextSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onRefresh() }
                )
            }
        }
    }
}

@Composable
private fun UsageMiniPill(
    label: String,
    percent: Double,
    modifier: Modifier = Modifier
) {
    val color = quotaColor(percent)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = "$label:",
            fontSize = 11.sp,
            color = CosmicColors.TextSecondary
        )
        Text(
            text = "${percent.roundToInt()}%",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = color
        )
        LinearProgressIndicator(
            progress = { (percent / 100.0).toFloat().coerceIn(0f, 1f) },
            color = color,
            trackColor = CosmicColors.SurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun UsageDetailsDialog(
    usage: UsageResponse,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("حصة الاستخدام (Quota)")
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (usage.isLiveQuota && usage.groups.isNotEmpty()) {
                    items(usage.groups) { group ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CosmicColors.SurfaceVariant),
                            border = BorderStroke(1.dp, CosmicColors.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CosmicColors.Secondary
                                )
                                group.fiveHour?.let { bucket ->
                                    QuotaBucketRow(title = "حد الـ 5 ساعات (متبقي)", bucket = bucket)
                                }
                                group.weekly?.let { bucket ->
                                    QuotaBucketRow(title = "الحد الأسبوعي (متبقي)", bucket = bucket)
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CosmicColors.SurfaceVariant),
                        border = BorderStroke(1.dp, CosmicColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "تتبع الجسر المحلي (الطلبات والتوكنز)",
                                style = MaterialTheme.typography.labelLarge,
                                color = CosmicColors.TextPrimary
                            )
                            val w5 = usage.localTracking.fiveHourWindow
                            val ww = usage.localTracking.weeklyWindow
                            Text(
                                text = "آخر 5 ساعات: ${w5.requests} طلب • ${w5.totalTokens} توكن",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                            Text(
                                text = "آخر 7 أيام: ${ww.requests} طلب • ${ww.totalTokens} توكن",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                            if (usage.note.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = usage.note,
                                    fontSize = 11.sp,
                                    color = CosmicColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onRefresh) { Text("تحديث الآن") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@Composable
private fun QuotaBucketRow(title: String, bucket: QuotaBucketDto) {
    val color = quotaColor(bucket.remainingPercent)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, style = MaterialTheme.typography.bodySmall, color = CosmicColors.TextPrimary)
            Text(
                text = "${bucket.remainingPercent.roundToInt()}%",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { bucket.remainingFraction.toFloat().coerceIn(0f, 1f) },
            color = color,
            trackColor = CosmicColors.Background,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
        if (!bucket.resetTime.isNullOrBlank()) {
            Text(
                text = "التجديد: ${bucket.resetTime.replace("T", " ").removeSuffix("Z")} UTC",
                fontSize = 11.sp,
                color = CosmicColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ConnectionBadge(
    state: ConnectionState,
    host: String,
    port: Int,
    message: String?
) {
    val (dotColor, label) = when (state) {
        ConnectionState.CONNECTED -> CosmicColors.Success to "متصل • $host:$port"
        ConnectionState.CONNECTING -> CosmicColors.Warning to "جارٍ الاتصال..."
        ConnectionState.ERROR -> CosmicColors.Danger to (message?.take(32) ?: "خطأ في الاتصال")
        ConnectionState.DISCONNECTED -> CosmicColors.Warning to "غير متصل"
        ConnectionState.UNCONFIGURED -> CosmicColors.TextSecondary to "لم يتم ربط السيرفر بعد"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = CosmicColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 210.dp)
        )
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    onCopy: () -> Unit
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
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        ChatRole.AGENT -> {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
                border = BorderStroke(1.dp, CosmicColors.Border),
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
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = CosmicColors.Secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Antigravity",
                                style = MaterialTheme.typography.labelMedium,
                                color = CosmicColors.Secondary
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

                    SelectionContainer {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 20.sp
                            ),
                            color = CosmicColors.TextPrimary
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
            text = "تطبيق أندرويد أصلي (بدون متصفح) يتصل بسيرفرك اللينكس عبر Tailscale.\nشغّل server/install.sh على سيرفرك ثم أدخل عنوان 100.x.x.x و AUTH_TOKEN في الإعدادات.",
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

@Composable
private fun SessionsPickerDialog(
    workspaceName: String,
    sessions: List<SessionSummaryDto>,
    currentSessionId: String?,
    onDismiss: () -> Unit,
    onNewSession: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("محادثات $workspaceName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "تُعرض محادثات المشروع المختار فقط (${sessions.size})",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )
                HorizontalDivider(color = CosmicColors.Border)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sessions, key = { it.sessionId }) { session ->
                        val isCurrent = session.sessionId == currentSessionId
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) {
                                    CosmicColors.Primary.copy(alpha = 0.2f)
                                } else {
                                    CosmicColors.SurfaceVariant
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) CosmicColors.Primary else CosmicColors.Border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(session.sessionId) }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = session.title.ifBlank { "#${session.sessionId}" },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CosmicColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = session.status,
                                        fontSize = 11.sp,
                                        color = when (session.status) {
                                            "running" -> CosmicColors.Warning
                                            "completed" -> CosmicColors.Success
                                            "error" -> CosmicColors.Danger
                                            else -> CosmicColors.TextSecondary
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "#${session.sessionId}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = CosmicColors.Secondary
                                    )
                                    if (!session.model.isNullOrBlank()) {
                                        Text(
                                            text = session.model,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = CosmicColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onNewSession) { Text("محادثة جديدة") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}
