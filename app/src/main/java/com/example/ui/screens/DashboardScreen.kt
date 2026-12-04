package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.network.TransportKind
import com.example.data.local.CameraEntity
import com.example.data.local.CameraStatus
import com.example.data.local.EventCategory
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: SmartCamViewModel,
    onNavigateLive: () -> Unit,
    onNavigateArchive: () -> Unit,
    onNavigateEvents: () -> Unit,
    onNavigateAddCamera: (tab: Int) -> Unit,
    onNavigateBarcodeLink: () -> Unit,
    onNavigateCameraControl: (cameraId: Long) -> Unit,
    onNavigateRemote: () -> Unit,
    onNavigateSecurity: () -> Unit
) {
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val todayEvents by viewModel.todayEventsCount.collectAsStateWithLifecycle()
    val telemetry by viewModel.networkTelemetry.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val user by viewModel.activeUser.collectAsStateWithLifecycle()
    val isCheckingAll by viewModel.isCheckingAll.collectAsStateWithLifecycle()
    val usedBytes by viewModel.usedStorageBytes.collectAsStateWithLifecycle()

    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()
    val onlineCount = cameras.count { it.status == CameraStatus.ONLINE }
    val offlineCount = cameras.count { it.status == CameraStatus.OFFLINE || it.status == CameraStatus.AUTH_ERROR }
    val isSnoozed = settings.alertsSnoozeUntilMs > System.currentTimeMillis()
    val canManage = viewModel.canCurrentUserManageCameras()

    val timeFmt = SimpleDateFormat("HH:mm • dd MMM", if (isArabic) Locale("ar") else Locale.US)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---- Luxury Obsidian Glass Hero Banner ----
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(glass.glassBorderTop, glass.glassBorderBottom)),
                        RoundedCornerShape(26.dp)
                    )
            ) {
                Image(
                    painter = painterResource(R.drawable.img_hero_vault_1796388952534),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xE8040812),
                                    Color(0xA6071429),
                                    Color(0x4D071429)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_smartcam_logo_1796388952693),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                                Text(
                                    text = user?.displayName?.let {
                                        if (isArabic) "مرحباً، $it" else "Welcome, $it"
                                    } ?: stringResource(R.string.dash_hero_title),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFBBD3F7)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (settings.pinLockEnabled) {
                                IconButton(
                                    onClick = { viewModel.lockNow() },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .testTag("dashboard_lock_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = stringResource(R.string.action_lock_now),
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            user?.let { RoleBadge(role = it.role) }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    (if (isSnoozed) glass.warning else glass.online).copy(alpha = 0.22f)
                                )
                                .border(
                                    0.75.dp,
                                    (if (isSnoozed) glass.warning else glass.online).copy(alpha = 0.6f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { onNavigateEvents() }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isSnoozed) Icons.Filled.NotificationsPaused else Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = if (isSnoozed) glass.warning else glass.online,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(if (isSnoozed) R.string.dash_snoozed else R.string.dash_armed),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }

                        FilledTonalButton(
                            onClick = { viewModel.checkAllCamerasStatus() },
                            enabled = !isCheckingAll && cameras.isNotEmpty(),
                            modifier = Modifier.testTag("dashboard_check_all_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0x3838BDF8),
                                contentColor = Color.White
                            )
                        ) {
                            if (isCheckingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_check_all))
                        }
                    }
                }
            }
        }

        // ---- 4 Real KPI Cards (2x2 or 4-across on wide screens) ----
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 600.dp
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KpiGlassTile(
                            title = stringResource(R.string.dash_total_cameras),
                            value = cameras.size.toString(),
                            icon = Icons.Filled.Videocam,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            tag = "kpi_total_cameras",
                            onClick = onNavigateLive
                        )
                        KpiGlassTile(
                            title = stringResource(R.string.dash_online_cameras),
                            value = onlineCount.toString(),
                            icon = Icons.Filled.CheckCircle,
                            accent = glass.online,
                            modifier = Modifier.weight(1f),
                            tag = "kpi_online_cameras",
                            onClick = onNavigateLive
                        )
                        KpiGlassTile(
                            title = stringResource(R.string.dash_offline_cameras),
                            value = offlineCount.toString(),
                            icon = Icons.Filled.ErrorOutline,
                            accent = glass.offline,
                            modifier = Modifier.weight(1f),
                            tag = "kpi_offline_cameras",
                            onClick = onNavigateLive
                        )
                        KpiGlassTile(
                            title = stringResource(R.string.dash_today_events),
                            value = todayEvents.toString(),
                            icon = Icons.Filled.NotificationsActive,
                            accent = glass.warning,
                            modifier = Modifier.weight(1f),
                            tag = "kpi_today_events",
                            onClick = onNavigateEvents
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiGlassTile(
                                title = stringResource(R.string.dash_total_cameras),
                                value = cameras.size.toString(),
                                icon = Icons.Filled.Videocam,
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                                tag = "kpi_total_cameras",
                                onClick = onNavigateLive
                            )
                            KpiGlassTile(
                                title = stringResource(R.string.dash_online_cameras),
                                value = onlineCount.toString(),
                                icon = Icons.Filled.CheckCircle,
                                accent = glass.online,
                                modifier = Modifier.weight(1f),
                                tag = "kpi_online_cameras",
                                onClick = onNavigateLive
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiGlassTile(
                                title = stringResource(R.string.dash_offline_cameras),
                                value = offlineCount.toString(),
                                icon = Icons.Filled.ErrorOutline,
                                accent = glass.offline,
                                modifier = Modifier.weight(1f),
                                tag = "kpi_offline_cameras",
                                onClick = onNavigateLive
                            )
                            KpiGlassTile(
                                title = stringResource(R.string.dash_today_events),
                                value = todayEvents.toString(),
                                icon = Icons.Filled.NotificationsActive,
                                accent = glass.warning,
                                modifier = Modifier.weight(1f),
                                tag = "kpi_today_events",
                                onClick = onNavigateEvents
                            )
                        }
                    }
                }
            }
        }

        // ---- Featured Section: Link Device to Cameras via Barcode ----
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_barcode_card"),
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(16.dp),
                accentBorder = MaterialTheme.colorScheme.secondary,
                onClick = onNavigateBarcodeLink
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.32f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)
                                    )
                                )
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
                                RoundedCornerShape(16.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.barcode_hero_title),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.barcode_hero_title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            MonospaceBadge(text = "1D+2D", color = MaterialTheme.colorScheme.secondary)
                        }
                        Text(
                            text = stringResource(R.string.barcode_hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.nav_barcode_link),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // ---- Quick Actions ----
        item {
            SectionHeader(title = stringResource(R.string.dash_quick_actions))
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    QuickActionPill(
                        label = stringResource(R.string.nav_barcode_link),
                        icon = Icons.Filled.QrCodeScanner,
                        accent = MaterialTheme.colorScheme.secondary,
                        tag = "quick_action_qr",
                        onClick = onNavigateBarcodeLink
                    )
                }
                if (canManage) {
                    item {
                        QuickActionPill(
                            label = stringResource(R.string.dash_wifi_scan),
                            icon = Icons.Filled.Radar,
                            accent = MaterialTheme.colorScheme.primary,
                            tag = "quick_action_discover",
                            onClick = { onNavigateAddCamera(1) }
                        )
                    }
                    item {
                        QuickActionPill(
                            label = stringResource(R.string.dash_manual_add),
                            icon = Icons.Filled.AddCircleOutline,
                            accent = glass.online,
                            tag = "quick_action_manual",
                            onClick = { onNavigateAddCamera(2) }
                        )
                    }
                }
                item {
                    QuickActionPill(
                        label = stringResource(R.string.nav_remote),
                        icon = Icons.Filled.VpnKey,
                        accent = glass.vpn,
                        tag = "quick_action_remote",
                        onClick = onNavigateRemote
                    )
                }
                item {
                    QuickActionPill(
                        label = stringResource(R.string.nav_security),
                        icon = Icons.Filled.AdminPanelSettings,
                        accent = glass.warning,
                        tag = "quick_action_security",
                        onClick = onNavigateSecurity
                    )
                }
            }
        }

        // ---- Real-Time System & Network Status ----
        item {
            SectionHeader(
                title = stringResource(R.string.dash_system_network),
                actionLabel = stringResource(R.string.action_refresh),
                onAction = { viewModel.refreshNetwork() }
            )
            GlassCard(
                modifier = Modifier.fillMaxWidth().testTag("dashboard_network_card"),
                onClick = onNavigateRemote
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val netIcon = when (telemetry.transport) {
                            TransportKind.WIFI -> Icons.Filled.Wifi
                            TransportKind.CELLULAR -> Icons.Filled.SignalCellularAlt
                            TransportKind.ETHERNET -> Icons.Filled.SettingsEthernet
                            TransportKind.NONE -> Icons.Filled.WifiOff
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    (if (telemetry.isConnected) glass.info else glass.offline).copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = netIcon,
                                contentDescription = null,
                                tint = if (telemetry.isConnected) glass.info else glass.offline
                            )
                        }
                        Column {
                            Text(
                                text = when (telemetry.transport) {
                                    TransportKind.WIFI -> "Wi-Fi • ${telemetry.quality.name}"
                                    TransportKind.CELLULAR -> if (isArabic) "بيانات الجوال • ${telemetry.quality.name}" else "Cellular • ${telemetry.quality.name}"
                                    TransportKind.ETHERNET -> "Ethernet • ${telemetry.quality.name}"
                                    TransportKind.NONE -> stringResource(R.string.status_offline)
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (telemetry.localIpv4.isNotBlank()) "IP ${telemetry.localIpv4}" else "No LAN IPv4",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    MonospaceBadge(
                        text = stringResource(
                            if (telemetry.isVpnActive) R.string.dash_vpn_protected else R.string.dash_direct_lan
                        ),
                        color = if (telemetry.isVpnActive) glass.vpn else MaterialTheme.colorScheme.secondary
                    )
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TelemetryMiniStat(
                        label = if (isArabic) "التحميل" else "Down",
                        value = String.format(Locale.US, "%.0f Mbps", telemetry.downstreamMbps)
                    )
                    TelemetryMiniStat(
                        label = if (isArabic) "الرفع" else "Up",
                        value = String.format(Locale.US, "%.0f Mbps", telemetry.upstreamMbps)
                    )
                    TelemetryMiniStat(
                        label = if (isArabic) "البطارية" else "Battery",
                        value = "${telemetry.batteryPercent}%${if (telemetry.isCharging) " ⚡" else ""}"
                    )
                    TelemetryMiniStat(
                        label = if (isArabic) "التخزين" else "Storage",
                        value = formatBytes(usedBytes)
                    )
                }
            }
        }

        // ---- Connected Cameras or Honest Empty State ----
        item {
            SectionHeader(
                title = stringResource(R.string.dash_recent_cameras),
                actionLabel = if (cameras.isNotEmpty()) stringResource(R.string.dash_view_all) else null,
                onAction = if (cameras.isNotEmpty()) onNavigateLive else null
            )
            if (cameras.isEmpty()) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_empty_cameras_card"),
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.img_empty_cameras_1796388953264),
                        contentDescription = stringResource(R.string.dash_no_cameras_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(165.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.dash_no_cameras_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.dash_no_cameras_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canManage) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onNavigateAddCamera(1) },
                                modifier = Modifier.weight(1f).testTag("empty_discover_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_wifi_scan), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onNavigateAddCamera(2) },
                                modifier = Modifier.weight(1f).testTag("empty_manual_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_manual_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    cameras.take(4).forEach { cam ->
                        DashboardCameraRow(
                            camera = cam,
                            onClick = { onNavigateCameraControl(cam.id) }
                        )
                    }
                }
            }
        }

        // ---- Recent Recordings ----
        item {
            SectionHeader(
                title = stringResource(R.string.dash_recent_recordings),
                actionLabel = if (recordings.isNotEmpty()) stringResource(R.string.dash_view_all) else null,
                onAction = if (recordings.isNotEmpty()) onNavigateArchive else null
            )
            if (recordings.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = stringResource(R.string.dash_no_recordings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recordings.take(6), key = { it.id }) { rec ->
                        GlassCard(
                            modifier = Modifier.width(172.dp),
                            contentPadding = PaddingValues(10.dp),
                            onClick = onNavigateArchive
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                if (rec.filePath.isNotBlank() && File(rec.filePath).exists()) {
                                    AsyncImage(
                                        model = File(rec.filePath),
                                        contentDescription = rec.cameraName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Filled.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                }
                                MonospaceBadge(
                                    text = rec.type.name,
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(rec.cameraName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = timeFmt.format(Date(rec.startedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // ---- Recent Alerts ----
        item {
            SectionHeader(
                title = stringResource(R.string.dash_recent_alerts),
                actionLabel = if (events.isNotEmpty()) stringResource(R.string.dash_view_all) else null,
                onAction = if (events.isNotEmpty()) onNavigateEvents else null
            )
            if (events.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.NotificationsNone, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = stringResource(R.string.dash_no_alerts),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    events.take(4).forEach { ev ->
                        val accent = when (ev.category) {
                            EventCategory.PERSON, EventCategory.CAMERA_OFFLINE -> glass.offline
                            EventCategory.MOTION, EventCategory.VEHICLE -> glass.warning
                            EventCategory.CAMERA_ONLINE -> glass.online
                            else -> glass.info
                        }
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(12.dp),
                            accentBorder = if (!ev.isAcknowledged) accent.copy(alpha = 0.5f) else null,
                            onClick = onNavigateEvents
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        ev.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = SimpleDateFormat("HH:mm", Locale.US).format(Date(ev.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .heightIn(min = 52.dp)
            .testTag(tag),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
        accentBorder = accent.copy(alpha = 0.45f),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(19.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun TelemetryMiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DashboardCameraRow(camera: CameraEntity, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("camera_row_${camera.id}"),
        contentPadding = PaddingValues(14.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (camera.supportsPtz) Icons.Filled.ControlCamera else Icons.Filled.Videocam,
                        contentDescription = camera.name,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = camera.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${camera.brand.name} • ${camera.host}:${camera.port} • ${camera.protocol.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusBeacon(status = camera.status, compact = true)
                if (camera.lastLatencyMs > 0L) {
                    Text(
                        text = "${camera.lastLatencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
    else -> "$bytes B"
}
