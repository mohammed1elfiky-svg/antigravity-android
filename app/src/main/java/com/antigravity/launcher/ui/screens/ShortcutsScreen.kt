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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun ShortcutsScreen(
    shortcuts: List<ProjectShortcut>,
    onLaunchUrl: (String) -> Unit,
    onEdit: (ProjectShortcut) -> Unit,
    onTogglePin: (ProjectShortcut) -> Unit,
    onShare: (ProjectShortcut) -> Unit,
    onDelete: (ProjectShortcut) -> Unit
) {
    var query by remember { mutableStateOf("") }

    val filtered = remember(shortcuts, query) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) {
            shortcuts
        } else {
            shortcuts.filter {
                it.title.lowercase().contains(q) ||
                    it.url.lowercase().contains(q) ||
                    it.note.lowercase().contains(q)
            }
        }
        list.sortedByDescending { it.pinned }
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
                placeholder = { Text("ابحث في المشاريع والروابط...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Text(
                text = "تلميح: يمكنك مشاركة أي رابط من متصفح Chrome واختيار تطبيق Antigravity لحفظه هنا مباشرة.",
                style = MaterialTheme.typography.bodySmall,
                color = CosmicColors.TextSecondary
            )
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
                        Text("لا توجد نتائج", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "اضغط على زر (+) بالأسفل لإضافة مشروع أو محادثة جديدة.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { shortcut ->
                ShortcutItemCard(
                    shortcut = shortcut,
                    onOpen = { onLaunchUrl(shortcut.url) },
                    onEdit = { onEdit(shortcut) },
                    onTogglePin = { onTogglePin(shortcut) },
                    onShare = { onShare(shortcut) },
                    onDelete = { onDelete(shortcut) }
                )
            }
        }
    }
}

@Composable
private fun ShortcutItemCard(
    shortcut: ProjectShortcut,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = CosmicColors.TagPalette[shortcut.colorIndex.mod(CosmicColors.TagPalette.size)]

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shortcut.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = UrlUtils.displayLabel(shortcut.url),
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "فتح",
                    tint = CosmicColors.Secondary
                )
            }

            if (shortcut.note.isNotBlank()) {
                Text(
                    text = shortcut.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CosmicColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = if (shortcut.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = "تثبيت",
                        tint = if (shortcut.pinned) CosmicColors.Warning else CosmicColors.TextSecondary
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "مشاركة",
                        tint = CosmicColors.TextSecondary
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تعديل",
                        tint = CosmicColors.TextSecondary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف",
                        tint = CosmicColors.Danger
                    )
                }
            }
        }
    }
}
