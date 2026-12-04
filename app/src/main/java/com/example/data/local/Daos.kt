package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CameraDao {
    @Query("SELECT * FROM cameras ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CameraEntity>>

    @Query("SELECT * FROM cameras ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<CameraEntity>

    @Query("SELECT * FROM cameras WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CameraEntity?

    @Query("SELECT * FROM cameras WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<CameraEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(camera: CameraEntity): Long

    @Update
    suspend fun update(camera: CameraEntity)

    @Query("DELETE FROM cameras WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        "UPDATE cameras SET status = :status, lastLatencyMs = :latencyMs, " +
            "lastCheckedAt = :checkedAt, lastErrorMessage = :errorMessage WHERE id = :id"
    )
    suspend fun updateStatus(
        id: Long,
        status: CameraStatus,
        latencyMs: Long,
        checkedAt: Long,
        errorMessage: String
    )
}

@Dao
interface PtzPresetDao {
    @Query("SELECT * FROM ptz_presets WHERE cameraId = :cameraId ORDER BY createdAt ASC")
    fun observeForCamera(cameraId: Long): Flow<List<PtzPresetEntity>>

    @Query("SELECT * FROM ptz_presets ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<PtzPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(preset: PtzPresetEntity): Long

    @Query("DELETE FROM ptz_presets WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE startedAt < :cutoffMs")
    suspend fun getOlderThan(cutoffMs: Long): List<RecordingEntity>

    @Query("DELETE FROM recordings WHERE startedAt < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(recording: RecordingEntity): Long

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SecurityEventDao {
    @Query("SELECT * FROM security_events ORDER BY timestamp DESC LIMIT 500")
    fun observeAll(): Flow<List<SecurityEventEntity>>

    @Query("SELECT COUNT(*) FROM security_events WHERE timestamp >= :startOfDayMs")
    fun observeCountSince(startOfDayMs: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: SecurityEventEntity): Long

    @Query("UPDATE security_events SET isAcknowledged = 1 WHERE id = :id")
    suspend fun acknowledge(id: Long)

    @Query("UPDATE security_events SET isAcknowledged = 1")
    suspend fun acknowledgeAll()

    @Query(
        "UPDATE security_events SET markedFalseAlarm = 1, category = :falseAlarmCat, " +
            "severity = :infoSev, isAcknowledged = 1 WHERE id = :id"
    )
    suspend fun markFalseAlarm(
        id: Long,
        falseAlarmCat: EventCategory = EventCategory.FALSE_ALARM,
        infoSev: EventSeverity = EventSeverity.INFO
    )

    @Query("DELETE FROM security_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM security_events")
    suspend fun clearAll()
}

@Dao
interface UserAccountDao {
    @Query("SELECT * FROM users ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<UserAccountEntity>>

    @Query("SELECT COUNT(*) FROM users")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countOnce(): Int

    @Query("SELECT * FROM users WHERE LOWER(username) = LOWER(:username) LIMIT 1")
    suspend fun findByUsername(username: String): UserAccountEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserAccountEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserAccountEntity): Long

    @Update
    suspend fun update(user: UserAccountEntity)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CameraPermissionDao {
    @Query("SELECT * FROM camera_permissions")
    fun observeAll(): Flow<List<CameraPermissionEntity>>

    @Query("SELECT * FROM camera_permissions WHERE userId = :userId")
    fun observeForUser(userId: Long): Flow<List<CameraPermissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(permission: CameraPermissionEntity)

    @Delete
    suspend fun delete(permission: CameraPermissionEntity)

    @Query("DELETE FROM camera_permissions WHERE userId = :userId AND cameraId = :cameraId")
    suspend fun revoke(userId: Long, cameraId: Long)
}

@Dao
interface RemoteGatewayDao {
    @Query("SELECT * FROM remote_gateways ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RemoteGatewayEntity>>

    @Query("SELECT * FROM remote_gateways ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<RemoteGatewayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(gateway: RemoteGatewayEntity): Long

    @Update
    suspend fun update(gateway: RemoteGatewayEntity)

    @Query("DELETE FROM remote_gateways WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clear()
}
