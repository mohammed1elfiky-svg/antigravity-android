package com.antigravity.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import com.antigravity.launcher.BuildConfig
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSaveDefaultUrl: (String) -> Boolean,
    onResetDefaultUrl: () -> Unit,
    onToggleAutoLaunch: (Boolean) -> Unit,
    onToggleSlashAutoOpen: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectBrowser: (String) -> Unit,
    onRefreshBrowsers: () -> Unit,
    onExportBackup: () -> Unit,
    onOpenImportBackup: () -> Unit
) {
    var urlInput by remember { mutableStateOf(uiState.settings.defaultUrl) }
    var urlError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.settings.defaultUrl) {
        urlInput = uiState.settings.defaultUrl
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Default URL Card
        item {
            SettingsSectionCard(title = "الرابط الافتراضي لـ Antigravity") {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        urlError = null
                    },
                    label = { Text("رابط الصفحة الرئيسية") },
                    placeholder = { Text(DEFAULT_ANTIGRAVITY_URL) },
                    singleLine = true,
                    isError = urlError != null,
                    supportingText = urlError?.let { err -> { Text(err) } },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val ok = onSaveDefaultUrl(urlInput)
                            if (!ok) {
                                urlError = "يرجى إدخال رابط صحيح (مثال: https://antigravity.google)"
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حفظ الرابط")
                    }

                    OutlinedButton(
                        onClick = {
                            urlError = null
                            onResetDefaultUrl()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("الافتراضي")
                    }
                }
            }
        }

        // 2. Behavior Toggles
        item {
            SettingsSectionCard(title = "سلوك التشغيل والاستخدام") {
                SettingSwitchRow(
                    title = "وضع الفتح المباشر",
                    subtitle = "يفتح Antigravity تلقائياً فور تشغيل التطبيق (الضغط على رجوع يعيدك للوحة التحكم)",
                    checked = uiState.settings.autoLaunchOnStart,
                    onCheckedChange = onToggleAutoLaunch
                )
                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "فتح تلقائي عند ضغط أوامر السلاش",
                    subtitle = "ينسخ الأمر (/plan، /goal...) ويفتح Antigravity مباشرة",
                    checked = uiState.settings.slashCopyAndOpen,
                    onCheckedChange = onToggleSlashAutoOpen
                )
                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "إبقاء الشاشة مضاءة",
                    subtitle = "يمنع إطفاء الشاشة أثناء استخدام لوحة التحكم داخل التطبيق",
                    checked = uiState.settings.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn
                )
            }
        }

        // 3. Browser Selection
        item {
            SettingsSectionCard(
                title = "المتصفح المستخدم (Custom Tabs)",
                trailing = {
                    TextButton(onClick = onRefreshBrowsers) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تحديث")
                    }
                }
            ) {
                BrowserRadioRow(
                    label = "تلقائي (أفضل متصفح متاح — يفضل Chrome)",
                    subtitle = "اختيار ذكي تلقائي",
                    selected = uiState.settings.preferredBrowserPackage.isBlank(),
                    onClick = { onSelectBrowser("") }
                )

                if (uiState.browsers.isEmpty()) {
                    Text(
                        text = "لم يتم العثور على متصفح داعم لـ Custom Tabs — سيستخدم التطبيق المتصفح الافتراضي في جهازك.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else {
                    uiState.browsers.forEach { browser ->
                        HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.45f))
                        BrowserRadioRow(
                            label = browser.label,
                            subtitle = browser.packageName,
                            selected = uiState.settings.preferredBrowserPackage == browser.packageName,
                            onClick = { onSelectBrowser(browser.packageName) }
                        )
                    }
                }
            }
        }

        // 4. Backup & Restore
        item {
            SettingsSectionCard(title = "النسخ الاحتياطي للبيانات") {
                Text(
                    text = "احفظ نسخة من مشاريعك وقوالبك وإعداداتك كنص JSON أو استعدها في أي وقت.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CosmicColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportBackup,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("نسخ JSON")
                    }
                    OutlinedButton(
                        onClick = onOpenImportBackup,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("استعادة")
                    }
                }
            }
        }

        // 5. About Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CosmicColors.SurfaceVariant),
                border = BorderStroke(1.dp, CosmicColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = CosmicColors.Secondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Antigravity Launcher — الإصدار ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "يعتمد التطبيق على Chrome Custom Tabs ليضمن عمل تسجيل الدخول بحساب Google بشكل آمن وموثوق مع الاستفادة من كامل أداء المتصفح وملفاتك وجلستك المحفوظة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CosmicColors.Surface),
        border = BorderStroke(1.dp, CosmicColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = CosmicColors.TextSecondary
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BrowserRadioRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Icon(
            imageVector = Icons.Rounded.Language,
            contentDescription = null,
            tint = if (selected) CosmicColors.Secondary else CosmicColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = CosmicColors.TextSecondary
            )
        }
    }
}
