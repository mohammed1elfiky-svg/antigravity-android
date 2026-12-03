package com.antigravity.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun SessionsPickerDialog(
    workspaceName: String,
    sessions: List<SessionSummaryDto>,
    currentSessionId: String?,
    onDismiss: () -> Unit,
    onNewSession: () -> Unit,
    onSelect: (String) -> Unit,
    onCompactSession: (sessionId: String) -> Unit,
    onRenameSession: (sessionId: String, newTitle: String) -> Unit,
    onDeleteSession: (sessionId: String) -> Unit
) {
    var renamingSession by remember { mutableStateOf<SessionSummaryDto?>(null) }
    var deletingSession by remember { mutableStateOf<SessionSummaryDto?>(null) }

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
                                    Spacer(modifier = Modifier.width(6.dp))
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
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "#${session.sessionId}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = CosmicColors.Secondary
                                            )
                                            if (session.lastInputTokens > 0) {
                                                val ctxColor = when {
                                                    session.lastInputTokens >= 120_000 -> CosmicColors.Danger
                                                    session.lastInputTokens >= 60_000 -> CosmicColors.Warning
                                                    else -> CosmicColors.Success
                                                }
                                                val kLabel = if (session.lastInputTokens >= 1000) {
                                                    "${session.lastInputTokens / 1000}K"
                                                } else {
                                                    "${session.lastInputTokens}"
                                                }
                                                Text(
                                                    text = "• السياق: $kLabel",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = ctxColor
                                                )
                                            }
                                        }
                                        if (!session.model.isNullOrBlank()) {
                                            Text(
                                                text = session.model,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = CosmicColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (session.status != "running" && !session.agyConversationId.isNullOrBlank()) {
                                            IconButton(
                                                onClick = { onCompactSession(session.sessionId) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Compress,
                                                    contentDescription = "ضغط السياق",
                                                    tint = CosmicColors.Secondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { renamingSession = session },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "إعادة تسمية",
                                                tint = CosmicColors.TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingSession = session },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "حذف المحادثة",
                                                tint = CosmicColors.Danger,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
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

    renamingSession?.let { target ->
        var draftTitle by remember(target.sessionId) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingSession = null },
            containerColor = CosmicColors.Surface,
            title = { Text("إعادة تسمية المحادثة") },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it },
                    label = { Text("العنوان الجديد") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = draftTitle.isNotBlank(),
                    onClick = {
                        onRenameSession(target.sessionId, draftTitle.trim())
                        renamingSession = null
                    }
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renamingSession = null }) { Text("إلغاء") }
            }
        )
    }

    deletingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingSession = null },
            containerColor = CosmicColors.Surface,
            title = { Text("حذف المحادثة") },
            text = {
                Text("هل تريد حذف المحادثة '${target.title.ifBlank { "#${target.sessionId}" }}' نهائياً من السيرفر؟")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSession(target.sessionId)
                        deletingSession = null
                    }
                ) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deletingSession = null }) { Text("إلغاء") }
            }
        )
    }
}
