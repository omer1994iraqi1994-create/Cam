package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.RecordingMode
import com.example.data.local.StreamQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.smartCamDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smart_cam_pro_prefs"
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }
enum class AppLanguage(val code: String) { ARABIC("ar"), ENGLISH("en") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.ARABIC,
    val defaultQuality: StreamQuality = StreamQuality.SUB,
    val useRtspTcp: Boolean = true,
    val hardwareDecode: Boolean = true,
    val autoReconnectSec: Int = 8,
    val defaultMuteAudio: Boolean = true,
    val audioVolumePercent: Int = 80,
    val defaultRecordingMode: RecordingMode = RecordingMode.MANUAL,
    val autoDeleteOldRecordings: Boolean = true,
    val retentionDays: Int = 14,
    val maxStorageMb: Int = 2048,
    val notificationsEnabled: Boolean = true,
    val notifyMotion: Boolean = true,
    val notifyOffline: Boolean = true,
    val notifyOnline: Boolean = true,
    val scheduleEnabled: Boolean = false,
    val scheduleStartHour: Int = 22,
    val scheduleEndHour: Int = 7,
    val scheduleDaysMask: Int = 0b1111111,
    val alertsSnoozeUntilMs: Long = 0L,
    val allowExternalCloudUpload: Boolean = false,
    val pinLockEnabled: Boolean = false,
    val pinHash: String = "",
    val biometricEnabled: Boolean = false,
    val autoLockMinutes: Int = 5,
    val activeUserId: Long = -1L,
    val failedAuthAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L,
    val batterySaverMode: Boolean = false,
    val preferRemoteOverCellular: Boolean = true
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val USE_RTSP_TCP = booleanPreferencesKey("use_rtsp_tcp")
        val HARDWARE_DECODE = booleanPreferencesKey("hardware_decode")
        val AUTO_RECONNECT_SEC = intPreferencesKey("auto_reconnect_sec")
        val DEFAULT_MUTE = booleanPreferencesKey("default_mute")
        val AUDIO_VOLUME = intPreferencesKey("audio_volume")
        val DEFAULT_REC_MODE = stringPreferencesKey("default_rec_mode")
        val AUTO_DELETE_REC = booleanPreferencesKey("auto_delete_rec")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
        val MAX_STORAGE_MB = intPreferencesKey("max_storage_mb")
        val NOTIF_ENABLED = booleanPreferencesKey("notif_enabled")
        val NOTIF_MOTION = booleanPreferencesKey("notif_motion")
        val NOTIF_OFFLINE = booleanPreferencesKey("notif_offline")
        val NOTIF_ONLINE = booleanPreferencesKey("notif_online")
        val SCHED_ENABLED = booleanPreferencesKey("sched_enabled")
        val SCHED_START = intPreferencesKey("sched_start")
        val SCHED_END = intPreferencesKey("sched_end")
        val SCHED_DAYS = intPreferencesKey("sched_days")
        val SNOOZE_UNTIL = longPreferencesKey("snooze_until")
        val ALLOW_CLOUD_UPLOAD = booleanPreferencesKey("allow_cloud_upload")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val AUTO_LOCK_MIN = intPreferencesKey("auto_lock_min")
        val ACTIVE_USER_ID = longPreferencesKey("active_user_id")
        val FAILED_AUTH = intPreferencesKey("failed_auth")
        val LOCKOUT_UNTIL = longPreferencesKey("lockout_until")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver")
        val PREFER_REMOTE_CELL = booleanPreferencesKey("prefer_remote_cell")
    }

    val settingsFlow: Flow<AppSettings> = context.smartCamDataStore.data.map { p ->
        AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == p[Keys.THEME_MODE] } ?: ThemeMode.DARK,
            language = AppLanguage.entries.firstOrNull { it.code == p[Keys.LANGUAGE] } ?: AppLanguage.ARABIC,
            defaultQuality = StreamQuality.entries.firstOrNull { it.name == p[Keys.DEFAULT_QUALITY] } ?: StreamQuality.SUB,
            useRtspTcp = p[Keys.USE_RTSP_TCP] ?: true,
            hardwareDecode = p[Keys.HARDWARE_DECODE] ?: true,
            autoReconnectSec = p[Keys.AUTO_RECONNECT_SEC] ?: 8,
            defaultMuteAudio = p[Keys.DEFAULT_MUTE] ?: true,
            audioVolumePercent = p[Keys.AUDIO_VOLUME] ?: 80,
            defaultRecordingMode = RecordingMode.entries.firstOrNull { it.name == p[Keys.DEFAULT_REC_MODE] } ?: RecordingMode.MANUAL,
            autoDeleteOldRecordings = p[Keys.AUTO_DELETE_REC] ?: true,
            retentionDays = p[Keys.RETENTION_DAYS] ?: 14,
            maxStorageMb = p[Keys.MAX_STORAGE_MB] ?: 2048,
            notificationsEnabled = p[Keys.NOTIF_ENABLED] ?: true,
            notifyMotion = p[Keys.NOTIF_MOTION] ?: true,
            notifyOffline = p[Keys.NOTIF_OFFLINE] ?: true,
            notifyOnline = p[Keys.NOTIF_ONLINE] ?: true,
            scheduleEnabled = p[Keys.SCHED_ENABLED] ?: false,
            scheduleStartHour = p[Keys.SCHED_START] ?: 22,
            scheduleEndHour = p[Keys.SCHED_END] ?: 7,
            scheduleDaysMask = p[Keys.SCHED_DAYS] ?: 0b1111111,
            alertsSnoozeUntilMs = p[Keys.SNOOZE_UNTIL] ?: 0L,
            allowExternalCloudUpload = p[Keys.ALLOW_CLOUD_UPLOAD] ?: false,
            pinLockEnabled = p[Keys.PIN_ENABLED] ?: false,
            pinHash = p[Keys.PIN_HASH] ?: "",
            biometricEnabled = p[Keys.BIOMETRIC_ENABLED] ?: false,
            autoLockMinutes = p[Keys.AUTO_LOCK_MIN] ?: 5,
            activeUserId = p[Keys.ACTIVE_USER_ID] ?: -1L,
            failedAuthAttempts = p[Keys.FAILED_AUTH] ?: 0,
            lockoutUntilMs = p[Keys.LOCKOUT_UNTIL] ?: 0L,
            batterySaverMode = p[Keys.BATTERY_SAVER] ?: false,
            preferRemoteOverCellular = p[Keys.PREFER_REMOTE_CELL] ?: true
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.smartCamDataStore.edit { prefs ->
            val current = AppSettings(
                themeMode = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.DARK,
                language = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] } ?: AppLanguage.ARABIC,
                defaultQuality = StreamQuality.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_QUALITY] } ?: StreamQuality.SUB,
                useRtspTcp = prefs[Keys.USE_RTSP_TCP] ?: true,
                hardwareDecode = prefs[Keys.HARDWARE_DECODE] ?: true,
                autoReconnectSec = prefs[Keys.AUTO_RECONNECT_SEC] ?: 8,
                defaultMuteAudio = prefs[Keys.DEFAULT_MUTE] ?: true,
                audioVolumePercent = prefs[Keys.AUDIO_VOLUME] ?: 80,
                defaultRecordingMode = RecordingMode.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_REC_MODE] } ?: RecordingMode.MANUAL,
                autoDeleteOldRecordings = prefs[Keys.AUTO_DELETE_REC] ?: true,
                retentionDays = prefs[Keys.RETENTION_DAYS] ?: 14,
                maxStorageMb = prefs[Keys.MAX_STORAGE_MB] ?: 2048,
                notificationsEnabled = prefs[Keys.NOTIF_ENABLED] ?: true,
                notifyMotion = prefs[Keys.NOTIF_MOTION] ?: true,
                notifyOffline = prefs[Keys.NOTIF_OFFLINE] ?: true,
                notifyOnline = prefs[Keys.NOTIF_ONLINE] ?: true,
                scheduleEnabled = prefs[Keys.SCHED_ENABLED] ?: false,
                scheduleStartHour = prefs[Keys.SCHED_START] ?: 22,
                scheduleEndHour = prefs[Keys.SCHED_END] ?: 7,
                scheduleDaysMask = prefs[Keys.SCHED_DAYS] ?: 0b1111111,
                alertsSnoozeUntilMs = prefs[Keys.SNOOZE_UNTIL] ?: 0L,
                allowExternalCloudUpload = prefs[Keys.ALLOW_CLOUD_UPLOAD] ?: false,
                pinLockEnabled = prefs[Keys.PIN_ENABLED] ?: false,
                pinHash = prefs[Keys.PIN_HASH] ?: "",
                biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
                autoLockMinutes = prefs[Keys.AUTO_LOCK_MIN] ?: 5,
                activeUserId = prefs[Keys.ACTIVE_USER_ID] ?: -1L,
                failedAuthAttempts = prefs[Keys.FAILED_AUTH] ?: 0,
                lockoutUntilMs = prefs[Keys.LOCKOUT_UNTIL] ?: 0L,
                batterySaverMode = prefs[Keys.BATTERY_SAVER] ?: false,
                preferRemoteOverCellular = prefs[Keys.PREFER_REMOTE_CELL] ?: true
            )
            val next = transform(current)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.LANGUAGE] = next.language.code
            prefs[Keys.DEFAULT_QUALITY] = next.defaultQuality.name
            prefs[Keys.USE_RTSP_TCP] = next.useRtspTcp
            prefs[Keys.HARDWARE_DECODE] = next.hardwareDecode
            prefs[Keys.AUTO_RECONNECT_SEC] = next.autoReconnectSec
            prefs[Keys.DEFAULT_MUTE] = next.defaultMuteAudio
            prefs[Keys.AUDIO_VOLUME] = next.audioVolumePercent
            prefs[Keys.DEFAULT_REC_MODE] = next.defaultRecordingMode.name
            prefs[Keys.AUTO_DELETE_REC] = next.autoDeleteOldRecordings
            prefs[Keys.RETENTION_DAYS] = next.retentionDays
            prefs[Keys.MAX_STORAGE_MB] = next.maxStorageMb
            prefs[Keys.NOTIF_ENABLED] = next.notificationsEnabled
            prefs[Keys.NOTIF_MOTION] = next.notifyMotion
            prefs[Keys.NOTIF_OFFLINE] = next.notifyOffline
            prefs[Keys.NOTIF_ONLINE] = next.notifyOnline
            prefs[Keys.SCHED_ENABLED] = next.scheduleEnabled
            prefs[Keys.SCHED_START] = next.scheduleStartHour
            prefs[Keys.SCHED_END] = next.scheduleEndHour
            prefs[Keys.SCHED_DAYS] = next.scheduleDaysMask
            prefs[Keys.SNOOZE_UNTIL] = next.alertsSnoozeUntilMs
            prefs[Keys.ALLOW_CLOUD_UPLOAD] = next.allowExternalCloudUpload
            prefs[Keys.PIN_ENABLED] = next.pinLockEnabled
            prefs[Keys.PIN_HASH] = next.pinHash
            prefs[Keys.BIOMETRIC_ENABLED] = next.biometricEnabled
            prefs[Keys.AUTO_LOCK_MIN] = next.autoLockMinutes
            prefs[Keys.ACTIVE_USER_ID] = next.activeUserId
            prefs[Keys.FAILED_AUTH] = next.failedAuthAttempts
            prefs[Keys.LOCKOUT_UNTIL] = next.lockoutUntilMs
            prefs[Keys.BATTERY_SAVER] = next.batterySaverMode
            prefs[Keys.PREFER_REMOTE_CELL] = next.preferRemoteOverCellular
        }
    }
}
