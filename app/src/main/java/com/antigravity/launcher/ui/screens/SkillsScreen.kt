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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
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
import com.antigravity.launcher.data.SkillDto
import com.antigravity.launcher.data.SkillTemplateDto
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun SkillsScreen(
    uiState: MainUiState,
    onRefresh: () -> Unit,
    onInstallTemplate: (templateKey: String, scope: String) -> Unit,
    onSaveSkill: (name: String, description: String, content: String, scope: String, isEdit: Boolean) -> Unit,
    onToggleSkill: (scope: String, name: String, enabled: Boolean) -> Unit,
    onDeleteSkill: (scope: String, name: String) -> Unit,
    onUseSkillInChat: (SkillDto) -> Unit,
    onOpenSettings: () -> Unit
) {
    var scopeFilter by remember { mutableStateOf("all") } // all | global | workspace
    var installScope by remember { mutableStateOf("global") }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingSkill by remember { mutableStateOf<SkillDto?>(null) }
    var confirmingDelete by remember { mutableStateOf<SkillDto?>(null) }

    val hasWorkspace = uiState.settings.selectedWorkspace.isNotBlank()
    val allSkills = uiState.skillsResponse?.skills.orEmpty()
    val filteredSkills = remember(allSkills, scopeFilter) {
        when (scopeFilter) {
            "global" -> allSkills.filter { it.scope == "global" }
            "workspace" -> allSkills.filter { it.scope == "workspace" }
            else -> allSkills
        }
    }
    val templates = uiState.skillsResponse?.templates.orEmpty().values.toList()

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
                        Text("اربط السيرفر أولاً لإدارة السكيلات (Skills)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "بعد الربط يمكنك إنشاء وتفعيل سكيلات Antigravity الرسمية (SKILL.md) سواءً على مستوى السيرفر بالكامل أو داخل المشروع الحالي.",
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

        // Quick Install & Create Header Card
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
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = CosmicColors.Secondary)
                            Text("سكيلات Antigravity (SKILL.md)", style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                        }
                    }

                    Text(
                        text = "السكيلات تعلّم Antigravity إجراءات وأساليب عمل مخصصة تلقائياً (~/.gemini/config/skills أو .agents/skills داخل مشروعك).",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = installScope == "global",
                            onClick = { installScope = "global" },
                            leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("عامة (كل المشاريع)") }
                        )
                        FilterChip(
                            selected = installScope == "workspace",
                            enabled = hasWorkspace,
                            onClick = { installScope = "workspace" },
                            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("المشروع الحالي") }
                        )
                    }

                    if (templates.isNotEmpty()) {
                        Text(
                            text = "تثبيت سريع من القوالب الجاهزة:",
                            style = MaterialTheme.typography.labelMedium,
                            color = CosmicColors.TextSecondary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(templates, key = { it.name }) { tpl: SkillTemplateDto ->
                                OutlinedButton(
                                    onClick = { onInstallTemplate(tpl.name, installScope) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tpl.title.ifBlank { tpl.name })
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            editingSkill = null
                            showEditorDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إنشاء سكيل مخصص جديد")
                    }
                }
            }
        }

        // Scope Filter Row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = scopeFilter == "all",
                    onClick = { scopeFilter = "all" },
                    label = { Text("الكل (${allSkills.size})") }
                )
                FilterChip(
                    selected = scopeFilter == "global",
                    onClick = { scopeFilter = "global" },
                    label = { Text("عامة (${allSkills.count { it.scope == "global" }})") }
                )
                FilterChip(
                    selected = scopeFilter == "workspace",
                    onClick = { scopeFilter = "workspace" },
                    label = { Text("المشروع (${allSkills.count { it.scope == "workspace" }})") }
                )
            }
        }

        if (uiState.skillsLoading) {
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

        if (!uiState.skillsError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CosmicColors.Danger.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.skillsError,
                        color = CosmicColors.Danger,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (filteredSkills.isEmpty() && !uiState.skillsLoading) {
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
                        Text("لا توجد سكيلات في هذا النطاق حالياً", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "ثبّت أحد السكيلات الجاهزة بالأعلى بضغطة زر أو أنشئ سكيل مخصص لتعليم الوكيل خطوات عملك.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredSkills, key = { "${it.scope}:${it.name}" }) { skill ->
                SkillItemCard(
                    skill = skill,
                    onToggle = { enabled -> onToggleSkill(skill.scope, skill.folderName.ifBlank { skill.name }, enabled) },
                    onUseInChat = { onUseSkillInChat(skill) },
                    onEdit = {
                        editingSkill = skill
                        showEditorDialog = true
                    },
                    onDelete = { confirmingDelete = skill }
                )
            }
        }
    }

    if (showEditorDialog) {
        SkillEditorDialog(
            initial = editingSkill,
            defaultScope = installScope,
            canUseWorkspace = hasWorkspace,
            onDismiss = {
                showEditorDialog = false
                editingSkill = null
            },
            onSave = { name, desc, content, scope ->
                val isEdit = editingSkill != null
                showEditorDialog = false
                editingSkill = null
                onSaveSkill(name, desc, content, scope, isEdit)
            }
        )
    }

    confirmingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingDelete = null },
            containerColor = CosmicColors.Surface,
            title = { Text("حذف السكيل") },
            text = { Text("هل تريد حذف السكيل '${target.name}' نهائياً من السيرفر؟") },
            confirmButton = {
                Button(onClick = {
                    val del = target
                    confirmingDelete = null
                    onDeleteSkill(del.scope, del.folderName.ifBlank { del.name })
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun SkillItemCard(
    skill: SkillDto,
    onToggle: (Boolean) -> Unit,
    onUseInChat: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (skill.enabled) 1f else 0.65f)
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
                        text = skill.name,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        color = CosmicColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (skill.scope == "workspace") {
                            CosmicColors.Primary.copy(alpha = 0.22f)
                        } else {
                            CosmicColors.SurfaceElevated
                        }
                    ) {
                        Text(
                            text = if (skill.scope == "workspace") "المشروع" else "عام",
                            fontSize = 10.sp,
                            color = if (skill.scope == "workspace") CosmicColors.PrimaryLight else CosmicColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Switch(checked = skill.enabled, onCheckedChange = onToggle)
            }

            if (skill.description.isNotBlank()) {
                Text(
                    text = skill.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (skill.content.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CosmicColors.Background,
                    border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = skill.content,
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = onUseInChat,
                    enabled = skill.enabled,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تفعيل في المحادثة")
                }

                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = "تعديل", tint = CosmicColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = CosmicColors.Danger, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillEditorDialog(
    initial: SkillDto?,
    defaultScope: String,
    canUseWorkspace: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, content: String, scope: String) -> Unit
) {
    val isEdit = initial != null
    var scope by remember(initial) { mutableStateOf(initial?.scope ?: defaultScope) }
    var name by remember(initial) { mutableStateOf(initial?.folderName?.ifBlank { initial.name } ?: "") }
    var description by remember(initial) { mutableStateOf(initial?.description ?: "") }
    var content by remember(initial) { mutableStateOf(initial?.content ?: "# خطوات العمل\n\n1. \n2. ") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text(if (isEdit) "تعديل السكيل" else "إنشاء سكيل جديد (SKILL.md)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isEdit) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = scope == "global",
                            onClick = { scope = "global" },
                            label = { Text("عامة (كل المشاريع)") }
                        )
                        FilterChip(
                            selected = scope == "workspace",
                            enabled = canUseWorkspace,
                            onClick = { scope = "workspace" },
                            label = { Text("المشروع الحالي") }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (!isEdit) name = it.lowercase().replace(" ", "-") },
                    enabled = !isEdit,
                    label = { Text("اسم السكيل (إنجليزي صغير مع -)") },
                    placeholder = { Text("my-deploy-skill") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("الوصف (متى يستخدم الوكيل هذا السكيل؟)") },
                    placeholder = { Text("استخدم هذا السكيل عند مراجعة الكود أو تجهيز النشر...") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("تعليمات السكيل (Markdown)") },
                    minLines = 5,
                    maxLines = 10,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && description.isNotBlank() && content.isNotBlank(),
                onClick = { onSave(name.trim(), description.trim(), content.trim(), scope) }
            ) { Text("حفظ السكيل") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
