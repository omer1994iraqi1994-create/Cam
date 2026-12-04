package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.local.StreamQuality
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemeMode
import com.example.ui.components.FirebaseNoticeBanner
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.components.RoleBadge
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: SmartCamViewModel,
    onOpenSecurity: () -> Unit,
    onOpenRemote: () -> Unit,
    onOpenAddCamera: () -> Unit,
    onOpenBarcodeLink: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()

    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportPayload by remember { mutableStateOf<String?>(null) }
    var showImportPassDialog by remember { mutableStateOf(false) }
    var pendingImportEnvelope by remember { mutableStateOf<String?>(null) }

    // SAF CreateDocument for encrypted backup file export (zero broad storage permissions)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val payload = pendingExportPayload
        pendingExportPayload = null
        if (uri != null && payload != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    // SAF OpenDocument for encrypted backup restore
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    pendingImportEnvelope = stream.bufferedReader(Charsets.UTF_8).readText()
                    showImportPassDialog = true
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
        }

        // ---- Account Card ----
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeUser?.displayName ?: "Admin", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "@${activeUser?.username ?: "local"} • ${cameras.size} ${if (isArabic) "كاميرا" else "camera(s)"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    activeUser?.let { RoleBadge(it.role) }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onOpenSecurity,
                        modifier = Modifier.weight(1f).testTag("settings_security_btn")
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.nav_security), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { viewModel.signOut() },
                        modifier = Modifier.testTag("settings_signout_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = stringResource(R.string.action_sign_out), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // ---- Shortcuts: Barcode Link, Manage Cameras & Remote VPN ----
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("settings_barcode_card"),
                    onClick = onOpenBarcodeLink,
                    accentBorder = MaterialTheme.colorScheme.secondary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.nav_barcode_link),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.barcode_hero_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = stringResource(R.string.barcode_hero_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        MonospaceBadge(text = "1D+2D")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        onClick = onOpenAddCamera,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.nav_add_camera), style = MaterialTheme.typography.titleSmall)
                    }
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        onClick = onOpenRemote,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Icon(Icons.Filled.VpnLock, contentDescription = null, tint = glass.vpn)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.nav_remote), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }

        // ---- Appearance & Language ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_appearance), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.ARABIC,
                        onClick = { viewModel.setLanguage(AppLanguage.ARABIC) },
                        label = { Text("العربية (RTL)") },
                        modifier = Modifier.weight(1f).testTag("settings_lang_ar")
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.ENGLISH,
                        onClick = { viewModel.setLanguage(AppLanguage.ENGLISH) },
                        label = { Text("English (LTR)") },
                        modifier = Modifier.weight(1f).testTag("settings_lang_en")
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.DARK,
                        onClick = { viewModel.setThemeMode(ThemeMode.DARK) },
                        label = { Text(stringResource(R.string.settings_theme_dark)) },
                        modifier = Modifier.weight(1f).testTag("settings_theme_dark")
                    )
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.LIGHT,
                        onClick = { viewModel.setThemeMode(ThemeMode.LIGHT) },
                        label = { Text(stringResource(R.string.settings_theme_light)) },
                        modifier = Modifier.weight(1f).testTag("settings_theme_light")
                    )
                    FilterChip(
                        selected = settings.themeMode == ThemeMode.SYSTEM,
                        onClick = { viewModel.setThemeMode(ThemeMode.SYSTEM) },
                        label = { Text(stringResource(R.string.settings_theme_system)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ---- Video, Streaming & Audio ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_video), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StreamQuality.entries.forEach { q ->
                        FilterChip(
                            selected = settings.defaultQuality == q,
                            onClick = { viewModel.updateSettings { it.copy(defaultQuality = q) } },
                            label = { Text(q.name) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                SettingSwitch(
                    label = if (isArabic) "استخدام RTSP over TCP (أكثر استقراراً)" else "Force RTSP over TCP (interleaved)",
                    checked = settings.useRtspTcp
                ) { v -> viewModel.updateSettings { it.copy(useRtspTcp = v) } }
                SettingSwitch(
                    label = if (isArabic) "وضع توفير البطارية والبيانات" else "Battery & data saver mode",
                    checked = settings.batterySaverMode
                ) { v -> viewModel.updateSettings { it.copy(batterySaverMode = v) } }
                SettingSwitch(
                    label = if (isArabic) "كتم الصوت افتراضياً عند فتح البث" else "Mute audio by default on live open",
                    checked = settings.defaultMuteAudio
                ) { v -> viewModel.updateSettings { it.copy(defaultMuteAudio = v) } }

                Text(
                    text = (if (isArabic) "مهلة إعادة الاتصال: " else "Auto-reconnect delay: ") + "${settings.autoReconnectSec}s",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = settings.autoReconnectSec.toFloat(),
                    onValueChange = { v -> viewModel.updateSettings { it.copy(autoReconnectSec = v.toInt()) } },
                    valueRange = 3f..30f
                )
            }
        }

        // ---- Recording & Auto-Retention ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_recording), style = MaterialTheme.typography.titleMedium)
                SettingSwitch(
                    label = if (isArabic) "حذف التسجيلات القديمة تلقائياً" else "Auto-delete old recordings",
                    checked = settings.autoDeleteOldRecordings
                ) { v -> viewModel.updateSettings { it.copy(autoDeleteOldRecordings = v) } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 14, 30, 60).forEach { days ->
                        FilterChip(
                            selected = settings.retentionDays == days,
                            onClick = { viewModel.updateSettings { it.copy(retentionDays = days) } },
                            label = { Text("${days}d") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ---- Smart Notifications & Armed Schedule ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_notifications), style = MaterialTheme.typography.titleMedium)
                SettingSwitch(
                    label = if (isArabic) "تفعيل الإشعارات المحلية" else "Enable local alert notifications",
                    checked = settings.notificationsEnabled
                ) { v -> viewModel.updateSettings { it.copy(notificationsEnabled = v) } }
                SettingSwitch(
                    label = if (isArabic) "جدولة أوقات المراقبة" else "Enable armed monitoring schedule",
                    checked = settings.scheduleEnabled
                ) { v -> viewModel.updateSettings { it.copy(scheduleEnabled = v) } }
                if (settings.scheduleEnabled) {
                    Text(
                        text = if (isArabic) "الفترة: ${settings.scheduleStartHour}:00 → ${settings.scheduleEndHour}:00"
                        else "Active window: ${settings.scheduleStartHour}:00 → ${settings.scheduleEndHour}:00",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Slider(
                        value = settings.scheduleStartHour.toFloat(),
                        onValueChange = { h -> viewModel.updateSettings { it.copy(scheduleStartHour = h.toInt()) } },
                        valueRange = 0f..23f
                    )
                    Slider(
                        value = settings.scheduleEndHour.toFloat(),
                        onValueChange = { h -> viewModel.updateSettings { it.copy(scheduleEndHour = h.toInt()) } },
                        valueRange = 0f..23f
                    )
                }
            }
        }

        // ---- Encrypted Backup & Restore ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_backup), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isArabic) "تصدير واستعادة الكاميرات والإعدادات والبوابات بملف مشفر AES-256-GCM محمي بكلمة مرور."
                    else "Export and restore cameras, gateways, and settings in a passphrase-encrypted AES-256-GCM archive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.weight(1f).testTag("settings_export_backup_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_export), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).testTag("settings_import_backup_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_import), maxLines = 1)
                    }
                }
            }
        }

        // ---- Firebase Cloud / FCM Status Notice ----
        item {
            FirebaseNoticeBanner(
                title = if (isArabic) "تكامل Firebase السحابي (اختياري)" else "Optional Firebase Integration",
                message = if (isArabic) "إشعارات الدفع البعيدة (FCM)، والمزامنة السحابية (Firestore)، والتعرف الذكي على الأشخاص والمركبات عبر Gemini تتطلب تفعيل Firebase. يمكنك طلب تفعيله في أي وقت."
                else "Remote push notifications (FCM), cloud sync (Firestore), and live Gemini AI vision require enabling Firebase. Ask to enable Firebase anytime to connect them."
            )
        }

        // ---- About & Protocol Matrix ----
        item {
            GlassCard {
                Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonospaceBadge("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    MonospaceBadge("Media3 RTSP")
                    MonospaceBadge("ONVIF 2.0")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isArabic) "البروتوكولات المدعومة: RTSP / RTSPS (TLS)، ONVIF WS-Discovery & PTZ SOAP 1.2، HTTP MJPEG. متوافق مع Hikvision وDahua وReolink وUniview وAxis وTapo وأجهزة DVR/NVR."
                    else "Supported protocols: RTSP / RTSPS (TLS), ONVIF WS-Discovery & PTZ SOAP 1.2, HTTP MJPEG. Compatible with Hikvision, Dahua, Reolink, Uniview, Axis, Tapo, DVR & NVR devices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showExportDialog) {
        var passphrase by remember { mutableStateOf("") }
        var includePasswords by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.settings_export)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text(if (isArabic) "كلمة مرور التشفير (6+ أحرف)" else "Encryption passphrase (6+ chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includePasswords, onCheckedChange = { includePasswords = it })
                        Text(
                            if (isArabic) "تضمين كلمات مرور الكاميرات داخل الملف المشفر"
                            else "Include camera passwords inside encrypted archive",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.buildEncryptedBackup(passphrase, includePasswords).onSuccess { enc ->
                                pendingExportPayload = enc
                                showExportDialog = false
                                exportLauncher.launch("smartcampro_backup.scpro")
                            }
                        }
                    },
                    enabled = passphrase.length >= 6
                ) { Text(stringResource(R.string.settings_export)) }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showImportPassDialog) {
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportPassDialog = false; pendingImportEnvelope = null },
            title = { Text(stringResource(R.string.settings_import)) },
            text = {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text(if (isArabic) "أدخل كلمة مرور النسخة" else "Enter backup passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val env = pendingImportEnvelope.orEmpty()
                        showImportPassDialog = false
                        pendingImportEnvelope = null
                        viewModel.restoreEncryptedBackup(env, passphrase)
                    },
                    enabled = passphrase.length >= 6
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showImportPassDialog = false; pendingImportEnvelope = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
