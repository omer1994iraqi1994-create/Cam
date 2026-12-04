package com.example.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real local Android NotificationManager dispatcher supporting separate notification channels
 * for connection status, motion/AI detections, and system security events, honoring snooze timers
 * and armed monitoring schedules.
 */
class AlertNotificationManager(private val context: Context) {

    private val notificationIds = AtomicInteger(1000)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val motionChannel = NotificationChannel(
            CHANNEL_MOTION,
            "Motion & AI Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts triggered when motion or smart event classifications occur."
        }
        val connectionChannel = NotificationChannel(
            CHANNEL_CONNECTION,
            "Camera Connection",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when a monitored camera goes offline or reconnects."
        }
        val systemChannel = NotificationChannel(
            CHANNEL_SYSTEM,
            "Security & System",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Storage retention, backup, and account security notifications."
        }

        manager.createNotificationChannel(motionChannel)
        manager.createNotificationChannel(connectionChannel)
        manager.createNotificationChannel(systemChannel)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isWithinSchedule(
        scheduleEnabled: Boolean,
        startHour: Int,
        endHour: Int,
        activeDaysMask: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!scheduleEnabled) return true
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayBit = 1 shl (cal.get(Calendar.DAY_OF_WEEK) - 1) // Sun=bit0..Sat=bit6
        if (activeDaysMask != 0 && (activeDaysMask and dayBit) == 0) return false
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return if (startHour <= endHour) {
            hour in startHour..endHour
        } else {
            // Overnight schedule, e.g. 22:00 -> 07:00
            hour >= startHour || hour <= endHour
        }
    }

    fun postAlert(
        channelId: String,
        title: String,
        message: String,
        snoozeUntilEpochMs: Long = 0L,
        forceImmediate: Boolean = false
    ): Boolean {
        if (!forceImmediate && snoozeUntilEpochMs > System.currentTimeMillis()) return false
        if (!hasNotificationPermission()) return false
        ensureChannels()

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(
                if (channelId == CHANNEL_MOTION) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationIds.incrementAndGet(), builder.build())
            true
        }.getOrDefault(false)
    }

    companion object {
        const val CHANNEL_MOTION = "smartcam_motion_alerts"
        const val CHANNEL_CONNECTION = "smartcam_connection_alerts"
        const val CHANNEL_SYSTEM = "smartcam_system_alerts"
    }
}
