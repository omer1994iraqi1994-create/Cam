package com.example.ui.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.SmartCamAppContainer
import com.example.core.ai.AiClassificationResult
import com.example.core.ai.MotionAnalysisResult
import com.example.core.network.ConnectionTestResult
import com.example.core.network.DiscoveredOnvifDevice
import com.example.core.network.DiscoveryProgress
import com.example.core.network.NetworkTelemetry
import com.example.core.network.OnvifCommandResult
import com.example.core.network.TransportKind
import com.example.core.notifications.AlertNotificationManager
import com.example.core.security.BarcodeParseResult
import com.example.core.security.InputValidator
import com.example.core.security.ParsedCameraQr
import com.example.data.local.*
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ActiveRecordingSession(
    val cameraId: Long,
    val cameraName: String,
    val startedAtMs: Long,
    val capturedFrames: Int = 0
)

data class SmartCamUiMessage(
    val id: Long = System.currentTimeMillis(),
    val text: String,
    val isError: Boolean = false
)

data class ScannedBarcodeEntry(
    val id: Long = System.currentTimeMillis(),
    val format: String,
    val summary: String,
    val raw: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class SmartCamViewModel(
    private val container: SmartCamAppContainer
) : ViewModel() {

    private val repo = container.repository
    val snapshotStorage = container.snapshotStorage
    val isHardwareKeystoreAvailable: Boolean get() = container.cryptoManager.isHardwareKeystoreAvailable

    val settings: StateFlow<AppSettings> = repo.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings()
    )

    val allCameras: StateFlow<List<CameraEntity>> = repo.camerasFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val recordings: StateFlow<List<RecordingEntity>> = repo.recordingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val events: StateFlow<List<SecurityEventEntity>> = repo.eventsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val todayEventsCount: StateFlow<Int> = repo.observeTodayEventsCount().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        0
    )

    val users: StateFlow<List<UserAccountEntity>> = repo.usersFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val userCount: StateFlow<Int?> = repo.userCountFlow
        .map<Int, Int?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val permissions: StateFlow<List<CameraPermissionEntity>> = repo.permissionsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val gateways: StateFlow<List<RemoteGatewayEntity>> = repo.gatewaysFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val auditLogs: StateFlow<List<AuditLogEntity>> = repo.auditLogsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val networkTelemetry: StateFlow<NetworkTelemetry> = container.networkMonitor.telemetry

    val activeUser: StateFlow<UserAccountEntity?> = combine(users, settings) { list, s ->
        list.firstOrNull { it.id == s.activeUserId }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Cameras filtered strictly by active user's role & explicit camera permissions. */
    val visibleCameras: StateFlow<List<CameraEntity>> =
        combine(allCameras, activeUser, permissions) { cams, user, perms ->
            when {
                user == null -> emptyList()
                user.role == UserRole.ADMIN -> cams
                else -> {
                    val allowedIds = perms.filter { it.userId == user.id && it.canView }.map { it.cameraId }.toSet()
                    if (allowedIds.isEmpty() && user.role == UserRole.OPERATOR) cams
                    else cams.filter { it.id in allowedIds }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private var lastBackgroundMs: Long = 0L

    private val _gridCount = MutableStateFlow(4)
    val gridCount: StateFlow<Int> = _gridCount.asStateFlow()

    private val _isCheckingAll = MutableStateFlow(false)
    val isCheckingAll: StateFlow<Boolean> = _isCheckingAll.asStateFlow()

    private val _connectionTestLoading = MutableStateFlow(false)
    val connectionTestLoading: StateFlow<Boolean> = _connectionTestLoading.asStateFlow()

    private val _connectionTestResult = MutableStateFlow<ConnectionTestResult?>(null)
    val connectionTestResult: StateFlow<ConnectionTestResult?> = _connectionTestResult.asStateFlow()

    private val _discoveryState = MutableStateFlow<DiscoveryProgress?>(null)
    val discoveryState: StateFlow<DiscoveryProgress?> = _discoveryState.asStateFlow()
    private var discoveryJob: Job? = null

    private val _ptzFeedback = MutableStateFlow<OnvifCommandResult?>(null)
    val ptzFeedback: StateFlow<OnvifCommandResult?> = _ptzFeedback.asStateFlow()

    private val _activeRecordings = MutableStateFlow<Map<Long, ActiveRecordingSession>>(emptyMap())
    val activeRecordings: StateFlow<Map<Long, ActiveRecordingSession>> = _activeRecordings.asStateFlow()

    private val _usedStorageBytes = MutableStateFlow(0L)
    val usedStorageBytes: StateFlow<Long> = _usedStorageBytes.asStateFlow()

    private val _lastMotionResult = MutableStateFlow<MotionAnalysisResult?>(null)
    val lastMotionResult: StateFlow<MotionAnalysisResult?> = _lastMotionResult.asStateFlow()

    private val _aiAnalysisLoading = MutableStateFlow(false)
    val aiAnalysisLoading: StateFlow<Boolean> = _aiAnalysisLoading.asStateFlow()

    private val _aiAnalysisResult = MutableStateFlow<AiClassificationResult?>(null)
    val aiAnalysisResult: StateFlow<AiClassificationResult?> = _aiAnalysisResult.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<SmartCamUiMessage?>(null)
    val snackbarMessage: StateFlow<SmartCamUiMessage?> = _snackbarMessage.asStateFlow()

    private val _barcodeHistory = MutableStateFlow<List<ScannedBarcodeEntry>>(emptyList())
    val barcodeHistory: StateFlow<List<ScannedBarcodeEntry>> = _barcodeHistory.asStateFlow()

    init {
        container.networkMonitor.start()
        refreshStorageUsage()
        viewModelScope.launch {
            val s = repo.settingsFlow.first()
            if (s.pinLockEnabled && s.pinHash.isNotBlank() && s.activeUserId > 0) {
                _isAppLocked.value = true
            }
        }
    }

    override fun onCleared() {
        container.networkMonitor.stop()
        super.onCleared()
    }

    fun onAppBackgrounded() {
        lastBackgroundMs = System.currentTimeMillis()
    }

    fun onAppForegrounded() {
        container.networkMonitor.refresh()
        val s = settings.value
        if (!s.pinLockEnabled || s.pinHash.isBlank() || s.activeUserId <= 0) return
        if (s.autoLockMinutes == 0 && lastBackgroundMs > 0L) {
            _isAppLocked.value = true
        } else if (s.autoLockMinutes > 0 && lastBackgroundMs > 0L) {
            val elapsedMin = (System.currentTimeMillis() - lastBackgroundMs) / 60_000L
            if (elapsedMin >= s.autoLockMinutes) _isAppLocked.value = true
        }
    }

    fun lockNow() {
        if (settings.value.pinLockEnabled && settings.value.pinHash.isNotBlank()) {
            _isAppLocked.value = true
        } else {
            postMessage(
                if (isArabic()) "قم بتفعيل رمز PIN أولاً من شاشة الأمان." else "Enable a PIN first in Security settings.",
                isError = true
            )
        }
    }

    fun unlockWithBiometricSuccess() {
        _isAppLocked.value = false
        _authError.value = null
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun clearConnectionTestResult() {
        _connectionTestResult.value = null
    }

    fun setGridCount(count: Int) {
        if (count in listOf(1, 4, 9, 16)) _gridCount.value = count
    }

    fun isArabic(): Boolean = settings.value.language == AppLanguage.ARABIC

    private fun actorName(): String = activeUser.value?.displayName ?: "Admin"

    private fun postMessage(text: String, isError: Boolean = false) {
        _snackbarMessage.value = SmartCamUiMessage(text = text, isError = isError)
    }

    fun canCurrentUserManageCameras(): Boolean =
        activeUser.value?.role == UserRole.ADMIN || activeUser.value?.canManageCameras == true

    fun canCurrentUserControlPtz(cameraId: Long): Boolean {
        val u = activeUser.value ?: return false
        if (u.role == UserRole.ADMIN) return true
        val specific = permissions.value.firstOrNull { it.userId == u.id && it.cameraId == cameraId }
        return specific?.canPtz ?: (u.role == UserRole.OPERATOR && u.canControlPtz)
    }

    fun canCurrentUserExport(cameraId: Long?): Boolean {
        val u = activeUser.value ?: return false
        if (u.role == UserRole.ADMIN) return true
        if (cameraId != null) {
            val specific = permissions.value.firstOrNull { it.userId == u.id && it.cameraId == cameraId }
            if (specific != null) return specific.canExport
        }
        return u.role == UserRole.OPERATOR && u.canExportRecordings
    }

    // ---- Authentication & PIN ----

    fun createInitialAdmin(username: String, displayName: String, password: String) {
        viewModelScope.launch {
            _authError.value = null
            val res = repo.createUser(username, displayName, password, UserRole.ADMIN, displayName.ifBlank { "Admin" })
            res.onSuccess { user ->
                repo.updateSettings { it.copy(activeUserId = user.id, failedAuthAttempts = 0, lockoutUntilMs = 0L) }
                _isAppLocked.value = false
                postMessage(
                    if (isArabic()) "تم إنشاء حساب المدير المحلي بنجاح." else "Local administrator account created."
                )
            }.onFailure { err ->
                _authError.value = err.message ?: "Failed to create account."
            }
        }
    }

    fun signIn(username: String, password: String) {
        viewModelScope.launch {
            _authError.value = null
            repo.authenticateUser(username, password)
                .onSuccess {
                    _isAppLocked.value = false
                }
                .onFailure { err ->
                    _authError.value = err.message ?: "Sign in failed."
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            val name = actorName()
            repo.logAudit(name, "SIGN_OUT", "User signed out")
            repo.updateSettings { it.copy(activeUserId = -1L) }
            _isAppLocked.value = false
        }
    }

    fun submitPin(pin: String) {
        viewModelScope.launch {
            _authError.value = null
            repo.verifyPin(pin)
                .onSuccess { valid ->
                    if (valid) {
                        _isAppLocked.value = false
                    } else {
                        _authError.value = if (isArabic()) "رمز PIN غير صحيح." else "Incorrect PIN."
                    }
                }
                .onFailure { err ->
                    _authError.value = err.message ?: "Locked."
                }
        }
    }

    fun configurePin(pin: String) {
        viewModelScope.launch {
            repo.setPinCode(pin, actorName())
                .onSuccess {
                    postMessage(if (isArabic()) "تم تفعيل قفل PIN بنجاح." else "PIN app lock enabled.")
                }
                .onFailure { postMessage(it.message ?: "Invalid PIN", true) }
        }
    }

    fun disablePin() {
        viewModelScope.launch {
            repo.disablePinCode(actorName())
            _isAppLocked.value = false
            postMessage(if (isArabic()) "تم إيقاف قفل التطبيق." else "App lock disabled.")
        }
    }

    // ---- Users & Sharing ----

    fun addUser(username: String, displayName: String, password: String, role: UserRole, onDone: () -> Unit) {
        if (!canCurrentUserManageCameras()) {
            postMessage(if (isArabic()) "الصلاحية مقتصرة على المدير." else "Admin role required.", true)
            return
        }
        viewModelScope.launch {
            repo.createUser(username, displayName, password, role, actorName())
                .onSuccess {
                    postMessage(if (isArabic()) "تم إضافة المستخدم." else "User created.")
                    onDone()
                }
                .onFailure { postMessage(it.message ?: "Error creating user", true) }
        }
    }

    fun deleteUser(user: UserAccountEntity) {
        if (user.id == activeUser.value?.id) {
            postMessage(if (isArabic()) "لا يمكن حذف الحساب النشط حالياً." else "Cannot delete active signed-in account.", true)
            return
        }
        viewModelScope.launch {
            repo.deleteUser(user, actorName())
                .onSuccess { postMessage(if (isArabic()) "تم حذف المستخدم." else "User deleted.") }
                .onFailure { postMessage(it.message ?: "Error", true) }
        }
    }

    fun shareCameraWithUser(
        userId: Long,
        cameraId: Long,
        canPtz: Boolean,
        canExport: Boolean,
        onTokenReady: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val token = repo.grantCameraPermission(userId, cameraId, true, canPtz, canExport, actorName())
            postMessage(if (isArabic()) "تم منح صلاحية الكاميرا." else "Camera access granted.")
            onTokenReady(token)
        }
    }

    fun revokeCameraShare(userId: Long, cameraId: Long) {
        viewModelScope.launch {
            repo.revokeCameraPermission(userId, cameraId, actorName())
            postMessage(if (isArabic()) "تم إلغاء مشاركة الكاميرا." else "Camera access revoked.")
        }
    }

    // ---- Cameras, Discovery & Testing ----

    fun startOnvifDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            container.onvifDiscovery.discover(timeoutMs = 5_000L).collect { progress ->
                _discoveryState.value = progress
            }
        }
    }

    fun stopOnvifDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
    }

    fun testCameraConnection(
        host: String,
        port: Int,
        protocol: StreamProtocol,
        streamPath: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            _connectionTestLoading.value = true
            _connectionTestResult.value = null
            try {
                val res = container.connectionTester.testConnection(
                    host = host,
                    port = port,
                    protocol = protocol.name,
                    streamPath = streamPath,
                    username = username,
                    password = password
                )
                _connectionTestResult.value = res
            } catch (e: CancellationException) {
                throw e
            } finally {
                _connectionTestLoading.value = false
            }
        }
    }

    fun saveCamera(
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
        onSaved: (Long) -> Unit
    ) {
        if (!canCurrentUserManageCameras()) {
            postMessage(if (isArabic()) "ليس لديك صلاحية إدارة الكاميرات." else "Admin permission required.", true)
            return
        }
        viewModelScope.launch {
            val tested = _connectionTestResult.value
            val initStatus = when {
                tested == null -> CameraStatus.UNKNOWN
                tested.reachable && tested.authenticated -> CameraStatus.ONLINE
                tested.reachable && tested.statusCode == 401 -> CameraStatus.AUTH_ERROR
                else -> CameraStatus.OFFLINE
            }
            val result = repo.saveCamera(
                existingId = existingId,
                name = name,
                locationLabel = locationLabel,
                brand = brand,
                deviceType = deviceType,
                protocol = protocol,
                host = host,
                port = port,
                onvifPort = onvifPort,
                onvifServicePath = onvifServicePath,
                onvifProfileToken = onvifProfileToken,
                mainStreamPath = mainStreamPath,
                subStreamPath = subStreamPath,
                channelNumber = channelNumber,
                username = username,
                rawPassword = rawPassword,
                remoteUrl = remoteUrl,
                supportsPtz = supportsPtz,
                supportsOpticalZoom = supportsOpticalZoom,
                supportsAudio = supportsAudio,
                recordingMode = recordingMode,
                preferTls = preferTls,
                authorizationConfirmed = authorizationConfirmed,
                actorName = actorName(),
                initialStatus = initStatus,
                initialLatencyMs = tested?.latencyMs ?: 0L
            )
            result.onSuccess { id ->
                _connectionTestResult.value = null
                postMessage(if (isArabic()) "تم حفظ الكاميرا وتشفير بياناتها." else "Camera saved with encrypted credentials.")
                onSaved(id)
            }.onFailure { err ->
                postMessage(err.message ?: "Validation failed.", true)
            }
        }
    }

    fun deleteCamera(camera: CameraEntity) {
        if (!canCurrentUserManageCameras()) return
        viewModelScope.launch {
            repo.deleteCamera(camera, actorName())
            postMessage(if (isArabic()) "تم حذف الكاميرا." else "Camera removed.")
        }
    }

    fun updateCameraAlertPrefs(camera: CameraEntity) {
        viewModelScope.launch { repo.updateCamera(camera) }
    }

    fun shouldUseRemoteUrl(camera: CameraEntity): Boolean {
        val net = networkTelemetry.value
        val s = settings.value
        return camera.remoteUrl.isNotBlank() &&
            s.preferRemoteOverCellular &&
            (net.transport == TransportKind.CELLULAR || net.isVpnActive)
    }

    fun resolveStreamUrl(camera: CameraEntity, quality: StreamQuality): String =
        repo.buildLiveStreamUrl(camera, quality, shouldUseRemoteUrl(camera))

    fun checkAllCamerasStatus() {
        val cams = visibleCameras.value
        if (cams.isEmpty()) {
            postMessage(if (isArabic()) "لا توجد كاميرات لفحصها." else "No cameras to check.")
            return
        }
        viewModelScope.launch {
            _isCheckingAll.value = true
            val s = settings.value
            val inSchedule = container.notificationManager.isWithinSchedule(
                s.scheduleEnabled, s.scheduleStartHour, s.scheduleEndHour, s.scheduleDaysMask
            )
            try {
                for (cam in cams) {
                    val prev = cam.status
                    val pass = repo.decryptCameraPassword(cam)
                    val res = container.connectionTester.testConnection(
                        host = cam.host,
                        port = cam.port,
                        protocol = cam.protocol.name,
                        streamPath = cam.subStreamPath.ifBlank { cam.mainStreamPath },
                        username = cam.username,
                        password = pass,
                        timeoutMs = 2_800
                    )
                    val nextStatus = when {
                        res.reachable && res.authenticated -> CameraStatus.ONLINE
                        res.reachable && res.statusCode == 401 -> CameraStatus.AUTH_ERROR
                        else -> CameraStatus.OFFLINE
                    }
                    repo.updateCameraStatus(cam.id, nextStatus, res.latencyMs, if (nextStatus == CameraStatus.ONLINE) "" else res.message)

                    if (prev == CameraStatus.ONLINE && nextStatus == CameraStatus.OFFLINE) {
                        val title = if (isArabic()) "انقطاع اتصال: ${cam.name}" else "Camera Offline: ${cam.name}"
                        repo.logEvent(
                            SecurityEventEntity(
                                cameraId = cam.id,
                                cameraName = cam.name,
                                category = EventCategory.CAMERA_OFFLINE,
                                severity = EventSeverity.HIGH,
                                title = title,
                                description = res.message
                            )
                        )
                        if (s.notificationsEnabled && s.notifyOffline && cam.notifyOnOffline && inSchedule) {
                            container.notificationManager.postAlert(
                                AlertNotificationManager.CHANNEL_CONNECTION, title, res.message, s.alertsSnoozeUntilMs
                            )
                        }
                    } else if (prev == CameraStatus.OFFLINE && nextStatus == CameraStatus.ONLINE) {
                        val title = if (isArabic()) "عودة الاتصال: ${cam.name}" else "Camera Reconnected: ${cam.name}"
                        repo.logEvent(
                            SecurityEventEntity(
                                cameraId = cam.id,
                                cameraName = cam.name,
                                category = EventCategory.CAMERA_ONLINE,
                                severity = EventSeverity.INFO,
                                title = title,
                                description = "${res.latencyMs}ms"
                            )
                        )
                        if (s.notificationsEnabled && s.notifyOnline && cam.notifyOnOnline && inSchedule) {
                            container.notificationManager.postAlert(
                                AlertNotificationManager.CHANNEL_CONNECTION, title, res.message, s.alertsSnoozeUntilMs
                            )
                        }
                    }
                }
            } finally {
                _isCheckingAll.value = false
            }
        }
    }

    fun reportLivePlayerStatus(cameraId: Long, status: CameraStatus, errorMessage: String = "") {
        viewModelScope.launch {
            repo.updateCameraStatus(cameraId, status, 0L, errorMessage)
        }
    }

    // ---- PTZ & Presets ----

    fun observePresets(cameraId: Long): Flow<List<PtzPresetEntity>> = repo.observePresets(cameraId)

    fun sendPtzMove(camera: CameraEntity, pan: Float, tilt: Float, zoom: Float) {
        if (!canCurrentUserControlPtz(camera.id)) {
            postMessage(if (isArabic()) "ليس لديك صلاحية التحكم بـ PTZ." else "No PTZ permission for your role.", true)
            return
        }
        viewModelScope.launch {
            val res = container.onvifPtzClient.continuousMove(
                endpointUrl = repo.buildOnvifPtzEndpoint(camera),
                profileToken = camera.onvifProfileToken,
                username = camera.username,
                password = repo.decryptCameraPassword(camera),
                pan = pan,
                tilt = tilt,
                zoom = zoom
            )
            _ptzFeedback.value = res
        }
    }

    fun sendPtzStop(camera: CameraEntity) {
        viewModelScope.launch {
            val res = container.onvifPtzClient.stop(
                endpointUrl = repo.buildOnvifPtzEndpoint(camera),
                profileToken = camera.onvifProfileToken,
                username = camera.username,
                password = repo.decryptCameraPassword(camera)
            )
            _ptzFeedback.value = res
        }
    }

    fun savePtzPreset(camera: CameraEntity, presetName: String) {
        if (presetName.isBlank()) return
        viewModelScope.launch {
            val onvifRes = container.onvifPtzClient.setPreset(
                endpointUrl = repo.buildOnvifPtzEndpoint(camera),
                profileToken = camera.onvifProfileToken,
                presetName = presetName,
                username = camera.username,
                password = repo.decryptCameraPassword(camera)
            )
            val token = onvifRes.returnedToken ?: "preset_${System.currentTimeMillis() % 10000}"
            repo.addPreset(camera.id, presetName, token)
            _ptzFeedback.value = onvifRes
            postMessage(
                if (onvifRes.success) {
                    if (isArabic()) "تم حفظ النقطة على الكاميرا والمفضلة." else "Preset saved on camera & locally."
                } else {
                    if (isArabic()) "تم حفظ النقطة محلياً (استجابة ONVIF: ${onvifRes.message})."
                    else "Preset saved locally (ONVIF: ${onvifRes.message})."
                }
            )
        }
    }

    fun gotoPtzPreset(camera: CameraEntity, preset: PtzPresetEntity) {
        if (!canCurrentUserControlPtz(camera.id)) return
        viewModelScope.launch {
            val res = container.onvifPtzClient.gotoPreset(
                endpointUrl = repo.buildOnvifPtzEndpoint(camera),
                profileToken = camera.onvifProfileToken,
                presetToken = preset.onvifToken,
                username = camera.username,
                password = repo.decryptCameraPassword(camera)
            )
            _ptzFeedback.value = res
        }
    }

    fun deletePtzPreset(camera: CameraEntity, preset: PtzPresetEntity) {
        viewModelScope.launch {
            container.onvifPtzClient.removePreset(
                endpointUrl = repo.buildOnvifPtzEndpoint(camera),
                profileToken = camera.onvifProfileToken,
                presetToken = preset.onvifToken,
                username = camera.username,
                password = repo.decryptCameraPassword(camera)
            )
            repo.deletePreset(preset.id)
        }
    }

    // ---- Snapshots & Manual Recording ----

    fun captureSnapshot(camera: CameraEntity, bitmap: Bitmap?, exportToGallery: Boolean = true) {
        if (bitmap == null) {
            postMessage(
                if (isArabic()) "لا يوجد إطار فيديو نشط لالتقاط صورة. تأكد من اتصال البث المباشر."
                else "No active video frame available to capture. Ensure live stream is playing.",
                isError = true
            )
            return
        }
        viewModelScope.launch {
            val saved = container.snapshotStorage.saveSnapshot(bitmap, camera.name, exportToGallery)
            saved.onSuccess { file ->
                repo.insertRecording(
                    RecordingEntity(
                        cameraId = camera.id,
                        cameraName = camera.name,
                        type = RecordingType.SNAPSHOT,
                        filePath = file.filePath,
                        mimeType = "image/jpeg",
                        startedAt = System.currentTimeMillis(),
                        durationSec = 0L,
                        fileSizeBytes = file.fileSizeBytes,
                        notes = if (file.galleryExported) "Saved to Pictures/SmartCamPro" else "App archive"
                    )
                )
                refreshStorageUsage()
                postMessage(
                    if (isArabic()) "تم حفظ اللقطة في الأرشيف." else "Snapshot saved to archive."
                )
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to save snapshot.", true)
            }
        }
    }

    fun toggleManualRecording(camera: CameraEntity, currentFrame: Bitmap? = null) {
        val existing = _activeRecordings.value[camera.id]
        if (existing == null) {
            _activeRecordings.value = _activeRecordings.value + (
                camera.id to ActiveRecordingSession(camera.id, camera.name, System.currentTimeMillis())
                )
            postMessage(
                if (isArabic()) "بدأ تسجيل جلسة ${camera.name}. سيتم حفظ اللقطة والبيانات في الأرشيف عند الإيقاف."
                else "Recording session started for ${camera.name}."
            )
        } else {
            _activeRecordings.value = _activeRecordings.value - camera.id
            val durationSec = ((System.currentTimeMillis() - existing.startedAtMs) / 1000L).coerceAtLeast(1L)
            viewModelScope.launch {
                val frameFile = currentFrame?.let {
                    container.snapshotStorage.saveSnapshot(it, "${camera.name}_rec", false).getOrNull()
                }
                repo.insertRecording(
                    RecordingEntity(
                        cameraId = camera.id,
                        cameraName = camera.name,
                        type = RecordingType.MANUAL,
                        filePath = frameFile?.filePath.orEmpty(),
                        mimeType = if (frameFile != null) "image/jpeg" else "video/mp4",
                        startedAt = existing.startedAtMs,
                        durationSec = durationSec,
                        fileSizeBytes = frameFile?.fileSizeBytes ?: 0L,
                        notes = if (frameFile != null) {
                            "Key frame saved (${durationSec}s session). Continuous raw RTSP MP4 muxing requires camera NVR/SD storage or FFmpeg relay."
                        } else {
                            "Session logged (${durationSec}s) — connect active RTSP stream or NVR storage for raw video frames."
                        }
                    )
                )
                refreshStorageUsage()
                postMessage(
                    if (isArabic()) "تم حفظ التسجيل في الأرشيف (${durationSec} ث)."
                    else "Recording session saved to archive (${durationSec}s)."
                )
            }
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        if (!canCurrentUserExport(recording.cameraId)) {
            postMessage(if (isArabic()) "ليس لديك صلاحية حذف التسجيلات." else "Insufficient permission to delete.", true)
            return
        }
        viewModelScope.launch {
            repo.deleteRecording(recording, actorName())
            refreshStorageUsage()
        }
    }

    fun runRetentionCleanup() {
        viewModelScope.launch {
            val days = settings.value.retentionDays
            val removed = repo.cleanupExpiredRecordings(days, actorName())
            refreshStorageUsage()
            postMessage(
                if (isArabic()) "تم تنظيف $removed ملف(ات) أقدم من $days يوم."
                else "Cleaned up $removed recording(s) older than $days day(s)."
            )
        }
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            val used = withContext(Dispatchers.IO) { container.snapshotStorage.calculateUsedStorageBytes() }
            _usedStorageBytes.value = used
        }
    }

    // ---- Motion Detection & AI Classification ----

    fun processLiveMotionFrame(camera: CameraEntity, frame: Bitmap) {
        val result = container.motionDetector.analyzeFrame(
            frame = frame,
            sensitivity = camera.motionSensitivity,
            reduceFalseAlarms = camera.reduceFalseAlarms
        )
        _lastMotionResult.value = result
        if (result.motionDetected) {
            viewModelScope.launch {
                val savedSnap = container.snapshotStorage.saveSnapshot(frame, "${camera.name}_motion", false).getOrNull()
                val title = if (isArabic()) "اكتشاف حركة: ${camera.name}" else "Motion Detected: ${camera.name}"
                repo.logEvent(
                    SecurityEventEntity(
                        cameraId = camera.id,
                        cameraName = camera.name,
                        category = EventCategory.MOTION,
                        severity = EventSeverity.MEDIUM,
                        title = title,
                        description = result.reason,
                        confidencePercent = result.changePercent.toInt().coerceIn(10, 99),
                        snapshotPath = savedSnap?.filePath.orEmpty()
                    )
                )
                if (camera.recordingMode == RecordingMode.MOTION && savedSnap != null) {
                    repo.insertRecording(
                        RecordingEntity(
                            cameraId = camera.id,
                            cameraName = camera.name,
                            type = RecordingType.MOTION,
                            filePath = savedSnap.filePath,
                            mimeType = "image/jpeg",
                            startedAt = System.currentTimeMillis(),
                            durationSec = 1L,
                            fileSizeBytes = savedSnap.fileSizeBytes,
                            notes = result.reason
                        )
                    )
                    refreshStorageUsage()
                }
                val s = settings.value
                val inSched = container.notificationManager.isWithinSchedule(
                    s.scheduleEnabled, s.scheduleStartHour, s.scheduleEndHour, s.scheduleDaysMask
                )
                if (s.notificationsEnabled && s.notifyMotion && camera.notifyOnMotion && inSched) {
                    container.notificationManager.postAlert(
                        AlertNotificationManager.CHANNEL_MOTION, title, result.reason, s.alertsSnoozeUntilMs
                    )
                }
            }
        }
    }

    fun analyzeSnapshotWithAi(bitmap: Bitmap?, cameraName: String) {
        viewModelScope.launch {
            _aiAnalysisLoading.value = true
            try {
                val s = settings.value
                val result = container.aiRepository.classifySnapshot(
                    bitmap = bitmap,
                    cameraName = cameraName,
                    isArabic = isArabic(),
                    allowExternalCloud = s.allowExternalCloudUpload
                )
                _aiAnalysisResult.value = result
                val savedPath = bitmap?.let {
                    container.snapshotStorage.saveSnapshot(it, "ai_scan", false).getOrNull()?.filePath
                }.orEmpty()
                repo.logEvent(
                    SecurityEventEntity(
                        cameraId = null,
                        cameraName = cameraName,
                        category = result.category,
                        severity = result.severity,
                        title = if (isArabic()) "تحليل لقطة (عينة محلية): $cameraName" else "Snapshot Analysis (Sample): $cameraName",
                        description = result.summary,
                        confidencePercent = result.confidencePercent,
                        snapshotPath = savedPath,
                        isPlaceholderAi = result.isPlaceholder
                    )
                )
                refreshStorageUsage()
            } finally {
                _aiAnalysisLoading.value = false
            }
        }
    }

    fun acknowledgeEvent(id: Long) = viewModelScope.launch { repo.acknowledgeEvent(id) }
    fun acknowledgeAllEvents() = viewModelScope.launch { repo.acknowledgeAllEvents() }
    fun markFalseAlarm(id: Long) = viewModelScope.launch {
        repo.markEventFalseAlarm(id)
        postMessage(
            if (isArabic()) "تم تسجيل الحدث كإنذار خاطئ لتحسين التصفية."
            else "Marked as false alarm."
        )
    }
    fun deleteEvent(id: Long) = viewModelScope.launch { repo.deleteEvent(id) }
    fun clearAllEvents() = viewModelScope.launch { repo.clearAllEvents() }

    // ---- Notifications & Snooze ----

    fun snoozeAlerts(minutes: Int) {
        viewModelScope.launch {
            val until = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
            repo.updateSettings { it.copy(alertsSnoozeUntilMs = until) }
            postMessage(
                if (minutes <= 0) {
                    if (isArabic()) "تم استئناف التنبيهات." else "Alerts resumed."
                } else {
                    if (isArabic()) "تم إيقاف التنبيهات مؤقتاً لمدة $minutes دقيقة." else "Alerts snoozed for $minutes min."
                }
            )
        }
    }

    fun sendTestNotification() {
        val posted = container.notificationManager.postAlert(
            channelId = AlertNotificationManager.CHANNEL_MOTION,
            title = if (isArabic()) "اختبار Smart Cam Pro" else "Smart Cam Pro Test Alert",
            message = if (isArabic()) "نظام الإشعارات المحلية يعمل بنجاح على جهازك." else "Local Android alert notifications are working properly.",
            forceImmediate = true
        )
        postMessage(
            if (posted) {
                if (isArabic()) "تم إرسال إشعار تجريبي." else "Test notification sent."
            } else {
                if (isArabic()) "يرجى منح إذن الإشعارات أولاً." else "Grant notification permission first."
            },
            isError = !posted
        )
    }

    // ---- Remote Gateways ----

    fun saveRemoteGateway(
        name: String,
        protocol: GatewayProtocol,
        host: String,
        port: Int,
        verifyTls: Boolean,
        notes: String,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            repo.saveGateway(
                RemoteGatewayEntity(
                    name = name,
                    protocol = protocol,
                    host = host,
                    port = port,
                    verifyTls = verifyTls,
                    notes = notes
                ),
                actorName()
            ).onSuccess {
                postMessage(if (isArabic()) "تم حفظ البوابة الآمنة." else "Remote gateway saved.")
                onDone()
            }.onFailure { postMessage(it.message ?: "Invalid gateway", true) }
        }
    }

    fun testRemoteGateway(gateway: RemoteGatewayEntity) {
        viewModelScope.launch {
            val proto = when (gateway.protocol) {
                GatewayProtocol.RTSPS_RELAY -> "RTSPS"
                GatewayProtocol.HTTPS_PROXY -> "HTTPS"
                else -> "RTSP"
            }
            val res = container.connectionTester.testConnection(
                host = gateway.host,
                port = gateway.port,
                protocol = proto,
                streamPath = "/",
                username = "",
                password = "",
                timeoutMs = 3_000
            )
            repo.updateGateway(
                gateway.copy(lastReachable = res.reachable, lastLatencyMs = res.latencyMs)
            )
            postMessage(
                if (res.reachable) "${gateway.name}: ${res.latencyMs}ms OK"
                else "${gateway.name}: ${res.message}",
                isError = !res.reachable
            )
        }
    }

    fun deleteRemoteGateway(id: Long) {
        viewModelScope.launch { repo.deleteGateway(id, actorName()) }
    }

    // ---- Settings & Backup ----

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repo.updateSettings(transform) }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setLanguage(lang: AppLanguage) = updateSettings { it.copy(language = lang) }

    suspend fun buildEncryptedBackup(passphrase: String, includePasswords: Boolean): Result<String> =
        repo.exportEncryptedBackup(passphrase, includePasswords, actorName())

    fun restoreEncryptedBackup(envelope: String, passphrase: String) {
        viewModelScope.launch {
            repo.importEncryptedBackup(envelope, passphrase, actorName())
                .onSuccess { count ->
                    postMessage(
                        if (isArabic()) "تمت استعادة النسخة المشفرة ($count كاميرا)."
                        else "Encrypted backup restored ($count camera(s))."
                    )
                }
                .onFailure { err ->
                    postMessage(
                        if (isArabic()) "فشل فك التشفير: تحقق من كلمة المرور وصحة الملف."
                        else "Restore failed: ${err.message ?: "wrong passphrase or invalid file."}",
                        isError = true
                    )
                }
        }
    }

    fun clearAuditLogs() = viewModelScope.launch { repo.clearAuditLogs() }

    fun refreshNetwork() = container.networkMonitor.refresh()

    // ---- 1D/2D Barcode & QR Device Linking ----

    fun showUserMessage(text: String, isError: Boolean = false) {
        postMessage(text, isError)
    }

    fun recordScannedBarcode(raw: String, format: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val safeSummary = when (val parsed = InputValidator.parseAnyBarcode(trimmed, format).getOrNull()) {
            is BarcodeParseResult.SingleCamera -> {
                val c = parsed.camera
                "${c.name.ifBlank { c.host }} (${c.host}:${c.port})"
            }
            is BarcodeParseResult.MultiCameraBundle -> {
                "${parsed.bundleLabel} • ${parsed.cameras.size} cam(s)"
            }
            is BarcodeParseResult.EncryptedBundle -> {
                if (isArabic()) "حزمة ربط مشفرة (AES-256-GCM)" else "Encrypted Pairing Bundle (AES-256-GCM)"
            }
            is BarcodeParseResult.HardwareSticker -> {
                val s = parsed.sticker
                listOf(s.brand, s.model, s.serialNumber).filter { it.isNotBlank() }.joinToString(" • ").take(72)
            }
            null -> InputValidator.redactUrlCredentials(trimmed).take(72)
        }
        val cleanFormat = format.ifBlank { "BARCODE" }
        val existing = _barcodeHistory.value
        val deduped = existing.filterNot { it.raw == trimmed }
        val entry = ScannedBarcodeEntry(
            id = System.nanoTime(),
            format = cleanFormat,
            summary = safeSummary.ifBlank { cleanFormat },
            raw = trimmed,
            timestampMs = System.currentTimeMillis()
        )
        _barcodeHistory.value = (listOf(entry) + deduped).take(15)
    }

    fun clearBarcodeHistory() {
        _barcodeHistory.value = emptyList()
    }

    fun saveMultipleCamerasFromBarcode(
        cameras: List<ParsedCameraQr>,
        overrideUsername: String,
        overridePassword: String,
        authorizationConfirmed: Boolean,
        onDone: (List<Long>) -> Unit
    ) {
        if (!canCurrentUserManageCameras()) {
            postMessage(if (isArabic()) "ليس لديك صلاحية إدارة الكاميرات." else "Admin permission required.", true)
            return
        }
        if (!authorizationConfirmed) {
            postMessage(
                if (isArabic()) "يرجى تأكيد امتلاك أو تخويل الوصول للكاميرات أولاً."
                else "Please confirm you own or are authorized to link these cameras.",
                true
            )
            return
        }
        if (cameras.isEmpty()) {
            postMessage(if (isArabic()) "اختر كاميرا واحدة على الأقل." else "Select at least one camera.", true)
            return
        }
        viewModelScope.launch {
            val savedIds = mutableListOf<Long>()
            val tested = _connectionTestResult.value
            val userOverride = overrideUsername.trim()
            val actor = actorName()
            var lastErr: String? = null

            for ((idx, item) in cameras.withIndex()) {
                val brand = runCatching { CameraBrand.valueOf(item.brand.uppercase()) }.getOrDefault(CameraBrand.GENERIC)
                val deviceType = runCatching { DeviceType.valueOf(item.deviceType.uppercase()) }.getOrDefault(DeviceType.IP_CAMERA)
                val protocol = runCatching { StreamProtocol.valueOf(item.protocol.uppercase()) }.getOrDefault(StreamProtocol.RTSP)
                val tpl = VendorTemplates.forBrand(brand, item.channel)
                val initStatus = if (cameras.size == 1 && idx == 0 && tested != null) {
                    when {
                        tested.reachable && tested.authenticated -> CameraStatus.ONLINE
                        tested.reachable && tested.statusCode == 401 -> CameraStatus.AUTH_ERROR
                        else -> CameraStatus.OFFLINE
                    }
                } else {
                    CameraStatus.UNKNOWN
                }

                val res = repo.saveCamera(
                    existingId = null,
                    name = item.name.ifBlank { "${brand.name} ${item.host}" },
                    locationLabel = if (item.channel > 1) "CH ${item.channel}" else "",
                    brand = brand,
                    deviceType = deviceType,
                    protocol = protocol,
                    host = item.host,
                    port = item.port,
                    onvifPort = item.onvifPort.takeIf { it in 1..65535 } ?: tpl.defaultOnvifPort,
                    onvifServicePath = tpl.onvifPtzPath,
                    onvifProfileToken = tpl.defaultProfileToken,
                    mainStreamPath = item.streamPath.ifBlank { tpl.mainStreamPath },
                    subStreamPath = item.subStreamPath.ifBlank { tpl.subStreamPath },
                    channelNumber = item.channel.coerceIn(1, 64),
                    username = userOverride.ifBlank { item.username },
                    rawPassword = overridePassword.ifEmpty { item.password },
                    remoteUrl = item.remoteUrl,
                    supportsPtz = item.supportsPtz,
                    supportsOpticalZoom = item.supportsPtz,
                    supportsAudio = item.supportsAudio,
                    recordingMode = RecordingMode.MANUAL,
                    preferTls = item.preferTls,
                    authorizationConfirmed = true,
                    actorName = actor,
                    initialStatus = initStatus,
                    initialLatencyMs = if (cameras.size == 1 && idx == 0) tested?.latencyMs ?: 0L else 0L
                )
                res.onSuccess { savedIds.add(it) }
                    .onFailure { lastErr = it.message }
            }

            if (savedIds.isNotEmpty()) {
                _connectionTestResult.value = null
                postMessage(
                    if (isArabic()) "تم ربط ${savedIds.size} كاميرا بنجاح وتشفير بياناتها."
                    else "Linked ${savedIds.size} camera(s) securely."
                )
                onDone(savedIds)
            } else {
                postMessage(lastErr ?: if (isArabic()) "تعذر حفظ الكاميرات." else "Failed to link cameras.", true)
            }
        }
    }

    fun linkHardwareStickerCameras(
        name: String,
        brand: CameraBrand,
        deviceType: DeviceType,
        host: String,
        port: Int,
        onvifPort: Int,
        channelCount: Int,
        username: String,
        password: String,
        serialNote: String,
        supportsPtz: Boolean,
        preferTls: Boolean,
        authorizationConfirmed: Boolean,
        onDone: (List<Long>) -> Unit
    ) {
        if (!canCurrentUserManageCameras()) {
            postMessage(if (isArabic()) "ليس لديك صلاحية إدارة الكاميرات." else "Admin permission required.", true)
            return
        }
        val cleanHost = host.trim()
        if (!InputValidator.isValidHost(cleanHost) || InputValidator.isLoopbackOrMetadataHost(cleanHost)) {
            postMessage(
                if (isArabic()) "أدخل عنوان IP محلي صحيح أو ابحث عبر Wi-Fi ONVIF أولاً."
                else "Enter a valid local IP/hostname or locate the device via Wi-Fi ONVIF first.",
                true
            )
            return
        }
        if (!authorizationConfirmed) {
            postMessage(
                if (isArabic()) "يرجى تأكيد التخويل قبل ربط الجهاز."
                else "Please confirm authorization before linking.",
                true
            )
            return
        }
        val count = if (deviceType == DeviceType.IP_CAMERA) 1 else channelCount.coerceIn(1, 16)
        val baseName = name.trim().ifBlank { "${brand.name} ${if (count > 1) deviceType.name else cleanHost}" }
        val cleanNote = serialNote.trim().take(64)
        val protocol = if (preferTls) StreamProtocol.RTSPS else StreamProtocol.RTSP
        val actor = actorName()
        val tested = _connectionTestResult.value

        viewModelScope.launch {
            val savedIds = mutableListOf<Long>()
            var lastErr: String? = null
            for (ch in 1..count) {
                val tpl = VendorTemplates.forBrand(brand, ch)
                val camName = if (count == 1) baseName else "$baseName - CH$ch"
                val loc = when {
                    cleanNote.isNotBlank() && count > 1 -> "$cleanNote • CH$ch".take(64)
                    cleanNote.isNotBlank() -> cleanNote
                    count > 1 -> "CH$ch"
                    else -> ""
                }
                val initStatus = if (ch == 1 && tested != null) {
                    when {
                        tested.reachable && tested.authenticated -> CameraStatus.ONLINE
                        tested.reachable && tested.statusCode == 401 -> CameraStatus.AUTH_ERROR
                        else -> CameraStatus.OFFLINE
                    }
                } else {
                    CameraStatus.UNKNOWN
                }
                val res = repo.saveCamera(
                    existingId = null,
                    name = camName,
                    locationLabel = loc,
                    brand = brand,
                    deviceType = deviceType,
                    protocol = protocol,
                    host = cleanHost,
                    port = port.coerceIn(1, 65535),
                    onvifPort = onvifPort.coerceIn(1, 65535),
                    onvifServicePath = tpl.onvifPtzPath,
                    onvifProfileToken = tpl.defaultProfileToken,
                    mainStreamPath = tpl.mainStreamPath,
                    subStreamPath = tpl.subStreamPath,
                    channelNumber = ch,
                    username = username.trim(),
                    rawPassword = password,
                    remoteUrl = "",
                    supportsPtz = supportsPtz,
                    supportsOpticalZoom = supportsPtz,
                    supportsAudio = true,
                    recordingMode = RecordingMode.MANUAL,
                    preferTls = preferTls,
                    authorizationConfirmed = true,
                    actorName = actor,
                    initialStatus = initStatus,
                    initialLatencyMs = if (ch == 1) tested?.latencyMs ?: 0L else 0L
                )
                res.onSuccess { savedIds.add(it) }
                    .onFailure { lastErr = it.message }
            }
            if (savedIds.isNotEmpty()) {
                _connectionTestResult.value = null
                postMessage(
                    if (isArabic()) "تم ربط ${savedIds.size} قناة/كاميرا بنجاح."
                    else "Linked ${savedIds.size} camera channel(s) securely."
                )
                onDone(savedIds)
            } else {
                postMessage(lastErr ?: if (isArabic()) "فشل ربط الجهاز." else "Failed to link device.", true)
            }
        }
    }

    suspend fun buildPairingQrPayload(
        selectedCameraIds: Set<Long>,
        label: String,
        encryptPassphrase: String?,
        includePasswords: Boolean
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val selected = visibleCameras.value.filter { it.id in selectedCameraIds }
            require(selected.isNotEmpty()) {
                if (isArabic()) "اختر كاميرا واحدة على الأقل." else "Select at least one camera."
            }
            val passphrase = encryptPassphrase?.trim().orEmpty()
            val shouldEncrypt = passphrase.isNotEmpty()
            if (shouldEncrypt) {
                require(passphrase.length >= 6) {
                    if (isArabic()) "كلمة مرور التشفير يجب أن تكون 6 أحرف على الأقل."
                    else "Encryption passphrase must be at least 6 characters."
                }
            }
            // Security guard: NEVER embed raw passwords unless encrypted with AES-256-GCM passphrase
            val allowSecrets = shouldEncrypt && includePasswords
            val items = selected.map { cam ->
                ParsedCameraQr(
                    name = cam.name,
                    brand = cam.brand.name,
                    host = cam.host,
                    port = cam.port,
                    onvifPort = cam.onvifPort,
                    protocol = cam.protocol.name,
                    streamPath = cam.mainStreamPath,
                    subStreamPath = cam.subStreamPath,
                    username = cam.username,
                    password = if (allowSecrets) repo.decryptCameraPassword(cam) else "",
                    channel = cam.channelNumber,
                    deviceType = cam.deviceType.name,
                    supportsPtz = cam.supportsPtz,
                    supportsAudio = cam.supportsAudio,
                    preferTls = cam.preferTls,
                    remoteUrl = cam.remoteUrl
                )
            }
            val json = InputValidator.buildMultiCameraQrPayload(
                label = label.trim().ifBlank { "Smart Cam Pro (${items.size})" },
                cameras = items,
                includePasswords = allowSecrets
            )
            if (shouldEncrypt) {
                container.cryptoManager.encryptWithPassphrase(json, passphrase)
            } else {
                json
            }
        }
    }

    suspend fun decryptPairingQrEnvelope(
        envelope: String,
        passphrase: String
    ): Result<BarcodeParseResult> = withContext(Dispatchers.Default) {
        val decrypted = container.cryptoManager.decryptWithPassphrase(envelope, passphrase.trim())
        decrypted.fold(
            onSuccess = { json -> InputValidator.parseAnyBarcode(json, "QR_CODE") },
            onFailure = {
                Result.failure(
                    IllegalArgumentException(
                        if (isArabic()) "كلمة المرور غير صحيحة أو الباركود المشفر تالف."
                        else "Incorrect passphrase or corrupted encrypted barcode."
                    )
                )
            }
        )
    }

    fun saveQrBitmapForShare(bitmap: Bitmap, label: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val saved = container.snapshotStorage.saveSnapshot(
                bitmap = bitmap,
                cameraName = "qr_${label.ifBlank { "pair" }}",
                exportToGallery = false
            )
            saved.onSuccess { file ->
                refreshStorageUsage()
                onReady(file.filePath)
            }.onFailure { err ->
                postMessage(err.message ?: "Unable to prepare barcode image.", true)
            }
        }
    }

    class Factory(private val container: SmartCamAppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SmartCamViewModel(container) as T
        }
    }
}
