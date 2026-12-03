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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.PromptVariableHelper
import com.antigravity.launcher.ui.theme.CosmicColors

private const val FILTER_ALL = "الكل"
private const val FILTER_FAVORITES = "المفضلة ★"

@Composable
fun PromptsScreen(
    prompts: List<PromptTemplate>,
    isConnected: Boolean,
    onCopyPrompt: (PromptTemplate) -> Unit,
    onUseInChat: (promptId: String, resolvedText: String) -> Unit,
    onSendDirect: (promptId: String, resolvedText: String) -> Unit,
    onToggleFavorite: (PromptTemplate) -> Unit,
    onDuplicate: (PromptTemplate) -> Unit,
    onRestoreDefaults: () -> Unit,
    onEdit: (PromptTemplate) -> Unit,
    onDelete: (PromptTemplate) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FILTER_ALL) }
    var variableDialogTarget by remember { mutableStateOf<Pair<PromptTemplate, Boolean>?>(null) }

    val categories = remember(prompts) {
        val favCount = prompts.count { it.isFavorite }
        val base = mutableListOf(FILTER_ALL)
        if (favCount > 0) base.add(FILTER_FAVORITES)
        base + prompts.map { it.category }.distinct()
    }

    val filtered = remember(prompts, query, selectedCategory) {
        val q = query.trim().lowercase()
        prompts.filter { p ->
            val matchesCat = when (selectedCategory) {
                FILTER_ALL -> true
                FILTER_FAVORITES -> p.isFavorite
                else -> p.category == selectedCategory
            }
            val matchesQuery = q.isEmpty() ||
                p.title.lowercase().contains(q) ||
                p.content.lowercase().contains(q) ||
                p.category.lowercase().contains(q)
            matchesCat && matchesQuery
        }.sortedWith(
            compareByDescending<PromptTemplate> { it.isFavorite }
                .thenByDescending { it.usageCount }
        )
    }

    fun triggerPromptAction(prompt: PromptTemplate, sendImmediately: Boolean) {
        val placeholders = PromptVariableHelper.extractPlaceholders(prompt.content)
        if (placeholders.isNotEmpty()) {
            variableDialogTarget = prompt to sendImmediately
        } else {
            if (sendImmediately) {
                onSendDirect(prompt.id, prompt.content)
            } else {
                onUseInChat(prompt.id, prompt.content)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("ابحث في قوالب الأوامر...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
                    border = BorderStroke(1.dp, CosmicColors.Border),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("لا توجد قوالب مطابقة", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "اضغط على زر (+) لإضافة قالب أمر جديد، أو استخدم [اسم المتغير] داخل النص للتعبئة السريعة التلقائية.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { prompt ->
                PromptItemCard(
                    prompt = prompt,
                    isConnected = isConnected,
                    onCopyOnly = { onCopyPrompt(prompt) },
                    onUseInChat = { triggerPromptAction(prompt, sendImmediately = false) },
                    onSendDirect = { triggerPromptAction(prompt, sendImmediately = true) },
                    onToggleFavorite = { onToggleFavorite(prompt) },
                    onDuplicate = { onDuplicate(prompt) },
                    onEdit = { onEdit(prompt) },
                    onDelete = { onDelete(prompt) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = onRestoreDefaults) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إضافة القوالب الافتراضية المفقودة")
                }
            }
        }
    }

    variableDialogTarget?.let { (prompt, preferSendNow) ->
        PromptVariablesDialog(
            prompt = prompt,
            isConnected = isConnected,
            preferSendNow = preferSendNow,
            onDismiss = { variableDialogTarget = null },
            onUseInChat = { resolved ->
                variableDialogTarget = null
                onUseInChat(prompt.id, resolved)
            },
            onSendDirect = { resolved ->
                variableDialogTarget = null
                onSendDirect(prompt.id, resolved)
            }
        )
    }
}

@Composable
private fun PromptItemCard(
    prompt: PromptTemplate,
    isConnected: Boolean,
    onCopyOnly: () -> Unit,
    onUseInChat: () -> Unit,
    onSendDirect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val placeholders = remember(prompt.content) {
        PromptVariableHelper.extractPlaceholders(prompt.content)
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(
            1.dp,
            if (prompt.isFavorite) CosmicColors.Warning.copy(alpha = 0.55f) else CosmicColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (prompt.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "تثبيت بالمفضلة",
                            tint = if (prompt.isFavorite) CosmicColors.Warning else CosmicColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Row {
                    IconButton(onClick = onDuplicate, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryAdd,
                            contentDescription = "تكرار القالب",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "تعديل",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "حذف",
                            tint = CosmicColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Badges Row: Category + Smart Variables + Usage Count
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CosmicColors.SurfaceElevated
                ) {
                    Text(
                        text = prompt.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = CosmicColors.Secondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (placeholders.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CosmicColors.Primary.copy(alpha = 0.2f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = CosmicColors.PrimaryLight,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "تعبئة ذكية (${placeholders.size})",
                                fontSize = 11.sp,
                                color = CosmicColors.PrimaryLight
                            )
                        }
                    }
                }
                if (prompt.usageCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CosmicColors.SurfaceVariant
                    ) {
                        Text(
                            text = "استُخدم ×${prompt.usageCount}",
                            fontSize = 11.sp,
                            color = CosmicColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CosmicColors.Background,
                border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = prompt.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CosmicColors.TextPrimary.copy(alpha = 0.92f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyOnly,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ", modifier = Modifier.size(16.dp))
                }

                OutlinedButton(
                    onClick = onUseInChat,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("تجهيز", maxLines = 1)
                }

                Button(
                    onClick = onSendDirect,
                    enabled = isConnected,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("إرسال فوري", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PromptVariablesDialog(
    prompt: PromptTemplate,
    isConnected: Boolean,
    preferSendNow: Boolean,
    onDismiss: () -> Unit,
    onUseInChat: (String) -> Unit,
    onSendDirect: (String) -> Unit
) {
    val placeholders = remember(prompt.id, prompt.content) {
        PromptVariableHelper.extractPlaceholders(prompt.content)
    }
    val values = remember(prompt.id) { mutableStateMapOf<String, String>() }
    val resolvedText = PromptVariableHelper.applyValues(prompt.content, values)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("تعبئة متغيرات: ${prompt.title}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                placeholders.forEach { key ->
                    OutlinedTextField(
                        value = values[key] ?: "",
                        onValueChange = { values[key] = it },
                        label = { Text(key) },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onUseInChat(resolvedText) }) {
                Text("تجهيز في المحادثة")
            }
        },
        confirmButton = {
            if (isConnected && preferSendNow) {
                Button(onClick = { onSendDirect(resolvedText) }) {
                    Text("إرسال فوري")
                }
            } else if (isConnected) {
                Button(onClick = { onSendDirect(resolvedText) }) {
                    Text("إرسال فوري")
                }
            } else {
                Button(onClick = { onUseInChat(resolvedText) }) {
                    Text("تجهيز")
                }
            }
        }
    )
}
