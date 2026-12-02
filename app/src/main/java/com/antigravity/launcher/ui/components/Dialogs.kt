package com.antigravity.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.ui.theme.CosmicColors
import java.util.UUID

@Composable
fun ShortcutEditorDialog(
    initial: ProjectShortcut?,
    prefilledUrl: String? = null,
    onDismiss: () -> Unit,
    onSave: (ProjectShortcut) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: prefilledUrl ?: "https://antigravity.google") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var pinned by remember { mutableStateOf(initial?.pinned ?: true) }
    var colorIndex by remember { mutableIntStateOf(initial?.colorIndex ?: 0) }
    var urlError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = {
            Text(
                text = if (initial == null) "إضافة اختصار مشروع" else "تعديل الاختصار",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم المشروع أو المحادثة") },
                    placeholder = { Text("مثال: تطبيق المتجر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlError = null
                    },
                    label = { Text("الرابط (URL)") },
                    placeholder = { Text("https://antigravity.google/...") },
                    singleLine = true,
                    isError = urlError != null,
                    supportingText = urlError?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("ملاحظة قصيرة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("تثبيت في الشاشة الرئيسية", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = pinned, onCheckedChange = { pinned = it })
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "لون الوسم",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CosmicColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CosmicColors.TagPalette.forEachIndexed { index, color ->
                            val selected = index == colorIndex
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) Color.White else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { colorIndex = index }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = UrlUtils.normalizeUrl(url)
                    if (normalized == null) {
                        urlError = "يرجى إدخال رابط صحيح (مثال: antigravity.google)"
                        return@Button
                    }
                    val cleanTitle = title.trim().ifEmpty { UrlUtils.displayLabel(normalized) }
                    onSave(
                        ProjectShortcut(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            title = cleanTitle,
                            url = normalized,
                            note = note.trim(),
                            pinned = pinned,
                            colorIndex = colorIndex
                        )
                    )
                }
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PromptEditorDialog(
    initial: PromptTemplate?,
    onDismiss: () -> Unit,
    onSave: (PromptTemplate) -> Unit
) {
    val suggestedCategories = listOf("تطوير", "إصلاح", "مراجعة", "تصميم", "أتمتة", "عام")
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "تطوير") }
    var content by remember { mutableStateOf(initial?.content ?: "") }
    var contentError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = {
            Text(
                text = if (initial == null) "إضافة قالب أمر جديد" else "تعديل قالب الأمر",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("عنوان القالب") },
                    placeholder = { Text("مثال: إضافة شاشة جديدة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Text(
                    text = "التصنيف",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CosmicColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    suggestedCategories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }

                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        contentError = null
                    },
                    label = { Text("نص الأمر (Prompt)") },
                    placeholder = { Text("اكتب النص الذي تريد نسخه سريعاً...") },
                    minLines = 4,
                    maxLines = 8,
                    isError = contentError != null,
                    supportingText = contentError?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedContent = content.trim()
                    if (trimmedContent.isEmpty()) {
                        contentError = "يرجى كتابة نص القالب"
                        return@Button
                    }
                    val trimmedTitle = title.trim().ifEmpty { trimmedContent.take(28) }
                    onSave(
                        PromptTemplate(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            title = trimmedTitle,
                            category = category.ifBlank { "عام" },
                            content = trimmedContent
                        )
                    )
                }
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun ImportBackupDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var jsonText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("استعادة نسخة احتياطية (JSON)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "الصق نص النسخة الاحتياطية الذي صدّرته سابقاً لاستعادة مشاريعك وقوالبك.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CosmicColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("بيانات JSON") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = jsonText.isNotBlank(),
                onClick = { onImport(jsonText) }
            ) {
                Text("استعادة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
