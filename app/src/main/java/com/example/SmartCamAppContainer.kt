package com.example

import android.content.Context
import com.example.core.ai.AiRepository
import com.example.core.ai.LocalPlaceholderAiRepository
import com.example.core.ai.MotionDetector
import com.example.core.media.RetentionCleanupWorker
import com.example.core.media.SnapshotStorage
import com.example.core.network.CameraConnectionTester
import com.example.core.network.NetworkMonitor
import com.example.core.network.OnvifDiscoveryEngine
import com.example.core.network.OnvifPtzClient
import com.example.core.notifications.AlertNotificationManager
import com.example.core.security.KeystoreCryptoManager
import com.example.data.local.AppDatabase
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.SmartCamRepository

/**
 * Simple manual constructor-injection container keeping dependencies scoped and testable.
 */
class SmartCamAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val cryptoManager: KeystoreCryptoManager = KeystoreCryptoManager()
    val preferences: AppPreferencesRepository = AppPreferencesRepository(appContext)
    val snapshotStorage: SnapshotStorage = SnapshotStorage(appContext)
    val networkMonitor: NetworkMonitor = NetworkMonitor(appContext)
    val connectionTester: CameraConnectionTester = CameraConnectionTester()
    val onvifDiscovery: OnvifDiscoveryEngine = OnvifDiscoveryEngine(appContext)
    val onvifPtzClient: OnvifPtzClient = OnvifPtzClient()
    val motionDetector: MotionDetector = MotionDetector()
    val aiRepository: AiRepository = LocalPlaceholderAiRepository()
    val notificationManager: AlertNotificationManager = AlertNotificationManager(appContext)

    val repository: SmartCamRepository = SmartCamRepository(
        db = database,
        crypto = cryptoManager,
        prefs = preferences,
        storage = snapshotStorage
    )

    init {
        notificationManager.ensureChannels()
        RetentionCleanupWorker.schedule(appContext)
    }
}
