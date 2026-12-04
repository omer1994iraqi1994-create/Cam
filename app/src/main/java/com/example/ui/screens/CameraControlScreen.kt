package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.RecordingMode
import com.example.data.local.StreamQuality
import com.example.ui.components.*
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel

@Composable
fun CameraControlScreen(
    cameraId: Long,
    viewModel: SmartCamViewModel,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleOrientation: () -> Unit,
    onSelectCamera: (Long) -> Unit,
    onEditCamera: (Long) -> Unit,
    onBack: () -> Unit
) {
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeRecs by viewModel.activeRecordings.collectAsStateWithLifecycle()
    val ptzFeedback by viewModel.ptzFeedback.collectAsStateWithLifecycle()
    val lastMotion by viewModel.lastMotionResult.collectAsStateWithLifecycle()

    val camera = cameras.firstOrNull { it.id == cameraId }
    val presets by remember(cameraId) { viewModel.observePresets(cameraId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()
    val playerController = rememberLivePlayerController()

    var quality by remember(camera?.preferredQuality) {
        mutableStateOf(camera?.preferredQuality ?: settings.defaultQuality)
    }
    var muted by remember(settings.defaultMuteAudio) { mutableStateOf(settings.defaultMuteAudio) }
    var volume by remember(settings.audioVolumePercent) { mutableFloatStateOf(settings.audioVolumePercent / 100f) }
    var ptzSpeed by remember { mutableFloatStateOf(0.55f) }
    var motionWatchEnabled by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    if (isFullscreen) {
        BackHandler { onToggleFullscreen() }
    }

    if (camera == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (isArabic) "الكاميرا غير موجودة" else "Camera not found")
                Button(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            }
        }
        return
    }

    val isRecording = activeRecs.containsKey(camera.id)
    val canPtz = viewModel.canCurrentUserControlPtz(camera.id)
    val canManage = viewModel.canCurrentUserManageCameras()
    val streamUrl = viewModel.resolveStreamUrl(camera, quality)
    val usingRemote = viewModel.shouldUseRemoteUrl(camera)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isFullscreen) Modifier.background(Color.Black) else Modifier)
            .testTag("camera_control_screen")
    ) {
        // ---- Top App Bar ----
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("control_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(camera.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${camera.brand.name} • ${camera.host}:${camera.port}" +
                                if (usingRemote) " • VPN/Remote" else " • LAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBeacon(status = camera.status, compact = true)
                    if (canManage) {
                        IconButton(onClick = { onEditCamera(camera.id) }, modifier = Modifier.testTag("control_edit_button")) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("control_delete_button")) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = glass.offline, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        // ---- Live RTSP Video Surface ----
        Box(
            modifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        1.dp,
                        if (isRecording) glass.recording else glass.glassBorderTop,
                        RoundedCornerShape(18.dp)
                    )
            }
        ) {
            RtspPlayerView(
                streamUrl = streamUrl,
                useRtspTcp = settings.useRtspTcp,
                muted = muted || !camera.supportsAudio,
                volume = volume,
                autoReconnectSec = settings.autoReconnectSec,
                enableZoomGestures = true,
                motionSamplingEnabled = motionWatchEnabled,
                controller = playerController,
                onStatusChanged = { st, err -> viewModel.reportLivePlayerStatus(camera.id, st, err) },
                onMotionFrame = { frame -> viewModel.processLiveMotionFrame(camera, frame) },
                modifier = Modifier.fillMaxSize()
            )

            // Live / REC badges
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isRecording) {
                    MonospaceBadge(text = "● REC", color = glass.recording)
                }
                if (motionWatchEnabled) {
                    MonospaceBadge(text = "MOTION ON", color = glass.warning)
                }
            }

            // Fullscreen + rotate overlay controls
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallOverlayIcon(Icons.Filled.ScreenRotation, stringResource(R.string.live_rotate), onToggleOrientation)
                SmallOverlayIcon(
                    if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    stringResource(R.string.live_fullscreen),
                    onToggleFullscreen
                )
            }
        }

        if (!isFullscreen) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.live_zoom_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // ---- Primary Action Bar: Snapshot, Record, Audio, Quality ----
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ControlActionTile(
                            icon = Icons.Filled.CameraAlt,
                            label = stringResource(R.string.live_snapshot),
                            accent = MaterialTheme.colorScheme.secondary,
                            tag = "control_snapshot_btn",
                            onClick = { viewModel.captureSnapshot(camera, playerController.captureCurrentFrame()) }
                        )
                        ControlActionTile(
                            icon = if (isRecording) Icons.Filled.StopCircle else Icons.Filled.FiberManualRecord,
                            label = stringResource(if (isRecording) R.string.live_stop_record else R.string.live_record),
                            accent = if (isRecording) glass.recording else MaterialTheme.colorScheme.primary,
                            tag = "control_record_btn",
                            onClick = { viewModel.toggleManualRecording(camera, playerController.captureCurrentFrame()) }
                        )
                        ControlActionTile(
                            icon = if (muted || !camera.supportsAudio) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            label = stringResource(if (muted) R.string.live_mute else R.string.live_unmute),
                            accent = if (!muted && camera.supportsAudio) glass.online else MaterialTheme.colorScheme.onSurfaceVariant,
                            tag = "control_audio_btn",
                            onClick = { if (camera.supportsAudio) muted = !muted }
                        )
                        ControlActionTile(
                            icon = Icons.Filled.Refresh,
                            label = stringResource(R.string.action_retry),
                            accent = glass.info,
                            tag = "control_reconnect_btn",
                            onClick = { playerController.reconnect() }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    // Stream Quality Segmented Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StreamQuality.entries.forEach { q ->
                            val label = when (q) {
                                StreamQuality.SUB -> stringResource(R.string.live_quality_sub)
                                StreamQuality.BALANCED -> stringResource(R.string.live_quality_balanced)
                                StreamQuality.MAIN -> stringResource(R.string.live_quality_main)
                            }
                            FilterChip(
                                selected = quality == q,
                                onClick = { quality = q },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (camera.supportsAudio && !muted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.VolumeDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            Slider(
                                value = volume,
                                onValueChange = { volume = it },
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // ---- Quick Camera Switcher ----
                if (cameras.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(cameras, key = { it.id }) { item ->
                            FilterChip(
                                selected = item.id == camera.id,
                                onClick = { onSelectCamera(item.id) },
                                label = { Text(item.name, maxLines = 1) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            )
                        }
                    }
                }

                // ---- ONVIF PTZ Control Deck ----
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.ptz_title), style = MaterialTheme.typography.titleMedium)
                        MonospaceBadge(
                            text = "ONVIF :${camera.onvifPort}",
                            color = if (camera.supportsPtz) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!camera.supportsPtz) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.ptz_not_supported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 8-way Virtual D-Pad
                            Box(
                                modifier = Modifier
                                    .size(176.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                    .border(1.25.dp, glass.glassBorderTop, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                PtzDirButton(Icons.Filled.KeyboardArrowUp, "Tilt up", Modifier.align(Alignment.TopCenter).padding(6.dp), canPtz) {
                                    viewModel.sendPtzMove(camera, 0f, ptzSpeed, 0f)
                                }
                                PtzDirButton(Icons.Filled.KeyboardArrowDown, "Tilt down", Modifier.align(Alignment.BottomCenter).padding(6.dp), canPtz) {
                                    viewModel.sendPtzMove(camera, 0f, -ptzSpeed, 0f)
                                }
                                PtzDirButton(Icons.Filled.KeyboardArrowLeft, "Pan left", Modifier.align(Alignment.CenterStart).padding(6.dp), canPtz) {
                                    viewModel.sendPtzMove(camera, -ptzSpeed, 0f, 0f)
                                }
                                PtzDirButton(Icons.Filled.KeyboardArrowRight, "Pan right", Modifier.align(Alignment.CenterEnd).padding(6.dp), canPtz) {
                                    viewModel.sendPtzMove(camera, ptzSpeed, 0f, 0f)
                                }
                                // Center Stop button
                                FilledIconButton(
                                    onClick = { viewModel.sendPtzStop(camera) },
                                    enabled = canPtz,
                                    modifier = Modifier.size(54.dp).testTag("ptz_stop_btn")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = "Stop PTZ")
                                }
                            }

                            // Optical Zoom Column
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(stringResource(R.string.ptz_optical_zoom), style = MaterialTheme.typography.labelMedium)
                                FilledTonalIconButton(
                                    onClick = { viewModel.sendPtzMove(camera, 0f, 0f, ptzSpeed) },
                                    enabled = canPtz && camera.supportsOpticalZoom,
                                    modifier = Modifier.size(52.dp).testTag("ptz_zoom_in_btn")
                                ) {
                                    Icon(Icons.Filled.ZoomIn, contentDescription = "Optical zoom in")
                                }
                                FilledTonalIconButton(
                                    onClick = { viewModel.sendPtzMove(camera, 0f, 0f, -ptzSpeed) },
                                    enabled = canPtz && camera.supportsOpticalZoom,
                                    modifier = Modifier.size(52.dp).testTag("ptz_zoom_out_btn")
                                ) {
                                    Icon(Icons.Filled.ZoomOut, contentDescription = "Optical zoom out")
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${stringResource(R.string.ptz_speed)}: ${(ptzSpeed * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Spacer(Modifier.width(12.dp))
                            Slider(
                                value = ptzSpeed,
                                onValueChange = { ptzSpeed = it },
                                valueRange = 0.1f..1f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        ptzFeedback?.let { fb ->
                            Text(
                                text = fb.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fb.success) glass.online else glass.warning
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.ptz_presets), style = MaterialTheme.typography.titleSmall)
                            TextButton(
                                onClick = { showSavePresetDialog = true },
                                enabled = canPtz,
                                modifier = Modifier.testTag("ptz_add_preset_btn")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.ptz_save_preset))
                            }
                        }

                        if (presets.isEmpty()) {
                            Text(
                                text = if (isArabic) "لا توجد نقاط مراقبة محفوظة." else "No favorite presets saved yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(presets, key = { it.id }) { preset ->
                                    InputChip(
                                        selected = false,
                                        onClick = { viewModel.gotoPtzPreset(camera, preset) },
                                        label = { Text(preset.name) },
                                        leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        trailingIcon = if (canPtz) {
                                            {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "Delete preset",
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .clickable { viewModel.deletePtzPreset(camera, preset) }
                                                )
                                            }
                                        } else null
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- Per-Camera Motion Detection, Recording Mode & Alerts ----
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ptz_motion_watch), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (isArabic) "تحليل تغيّر السطوع محلياً بدون رفع خارجي" else "Local on-device frame luminance differencing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = motionWatchEnabled,
                            onCheckedChange = { motionWatchEnabled = it },
                            modifier = Modifier.testTag("control_motion_switch")
                        )
                    }
                    lastMotion?.takeIf { motionWatchEnabled }?.let { m ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${m.reason} (${m.changedBlocks}/${m.totalBlocks})",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (m.motionDetected) glass.warning else MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = (if (isArabic) "الحساسية: " else "Sensitivity: ") + "${camera.motionSensitivity}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = camera.motionSensitivity.toFloat(),
                        onValueChange = { viewModel.updateCameraAlertPrefs(camera.copy(motionSensitivity = it.toInt())) },
                        valueRange = 10f..100f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecordingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = camera.recordingMode == mode,
                                onClick = { viewModel.updateCameraAlertPrefs(camera.copy(recordingMode = mode)) },
                                label = { Text(mode.name, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "تنبيه الحركة" else "Motion alert", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = camera.notifyOnMotion,
                            onCheckedChange = { viewModel.updateCameraAlertPrefs(camera.copy(notifyOnMotion = it)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "تنبيه انقطاع الاتصال" else "Offline alert", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = camera.notifyOnOffline,
                            onCheckedChange = { viewModel.updateCameraAlertPrefs(camera.copy(notifyOnOffline = it)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "تقليل الإنذارات الخاطئة" else "False-alarm filter", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = camera.reduceFalseAlarms,
                            onCheckedChange = { viewModel.updateCameraAlertPrefs(camera.copy(reduceFalseAlarms = it)) }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text(stringResource(R.string.ptz_save_preset)) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text(if (isArabic) "اسم النقطة (مثل: البوابة)" else "Preset name (e.g. Gate)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.savePtzPreset(camera, presetNameInput)
                        presetNameInput = ""
                        showSavePresetDialog = false
                    },
                    enabled = presetNameInput.isNotBlank()
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.action_delete)) },
            text = {
                Text(
                    if (isArabic) "هل تريد حذف الكاميرا '${camera.name}' وبيانات اعتمادها المشفرة؟"
                    else "Remove camera '${camera.name}' and its encrypted credentials?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCamera(camera)
                        showDeleteConfirm = false
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun SmallOverlayIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.6f))
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun ControlActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(22.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun PtzDirButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(30.dp)
        )
    }
}
