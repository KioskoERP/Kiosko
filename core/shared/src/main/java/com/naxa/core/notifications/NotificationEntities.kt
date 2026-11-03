package com.naxa.core.notifications

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "local_notifications",
    indices = [Index(value = ["user_id", "app_key", "event_key"], unique = true), Index(value = ["created_at"])],
)
data class LocalNotificationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "event_key") val eventKey: String,
    val category: String,
    @ColumnInfo(name = "title_key") val titleKey: String,
    @ColumnInfo(name = "body_key") val bodyKey: String,
    @ColumnInfo(name = "action_key") val actionKey: String?,
    @ColumnInfo(name = "action_payload_json") val actionPayloadJson: String,
    val critical: Boolean,
    val source: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "read_at") val readAt: String? = null,
    @ColumnInfo(name = "action_done_at") val actionDoneAt: String? = null,
)

@Entity(
    tableName = "local_notification_preferences",
    primaryKeys = ["user_id", "app_key", "category"],
)
data class LocalNotificationPreferenceEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    val category: String,
    val enabled: Boolean = true,
    @ColumnInfo(name = "quiet_hours_start") val quietHoursStart: String? = null,
    @ColumnInfo(name = "quiet_hours_end") val quietHoursEnd: String? = null,
    @ColumnInfo(name = "quiet_hours_timezone") val quietHoursTimezone: String = "Africa/Douala",
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "pending_sync") val pendingSync: Boolean = false,
)

@Entity(tableName = "alert_threshold_state")
data class AlertThresholdStateEntity(
    @PrimaryKey @ColumnInfo(name = "metric_key") val metricKey: String,
    val active: Boolean,
    @ColumnInfo(name = "rearm_sequence") val rearmSequence: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
)

@Entity(tableName = "notification_retry_queue", indices = [Index(value = ["next_attempt_at", "status"])])
data class LocalNotificationRetryEntity(
    @PrimaryKey @ColumnInfo(name = "notification_id") val notificationId: String,
    @ColumnInfo(name = "next_attempt_at") val nextAttemptAt: String,
    val attempts: Int,
    val status: String = "queued",
)
