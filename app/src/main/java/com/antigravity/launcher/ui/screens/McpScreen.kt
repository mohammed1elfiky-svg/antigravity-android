package com.antigravity.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.McpServerEntryDto
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun McpScreen(
    uiState: MainUiState,
    onRefresh: () -> Unit,
    onAddGithubMcp: (token: String) -> Unit,
    onSaveCustomMcp: (name: String, command: String?, args: List<String>?, url: String?, isEdit: Boolean) -> Unit,
    onToggleMcp: (name: String, disabled: Boolean) -> Unit,
    onDeleteMcp: (name: String) -> Unit,
    onOpenSettings: () -> Unit
) {
    var showGithubDialog by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<Pair<String, McpServerEntryDto>?>(null) }
    var confirmingDelete by remember { mutableStateOf<String?>(null) }

    val servers = uiState.mcpResponse?.servers.orEmpty().entries.toList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!uiState.settings.isServerConfigured) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
                    border = BorderStroke(1.dp, CosmicColors.Border),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("اربط السيرفر أولاً لإدارة خوادم MCP", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "بعد إدخال Tailscale IP و AUTH_TOKEN يمكنك إدارة ملف ~/.gemini/config/mcp_config.json مباشرة مع نسخ احتياطي .bak تلقائي.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CosmicColors.TextSecondary
                        )
                        Button(onClick = onOpenSettings, shape = RoundedCornerShape(12.dp)) {
                            Text("فتح الإعدادات")
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // Quick GitHub MCP Template Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CosmicColors.SurfaceVariant),
                border = BorderStroke(1.dp, CosmicColors.Primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Extension, contentDescription = null, tint = CosmicColors.Secondary)
                            Text("قالب GitHub MCP الجاهز", style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                        }
                    }

                    Text(
                        text = "أضف خادم GitHub MCP الرسمي بضغطة زر مع أخذ نسخة احتياطية (.bak) تلقائياً وإخفاء الأسرار عند العرض.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showGithubDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("إضافة GitHub MCP")
                        }
                        OutlinedButton(
                            onClick = {
                                editingServer = null
                                showCustomDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("خادم MCP مخصص")
                        }
                    }
                }
            }
        }

        // Backup & Config Path Info
        uiState.mcpResponse?.let { info ->
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = CosmicColors.Success,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (info.backupPath != null) {
                            "نسخة احتياطية .bak متوفرة • ${info.configPath}"
                        } else {
                            info.configPath
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (uiState.mcpLoading) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = CosmicColors.Secondary)
                }
            }
        }

        if (!uiState.mcpError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CosmicColors.Danger.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.mcpError,
                        color = CosmicColors.Danger,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (servers.isEmpty() && !uiState.mcpLoading) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
                    border = BorderStroke(1.dp, CosmicColors.Border),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("لا توجد خوادم MCP مضافة حالياً", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "استخدم قالب GitHub الجاهز بالأعلى أو أضف خادم MCP مخصص.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(servers, key = { it.key }) { (name, entry) ->
                McpServerCard(
                    name = name,
                    entry = entry,
                    onToggleEnabled = { enabled -> onToggleMcp(name, !enabled) },
                    onEdit = {
                        editingServer = name to entry
                        showCustomDialog = true
                    },
                    onDelete = { confirmingDelete = name }
                )
            }
        }
    }

    if (showGithubDialog) {
        GithubMcpDialog(
            onDismiss = { showGithubDialog = false },
            onConfirm = { token ->
                showGithubDialog = false
                onAddGithubMcp(token)
            }
        )
    }

    if (showCustomDialog) {
        val editing = editingServer
        CustomMcpDialog(
            initialName = editing?.first,
            initialEntry = editing?.second,
            onDismiss = {
                showCustomDialog = false
                editingServer = null
            },
            onConfirm = { name, cmd, args, url ->
                val isEdit = editing != null
                showCustomDialog = false
                editingServer = null
                onSaveCustomMcp(name, cmd, args, url, isEdit)
            }
        )
    }

    confirmingDelete?.let { nameToDelete ->
        AlertDialog(
            onDismissRequest = { confirmingDelete = null },
            containerColor = CosmicColors.Surface,
            title = { Text("حذف خادم MCP") },
            text = { Text("هل تريد حذف '$nameToDelete'؟ سيتم حفظ نسخة احتياطية (.bak) تلقائياً قبل الحذف.") },
            confirmButton = {
                Button(onClick = {
                    confirmingDelete = null
                    onDeleteMcp(nameToDelete)
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun McpServerCard(
    name: String,
    entry: McpServerEntryDto,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val summary = when {
        !entry.command.isNullOrBlank() -> "${entry.command} ${entry.args.joinToString(" ")}".trim()
        !entry.serverUrl.isNullOrBlank() -> entry.serverUrl
        !entry.url.isNullOrBlank() -> entry.url
        else -> "MCP Server"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(
            1.dp,
            if (entry.disabled) CosmicColors.Border.copy(alpha = 0.5f) else CosmicColors.Border
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (entry.disabled) 0.68f else 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.disabled) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CosmicColors.Warning.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "معطّل",
                                fontSize = 10.sp,
                                color = CosmicColors.Warning,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Switch(
                    checked = !entry.disabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            Text(
                text = summary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = CosmicColors.Secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (entry.env.isNotEmpty()) {
                    Text(
                        text = "البيئة: ${entry.env.entries.joinToString(", ") { "${it.key}=${it.value}" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "تعديل",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "حذف",
                            tint = CosmicColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GithubMcpDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var token by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("إعداد GitHub MCP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "أدخل GitHub Personal Access Token وسيقوم السيرفر بإضافة خادم GitHub MCP الرسمي تلقائياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("GITHUB_PERSONAL_ACCESS_TOKEN") },
                    placeholder = { Text("ghp_...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = token.isNotBlank(), onClick = { onConfirm(token) }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun CustomMcpDialog(
    initialName: String? = null,
    initialEntry: McpServerEntryDto? = null,
    onDismiss: () -> Unit,
    onConfirm: (name: String, command: String?, args: List<String>?, url: String?) -> Unit
) {
    val isEditMode = initialName != null && initialEntry != null
    val initialRemote = initialEntry != null && initialEntry.command.isNullOrBlank() &&
        (!initialEntry.serverUrl.isNullOrBlank() || !initialEntry.url.isNullOrBlank())

    var isRemote by remember(initialName) { mutableStateOf(initialRemote) }
    var name by remember(initialName) { mutableStateOf(initialName ?: "") }
    var command by remember(initialName) { mutableStateOf(initialEntry?.command ?: "npx") }
    var argsText by remember(initialName) { mutableStateOf(initialEntry?.args?.joinToString(" ").orEmpty()) }
    var url by remember(initialName) { mutableStateOf(initialEntry?.serverUrl ?: initialEntry?.url ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text(if (isEditMode) "تعديل خادم MCP" else "إضافة خادم MCP مخصص") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isRemote,
                        onClick = { isRemote = false },
                        label = { Text("أمر محلي (stdio)") }
                    )
                    FilterChip(
                        selected = isRemote,
                        onClick = { isRemote = true },
                        label = { Text("رابط HTTP") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (!isEditMode) name = it },
                    enabled = !isEditMode,
                    label = { Text("اسم الخادم (إنجليزي بدون مسافات)") },
                    placeholder = { Text("my_mcp") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isRemote) {
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text("الأمر (Command)") },
                        placeholder = { Text("npx أو python3") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = argsText,
                        onValueChange = { argsText = it },
                        label = { Text("المعاملات (مفصولة بمسافة)") },
                        placeholder = { Text("-y @modelcontextprotocol/server-filesystem /path") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("رابط خادم MCP") },
                        placeholder = { Text("https://example.com/mcp") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && ((!isRemote && command.isNotBlank()) || (isRemote && url.isNotBlank())),
                onClick = {
                    if (isRemote) {
                        onConfirm(name, null, null, url)
                    } else {
                        val parsedArgs = argsText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                        onConfirm(name, command, parsedArgs, null)
                    }
                }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
