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
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.BuildConfig
import com.antigravity.launcher.data.ConnectionState
import com.antigravity.launcher.data.DEFAULT_ANTIGRAVITY_URL
import com.antigravity.launcher.ui.MainUiState
import com.antigravity.launcher.ui.components.QuotaBucketRow
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlin.math.abs

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSaveAndConnect: (host: String, port: String, token: String) -> Unit,
    onScanQrPairing: () -> Unit,
    onOpenQuickPairDialog: () -> Unit,
    onRefreshHealth: () -> Unit,
    onRefreshModels: () -> Unit,
    onDisconnect: () -> Unit,
    onClearServerConfig: () -> Unit,
    onRefreshUsage: () -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onChangeFontScale: (Float) -> Unit,
    onToggleSlashBar: (Boolean) -> Unit,
    onToggleLiveActivity: (Boolean) -> Unit,
    onToggleEcoMode: (Boolean) -> Unit,
    onChangeContextWarnTokens: (Int) -> Unit,
    onOpenWebFallback: (String) -> Unit,
    onExportBackup: () -> Unit,
    onOpenImportBackup: () -> Unit
) {
    var hostInput by remember { mutableStateOf(uiState.settings.serverHost) }
    var portInput by remember { mutableStateOf(uiState.settings.serverPort.toString()) }
    var tokenInput by remember { mutableStateOf(uiState.settings.authToken) }
    var showToken by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val settingsSignature = "${uiState.isLoaded}|${uiState.settings.serverHost}|${uiState.settings.serverPort}|${uiState.settings.authToken}"
    LaunchedEffect(settingsSignature) {
        if (uiState.isLoaded) {
            hostInput = uiState.settings.serverHost
            portInput = uiState.settings.serverPort.toString()
            tokenInput = uiState.settings.authToken
        }
    }

    val isConnecting = uiState.connectionState == ConnectionState.CONNECTING

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Tailscale Server Bridge Connection Settings + Quick QR Pairing
        item {
            SettingsSectionCard(title = "الاتصال بسيرفر اللينكس (Tailscale Bridge)") {
                Text(
                    text = "امسح رمز QR الذي يطبعه server/install.sh --show-qr أو أدخل البيانات يدوياً (مع تشغيل Tailscale على جوالك).",
                    style = MaterialTheme.typography.bodySmall,
                    color = CosmicColors.TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onScanQrPairing,
                        enabled = !isConnecting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مسح QR")
                    }
                    OutlinedButton(
                        onClick = onOpenQuickPairDialog,
                        enabled = !isConnecting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("لصق رابط")
                    }
                }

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
                    enabled = !isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("جارٍ الاتصال والتحقق...")
                    } else {
                        Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("حفظ واختبار الاتصال")
                    }
                }

                // Live Server Health & Diagnostics Card
                uiState.health?.let { health ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CosmicColors.Success.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CosmicColors.Success.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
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
                                    text = "متصل (${health.tailscaleHost}:${health.port}) • جسر v${health.version}",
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
                                text = "وقت التشغيل: ${formatUptime(health.uptimeSeconds)} • الجلسات: ${health.totalSessions} • المهام النشطة: ${health.activeTasks}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                            Text(
                                text = "المشاريع المسموحة: ${uiState.workspaces.size} • الموديلات: ${uiState.modelFamilies.size.takeIf { it > 0 } ?: uiState.models.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicColors.TextSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRefreshHealth,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("فحص السيرفر", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onRefreshModels,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تحديث الموديلات", fontSize = 12.sp)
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

                if (uiState.settings.isServerConfigured) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            enabled = uiState.connectionState == ConnectionState.CONNECTED,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("قطع الاتصال", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CosmicColors.Danger),
                            border = BorderStroke(1.dp, CosmicColors.Danger.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مسح الربط", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 2. Account Quota & Detailed Token Tracking (Settings-only, clean & comprehensive)
        if (uiState.settings.isServerConfigured) {
            item {
                SettingsSectionCard(title = "حصة الاستخدام (الليميت والتوكنز)") {
                    val usage = uiState.usage
                    if (usage == null) {
                        Text(
                            text = "اضغط تحديث لجلب بيانات استهلاك الحصة (5 ساعات والأسبوعي) من السيرفر.",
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
                                            QuotaBucketRow(title = "حد الـ 5 ساعات (المتبقي)", bucket = b)
                                        }
                                        group.weekly?.let { b ->
                                            QuotaBucketRow(title = "الحد الأسبوعي (المتبقي)", bucket = b)
                                        }
                                    }
                                }
                            }
                        }

                        // Detailed Local Tracking Breakdown
                        val w5 = usage.localTracking.fiveHourWindow
                        val ww = usage.localTracking.weeklyWindow
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CosmicColors.Background,
                            border = BorderStroke(1.dp, CosmicColors.Border.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "إحصائيات الجسر المحلية",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CosmicColors.Secondary
                                )
                                Text(
                                    text = "آخر 5 ساعات: ${w5.requests} طلب • ${formatTokens(w5.totalTokens)} توكن (إدخال ${formatTokens(w5.inputTokens)} / إخراج ${formatTokens(w5.outputTokens)} / تفكير ${formatTokens(w5.thinkingTokens)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CosmicColors.TextSecondary
                                )
                                Text(
                                    text = "آخر 7 أيام: ${ww.requests} طلب • ${formatTokens(ww.totalTokens)} توكن (كاش ${formatTokens(ww.cacheReadTokens)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CosmicColors.TextSecondary
                                )
                                if (usage.note.isNotBlank()) {
                                    Text(
                                        text = usage.note,
                                        fontSize = 11.sp,
                                        color = CosmicColors.TextSecondary.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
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
                        Text("تحديث بيانات الحصة الآن")
                    }
                }
            }
        }

        // 3. Token Saver (Eco Mode & Context Alert Threshold)
        item {
            SettingsSectionCard(title = "توفير التوكنز (Token Saver)") {
                SettingsToggleRow(
                    title = "الوضع الاقتصادي (Eco / Concise Mode)",
                    subtitle = "يطلب إجابات مركزة ومختصرة لتقليل استهلاك توكنز الإخراج تلقائياً",
                    checked = uiState.settings.ecoMode,
                    onCheckedChange = onToggleEcoMode
                )

                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("حد التنبيه عند تضخم سياق المحادثة", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "يظهر شريط اقتراح الضغط (/compact) أو التلخيص عند تجاوز سياق المحادثة هذا الحد:",
                        style = MaterialTheme.typography.bodySmall,
                        color = CosmicColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            40_000 to "40K",
                            60_000 to "60K",
                            100_000 to "100K",
                            150_000 to "150K"
                        ).forEach { (limit, label) ->
                            FilterChip(
                                selected = uiState.settings.contextWarnTokens == limit,
                                onClick = { onChangeContextWarnTokens(limit) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Chat & Display Preferences
        item {
            SettingsSectionCard(title = "تخصيص المحادثة والعرض") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("حجم خط المحادثة والأكواد", style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0.9f to "صغير",
                            1.0f to "متوسط",
                            1.15f to "كبير",
                            1.25f to "كبير جداً"
                        ).forEach { (scale, label) ->
                            FilterChip(
                                selected = abs(uiState.settings.chatFontScale - scale) < 0.04f,
                                onClick = { onChangeFontScale(scale) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))

                SettingsToggleRow(
                    title = "إظهار شريط أوامر السلاش السريعة",
                    subtitle = "يعرض أزرار /plan و /goal أعلى مربع الكتابة في المحادثة",
                    checked = uiState.settings.showSlashBar,
                    onCheckedChange = onToggleSlashBar
                )

                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))

                SettingsToggleRow(
                    title = "إظهار بطاقة نشاط الأدوات الحية",
                    subtitle = "يعرض خطوات التفكير وقراءة/تعديل الملفات أثناء عمل الوكيل",
                    checked = uiState.settings.showLiveActivity,
                    onCheckedChange = onToggleLiveActivity
                )

                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))

                SettingsToggleRow(
                    title = "إبقاء الشاشة مضاءة",
                    subtitle = "يمنع إطفاء الشاشة أثناء متابعة بث المهام المباشر",
                    checked = uiState.settings.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn
                )

                HorizontalDivider(color = CosmicColors.Border.copy(alpha = 0.6f))

                SettingsToggleRow(
                    title = "إشعارات اكتمال المهام",
                    subtitle = "تنبيهك فور انتهاء أو تعثّر مهمة طويلة أثناء وجود التطبيق في الخلفية",
                    checked = uiState.settings.notificationsEnabled,
                    onCheckedChange = onToggleNotifications
                )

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

        // 4. Backup & Restore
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
                            text = "Antigravity Mobile — الإصدار ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "واجهة أندرويد أصلية مع Markdown وكتل الكود، إدارة السكيلات الرسمية (SKILL.md)، قوالب ذكية بالمتغيرات، ربط QR، وإعادة اتصال تلقائي عبر Tailscale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicColors.TextSecondary
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = CosmicColors.Surface,
            title = { Text("مسح بيانات اتصال السيرفر") },
            text = { Text("سيتم حذف عنوان السيرفر ورمز AUTH_TOKEN من التطبيق وقطع الاتصال (لن يتم حذف قوالبك).") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearServerConfig()
                    }
                ) { Text("مسح") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(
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
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = CosmicColors.TextSecondary
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatUptime(seconds: Double): String {
    val totalSec = seconds.toLong().coerceAtLeast(0L)
    val days = totalSec / 86400
    val hours = (totalSec % 86400) / 3600
    val mins = (totalSec % 3600) / 60
    return when {
        days > 0 -> "${days}ي ${hours}س"
        hours > 0 -> "${hours}س ${mins}د"
        else -> "${mins}د"
    }
}

private fun formatTokens(count: Long): String = when {
    count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
    else -> count.toString()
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
