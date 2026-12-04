package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.CameraEntity
import com.example.data.local.StreamQuality
import com.example.ui.components.*
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import kotlin.math.ceil
import kotlin.math.sqrt

@Composable
fun LiveMonitorScreen(
    viewModel: SmartCamViewModel,
    isFullscreen: Boolean,
    isLandscape: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleOrientation: () -> Unit,
    onOpenCameraControl: (Long) -> Unit,
    onAddCamera: () -> Unit,
    onOpenBarcodeLink: () -> Unit
) {
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val gridCount by viewModel.gridCount.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeRecs by viewModel.activeRecordings.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current

    var selectedQuality by remember(settings.defaultQuality) { mutableStateOf(settings.defaultQuality) }
    var muted by remember(settings.defaultMuteAudio) { mutableStateOf(settings.defaultMuteAudio) }
    var pageIndex by remember { mutableIntStateOf(0) }

    val totalPages = if (cameras.isEmpty()) 1 else ceil(cameras.size / gridCount.toFloat()).toInt().coerceAtLeast(1)
    LaunchedEffect(totalPages) {
        if (pageIndex >= totalPages) pageIndex = totalPages - 1
    }

    if (isFullscreen) {
        BackHandler { onToggleFullscreen() }
    }

    val columns = sqrt(gridCount.toDouble()).toInt().coerceAtLeast(1)
    val pageStart = pageIndex * gridCount
    val slice = cameras.drop(pageStart).take(gridCount)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isFullscreen) Modifier.background(Color.Black) else Modifier)
            .testTag("live_monitor_screen")
    ) {
        // ---- Top Command Toolbar ----
        if (!isFullscreen) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.nav_live),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { muted = !muted },
                            modifier = Modifier.testTag("live_mute_toggle")
                        ) {
                            Icon(
                                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                contentDescription = stringResource(if (muted) R.string.live_mute else R.string.live_unmute),
                                tint = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary
                            )
                        }
                        IconButton(
                            onClick = onToggleOrientation,
                            modifier = Modifier.testTag("live_rotate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenRotation,
                                contentDescription = stringResource(R.string.live_rotate),
                                tint = if (isLandscape) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("live_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fullscreen,
                                contentDescription = stringResource(R.string.live_fullscreen)
                            )
                        }
                        IconButton(
                            onClick = onOpenBarcodeLink,
                            modifier = Modifier.testTag("live_barcode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = stringResource(R.string.nav_barcode_link),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (viewModel.canCurrentUserManageCameras()) {
                            IconButton(
                                onClick = onAddCamera,
                                modifier = Modifier.testTag("live_add_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddCircle,
                                    contentDescription = stringResource(R.string.nav_add_camera),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Grid 1 / 4 / 9 / 16 + Quality Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 4, 9, 16).forEach { count ->
                            val selected = gridCount == count
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else glass.glassFillStart
                                    )
                                    .border(
                                        0.75.dp,
                                        if (selected) MaterialTheme.colorScheme.secondary else glass.glassBorderBottom,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        viewModel.setGridCount(count)
                                        pageIndex = 0
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("live_grid_$count"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Quality chip cycle
                    val qLabel = when (selectedQuality) {
                        StreamQuality.SUB -> stringResource(R.string.live_quality_sub)
                        StreamQuality.BALANCED -> stringResource(R.string.live_quality_balanced)
                        StreamQuality.MAIN -> stringResource(R.string.live_quality_main)
                    }
                    FilterChip(
                        selected = selectedQuality == StreamQuality.MAIN,
                        onClick = {
                            selectedQuality = when (selectedQuality) {
                                StreamQuality.SUB -> StreamQuality.BALANCED
                                StreamQuality.BALANCED -> StreamQuality.MAIN
                                StreamQuality.MAIN -> StreamQuality.SUB
                            }
                        },
                        label = { Text(qLabel, maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.Hd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("live_quality_chip")
                    )
                }
            }
        }

        // ---- Empty State vs Multi-View Camera Grid ----
        if (cameras.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.img_empty_cameras_1796388953264),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.dash_no_cameras_title), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.dash_no_cameras_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (viewModel.canCurrentUserManageCameras()) {
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onAddCamera,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("live_empty_add_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.nav_add_camera))
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (isFullscreen) 0.dp else 8.dp, vertical = if (isFullscreen) 0.dp else 4.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(if (gridCount >= 9) 3.dp else 6.dp)
                ) {
                    for (r in 0 until columns) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(if (gridCount >= 9) 3.dp else 6.dp)
                        ) {
                            for (c in 0 until columns) {
                                val slotIdx = r * columns + c
                                val cam = slice.getOrNull(slotIdx)
                                if (cam != null) {
                                    LiveCameraTile(
                                        camera = cam,
                                        streamUrl = viewModel.resolveStreamUrl(cam, selectedQuality),
                                        useRtspTcp = settings.useRtspTcp,
                                        muted = muted || gridCount > 1,
                                        autoReconnectSec = settings.autoReconnectSec,
                                        isRecording = activeRecs.containsKey(cam.id),
                                        compact = gridCount >= 9,
                                        enableZoom = gridCount == 1,
                                        onStatusChanged = { st, err -> viewModel.reportLivePlayerStatus(cam.id, st, err) },
                                        onClick = { onOpenCameraControl(cam.id) },
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                } else {
                                    EmptyGridSlot(
                                        slotNumber = pageStart + slotIdx + 1,
                                        compact = gridCount >= 9,
                                        onClick = if (viewModel.canCurrentUserManageCameras()) onAddCamera else null,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating exit fullscreen & rotate controls when in immersive mode
                if (isFullscreen) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onToggleOrientation,
                            modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Filled.ScreenRotation, contentDescription = stringResource(R.string.live_rotate), tint = Color.White)
                        }
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Filled.FullscreenExit, contentDescription = "Exit fullscreen", tint = Color.White)
                        }
                    }
                }
            }

            // Pagination Bar when multiple pages exist
            if (!isFullscreen && totalPages > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (pageIndex > 0) pageIndex-- },
                        enabled = pageIndex > 0
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                    }
                    Text(
                        text = "${pageIndex + 1} / $totalPages",
                        style = MaterialTheme.typography.labelLarge
                    )
                    IconButton(
                        onClick = { if (pageIndex < totalPages - 1) pageIndex++ },
                        enabled = pageIndex < totalPages - 1
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                    }
                }
            }
            if (!isFullscreen) {
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun LiveCameraTile(
    camera: CameraEntity,
    streamUrl: String,
    useRtspTcp: Boolean,
    muted: Boolean,
    autoReconnectSec: Int,
    isRecording: Boolean,
    compact: Boolean,
    enableZoom: Boolean,
    onStatusChanged: (com.example.data.local.CameraStatus, String) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalSmartCamGlass.current
    val corner = if (compact) 8.dp else 14.dp
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .border(
                1.dp,
                if (isRecording) glass.recording else glass.glassBorderTop.copy(alpha = 0.5f),
                RoundedCornerShape(corner)
            )
            .clickable(onClick = onClick)
            .testTag("live_tile_${camera.id}")
    ) {
        RtspPlayerView(
            streamUrl = streamUrl,
            useRtspTcp = useRtspTcp,
            muted = muted,
            autoReconnectSec = autoReconnectSec,
            enableZoomGestures = enableZoom,
            compactOverlay = compact,
            onStatusChanged = onStatusChanged,
            modifier = Modifier.fillMaxSize()
        )

        // Top overlay strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 2.dp else 4.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = camera.name,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(glass.recording)
                )
            } else if (!compact) {
                StatusBeacon(status = camera.status, compact = true)
            }
        }

        if (!compact) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${camera.protocol.name} • CH${camera.channelNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFBBD3F7)
                )
                if (camera.supportsPtz) {
                    Text("PTZ", style = MaterialTheme.typography.labelSmall, color = glass.info)
                }
            }
        }
    }
}

@Composable
private fun EmptyGridSlot(
    slotNumber: Int,
    compact: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val glass = LocalSmartCamGlass.current
    val corner = if (compact) 8.dp else 14.dp
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(glass.glassFillEnd.copy(alpha = 0.45f))
            .border(0.75.dp, glass.glassBorderBottom, RoundedCornerShape(corner))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Empty camera slot $slotNumber",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(if (compact) 16.dp else 24.dp)
            )
            if (!compact) {
                Text(
                    text = "CH $slotNumber",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }
        }
    }
}
