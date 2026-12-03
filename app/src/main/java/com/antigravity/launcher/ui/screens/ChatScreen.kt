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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.data.WorkspaceDto
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun ChatScreen(
    uiState: MainUiState,
    onDraftChange: (String) -> Unit,
    onInsertSlashCommand: (String) -> Unit,
    onSend: () -> Unit,
    onCancelTask: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onNewSession: () -> Unit,
    onAttachSession: (String) -> Unit,
    onReconnect: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()
    var showWorkspaceMenu by remember { mutableStateOf(false) }
    var showSessionsDialog by remember { mutableStateOf(false) }

    val isRunning = uiState.currentSessionStatus == "running"
    val isConnected = uiState.connectionState == ConnectionState.CONNECTED

    // Auto-scroll smoothly as streaming chunks arrive
    LaunchedEffect(uiState.messages.size, uiState.messages.lastOrNull()?.text?.length) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Connection & Workspace Header Bar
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
                                contentDescription = "الجلسات النشطة",
                                tint = if (uiState.sessions.isNotEmpty()) CosmicColors.Secondary else CosmicColors.TextSecondary.copy(alpha = 0.4f)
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

                // Workspace Selector Row
                if (uiState.workspaces.isNotEmpty()) {
                    val activeWs = uiState.workspaces.firstOrNull { it.path == uiState.settings.selectedWorkspace }
                        ?: uiState.workspaces.first()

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
                                    text = activeWs.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CosmicColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!activeWs.gitBranch.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = CosmicColors.Primary.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            text = activeWs.gitBranch,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = CosmicColors.Secondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (uiState.currentSessionId != null) {
                                    Text(
                                        text = "#${uiState.currentSessionId.take(6)}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = CosmicColors.TextSecondary
                                    )
                                }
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
            sessions = uiState.sessions,
            currentSessionId = uiState.currentSessionId,
            onDismiss = { showSessionsDialog = false },
            onSelect = { sid ->
                showSessionsDialog = false
                onAttachSession(sid)
            }
        )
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
            text = if (isConnected) "جاهز لاستقبال أوامرك" else "تعذّر الاتصال بالسيرفر",
            style = MaterialTheme.typography.titleLarge,
            color = if (isConnected) CosmicColors.TextPrimary else CosmicColors.Warning
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                !connectionError.isNullOrBlank() -> connectionError
                !agyAvailable -> "السيرفر متصل، لكن أداة agy غير موجودة في PATH على السيرفر."
                isConnected -> "اكتب طلبك بالأسفل أو اختر قالباً جاهزاً. المهام تستمر في الخلفية على السيرفر حتى لو أغلقت الجوال."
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
    sessions: List<SessionSummaryDto>,
    currentSessionId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("جلسات السيرفر (Background Sessions)") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sessions, key = { it.sessionId }) { session ->
                    val isCurrent = session.sessionId == currentSessionId
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) CosmicColors.Primary.copy(alpha = 0.2f) else CosmicColors.SurfaceVariant
                        ),
                        border = BorderStroke(1.dp, if (isCurrent) CosmicColors.Primary else CosmicColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(session.sessionId) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${session.sessionId}",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = CosmicColors.Secondary
                                )
                                Text(
                                    text = session.status,
                                    fontSize = 12.sp,
                                    color = when (session.status) {
                                        "running" -> CosmicColors.Warning
                                        "completed" -> CosmicColors.Success
                                        "error" -> CosmicColors.Danger
                                        else -> CosmicColors.TextSecondary
                                    }
                                )
                            }
                            Text(
                                text = session.workspace,
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}
