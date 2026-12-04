package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        CameraEntity::class,
        PtzPresetEntity::class,
        RecordingEntity::class,
        SecurityEventEntity::class,
        UserAccountEntity::class,
        CameraPermissionEntity::class,
        RemoteGatewayEntity::class,
        AuditLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(SmartCamConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cameraDao(): CameraDao
    abstract fun ptzPresetDao(): PtzPresetDao
    abstract fun recordingDao(): RecordingDao
    abstract fun securityEventDao(): SecurityEventDao
    abstract fun userAccountDao(): UserAccountDao
    abstract fun cameraPermissionDao(): CameraPermissionDao
    abstract fun remoteGatewayDao(): RemoteGatewayDao
    abstract fun auditLogDao(): AuditLogDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smart_cam_pro.db"
                )
                    .fallbackToDestructiveMigration(false)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
