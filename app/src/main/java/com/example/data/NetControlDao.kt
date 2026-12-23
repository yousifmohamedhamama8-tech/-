package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY isOnline DESC, lastSeenAt DESC")
    fun observeAllDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE macAddress = :mac LIMIT 1")
    fun observeDeviceByMac(mac: String): Flow<DeviceEntity?>

    @Query("SELECT * FROM devices")
    suspend fun getAllDevicesSnapshot(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE macAddress = :mac LIMIT 1")
    suspend fun getDeviceByMac(mac: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(devices: List<DeviceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    @Query(
        """
        UPDATE devices
        SET appliedDownloadLimitMbps = :downloadMbps,
            appliedUploadLimitMbps = :uploadMbps,
            qosRuleId = :ruleId,
            speedLimitVerifiedAt = :verifiedAt
        WHERE macAddress = :mac
        """
    )
    suspend fun updateVerifiedSpeedLimit(
        mac: String,
        downloadMbps: Double?,
        uploadMbps: Double?,
        ruleId: String?,
        verifiedAt: Long?
    )

    @Query("DELETE FROM devices")
    suspend fun clearAll()
}

@Dao
interface NotificationEventDao {
    @Query("SELECT * FROM notification_events ORDER BY detectedAt DESC LIMIT 200")
    fun observeAllEvents(): Flow<List<NotificationEventEntity>>

    @Query("SELECT COUNT(*) FROM notification_events WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    /**
     * Uses IGNORE conflict strategy with unique index on connectionSessionKey
     * to guarantee duplicate notifications are never inserted for the same event.
     * Returns -1L if the event already existed.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(event: NotificationEventEntity): Long

    @Query("UPDATE notification_events SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE notification_events SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM notification_events")
    suspend fun clearAll()
}

@Dao
interface TrafficSampleDao {
    @Query("SELECT * FROM traffic_samples ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeRecentSamples(limit: Int = 60): Flow<List<TrafficSampleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSample(sample: TrafficSampleEntity)

    @Query(
        """
        DELETE FROM traffic_samples
        WHERE id NOT IN (
            SELECT id FROM traffic_samples ORDER BY timestampMillis DESC LIMIT 240
        )
        """
    )
    suspend fun trimOldSamples()

    @Query("DELETE FROM traffic_samples")
    suspend fun clearAll()
}
