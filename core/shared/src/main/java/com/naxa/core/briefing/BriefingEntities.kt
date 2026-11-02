package com.naxa.core.briefing

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "briefing_preferences_local", primaryKeys = ["user_id", "app_key"])
data class BriefingPreferenceEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "morning_enabled") val morningEnabled: Boolean = true,
    @ColumnInfo(name = "morning_time") val morningTime: String = BriefingSchedule.DEFAULT_MORNING,
    @ColumnInfo(name = "evening_enabled") val eveningEnabled: Boolean = true,
    @ColumnInfo(name = "evening_time") val eveningTime: String = BriefingSchedule.DEFAULT_EVENING,
    val timezone: String = "Africa/Douala",
    val locale: String = "fr",
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "pending_sync") val pendingSync: Boolean = false,
)

@Entity(
    tableName = "whatsapp_templates_local",
    primaryKeys = ["user_id", "app_key", "template_key", "locale"],
)
data class LocalWhatsAppTemplateEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "template_key") val templateKey: String,
    val locale: String,
    @ColumnInfo(name = "body_template") val bodyTemplate: String,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "pending_sync") val pendingSync: Boolean = true,
)

@Entity(
    tableName = "briefing_sections_local",
    primaryKeys = ["user_id", "app_key", "section_key"],
    indices = [Index(value = ["user_id", "app_key", "section_order"])],
)
data class BriefingSectionSnapshotEntity(
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "section_key") val sectionKey: String,
    val category: String,
    @ColumnInfo(name = "title_key") val titleKey: String,
    @ColumnInfo(name = "items_json") val itemsJson: String,
    @ColumnInfo(name = "section_order") val sectionOrder: Int,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

@Entity(tableName = "briefing_runs_local", indices = [Index(value = ["user_id", "app_key", "local_date"])])
data class BriefingRunEntity(
    @PrimaryKey @ColumnInfo(name = "run_key") val runKey: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "app_key") val appKey: String,
    val kind: String,
    @ColumnInfo(name = "local_date") val localDate: String,
    val state: String,
    @ColumnInfo(name = "lease_until_epoch_ms") val leaseUntilEpochMs: Long,
    @ColumnInfo(name = "completed_at_epoch_ms") val completedAtEpochMs: Long? = null,
)
