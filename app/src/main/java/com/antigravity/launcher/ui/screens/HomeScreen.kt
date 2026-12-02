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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.DefaultData
import com.antigravity.launcher.data.ProjectShortcut
import com.antigravity.launcher.data.PromptTemplate
import com.antigravity.launcher.data.SlashCommandItem
import com.antigravity.launcher.data.UrlUtils
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun HomeScreen(
    uiState: MainUiState,
    onLaunchUrl: (String) -> Unit,
    onPasteAndLaunch: () -> Unit,
    onSlashCommandClick: (SlashCommandItem) -> Unit,
    onToggleSlashAutoOpen: (Boolean) -> Unit,
    onCopyPrompt: (PromptTemplate, Boolean) -> Unit,
    onAddShortcutClick: () -> Unit,
    onViewAllShortcuts: () -> Unit,
    onViewAllPrompts: () -> Unit
) {
    val pinnedShortcuts = uiState.shortcuts.filter { it.pinned }.ifEmpty { uiState.shortcuts.take(3) }
    val activeBrowserLabel = uiState.browsers
        .firstOrNull { it.packageName == uiState.settings.preferredBrowserPackage }
        ?.label
        ?: uiState.browsers.firstOrNull()?.label
        ?: "المتصفح الافتراضي"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Hero Launch Card
        item {
            HeroLaunchCard(
                defaultUrl = uiState.settings.defaultUrl,
                browserLabel = activeBrowserLabel,
                onLaunchDefault = { onLaunchUrl(uiState.settings.defaultUrl) },
                onPasteAndLaunch = onPasteAndLaunch
            )
        }

        // 2. Quick Slash Commands
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "أوامر السلاش السريعة",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    FilterChip(
                        selected = uiState.settings.slashCopyAndOpen,
                        onClick = { onToggleSlashAutoOpen(!uiState.settings.slashCopyAndOpen) },
                        label = {
                            Text(
                                text = if (uiState.settings.slashCopyAndOpen) "نسخ + فتح" else "نسخ فقط",
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (uiState.settings.slashCopyAndOpen) Icons.Rounded.Bolt else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CosmicColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = CosmicColors.TextPrimary,
                            selectedLeadingIconColor = CosmicColors.Secondary
                        )
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(DefaultData.slashCommands, key = { it.command }) { item ->
                        SlashCommandCard(
                            item = item,
                            onClick = { onSlashCommandClick(item) }
                        )
                    }
                }
            }
        }

        // 3. Pinned Project Shortcuts
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "المشاريع والروابط المثبّتة",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onAddShortcutClick) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("إضافة")
                        }
                        TextButton(onClick = onViewAllShortcuts) {
                            Text("الكل")
                        }
                    }
                }

                if (pinnedShortcuts.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
                        border = BorderStroke(1.dp, CosmicColors.Border),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "لا توجد روابط محفوظة بعد",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "احفظ روابط مشاريعك أو محادثاتك المهمة للوصول إليها بضغطة زر.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CosmicColors.TextSecondary
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        pinnedShortcuts.forEach { shortcut ->
                            QuickShortcutRow(
                                shortcut = shortcut,
                                onClick = { onLaunchUrl(shortcut.url) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Quick Prompt Templates Preview
        if (uiState.prompts.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "قوالب أوامر جاهزة",
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(onClick = onViewAllPrompts) {
                            Text("عرض الكل (${uiState.prompts.size})")
                        }
                    }

                    uiState.prompts.take(2).forEach { prompt ->
                        QuickPromptPreviewCard(
                            prompt = prompt,
                            onCopyOnly = { onCopyPrompt(prompt, false) },
                            onCopyAndOpen = { onCopyPrompt(prompt, true) }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun HeroLaunchCard(
    defaultUrl: String,
    browserLabel: String,
    onLaunchDefault: () -> Unit,
    onPasteAndLaunch: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            Color(0xFF1A2246),
            Color(0xFF1F1B4B),
            Color(0xFF102A43)
        )
    )

    Card(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, CosmicColors.Primary.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Antigravity",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = UrlUtils.displayLabel(defaultUrl),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CosmicColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = CosmicColors.Background.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, CosmicColors.Border)
                ) {
                    Text(
                        text = browserLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = CosmicColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        maxLines = 1
                    )
                }
            }

            Text(
                text = "يفتح عبر Chrome Custom Tabs بنفس جلسة حسابك في جوجل بسرعة عالية وبدون مشاكل تسجيل الدخول.",
                style = MaterialTheme.typography.bodyMedium,
                color = CosmicColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onLaunchDefault,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CosmicColors.Primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "فتح Antigravity",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                OutlinedButton(
                    onClick = onPasteAndLaunch,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CosmicColors.Secondary.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CosmicColors.Secondary)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPasteGo,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("لصق رابط", fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SlashCommandCard(
    item: SlashCommandItem,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CosmicColors.Primary.copy(alpha = 0.2f)
            ) {
                Text(
                    text = item.command.trim(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CosmicColors.Secondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = CosmicColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun QuickShortcutRow(
    shortcut: ProjectShortcut,
    onClick: () -> Unit
) {
    val dotColor = CosmicColors.TagPalette[shortcut.colorIndex.mod(CosmicColors.TagPalette.size)]

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = shortcut.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = shortcut.note.ifBlank { UrlUtils.displayLabel(shortcut.url) },
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "فتح",
                tint = CosmicColors.Secondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun QuickPromptPreviewCard(
    prompt: PromptTemplate,
    onCopyOnly: () -> Unit,
    onCopyAndOpen: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = prompt.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CosmicColors.SurfaceElevated
                ) {
                    Text(
                        text = prompt.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = CosmicColors.Secondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = prompt.content,
                style = MaterialTheme.typography.bodyMedium,
                color = CosmicColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyOnly,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("نسخ")
                }

                Button(
                    onClick = onCopyAndOpen,
                    modifier = Modifier.weight(1.3f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("نسخ وفتح")
                }
            }
        }
    }
}
