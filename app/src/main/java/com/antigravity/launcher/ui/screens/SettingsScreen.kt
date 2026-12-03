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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.BuildConfig
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSaveAndConnect: (host: String, port: String, token: String) -> Unit,
    onRefreshUsage: () -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onOpenWebFallback: (String) -> Unit,
    onExportBackup: () -> Unit,
    onOpenImportBackup: () -> Unit
) {
    var hostInput by remember { mutableStateOf(uiState.settings.serverHost) }
    var portInput by remember { mutableStateOf(uiState.settings.serverPort.toString()) }
    var tokenInput by remember { mutableStateOf(uiState.settings.authToken) }
    var showToken by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.settings.serverHost, uiState.settings.serverPort, uiState.settings.authToken) {
        if (hostInput.isBlank() && uiState.settings.serverHost.isNotBlank()) {
            hostInput = uiState.settings.serverHost
        }
        if (tokenInput.isBlank() && uiState.settings.authToken.isNotBlank()) {
            tokenInput = uiState.settings.authToken
        }
        portInput = uiState.settings.serverPort.toString()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Tailscale Server Bridge Connection Settings
        item {
            SettingsSectionCard(title = "الاتصال بسيرفر اللينكس (Tailscale Bridge)") {
                Text(
                    text = "أدخل البيانات التي طبعها سكربت server/install.sh على سيرفرك اللينكس (يجب تشغيل Tailscale على جوالك).",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )

                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text("Tailscale IPv4 للسيرفر") },
                    placeholder = { Text("100.x.x.x") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = portInput,
                    onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("المنفذ (Port)") },
                    placeholder = { Text("8765") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text("رمز المصادقة (AUTH_TOKEN)") },
                    placeholder = { Text("الصق الرمز السري من السيرفر") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "إظهار/إخفاء الرمز"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onSaveAndConnect(hostInput, portInput, tokenInput) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("حفظ واختبار الاتصال")
                }

                // Live Server Health Card
                uiState.health?.let { health ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CosmicColors.Success.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CosmicColors.Success.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = CosmicColors.Success,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "متصل بالخادم (${health.tailscaleHost}:${health.port})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CosmicColors.Success
                                )
                            }
                            Text(
                                text = "أداة agy: " + if (health.agy.available) {
                                    "متوفرة (${health.agy.version ?: "جاهزة"})"
                                } else {
                                    "غير موجودة في PATH"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = CosmicColors.TextPrimary
                            )
                            Text(
                                text = "مجلدات المشاريع المسموحة: ${uiState.workspaces.size} • المهام النشطة: ${health.activeTasks}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                        }
                    }
                } ?: run {
                    if (uiState.connectionState == ConnectionState.ERROR && !uiState.connectionMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CosmicColors.Danger.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.connectionMessage,
                                color = CosmicColors.Danger,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Account Quota & Local Usage (5-Hour + Weekly)
        if (uiState.settings.isServerConfigured) {
            item {
                SettingsSectionCard(title = "حصة الاستخدام (5 ساعات والأسبوعي)") {
                    val usage = uiState.usage
                    if (usage == null) {
                        Text(
                            text = "اضغط تحديث لجلب بيانات استهلاك الحصة من السيرفر.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    } else {
                        if (usage.isLiveQuota && usage.groups.isNotEmpty()) {
                            usage.groups.forEach { group ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = CosmicColors.SurfaceVariant,
                                    border = BorderStroke(1.dp, CosmicColors.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DataUsage,
                                                contentDescription = null,
                                                tint = CosmicColors.Secondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = group.name,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = CosmicColors.TextPrimary
                                            )
                                        }
                                        group.fiveHour?.let { b ->
                                            val c = when {
                                                b.remainingPercent >= 50.0 -> CosmicColors.Success
                                                b.remainingPercent >= 20.0 -> CosmicColors.Warning
                                                else -> CosmicColors.Danger
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("حد الـ 5 ساعات (المتبقي)", style = MaterialTheme.typography.bodySmall)
                                                Text(
                                                    text = "${b.remainingPercent.roundToInt()}%",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = c
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { b.remainingFraction.toFloat().coerceIn(0f, 1f) },
                                                color = c,
                                                trackColor = CosmicColors.Background,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                            )
                                        }
                                        group.weekly?.let { b ->
                                            val c = when {
                                                b.remainingPercent >= 50.0 -> CosmicColors.Success
                                                b.remainingPercent >= 20.0 -> CosmicColors.Warning
                                                else -> CosmicColors.Danger
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("الحد الأسبوعي (المتبقي)", style = MaterialTheme.typography.bodySmall)
                                                Text(
                                                    text = "${b.remainingPercent.roundToInt()}%",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = c
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { b.remainingFraction.toFloat().coerceIn(0f, 1f) },
                                                color = c,
                                                trackColor = CosmicColors.Background,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val w5 = usage.localTracking.fiveHourWindow
                        val ww = usage.localTracking.weeklyWindow
                        Text(
                            text = "تتبع الجسر المحلي — 5 ساعات: ${w5.requests} طلب (${w5.totalTokens} توكن) • أسبوعي: ${ww.requests} طلب (${ww.totalTokens} توكن)",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }

                    OutlinedButton(
                        onClick = onRefreshUsage,
                        enabled = !uiState.usageLoading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.usageLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تحديث بيانات الحصة")
                    }
                }
            }
        }

        // 3. Display & Utility Options
        item {
            SettingsSectionCard(title = "خيارات التطبيق") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleKeepScreenOn(!uiState.settings.keepScreenOn) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("إبقاء الشاشة مضاءة", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "يمنع إطفاء الشاشة أثناء متابعة بث المهام المباشر",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.settings.keepScreenOn,
                        onCheckedChange = onToggleKeepScreenOn
                    )
                }

                OutlinedButton(
                    onClick = { onOpenWebFallback(DEFAULT_ANTIGRAVITY_URL) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("فتح موقع antigravity.google في المتصفح (اختياري)")
                }
            }
        }

        // 3. Backup & Restore
        item {
            SettingsSectionCard(title = "النسخ الاحتياطي للقوالب والإعدادات") {
                Text(
                    text = "احفظ نسخة من قوالبك وإعداداتك (بدون رمز المصادقة السري) كنص JSON أو استعدها في أي وقت.",
                    style = MaterialTheme.typography.bodySmall,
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

        // 4. About Card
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
                            text = "Antigravity Mobile — الإصدار ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "واجهة أندرويد أصلية (Native) تتصل مباشرة بخادم الجسر (Server Bridge) على سيرفرك اللينكس عبر Tailscale بدون فتح أي متصفح.",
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
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
