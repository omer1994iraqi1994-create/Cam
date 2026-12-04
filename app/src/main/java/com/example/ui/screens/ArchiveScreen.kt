package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.RecordingEntity
import com.example.data.local.RecordingType
import com.example.ui.components.*
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ArchiveScreen(viewModel: SmartCamViewModel) {
    val context = LocalContext.current
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val usedBytes by viewModel.usedStorageBytes.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()

    var dayOffset by remember { mutableIntStateOf(0) } // 0 = today, -1 = yesterday, etc.
    var filterAllDays by remember { mutableStateOf(true) }
    var selectedType by remember { mutableStateOf<RecordingType?>(null) }
    var selectedCameraId by remember { mutableStateOf<Long?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedMinute by remember { mutableIntStateOf(12 * 60) }
    var playbackRecording by remember { mutableStateOf<RecordingEntity?>(null) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }

    val selectedDayStart = remember(dayOffset) {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val selectedDayEnd = selectedDayStart + 86_400_000L
    val dayFmt = SimpleDateFormat("EEE, dd MMM yyyy", if (isArabic) Locale("ar") else Locale.US)
    val itemTimeFmt = SimpleDateFormat("dd MMM • HH:mm:ss", if (isArabic) Locale("ar") else Locale.US)

    val dayRecordings = remember(recordings, selectedDayStart, selectedDayEnd) {
        recordings.filter { it.startedAt in selectedDayStart until selectedDayEnd }
    }

    val filtered = remember(recordings, filterAllDays, selectedDayStart, selectedDayEnd, selectedType, selectedCameraId, searchQuery) {
        recordings.filter { rec ->
            (filterAllDays || rec.startedAt in selectedDayStart until selectedDayEnd) &&
                (selectedType == null || rec.type == selectedType) &&
                (selectedCameraId == null || rec.cameraId == selectedCameraId) &&
                (searchQuery.isBlank() || rec.cameraName.contains(searchQuery, true) || rec.notes.contains(searchQuery, true))
        }
    }

    val maxBytes = (settings.maxStorageMb.toLong() * 1_048_576L).coerceAtLeast(1L)
    val usageRatio = (usedBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("archive_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.archive_title), style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(
                    onClick = { viewModel.runRetentionCleanup() },
                    modifier = Modifier.testTag("archive_cleanup_btn"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.archive_cleanup))
                }
            }
        }

        // ---- Storage Quota Bar ----
        item {
            GlassCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.archive_storage), style = MaterialTheme.typography.titleSmall)
                    MonospaceBadge(
                        text = "${formatBytes(usedBytes)} / ${settings.maxStorageMb} MB",
                        color = if (usageRatio > 0.85f) glass.offline else MaterialTheme.colorScheme.secondary
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { usageRatio },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (settings.autoDeleteOldRecordings) {
                        if (isArabic) "الحذف التلقائي مفعّل: أقدم من ${settings.retentionDays} يوماً"
                        else "Auto-delete active: older than ${settings.retentionDays} days"
                    } else {
                        if (isArabic) "الحذف التلقائي متوقف" else "Auto-delete disabled"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- 24-Hour Interactive Timeline ----
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.archive_timeline), style = MaterialTheme.typography.titleSmall)
                    FilterChip(
                        selected = !filterAllDays,
                        onClick = { filterAllDays = !filterAllDays },
                        label = { Text(if (filterAllDays) (if (isArabic) "كل الأيام" else "All Days") else (if (isArabic) "هذا اليوم" else "This Day")) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { dayOffset--; filterAllDays = false }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
                    }
                    Text(dayFmt.format(Date(selectedDayStart)), style = MaterialTheme.typography.bodyMedium)
                    IconButton(onClick = { if (dayOffset < 0) dayOffset++ }, enabled = dayOffset < 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
                    }
                }
                RecordingTimelineCanvas(
                    recordingsForDay = dayRecordings,
                    selectedMinuteOfDay = selectedMinute,
                    onSelectMinute = { minute ->
                        selectedMinute = minute
                        // Highlight nearest recording if available
                    }
                )
            }
        }

        // ---- Search & Filters ----
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(if (isArabic) "ابحث باسم الكاميرا أو الملاحظات..." else "Search by camera or notes...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("archive_search_input"),
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text(stringResource(R.string.archive_filter_all)) }
                    )
                }
                items(RecordingType.entries) { type ->
                    val labelRes = when (type) {
                        RecordingType.MANUAL -> R.string.archive_filter_manual
                        RecordingType.MOTION -> R.string.archive_filter_motion
                        RecordingType.CONTINUOUS -> R.string.archive_filter_continuous
                        RecordingType.SNAPSHOT -> R.string.archive_filter_snapshot
                    }
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }
            if (cameras.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCameraId == null,
                            onClick = { selectedCameraId = null },
                            label = { Text(if (isArabic) "كل الكاميرات" else "All Cameras") }
                        )
                    }
                    items(cameras, key = { it.id }) { cam ->
                        FilterChip(
                            selected = selectedCameraId == cam.id,
                            onClick = { selectedCameraId = if (selectedCameraId == cam.id) null else cam.id },
                            label = { Text(cam.name) }
                        )
                    }
                }
            }
        }

        // ---- Playback Speed Selector ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.archive_speed), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 1f, 2f, 4f).forEach { spd ->
                        FilterChip(
                            selected = playbackSpeed == spd,
                            onClick = { playbackSpeed = spd },
                            label = { Text("${spd}x") }
                        )
                    }
                }
            }
        }

        // ---- Recordings List ----
        if (filtered.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = stringResource(R.string.archive_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { rec ->
                val canExport = viewModel.canCurrentUserExport(rec.cameraId)
                val fileExists = rec.filePath.isNotBlank() && File(rec.filePath).exists()
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("recording_card_${rec.id}"),
                    contentPadding = PaddingValues(12.dp),
                    onClick = { playbackRecording = rec }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 88.dp, height = 62.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (fileExists && rec.mimeType.startsWith("image/")) {
                                AsyncImage(
                                    model = File(rec.filePath),
                                    contentDescription = rec.cameraName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = if (rec.type == RecordingType.SNAPSHOT) Icons.Filled.Image else Icons.Filled.PlayCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(rec.cameraName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                MonospaceBadge(text = rec.type.name)
                            }
                            Text(
                                text = itemTimeFmt.format(Date(rec.startedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${if (rec.durationSec > 0) "${rec.durationSec}s • " else ""}${formatBytes(rec.fileSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (canExport) {
                            Column {
                                if (fileExists) {
                                    IconButton(
                                        onClick = {
                                            viewModel.snapshotStorage
                                                .buildShareIntent(rec.filePath, rec.mimeType, rec.cameraName)
                                                ?.let { context.startActivity(it) }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share), modifier = Modifier.size(19.dp))
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteRecording(rec) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = glass.offline, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Recording / Snapshot Viewer Modal with Variable Speed ----
    playbackRecording?.let { rec ->
        val file = rec.filePath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
        Dialog(
            onDismissRequest = { playbackRecording = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rec.cameraName, style = MaterialTheme.typography.titleMedium)
                        Text(itemTimeFmt.format(Date(rec.startedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { playbackRecording = null }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        file != null && rec.mimeType.startsWith("video/") -> {
                            RtspPlayerView(
                                streamUrl = file.toURI().toString(),
                                muted = false,
                                playbackSpeed = playbackSpeed,
                                autoReconnectSec = 0,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        file != null -> {
                            AsyncImage(
                                model = file,
                                contentDescription = rec.cameraName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Text(
                                text = rec.notes.ifBlank { "No local media file attached." },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                if (rec.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(rec.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (rec.mimeType.startsWith("video/")) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.5f, 1f, 2f, 4f).forEach { spd ->
                            FilterChip(
                                selected = playbackSpeed == spd,
                                onClick = { playbackSpeed = spd },
                                label = { Text("${spd}x") }
                            )
                        }
                    }
                }
                if (file != null && viewModel.canCurrentUserExport(rec.cameraId)) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            viewModel.snapshotStorage
                                .buildShareIntent(file.absolutePath, rec.mimeType, rec.cameraName)
                                ?.let { context.startActivity(it) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_share))
                    }
                }
            }
        }
    }
}
