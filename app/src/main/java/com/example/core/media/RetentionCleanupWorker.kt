package com.example.core.media

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job that deletes recordings older than the user's configured
 * retention period from both app-scoped storage and Room.
 */
class RetentionCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val prefs = AppPreferencesRepository(applicationContext).settingsFlow.first()
            if (!prefs.autoDeleteOldRecordings || prefs.retentionDays <= 0) {
                return Result.success()
            }
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(prefs.retentionDays.toLong())
            val db = AppDatabase.getInstance(applicationContext)
            val storage = SnapshotStorage(applicationContext)
            val expired = db.recordingDao().getOlderThan(cutoff)
            expired.forEach { rec ->
                if (rec.filePath.isNotBlank()) storage.deleteFileSafely(rec.filePath)
            }
            db.recordingDao().deleteOlderThan(cutoff)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "smart_cam_pro_retention_cleanup"

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<RetentionCleanupWorker>(12, TimeUnit.HOURS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
