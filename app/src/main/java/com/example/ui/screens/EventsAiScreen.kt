package com.example.ui.screens

import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.EventCategory
import com.example.ui.components.FirebaseNoticeBanner
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EventsAiScreen(viewModel: SmartCamViewModel) {
    val context = LocalContext.current
    val events by viewModel.events.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val aiLoading by viewModel.aiAnalysisLoading.collectAsStateWithLifecycle()
    val aiResult by viewModel.aiAnalysisResult.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()

    var selectedCategory by remember { mutableStateOf<EventCategory?>(null) }
    var showSnoozeSheet by remember { mutableStateOf(false) }

    val isSnoozed = settings.alertsSnoozeUntilMs > System.currentTimeMillis()
    val timeFmt = SimpleDateFormat("dd MMM • HH:mm:ss", if (isArabic) Locale("ar") else Locale.US)

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.sendTestNotification()
    }

    // Zero-permission Photo Picker for testing snapshot AI classification
    val snapshotPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    viewModel.analyzeSnapshotWithAi(
                        bitmap = bmp,
                        cameraName = if (isArabic) "لقطة مستوردة" else "Imported Snapshot"
                    )
                }
            }
        }
    }

    val filtered = remember(events, selectedCategory) {
        if (selectedCategory == null) events else events.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("events_ai_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.events_title), style = MaterialTheme.typography.headlineSmall)
                if (events.any { !it.isAcknowledged }) {
                    TextButton(onClick = { viewModel.acknowledgeAllEvents() }) {
                        Text(stringResource(R.string.events_ack_all))
                    }
                }
            }
        }

        // ---- Explicit Notice explaining Firebase AI Logic status (declined setup) ----
        item {
            FirebaseNoticeBanner(
                title = stringResource(R.string.events_ai_notice_title),
                message = stringResource(R.string.events_ai_notice_body)
            )
        }

        // ---- Smart Notification Quick Controls (Snooze + Test Alert) ----
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (isSnoozed) viewModel.snoozeAlerts(0)
                            else showSnoozeSheet = true
                        },
                        modifier = Modifier.weight(1f).testTag("events_snooze_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = if (isSnoozed) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsPaused,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(if (isSnoozed) R.string.events_resume_alerts else R.string.events_snooze_alerts),
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.sendTestNotification()
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("events_test_notif_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.events_test_notification), maxLines = 1)
                    }
                }
                if (isSnoozed) {
                    val remainingMin = ((settings.alertsSnoozeUntilMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isArabic) "التنبيهات متوقفة مؤقتاً — المتبقي ~$remainingMin دقيقة"
                        else "Alerts paused — ~$remainingMin min remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.warning
                    )
                }
            }
        }

        // ---- Snapshot AI Classifier Card (routed through AiRepository interface) ----
        item {
            GlassCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.events_analyze_photo), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isArabic) "تصنيف الأشخاص والمركبات وتقليل الإنذارات الخاطئة"
                            else "Person/vehicle categorization & false-alarm check",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isArabic) "السماح بتحليل اللقطات خارجياً عند توفر Firebase"
                        else "Allow external AI upload (opt-in privacy)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = settings.allowExternalCloudUpload,
                        onCheckedChange = { allow -> viewModel.updateSettings { it.copy(allowExternalCloudUpload = allow) } },
                        modifier = Modifier.testTag("events_cloud_consent_switch")
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        snapshotPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !aiLoading,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("events_pick_snapshot_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (aiLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.events_analyze_photo))
                }

                aiResult?.let { res ->
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MonospaceBadge(text = res.category.name, color = MaterialTheme.colorScheme.secondary)
                        if (res.confidencePercent > 0) {
                            MonospaceBadge(text = "${res.confidencePercent}%", color = glass.info)
                        }
                        if (res.isPlaceholder) {
                            MonospaceBadge(
                                text = if (isArabic) "عينة محلية" else "SAMPLE",
                                color = glass.warning
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(res.summary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(res.noticeMessage, style = MaterialTheme.typography.labelSmall, color = glass.warning)
                }
            }
        }

        // ---- Category Filters ----
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text(stringResource(R.string.archive_filter_all)) }
                    )
                }
                items(EventCategory.entries) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.name.replace("_", " ")) }
                    )
                }
            }
        }

        // ---- Events Log ----
        if (filtered.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = glass.online, modifier = Modifier.size(36.dp))
                        Text(
                            text = stringResource(R.string.dash_no_alerts),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { ev ->
                val accent = when (ev.category) {
                    EventCategory.CAMERA_OFFLINE, EventCategory.PERSON -> glass.offline
                    EventCategory.MOTION, EventCategory.VEHICLE -> glass.warning
                    EventCategory.CAMERA_ONLINE -> glass.online
                    EventCategory.FALSE_ALARM -> MaterialTheme.colorScheme.onSurfaceVariant
                    EventCategory.SECURITY -> MaterialTheme.colorScheme.secondary
                }
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("event_card_${ev.id}"),
                    accentBorder = if (!ev.isAcknowledged) accent.copy(alpha = 0.55f) else null,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonospaceBadge(text = ev.category.name.replace("_", " "), color = accent)
                            if (ev.isPlaceholderAi) {
                                MonospaceBadge(text = if (isArabic) "عينة" else "SAMPLE", color = glass.warning)
                            }
                        }
                        Text(
                            text = timeFmt.format(Date(ev.timestamp)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(ev.title, style = MaterialTheme.typography.titleSmall)
                    Text(ev.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (ev.snapshotPath.isNotBlank() && File(ev.snapshotPath).exists()) {
                        Spacer(Modifier.height(8.dp))
                        AsyncImage(
                            model = File(ev.snapshotPath),
                            contentDescription = ev.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!ev.isAcknowledged) {
                            TextButton(onClick = { viewModel.acknowledgeEvent(ev.id) }) {
                                Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isArabic) "تمت المراجعة" else "Acknowledge")
                            }
                        }
                        if (!ev.markedFalseAlarm && ev.category in listOf(EventCategory.MOTION, EventCategory.PERSON, EventCategory.VEHICLE)) {
                            TextButton(onClick = { viewModel.markFalseAlarm(ev.id) }) {
                                Icon(Icons.Filled.FilterAltOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.events_false_alarm))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { viewModel.deleteEvent(ev.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showSnoozeSheet) {
        AlertDialog(
            onDismissRequest = { showSnoozeSheet = false },
            title = { Text(stringResource(R.string.events_snooze_alerts)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        15 to (if (isArabic) "15 دقيقة" else "15 minutes"),
                        30 to (if (isArabic) "30 دقيقة" else "30 minutes"),
                        60 to (if (isArabic) "ساعة واحدة" else "1 hour"),
                        240 to (if (isArabic) "4 ساعات" else "4 hours"),
                        480 to (if (isArabic) "8 ساعات" else "8 hours")
                    ).forEach { (mins, label) ->
                        FilledTonalButton(
                            onClick = {
                                viewModel.snoozeAlerts(mins)
                                showSnoozeSheet = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSnoozeSheet = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
