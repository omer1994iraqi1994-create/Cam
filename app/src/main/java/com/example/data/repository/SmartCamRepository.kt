package com.example.data.repository

import com.example.core.media.SnapshotStorage
import com.example.core.security.InputValidator
import com.example.core.security.KeystoreCryptoManager
import com.example.data.local.*
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.TimeUnit

class SmartCamRepository(
    private val db: AppDatabase,
    private val crypto: KeystoreCryptoManager,
    private val prefs: AppPreferencesRepository,
    private val storage: SnapshotStorage
) {
    val camerasFlow: Flow<List<CameraEntity>> = db.cameraDao().observeAll()
    val recordingsFlow: Flow<List<RecordingEntity>> = db.recordingDao().observeAll()
    val eventsFlow: Flow<List<SecurityEventEntity>> = db.securityEventDao().observeAll()
    val usersFlow: Flow<List<UserAccountEntity>> = db.userAccountDao().observeAll()
    val userCountFlow: Flow<Int> = db.userAccountDao().observeCount()
    val permissionsFlow: Flow<List<CameraPermissionEntity>> = db.cameraPermissionDao().observeAll()
    val gatewaysFlow: Flow<List<RemoteGatewayEntity>> = db.remoteGatewayDao().observeAll()
    val auditLogsFlow: Flow<List<AuditLogEntity>> = db.auditLogDao().observeRecent()
    val settingsFlow: Flow<AppSettings> = prefs.settingsFlow

    fun observeTodayEventsCount(): Flow<Int> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return db.securityEventDao().observeCountSince(cal.timeInMillis)
    }

    fun observePresets(cameraId: Long): Flow<List<PtzPresetEntity>> =
        db.ptzPresetDao().observeForCamera(cameraId)

    fun decryptCameraPassword(camera: CameraEntity): String =
        crypto.decryptSecret(camera.encryptedPassword)

    fun buildLiveStreamUrl(
        camera: CameraEntity,
        quality: StreamQuality,
        useRemoteUrl: Boolean
    ): String {
        val password = decryptCameraPassword(camera)
        if (useRemoteUrl && camera.remoteUrl.isNotBlank() && InputValidator.isValidStreamUrl(camera.remoteUrl)) {
            return camera.remoteUrl.trim()
        }
        val scheme = when (camera.protocol) {
            StreamProtocol.RTSPS -> "rtsps"
            StreamProtocol.HTTP_MJPEG -> if (camera.preferTls) "https" else "http"
            else -> if (camera.preferTls) "rtsps" else "rtsp"
        }
        val path = when (quality) {
            StreamQuality.MAIN -> camera.mainStreamPath
            StreamQuality.BALANCED -> camera.subStreamPath.ifBlank { camera.mainStreamPath }
            StreamQuality.SUB -> camera.subStreamPath.ifBlank { camera.mainStreamPath }
        }
        return InputValidator.buildAuthenticatedUrl(
            scheme = scheme,
            host = camera.host,
            port = camera.port,
            path = path,
            username = camera.username,
            password = password
        )
    }

    fun buildOnvifPtzEndpoint(camera: CameraEntity): String {
        val scheme = if (camera.preferTls) "https" else "http"
        val path = camera.onvifServicePath.ifBlank { "/onvif/ptz_service" }
            .let { if (it.startsWith("/")) it else "/$it" }
        return "$scheme://${camera.host.trim()}:${camera.onvifPort}$path"
    }

    suspend fun saveCamera(
        existingId: Long?,
        name: String,
        locationLabel: String,
        brand: CameraBrand,
        deviceType: DeviceType,
        protocol: StreamProtocol,
        host: String,
        port: Int,
        onvifPort: Int,
        onvifServicePath: String,
        onvifProfileToken: String,
        mainStreamPath: String,
        subStreamPath: String,
        channelNumber: Int,
        username: String,
        rawPassword: String,
        remoteUrl: String,
        supportsPtz: Boolean,
        supportsOpticalZoom: Boolean,
        supportsAudio: Boolean,
        recordingMode: RecordingMode,
        preferTls: Boolean,
        authorizationConfirmed: Boolean,
        actorName: String,
        initialStatus: CameraStatus = CameraStatus.UNKNOWN,
        initialLatencyMs: Long = 0L
    ): Result<Long> = runCatching {
        require(name.trim().length in 1..64) { "Camera name is required (1–64 chars)." }
        require(InputValidator.isValidHost(host) && !InputValidator.isLoopbackOrMetadataHost(host)) {
            "Enter a valid IP address or hostname."
        }
        require(InputValidator.isValidPort(port)) { "Stream port must be 1–65535." }
        require(InputValidator.isValidPort(onvifPort)) { "ONVIF port must be 1–65535." }
        require(InputValidator.isValidStreamPath(mainStreamPath)) { "Main stream path must start with '/'." }
        require(InputValidator.isValidStreamPath(subStreamPath)) { "Sub stream path must start with '/'." }
        require(InputValidator.isValidUsername(username)) { "Username contains invalid characters." }
        if (remoteUrl.isNotBlank()) {
            require(InputValidator.isValidStreamUrl(remoteUrl)) { "Remote URL must be valid rtsp/rtsps/http/https." }
        }
        require(authorizationConfirmed) { "Confirm you are authorized to access this camera." }

        val existing = existingId?.let { db.cameraDao().getById(it) }
        val encryptedPass = when {
            rawPassword.isNotEmpty() -> crypto.encryptSecret(rawPassword)
            existing != null -> existing.encryptedPassword
            else -> ""
        }

        val entity = CameraEntity(
            id = existing?.id ?: 0L,
            name = name.trim(),
            locationLabel = locationLabel.trim().take(64),
            brand = brand,
            deviceType = deviceType,
            protocol = protocol,
            host = host.trim(),
            port = port,
            onvifPort = onvifPort,
            onvifServicePath = onvifServicePath.trim().ifBlank { "/onvif/ptz_service" },
            onvifProfileToken = onvifProfileToken.trim().ifBlank { "Profile_1" },
            mainStreamPath = mainStreamPath.trim().ifBlank { "/stream1" },
            subStreamPath = subStreamPath.trim().ifBlank { "/stream2" },
            channelNumber = channelNumber.coerceIn(1, 64),
            username = username.trim(),
            encryptedPassword = encryptedPass,
            remoteUrl = remoteUrl.trim(),
            preferredQuality = existing?.preferredQuality ?: prefs.settingsFlow.first().defaultQuality,
            supportsPtz = supportsPtz,
            supportsOpticalZoom = supportsOpticalZoom,
            supportsAudio = supportsAudio,
            recordingMode = recordingMode,
            notifyOnMotion = existing?.notifyOnMotion ?: true,
            notifyOnOffline = existing?.notifyOnOffline ?: true,
            notifyOnOnline = existing?.notifyOnOnline ?: true,
            motionSensitivity = existing?.motionSensitivity ?: 65,
            reduceFalseAlarms = existing?.reduceFalseAlarms ?: true,
            preferTls = preferTls,
            authorizationConfirmed = true,
            status = if (initialStatus != CameraStatus.UNKNOWN) initialStatus else existing?.status ?: CameraStatus.UNKNOWN,
            lastLatencyMs = if (initialLatencyMs > 0) initialLatencyMs else existing?.lastLatencyMs ?: 0L,
            lastCheckedAt = if (initialStatus != CameraStatus.UNKNOWN) System.currentTimeMillis() else existing?.lastCheckedAt ?: 0L,
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        val savedId = db.cameraDao().insert(entity)
        logAudit(
            actorName,
            if (existing == null) "CAMERA_ADDED" else "CAMERA_UPDATED",
            "${entity.name} (${entity.host}:${entity.port}, ${entity.protocol.name})"
        )
        savedId
    }

    suspend fun updateCamera(camera: CameraEntity) = db.cameraDao().update(camera)

    suspend fun updateCameraStatus(
        cameraId: Long,
        status: CameraStatus,
        latencyMs: Long,
        errorMessage: String = ""
    ) = db.cameraDao().updateStatus(cameraId, status, latencyMs, System.currentTimeMillis(), errorMessage)

    suspend fun deleteCamera(camera: CameraEntity, actorName: String) {
        db.cameraDao().deleteById(camera.id)
        logAudit(actorName, "CAMERA_DELETED", "${camera.name} (${camera.host})")
    }

    suspend fun addPreset(cameraId: Long, name: String, token: String): Long =
        db.ptzPresetDao().insert(PtzPresetEntity(cameraId = cameraId, name = name.trim(), onvifToken = token))

    suspend fun deletePreset(presetId: Long) = db.ptzPresetDao().deleteById(presetId)

    suspend fun insertRecording(recording: RecordingEntity): Long = db.recordingDao().insert(recording)

    suspend fun deleteRecording(recording: RecordingEntity, actorName: String) {
        if (recording.filePath.isNotBlank()) storage.deleteFileSafely(recording.filePath)
        db.recordingDao().deleteById(recording.id)
        logAudit(actorName, "RECORDING_DELETED", "${recording.cameraName} (${recording.type.name})")
    }

    suspend fun cleanupExpiredRecordings(retentionDays: Int, actorName: String): Int {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.coerceAtLeast(1).toLong())
        val expired = db.recordingDao().getOlderThan(cutoff)
        expired.forEach { if (it.filePath.isNotBlank()) storage.deleteFileSafely(it.filePath) }
        val deleted = db.recordingDao().deleteOlderThan(cutoff)
        if (deleted > 0) {
            logAudit(actorName, "RETENTION_CLEANUP", "Removed $deleted recording(s) older than $retentionDays days")
        }
        return deleted
    }

    suspend fun logEvent(event: SecurityEventEntity): Long = db.securityEventDao().insert(event)
    suspend fun acknowledgeEvent(id: Long) = db.securityEventDao().acknowledge(id)
    suspend fun acknowledgeAllEvents() = db.securityEventDao().acknowledgeAll()
    suspend fun markEventFalseAlarm(id: Long) = db.securityEventDao().markFalseAlarm(id)
    suspend fun deleteEvent(id: Long) = db.securityEventDao().deleteById(id)
    suspend fun clearAllEvents() = db.securityEventDao().clearAll()

    // ---- Users & RBAC ----

    suspend fun createUser(
        username: String,
        displayName: String,
        password: String,
        role: UserRole,
        actorName: String
    ): Result<UserAccountEntity> = runCatching {
        val cleanUser = username.trim().lowercase()
        require(cleanUser.length in 3..32 && InputValidator.isValidUsername(cleanUser)) {
            "Username must be 3–32 safe characters."
        }
        require(displayName.trim().length in 1..48) { "Display name is required." }
        require(password.length >= 6) { "Password must be at least 6 characters." }
        require(db.userAccountDao().findByUsername(cleanUser) == null) { "Username already exists." }

        val entity = UserAccountEntity(
            username = cleanUser,
            displayName = displayName.trim(),
            role = role,
            passwordHash = crypto.hashPasscode(password),
            canExportRecordings = role != UserRole.VIEWER,
            canControlPtz = role != UserRole.VIEWER,
            canManageCameras = role == UserRole.ADMIN
        )
        val id = db.userAccountDao().insert(entity)
        logAudit(actorName, "USER_CREATED", "$cleanUser (${role.name})")
        entity.copy(id = id)
    }

    suspend fun authenticateUser(username: String, password: String): Result<UserAccountEntity> {
        val settings = prefs.settingsFlow.first()
        val now = System.currentTimeMillis()
        if (settings.lockoutUntilMs > now) {
            val sec = ((settings.lockoutUntilMs - now) / 1000L).coerceAtLeast(1)
            return Result.failure(IllegalStateException("Too many failed attempts. Retry in ${sec}s."))
        }
        val user = db.userAccountDao().findByUsername(username.trim())
        if (user == null || !user.isActive || !crypto.verifyPasscode(password, user.passwordHash)) {
            val nextFails = settings.failedAuthAttempts + 1
            val lockUntil = if (nextFails >= 5) now + 30_000L else 0L
            prefs.update {
                it.copy(
                    failedAuthAttempts = if (lockUntil > 0) 0 else nextFails,
                    lockoutUntilMs = lockUntil
                )
            }
            return Result.failure(IllegalArgumentException("Invalid username or password."))
        }
        prefs.update {
            it.copy(activeUserId = user.id, failedAuthAttempts = 0, lockoutUntilMs = 0L)
        }
        logAudit(user.displayName, "SIGN_IN", "Local secure sign-in (${user.role.name})")
        return Result.success(user)
    }

    suspend fun deleteUser(user: UserAccountEntity, actorName: String): Result<Unit> = runCatching {
        val count = db.userAccountDao().countOnce()
        require(count > 1) { "Cannot delete the last remaining user account." }
        db.userAccountDao().deleteById(user.id)
        logAudit(actorName, "USER_DELETED", user.username)
    }

    suspend fun grantCameraPermission(
        userId: Long,
        cameraId: Long,
        canView: Boolean,
        canPtz: Boolean,
        canExport: Boolean,
        actorName: String
    ): String {
        val token = crypto.generateSecureToken(18)
        db.cameraPermissionDao().upsert(
            CameraPermissionEntity(
                userId = userId,
                cameraId = cameraId,
                canView = canView,
                canPtz = canPtz,
                canExport = canExport,
                shareToken = token
            )
        )
        logAudit(actorName, "CAMERA_SHARED", "userId=$userId cameraId=$cameraId ptz=$canPtz export=$canExport")
        return token
    }

    suspend fun revokeCameraPermission(userId: Long, cameraId: Long, actorName: String) {
        db.cameraPermissionDao().revoke(userId, cameraId)
        logAudit(actorName, "CAMERA_SHARE_REVOKED", "userId=$userId cameraId=$cameraId")
    }

    // ---- PIN Lock ----

    suspend fun setPinCode(pin: String, actorName: String): Result<Unit> = runCatching {
        require(pin.length in 4..6 && pin.all { it.isDigit() }) { "PIN must be 4–6 digits." }
        val hash = crypto.hashPasscode(pin)
        prefs.update { it.copy(pinLockEnabled = true, pinHash = hash) }
        logAudit(actorName, "PIN_ENABLED", "App PIN lock updated")
    }

    suspend fun disablePinCode(actorName: String) {
        prefs.update { it.copy(pinLockEnabled = false, pinHash = "", biometricEnabled = false) }
        logAudit(actorName, "PIN_DISABLED", "App PIN lock disabled")
    }

    suspend fun verifyPin(pin: String): Result<Boolean> {
        val s = prefs.settingsFlow.first()
        val now = System.currentTimeMillis()
        if (s.lockoutUntilMs > now) {
            val sec = ((s.lockoutUntilMs - now) / 1000L).coerceAtLeast(1)
            return Result.failure(IllegalStateException("Locked for ${sec}s due to failed attempts."))
        }
        val ok = s.pinHash.isNotBlank() && crypto.verifyPasscode(pin, s.pinHash)
        if (ok) {
            prefs.update { it.copy(failedAuthAttempts = 0, lockoutUntilMs = 0L) }
        } else {
            val fails = s.failedAuthAttempts + 1
            val lockUntil = if (fails >= 5) now + 30_000L else 0L
            prefs.update {
                it.copy(
                    failedAuthAttempts = if (lockUntil > 0) 0 else fails,
                    lockoutUntilMs = lockUntil
                )
            }
        }
        return Result.success(ok)
    }

    // ---- Remote Gateways ----

    suspend fun saveGateway(gateway: RemoteGatewayEntity, actorName: String): Result<Long> = runCatching {
        require(gateway.name.trim().isNotEmpty()) { "Gateway name is required." }
        require(InputValidator.isValidHost(gateway.host) && !InputValidator.isLoopbackOrMetadataHost(gateway.host)) {
            "Valid gateway host/IP is required."
        }
        require(InputValidator.isValidPort(gateway.port)) { "Port must be 1–65535." }
        val id = db.remoteGatewayDao().insert(gateway.copy(name = gateway.name.trim(), host = gateway.host.trim()))
        logAudit(actorName, "GATEWAY_SAVED", "${gateway.name} (${gateway.protocol.name})")
        id
    }

    suspend fun updateGateway(gateway: RemoteGatewayEntity) = db.remoteGatewayDao().update(gateway)

    suspend fun deleteGateway(id: Long, actorName: String) {
        db.remoteGatewayDao().deleteById(id)
        logAudit(actorName, "GATEWAY_DELETED", "gatewayId=$id")
    }

    // ---- Encrypted Backup & Restore ----

    suspend fun exportEncryptedBackup(
        passphrase: String,
        includeCameraPasswords: Boolean,
        actorName: String
    ): Result<String> = runCatching {
        require(passphrase.length >= 6) { "Backup passphrase must be at least 6 characters." }
        val settings = prefs.settingsFlow.first()
        val cameras = db.cameraDao().getAllOnce()
        val gateways = db.remoteGatewayDao().getAllOnce()

        val root = JSONObject().apply {
            put("app", "SmartCamPro")
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("settings", JSONObject().apply {
                put("themeMode", settings.themeMode.name)
                put("language", settings.language.code)
                put("defaultQuality", settings.defaultQuality.name)
                put("useRtspTcp", settings.useRtspTcp)
                put("defaultMuteAudio", settings.defaultMuteAudio)
                put("retentionDays", settings.retentionDays)
                put("autoDeleteOldRecordings", settings.autoDeleteOldRecordings)
                put("scheduleEnabled", settings.scheduleEnabled)
                put("scheduleStartHour", settings.scheduleStartHour)
                put("scheduleEndHour", settings.scheduleEndHour)
                put("scheduleDaysMask", settings.scheduleDaysMask)
            })
            put("cameras", JSONArray().apply {
                cameras.forEach { c ->
                    put(JSONObject().apply {
                        put("name", c.name)
                        put("locationLabel", c.locationLabel)
                        put("brand", c.brand.name)
                        put("deviceType", c.deviceType.name)
                        put("protocol", c.protocol.name)
                        put("host", c.host)
                        put("port", c.port)
                        put("onvifPort", c.onvifPort)
                        put("onvifServicePath", c.onvifServicePath)
                        put("onvifProfileToken", c.onvifProfileToken)
                        put("mainStreamPath", c.mainStreamPath)
                        put("subStreamPath", c.subStreamPath)
                        put("channelNumber", c.channelNumber)
                        put("username", c.username)
                        if (includeCameraPasswords) {
                            put("password", decryptCameraPassword(c))
                        }
                        put("remoteUrl", c.remoteUrl)
                        put("supportsPtz", c.supportsPtz)
                        put("supportsOpticalZoom", c.supportsOpticalZoom)
                        put("supportsAudio", c.supportsAudio)
                        put("recordingMode", c.recordingMode.name)
                        put("preferTls", c.preferTls)
                    })
                }
            })
            put("gateways", JSONArray().apply {
                gateways.forEach { g ->
                    put(JSONObject().apply {
                        put("name", g.name)
                        put("protocol", g.protocol.name)
                        put("host", g.host)
                        put("port", g.port)
                        put("verifyTls", g.verifyTls)
                        put("notes", g.notes)
                    })
                }
            })
        }

        val encrypted = crypto.encryptWithPassphrase(root.toString(), passphrase)
        logAudit(actorName, "BACKUP_EXPORTED", "${cameras.size} camera(s), ${gateways.size} gateway(s)")
        encrypted
    }

    suspend fun importEncryptedBackup(
        envelope: String,
        passphrase: String,
        actorName: String
    ): Result<Int> = runCatching {
        val rawJson = crypto.decryptWithPassphrase(envelope, passphrase).getOrThrow()
        val root = JSONObject(rawJson)
        require(root.optString("app") == "SmartCamPro") { "Unrecognized backup archive." }

        root.optJSONObject("settings")?.let { s ->
            prefs.update { cur ->
                cur.copy(
                    themeMode = ThemeMode.entries.firstOrNull { it.name == s.optString("themeMode") } ?: cur.themeMode,
                    language = AppLanguage.entries.firstOrNull { it.code == s.optString("language") } ?: cur.language,
                    defaultQuality = StreamQuality.entries.firstOrNull { it.name == s.optString("defaultQuality") } ?: cur.defaultQuality,
                    useRtspTcp = s.optBoolean("useRtspTcp", cur.useRtspTcp),
                    defaultMuteAudio = s.optBoolean("defaultMuteAudio", cur.defaultMuteAudio),
                    retentionDays = s.optInt("retentionDays", cur.retentionDays).coerceIn(1, 365),
                    autoDeleteOldRecordings = s.optBoolean("autoDeleteOldRecordings", cur.autoDeleteOldRecordings),
                    scheduleEnabled = s.optBoolean("scheduleEnabled", cur.scheduleEnabled),
                    scheduleStartHour = s.optInt("scheduleStartHour", cur.scheduleStartHour).coerceIn(0, 23),
                    scheduleEndHour = s.optInt("scheduleEndHour", cur.scheduleEndHour).coerceIn(0, 23),
                    scheduleDaysMask = s.optInt("scheduleDaysMask", cur.scheduleDaysMask)
                )
            }
        }

        var importedCameras = 0
        val camArr = root.optJSONArray("cameras") ?: JSONArray()
        for (i in 0 until camArr.length()) {
            val c = camArr.optJSONObject(i) ?: continue
            val host = c.optString("host")
            if (!InputValidator.isValidHost(host) || InputValidator.isLoopbackOrMetadataHost(host)) continue
            val pass = c.optString("password", "")
            db.cameraDao().insert(
                CameraEntity(
                    name = c.optString("name", "Camera $host").take(64),
                    locationLabel = c.optString("locationLabel", "").take(64),
                    brand = CameraBrand.entries.firstOrNull { it.name == c.optString("brand") } ?: CameraBrand.GENERIC,
                    deviceType = DeviceType.entries.firstOrNull { it.name == c.optString("deviceType") } ?: DeviceType.IP_CAMERA,
                    protocol = StreamProtocol.entries.firstOrNull { it.name == c.optString("protocol") } ?: StreamProtocol.RTSP,
                    host = host,
                    port = c.optInt("port", 554).coerceIn(1, 65535),
                    onvifPort = c.optInt("onvifPort", 80).coerceIn(1, 65535),
                    onvifServicePath = c.optString("onvifServicePath", "/onvif/ptz_service"),
                    onvifProfileToken = c.optString("onvifProfileToken", "Profile_1"),
                    mainStreamPath = c.optString("mainStreamPath", "/stream1"),
                    subStreamPath = c.optString("subStreamPath", "/stream2"),
                    channelNumber = c.optInt("channelNumber", 1).coerceIn(1, 64),
                    username = c.optString("username", ""),
                    encryptedPassword = if (pass.isNotEmpty()) crypto.encryptSecret(pass) else "",
                    remoteUrl = c.optString("remoteUrl", ""),
                    supportsPtz = c.optBoolean("supportsPtz", false),
                    supportsOpticalZoom = c.optBoolean("supportsOpticalZoom", false),
                    supportsAudio = c.optBoolean("supportsAudio", true),
                    recordingMode = RecordingMode.entries.firstOrNull { it.name == c.optString("recordingMode") } ?: RecordingMode.MANUAL,
                    preferTls = c.optBoolean("preferTls", false)
                )
            )
            importedCameras++
        }

        val gwArr = root.optJSONArray("gateways") ?: JSONArray()
        for (i in 0 until gwArr.length()) {
            val g = gwArr.optJSONObject(i) ?: continue
            val host = g.optString("host")
            if (!InputValidator.isValidHost(host)) continue
            db.remoteGatewayDao().insert(
                RemoteGatewayEntity(
                    name = g.optString("name", host).take(48),
                    protocol = GatewayProtocol.entries.firstOrNull { it.name == g.optString("protocol") } ?: GatewayProtocol.WIREGUARD_VPN,
                    host = host,
                    port = g.optInt("port", 51820).coerceIn(1, 65535),
                    verifyTls = g.optBoolean("verifyTls", true),
                    notes = g.optString("notes", "")
                )
            )
        }

        logAudit(actorName, "BACKUP_RESTORED", "Imported $importedCameras camera(s)")
        importedCameras
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = prefs.update(transform)

    suspend fun logAudit(actor: String, action: String, detail: String) {
        db.auditLogDao().insert(
            AuditLogEntity(
                actorName = actor.ifBlank { "System" },
                action = action,
                detail = detail.take(200)
            )
        )
    }

    suspend fun clearAuditLogs() = db.auditLogDao().clear()
}
