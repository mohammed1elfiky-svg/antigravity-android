package com.antigravity.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.ui.theme.CosmicColors
import java.util.UUID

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
                    placeholder = { Text("مثال: راجع [اسم الملف] وأصلح {{المشكلة}}") },
                    supportingText = contentError?.let { err -> { Text(err) } }
                        ?: { Text("تلميح: استخدم [المتغير] أو {{المتغير}} للتعبئة الذكية قبل الإرسال") },
                    minLines = 4,
                    maxLines = 8,
                    isError = contentError != null,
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
                            content = trimmedContent,
                            isFavorite = initial?.isFavorite ?: false,
                            usageCount = initial?.usageCount ?: 0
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
                    text = "الصق نص النسخة الاحتياطية الذي صدّرته سابقاً لاستعادة إعداداتك وقوالبك.",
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

@Composable
fun QuickPairDialog(
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    var uriText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CosmicColors.Surface,
        title = { Text("لصق رابط الربط السريع") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "الصق رابط antigravity://connect?... الذي طبعه سكربت install.sh --show-qr على سيرفرك اللينكس.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )
                OutlinedTextField(
                    value = uriText,
                    onValueChange = { uriText = it },
                    label = { Text("رابط الربط أو JSON") },
                    placeholder = { Text("antigravity://connect?host=100.x.x.x&port=8765&token=...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = uriText.isNotBlank(),
                onClick = { onApply(uriText) }
            ) {
                Text("ربط واتصال")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
