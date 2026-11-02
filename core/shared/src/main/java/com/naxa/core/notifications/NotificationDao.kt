package com.naxa.core.notifications

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface NotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOnce(row: LocalNotificationEntity): Long

    @Query("SELECT * FROM local_notifications WHERE user_id=:userId ORDER BY created_at DESC LIMIT :limit")
    fun inbox(userId: String, limit: Int = 100): List<LocalNotificationEntity>

    @Query("SELECT * FROM local_notifications WHERE user_id=:userId AND read_at IS NULL ORDER BY created_at DESC")
    fun unread(userId: String): List<LocalNotificationEntity>

    @Query("SELECT * FROM local_notifications WHERE user_id=:userId AND app_key=:appKey AND event_key=:eventKey LIMIT 1")
    fun notificationByEvent(userId: String, appKey: String, eventKey: String): LocalNotificationEntity?

    @Query("UPDATE local_notifications SET read_at=:at WHERE id=:id AND user_id=:userId AND read_at IS NULL")
    fun markRead(id: String, userId: String, at: String): Int

    @Query("UPDATE local_notifications SET action_done_at=:at WHERE id=:id AND user_id=:userId AND action_done_at IS NULL")
    fun markActionDone(id: String, userId: String, at: String): Int

    @Query("UPDATE local_notifications SET title_key=:titleKey, body_key=:bodyKey, action_key=:actionKey, action_payload_json=:actionPayload, critical=:critical, read_at=COALESCE(read_at,:readAt), action_done_at=COALESCE(action_done_at,:actionDoneAt) WHERE id=:id AND user_id=:userId")
    fun mergeServerNotification(id: String, userId: String, titleKey: String, bodyKey: String, actionKey: String?, actionPayload: String, critical: Boolean, readAt: String?, actionDoneAt: String?): Int

    @Query("UPDATE local_notifications SET id=:serverId, title_key=:titleKey, body_key=:bodyKey, action_key=:actionKey, action_payload_json=:actionPayload, critical=:critical, source='server', created_at=:createdAt, read_at=COALESCE(read_at,:readAt), action_done_at=COALESCE(action_done_at,:actionDoneAt) WHERE user_id=:userId AND app_key=:appKey AND event_key=:eventKey")
    fun promoteOrMergeByEventKey(serverId: String, userId: String, appKey: String, eventKey: String, titleKey: String, bodyKey: String, actionKey: String?, actionPayload: String, critical: Boolean, createdAt: String, readAt: String?, actionDoneAt: String?): Int

    @Query("SELECT * FROM local_notification_preferences WHERE user_id=:userId AND app_key=:appKey AND category=:category LIMIT 1")
    fun preference(userId: String, appKey: String, category: String): LocalNotificationPreferenceEntity?

    @Query("SELECT * FROM local_notification_preferences WHERE user_id=:userId ORDER BY app_key, category")
    fun preferencesForUser(userId: String): List<LocalNotificationPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun savePreference(row: LocalNotificationPreferenceEntity)

    @Transaction
    fun applyServerPreference(
        userId: String, appKey: String, category: String, enabled: Boolean,
        quietStart: String?, quietEnd: String?, timezone: String, updatedAt: Long,
    ): Int {
        val current = preference(userId, appKey, category)
        if (current?.pendingSync == true) return 0
        if (current != null && updatedAt < current.updatedAt) return 0
        savePreference(LocalNotificationPreferenceEntity(
            userId = userId, appKey = appKey, category = category, enabled = enabled,
            quietHoursStart = quietStart, quietHoursEnd = quietEnd,
            quietHoursTimezone = timezone, updatedAt = updatedAt, pendingSync = false,
        ))
        return 1
    }

    @Query("""UPDATE local_notification_preferences SET pending_sync=0, updated_at=:serverUpdatedAt
        WHERE user_id=:userId AND app_key=:appKey AND category=:category
          AND pending_sync=1 AND updated_at=:submittedAt""")
    fun markPreferenceSynced(userId: String, appKey: String, category: String, submittedAt: Long, serverUpdatedAt: Long): Int

    @Query("SELECT * FROM alert_threshold_state WHERE metric_key=:metricKey LIMIT 1")
    fun thresholdState(metricKey: String): AlertThresholdStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveThresholdState(row: AlertThresholdStateEntity)

    @Query("SELECT * FROM notification_retry_queue WHERE status='queued' AND next_attempt_at<=:now ORDER BY next_attempt_at LIMIT :limit")
    fun dueRetries(now: String, limit: Int = 50): List<LocalNotificationRetryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveRetry(row: LocalNotificationRetryEntity)

    @Query("UPDATE notification_retry_queue SET status='sent' WHERE notification_id=:id")
    fun completeRetry(id: String): Int

    @Transaction
    fun markReadAndReturn(id: String, userId: String, at: String): Boolean = markRead(id, userId, at) == 1

    @Transaction
    fun markActionDoneAndReturn(id: String, userId: String, at: String): Boolean = markActionDone(id, userId, at) == 1
}
