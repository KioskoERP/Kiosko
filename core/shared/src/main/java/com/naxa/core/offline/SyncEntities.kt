package com.naxa.core.offline

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sync_queue",
    indices = [
        Index(value = ["status", "next_attempt_at", "created_at_device"]),
        Index(value = ["app_key", "entity_type", "entity_key", "created_at_device"]),
        Index(value = ["organization_id", "app_key", "status", "created_at_device"]),
    ],
)
data class SyncQueueEntity(
    @PrimaryKey @ColumnInfo(name = "operation_id") val operationId: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_local_id") val entityLocalId: String,
    @ColumnInfo(name = "entity_key") val entityKey: String,
    @ColumnInfo(name = "operation_type") val operationType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "base_server_version") val baseServerVersion: Long?,
    @ColumnInfo(name = "created_at_device") val createdAtDevice: String,
    @ColumnInfo(name = "correction_of") val correctionOf: String?,
    @ColumnInfo(name = "correction_reason") val correctionReason: String?,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean,
    val status: String = "pending",
    val attempts: Int = 0,
    @ColumnInfo(name = "next_attempt_at") val nextAttemptAt: String? = null,
    @ColumnInfo(name = "processing_lease_until") val processingLeaseUntil: String? = null,
    @ColumnInfo(name = "last_error_code") val lastErrorCode: String? = null,
    @ColumnInfo(name = "server_record_id") val serverRecordId: String? = null,
    @ColumnInfo(name = "server_version") val serverVersion: Long? = null,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "server_payload_json") val serverPayloadJson: String? = null,
    @ColumnInfo(name = "completed_at") val completedAt: String? = null,
)

@Entity(tableName = "sync_clock_checkpoint")
data class SyncClockCheckpointEntity(
    @PrimaryKey @ColumnInfo(name = "singleton_id") val singletonId: Int = 1,
    @ColumnInfo(name = "server_time_epoch_ms") val serverTimeEpochMs: Long,
    @ColumnInfo(name = "elapsed_realtime_ms") val elapsedRealtimeMs: Long,
    @ColumnInfo(name = "wall_time_epoch_ms") val wallTimeEpochMs: Long,
    @ColumnInfo(name = "recorded_at") val recordedAt: String,
)

@Entity(tableName = "sync_clock_guard")
data class SyncClockGuardEntity(
    @PrimaryKey @ColumnInfo(name = "singleton_id") val singletonId: Int = 1,
    @ColumnInfo(name = "last_observed_wall_ms") val lastObservedWallMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
)

@Entity(tableName = "kiosko_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class KioskoRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "bootik_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class BootikRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "zipple_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class ZippleRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "naxa_services_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class NaxaServicesRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "cotiz_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class CotizRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "loyable_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class LoyableRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)

@Entity(tableName = "naxa_hotel_records", indices = [Index(value = ["organization_id", "outlet_id", "updated_at"])])
data class NaxaHotelRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "server_version") val serverVersion: Long = 0,
    @ColumnInfo(name = "server_created_at") val serverCreatedAt: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean = false,
)
