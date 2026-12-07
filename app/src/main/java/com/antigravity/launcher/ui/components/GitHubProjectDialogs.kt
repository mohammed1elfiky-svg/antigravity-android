package com.antigravity.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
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
import com.antigravity.launcher.data.GitHubRepoDto
import com.antigravity.launcher.data.WorkspaceDto
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun CreateProjectDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        initGit: Boolean,
        createGithubRepo: Boolean,
        githubPrivate: Boolean,
        githubDescription: String
    ) -> Unit
) {
    var projectName by remember { mutableStateOf("") }
    var initGit by remember { mutableStateOf(true) }
    var createGithubRepo by remember { mutableStateOf(false) }
    var githubPrivate by remember { mutableStateOf(true) }
    var githubDescription by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = CosmicColors.Surface,
        title = { Text("إنشاء مشروع جديد") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it.replace(" ", "-") },
                    label = { Text("اسم المشروع (إنجليزي بدون مسافات)") },
                    placeholder = { Text("my-new-project") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "تهيئة مستودع Git محلي (git init)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = initGit || createGithubRepo,
                        enabled = !createGithubRepo,
                        onCheckedChange = { initGit = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "إنشاء مستودع على GitHub تلقائياً",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CosmicColors.TextPrimary
                        )
                        Text(
                            "ينشئ المستودع ويربطه ويرفع أول commit",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = createGithubRepo,
                        onCheckedChange = { createGithubRepo = it }
                    )
                }

                if (createGithubRepo) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = githubPrivate,
                            onClick = { githubPrivate = true },
                            leadingIcon = {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("خاص (Private)") }
                        )
                        FilterChip(
                            selected = !githubPrivate,
                            onClick = { githubPrivate = false },
                            leadingIcon = {
                                Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("عام (Public)") }
                        )
                    }

                    OutlinedTextField(
                        value = githubDescription,
                        onValueChange = { githubDescription = it },
                        label = { Text("وصف المستودع (اختياري)") },
                        placeholder = { Text("وصف مختصر للمشروع على GitHub") },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = projectName.isNotBlank() && !isBusy,
                onClick = {
                    val cleaned = projectName.trim()
                    onCreate(
                        cleaned,
                        initGit || createGithubRepo,
                        createGithubRepo,
                        githubPrivate,
                        githubDescription.trim()
                    )
                }
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (createGithubRepo) "إنشاء ورفع" else "إنشاء وفتح")
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun ImportGitHubDialog(
    authenticated: Boolean,
    username: String?,
    repos: List<GitHubRepoDto>,
    isLoading: Boolean,
    error: String?,
    isBusy: Boolean,
    onLoadRepos: (query: String) -> Unit,
    onImportRepo: (repoUrl: String, folderName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0 = My Repos, 1 = Direct URL
    var searchQuery by remember { mutableStateOf("") }
    var directUrl by remember { mutableStateOf("") }
    var customFolderName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        onLoadRepos("")
    }

    val filteredRepos = remember(repos, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) repos
        else repos.filter {
            it.name.lowercase().contains(q) ||
                it.fullName.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = CosmicColors.Surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("استيراد مشروع من GitHub", style = MaterialTheme.typography.titleMedium)
                    if (authenticated && !username.isNullOrBlank()) {
                        Text(
                            text = "@$username",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.Secondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (mode == 0) {
                    IconButton(
                        enabled = !isLoading && !isBusy,
                        onClick = { onLoadRepos("") }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        leadingIcon = {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("مستودعاتي") }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        leadingIcon = {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("عبر رابط") }
                    )
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("ابحث في مستودعاتك...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    when {
                        isLoading -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("جارٍ جلب مستودعات GitHub...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        !error.isNullOrBlank() -> {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.Danger
                            )
                        }
                        !authenticated -> {
                            Text(
                                text = "حساب GitHub غير متصل على السيرفر. يمكنك الاستيراد عبر تبويب (عبر رابط) للمستودعات العامة، أو تسجيل الدخول على السيرفر عبر `gh auth login` أو إضافة GitHub MCP token.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                        }
                        filteredRepos.isEmpty() -> {
                            Text(
                                text = "لا توجد مستودعات مطابقة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredRepos, key = { it.fullName }) { repo ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = CosmicColors.SurfaceVariant,
                                        border = BorderStroke(1.dp, CosmicColors.Border),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (repo.private) Icons.Rounded.Lock else Icons.Rounded.Public,
                                                        contentDescription = null,
                                                        tint = if (repo.private) CosmicColors.Warning else CosmicColors.Secondary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = repo.name,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = CosmicColors.TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (repo.description.isNotBlank()) {
                                                    Text(
                                                        text = repo.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = CosmicColors.TextSecondary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (!repo.language.isNullOrBlank()) {
                                                    Text(
                                                        text = repo.language,
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = CosmicColors.Primary
                                                    )
                                                }
                                            }
                                            if (repo.alreadyImported) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = CosmicColors.Success,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "موجود",
                                                        fontSize = 11.sp,
                                                        color = CosmicColors.Success
                                                    )
                                                }
                                            } else {
                                                OutlinedButton(
                                                    enabled = !isBusy,
                                                    onClick = { onImportRepo(repo.fullName, null) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text("استيراد", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = directUrl,
                        onValueChange = { directUrl = it },
                        label = { Text("رابط GitHub أو owner/repo") },
                        placeholder = { Text("https://github.com/user/repo") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customFolderName,
                        onValueChange = { customFolderName = it.replace(" ", "-") },
                        label = { Text("اسم المجلد المحلي (اختياري)") },
                        placeholder = { Text("اتركه فارغاً لاستخدام اسم المستودع") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "سيتم استنساخ المستودع (git clone) إلى مجلد المشاريع على السيرفر وإضافته تلقائياً إلى قائمة المشاريع.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary
                    )
                }

                if (isBusy) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "جارٍ استيراد المستودع من GitHub...",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.Secondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (mode == 1) {
                Button(
                    enabled = directUrl.isNotBlank() && !isBusy,
                    onClick = {
                        onImportRepo(
                            directUrl.trim(),
                            customFolderName.trim().ifBlank { null }
                        )
                    }
                ) {
                    Text("استيراد وفتح")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@Composable
fun PublishToGitHubDialog(
    workspace: WorkspaceDto,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onPublish: (repoName: String, private: Boolean, description: String) -> Unit
) {
    var repoName by remember(workspace.path) { mutableStateOf(workspace.name) }
    var isPrivate by remember { mutableStateOf(true) }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = CosmicColors.Surface,
        icon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = CosmicColors.Secondary) },
        title = { Text("نشر المشروع على GitHub") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "سيتم إنشاء مستودع جديد على حسابك في GitHub وربط المشروع '${workspace.name}' به ورفع ملفاته.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )
                OutlinedTextField(
                    value = repoName,
                    onValueChange = { repoName = it.replace(" ", "-") },
                    label = { Text("اسم المستودع على GitHub") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isPrivate,
                        onClick = { isPrivate = true },
                        leadingIcon = {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("خاص (Private)") }
                    )
                    FilterChip(
                        selected = !isPrivate,
                        onClick = { isPrivate = false },
                        leadingIcon = {
                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("عام (Public)") }
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("وصف المستودع (اختياري)") },
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = repoName.isNotBlank() && !isBusy,
                onClick = { onPublish(repoName.trim(), isPrivate, description.trim()) }
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("نشر الآن")
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
