package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class CameraBrand { HIKVISION, DAHUA, REOLINK, UNIVIEW, AXIS, TAPO, GENERIC }
enum class DeviceType { IP_CAMERA, DVR, NVR }
enum class StreamProtocol { RTSP, RTSPS, ONVIF, HTTP_MJPEG }
enum class StreamQuality { SUB, BALANCED, MAIN }
enum class RecordingMode { MANUAL, MOTION, CONTINUOUS }
enum class RecordingType { MANUAL, MOTION, CONTINUOUS, SNAPSHOT }
enum class EventCategory { MOTION, PERSON, VEHICLE, CAMERA_OFFLINE, CAMERA_ONLINE, FALSE_ALARM, SECURITY }
enum class EventSeverity { INFO, LOW, MEDIUM, HIGH, CRITICAL }
enum class UserRole { ADMIN, OPERATOR, VIEWER }
enum class CameraStatus { UNKNOWN, ONLINE, CONNECTING, OFFLINE, AUTH_ERROR }
enum class GatewayProtocol { WIREGUARD_VPN, OPENVPN, RTSPS_RELAY, HTTPS_PROXY }

@Entity(tableName = "cameras")
data class CameraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val locationLabel: String = "",
    val brand: CameraBrand = CameraBrand.GENERIC,
    val deviceType: DeviceType = DeviceType.IP_CAMERA,
    val protocol: StreamProtocol = StreamProtocol.RTSP,
    val host: String,
    val port: Int = 554,
    val onvifPort: Int = 80,
    val onvifServicePath: String = "/onvif/ptz_service",
    val onvifProfileToken: String = "Profile_1",
    val mainStreamPath: String = "/stream1",
    val subStreamPath: String = "/stream2",
    val channelNumber: Int = 1,
    val username: String = "",
    /** Encrypted via Android Keystore AES-256-GCM ("v1:iv:cipher"). Never plaintext. */
    val encryptedPassword: String = "",
    val remoteUrl: String = "",
    val preferredQuality: StreamQuality = StreamQuality.SUB,
    val supportsPtz: Boolean = false,
    val supportsOpticalZoom: Boolean = false,
    val supportsAudio: Boolean = true,
    val recordingMode: RecordingMode = RecordingMode.MANUAL,
    val notifyOnMotion: Boolean = true,
    val notifyOnOffline: Boolean = true,
    val notifyOnOnline: Boolean = true,
    val motionSensitivity: Int = 65,
    val reduceFalseAlarms: Boolean = true,
    val preferTls: Boolean = false,
    val authorizationConfirmed: Boolean = true,
    val status: CameraStatus = CameraStatus.UNKNOWN,
    val lastLatencyMs: Long = 0L,
    val lastCheckedAt: Long = 0L,
    val lastErrorMessage: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ptz_presets",
    foreignKeys = [
        ForeignKey(
            entity = CameraEntity::class,
            parentColumns = ["id"],
            childColumns = ["cameraId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cameraId")]
)
data class PtzPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraId: Long,
    val name: String,
    val onvifToken: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "recordings",
    foreignKeys = [
        ForeignKey(
            entity = CameraEntity::class,
            parentColumns = ["id"],
            childColumns = ["cameraId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("cameraId"), Index("startedAt")]
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraId: Long?,
    val cameraName: String,
    val type: RecordingType,
    val filePath: String,
    val mimeType: String,
    val startedAt: Long,
    val durationSec: Long,
    val fileSizeBytes: Long,
    val notes: String = ""
)

@Entity(
    tableName = "security_events",
    indices = [Index("cameraId"), Index("timestamp")]
)
data class SecurityEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraId: Long?,
    val cameraName: String,
    val category: EventCategory,
    val severity: EventSeverity,
    val title: String,
    val description: String,
    val confidencePercent: Int = 0,
    val snapshotPath: String = "",
    val isAcknowledged: Boolean = false,
    val markedFalseAlarm: Boolean = false,
    val isPlaceholderAi: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "users",
    indices = [Index("username", unique = true)]
)
data class UserAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val displayName: String,
    val role: UserRole,
    /** PBKDF2WithHmacSHA256 salted hash. */
    val passwordHash: String,
    val canExportRecordings: Boolean = true,
    val canControlPtz: Boolean = true,
    val canManageCameras: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "camera_permissions",
    primaryKeys = ["userId", "cameraId"],
    foreignKeys = [
        ForeignKey(
            entity = UserAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CameraEntity::class,
            parentColumns = ["id"],
            childColumns = ["cameraId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cameraId")]
)
data class CameraPermissionEntity(
    val userId: Long,
    val cameraId: Long,
    val canView: Boolean = true,
    val canPtz: Boolean = false,
    val canExport: Boolean = false,
    val shareToken: String = "",
    val grantedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "remote_gateways")
data class RemoteGatewayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: GatewayProtocol = GatewayProtocol.WIREGUARD_VPN,
    val host: String,
    val port: Int = 51820,
    val verifyTls: Boolean = true,
    val isEnabled: Boolean = true,
    val notes: String = "",
    val lastLatencyMs: Long = 0L,
    val lastReachable: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs", indices = [Index("timestamp")])
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actorName: String,
    val action: String,
    val detail: String,
    val timestamp: Long = System.currentTimeMillis()
)

class SmartCamConverters {
    @TypeConverter fun fromBrand(v: CameraBrand): String = v.name
    @TypeConverter fun toBrand(v: String): CameraBrand = CameraBrand.entries.firstOrNull { it.name == v } ?: CameraBrand.GENERIC
    @TypeConverter fun fromDeviceType(v: DeviceType): String = v.name
    @TypeConverter fun toDeviceType(v: String): DeviceType = DeviceType.entries.firstOrNull { it.name == v } ?: DeviceType.IP_CAMERA
    @TypeConverter fun fromProtocol(v: StreamProtocol): String = v.name
    @TypeConverter fun toProtocol(v: String): StreamProtocol = StreamProtocol.entries.firstOrNull { it.name == v } ?: StreamProtocol.RTSP
    @TypeConverter fun fromQuality(v: StreamQuality): String = v.name
    @TypeConverter fun toQuality(v: String): StreamQuality = StreamQuality.entries.firstOrNull { it.name == v } ?: StreamQuality.SUB
    @TypeConverter fun fromRecMode(v: RecordingMode): String = v.name
    @TypeConverter fun toRecMode(v: String): RecordingMode = RecordingMode.entries.firstOrNull { it.name == v } ?: RecordingMode.MANUAL
    @TypeConverter fun fromRecType(v: RecordingType): String = v.name
    @TypeConverter fun toRecType(v: String): RecordingType = RecordingType.entries.firstOrNull { it.name == v } ?: RecordingType.MANUAL
    @TypeConverter fun fromEventCat(v: EventCategory): String = v.name
    @TypeConverter fun toEventCat(v: String): EventCategory = EventCategory.entries.firstOrNull { it.name == v } ?: EventCategory.MOTION
    @TypeConverter fun fromEventSev(v: EventSeverity): String = v.name
    @TypeConverter fun toEventSev(v: String): EventSeverity = EventSeverity.entries.firstOrNull { it.name == v } ?: EventSeverity.INFO
    @TypeConverter fun fromRole(v: UserRole): String = v.name
    @TypeConverter fun toRole(v: String): UserRole = UserRole.entries.firstOrNull { it.name == v } ?: UserRole.VIEWER
    @TypeConverter fun fromStatus(v: CameraStatus): String = v.name
    @TypeConverter fun toStatus(v: String): CameraStatus = CameraStatus.entries.firstOrNull { it.name == v } ?: CameraStatus.UNKNOWN
    @TypeConverter fun fromGwProto(v: GatewayProtocol): String = v.name
    @TypeConverter fun toGwProto(v: String): GatewayProtocol = GatewayProtocol.entries.firstOrNull { it.name == v } ?: GatewayProtocol.WIREGUARD_VPN
}
