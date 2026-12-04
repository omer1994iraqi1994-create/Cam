package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.data.local.RecordingEntity
import com.example.data.local.RecordingType
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartCamGlass
import java.util.Calendar
import java.util.Locale

/**
 * Interactive 24-hour recording timeline rendered with Compose Canvas.
 * Displays real recorded segments color-coded by RecordingType and lets users
 * tap or scrub across 00:00–24:00 to jump to a specific minute of the selected day.
 */
@Composable
fun RecordingTimelineCanvas(
    recordingsForDay: List<RecordingEntity>,
    selectedMinuteOfDay: Int,
    onSelectMinute: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalSmartCamGlass.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)

    val formattedTime = String.format(
        Locale.US,
        "%02d:%02d",
        (selectedMinuteOfDay / 60).coerceIn(0, 23),
        (selectedMinuteOfDay % 60).coerceIn(0, 59)
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot(color = primaryColor, label = "Manual")
                LegendDot(color = glass.warning, label = "Motion")
                LegendDot(color = glass.info, label = "Cont.")
                LegendDot(color = glass.online, label = "Snap")
            }
            Text(
                text = formattedTime,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(trackBg)
                .border(0.75.dp, glass.glassBorderTop.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSelectMinute((ratio * 1439f).toInt())
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSelectMinute((ratio * 1439f).toInt())
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp)) {
                val w = size.width
                val h = size.height
                val barTop = h * 0.25f
                val barHeight = h * 0.50f

                // Hour ticks (0..24)
                for (hour in 0..24) {
                    val x = (hour / 24f) * w
                    val isMajor = hour % 6 == 0
                    drawLine(
                        color = if (isMajor) tickColor.copy(alpha = 0.85f) else tickColor.copy(alpha = 0.35f),
                        start = Offset(x, if (isMajor) 0f else h * 0.14f),
                        end = Offset(x, h),
                        strokeWidth = if (isMajor) 1.5.dp.toPx() else 0.75.dp.toPx()
                    )
                }

                // Real recorded segments for the chosen day
                val cal = Calendar.getInstance()
                recordingsForDay.forEach { rec ->
                    cal.timeInMillis = rec.startedAt
                    val startMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                    val durationMin = (rec.durationSec / 60f).coerceAtLeast(8f)
                    val left = (startMin / 1440f) * w
                    val segWidth = ((durationMin / 1440f) * w).coerceAtLeast(5.dp.toPx())
                    val color = when (rec.type) {
                        RecordingType.MANUAL -> primaryColor
                        RecordingType.MOTION -> glass.warning
                        RecordingType.CONTINUOUS -> glass.info
                        RecordingType.SNAPSHOT -> glass.online
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, barTop),
                        size = Size(segWidth.coerceAtMost(w - left), barHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }

                // Scrubber needle
                val needleX = (selectedMinuteOfDay.coerceIn(0, 1439) / 1439f) * w
                drawLine(
                    color = glass.recording,
                    start = Offset(needleX, 0f),
                    end = Offset(needleX, h),
                    strokeWidth = 2.dp.toPx()
                )
                drawCircle(
                    color = glass.recording,
                    radius = 4.5.dp.toPx(),
                    center = Offset(needleX, 3.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
