package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local Room cache of real devices discovered from the connected ZTE ZXHN H108N router.
 * Primary key is the normalized uppercase MAC address (AA:BB:CC:DD:EE:FF).
 */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val macAddress: String,
    val name: String,
    val ipAddress: String,
    val manufacturer: String?,
    val isRandomizedMac: Boolean,
    val isOnline: Boolean,
    val connectionType: String,
    val connectionDurationSeconds: Long?,
    val firstDetectedAt: Long,
    val lastSeenAt: Long,
    val appliedDownloadLimitMbps: Double?,
    val appliedUploadLimitMbps: Double?,
    val qosRuleId: String?,
    val speedLimitVerifiedAt: Long?,
    val lastConnectionSessionId: Long
)

/**
 * Deduplicated log of newly connected device events detected by NET CONTROL.
 * The unique index on [connectionSessionKey] guarantees that the same connection event
 * never generates duplicate notifications or duplicate feed items.
 */
@Entity(
    tableName = "notification_events",
    indices = [Index(value = ["connectionSessionKey"], unique = true)]
)
data class NotificationEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val macAddress: String,
    val ipAddress: String,
    val deviceName: String,
    val manufacturer: String?,
    val detectedAt: Long,
    val isRead: Boolean = false,
    val connectionSessionKey: String
)

/**
 * Real network traffic history sample derived from actual router WAN byte counters.
 */
@Entity(tableName = "traffic_samples")
data class TrafficSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMillis: Long,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val bytesReceived: Long?,
    val bytesSent: Long?,
    val connectedDeviceCount: Int,
    val dslDownstreamKbps: Long?,
    val dslUpstreamKbps: Long?
)
