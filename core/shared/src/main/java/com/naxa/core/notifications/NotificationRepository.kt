package com.naxa.core.notifications

import android.content.Context
import androidx.room.withTransaction
import com.naxa.core.offline.KioskoOfflineDatabase
import com.naxa.core.offline.SyncPayloadSafety
import java.time.Instant

class NotificationRepository(
    context: Context,
    private val database: KioskoOfflineDatabase,
    private val publisher: LocalNotificationPublisher = LocalNotificationPublisher(context.applicationContext),
    private val receiptReporter: NotificationReceiptReporter? = null,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val dao get() = database.notificationDao()

    /** Returns true only when this event was newly inserted (duplicate pushes are ignored). */
    suspend fun receive(event: NotificationEvent, online: Boolean): Boolean {
        require(event.category in NotificationCategories.all)
        require(event.appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        require(!event.eventKey.contains("\n") && event.eventKey.length in 1..200)
        SyncPayloadSafety.requireSafe(event.actionPayloadJson)
        val inserted = database.withTransaction {
            val row = LocalNotificationEntity(
                id = event.id, userId = event.userId, appKey = event.appKey, eventKey = event.eventKey,
                category = event.category, titleKey = event.titleKey, bodyKey = event.bodyKey,
                actionKey = event.actionKey, actionPayloadJson = event.actionPayloadJson,
                critical = event.critical, source = if (online) "server" else "local", createdAt = event.remoteCreatedAt ?: clock().toString(),
                readAt = event.remoteReadAt, actionDoneAt = event.remoteActionDoneAt,
            )
            val wasInserted = dao.insertOnce(row) != -1L
            if (!wasInserted && online) {
                dao.promoteOrMergeByEventKey(
                    serverId = event.id, userId = event.userId, appKey = event.appKey, eventKey = event.eventKey,
                    titleKey = event.titleKey, bodyKey = event.bodyKey, actionKey = event.actionKey,
                    actionPayload = event.actionPayloadJson, critical = event.critical,
                    createdAt = event.remoteCreatedAt ?: clock().toString(),
                    readAt = event.remoteReadAt, actionDoneAt = event.remoteActionDoneAt,
                )
            }
            wasInserted
        }
        if (!inserted) return false
        val preferenceRow = dao.preference(event.userId, event.appKey, event.category)
        val preference = preferenceRow?.let {
            NotificationPreference(it.enabled, it.quietHoursStart, it.quietHoursEnd, it.quietHoursTimezone)
        }
        if (NotificationPolicy.shouldAlertNow(event.critical, preference, clock())) publisher.post(event)
        runCatching { receiptReporter?.received(event.id) }
        return true
    }

    suspend fun syncInbox(events: List<NotificationEvent>) {
        events.forEach { event ->
            require(event.category in NotificationCategories.all)
            require(event.appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
            require(event.eventKey.length in 1..200 && !event.eventKey.contains("\n"))
            SyncPayloadSafety.requireSafe(event.actionPayloadJson)
            database.withTransaction {
                val merged = dao.promoteOrMergeByEventKey(
                    serverId = event.id, userId = event.userId, appKey = event.appKey, eventKey = event.eventKey,
                    titleKey = event.titleKey, bodyKey = event.bodyKey, actionKey = event.actionKey,
                    actionPayload = event.actionPayloadJson, critical = event.critical,
                    createdAt = event.remoteCreatedAt ?: clock().toString(),
                    readAt = event.remoteReadAt, actionDoneAt = event.remoteActionDoneAt,
                )
                if (merged == 0) {
                    dao.insertOnce(LocalNotificationEntity(
                        id = event.id, userId = event.userId, appKey = event.appKey, eventKey = event.eventKey,
                        category = event.category, titleKey = event.titleKey, bodyKey = event.bodyKey,
                        actionKey = event.actionKey, actionPayloadJson = event.actionPayloadJson,
                        critical = event.critical, source = "server", createdAt = event.remoteCreatedAt ?: clock().toString(),
                        readAt = event.remoteReadAt, actionDoneAt = event.remoteActionDoneAt,
                    ))
                }
            }
            val local = dao.notificationByEvent(event.userId, event.appKey, event.eventKey)
            if (event.remoteDeliveryState == "queued" || event.remoteDeliveryState == "sent") {
                runCatching { receiptReporter?.received(event.id) }
            }
            if (local?.readAt != null && event.remoteReadAt == null) runCatching { receiptReporter?.read(event.id) }
            if (local?.actionDoneAt != null && event.remoteActionDoneAt == null) runCatching { receiptReporter?.actionDone(event.id) }
        }
    }

    suspend fun inbox(userId: String, limit: Int = 100) = dao.inbox(userId, limit.coerceIn(1, 200))
    suspend fun unread(userId: String) = dao.unread(userId)

    suspend fun markRead(id: String, userId: String): Boolean {
        val changed = dao.markReadAndReturn(id, userId, clock().toString())
        if (changed) runCatching { receiptReporter?.read(id) }
        return changed
    }

    suspend fun markActionDone(id: String, userId: String): Boolean {
        val changed = dao.markActionDoneAndReturn(id, userId, clock().toString())
        if (changed) runCatching { receiptReporter?.actionDone(id) }
        return changed
    }

    suspend fun preferencesForUser(userId: String): List<LocalNotificationPreferenceEntity> = dao.preferencesForUser(userId)

    suspend fun applyServerPreferences(rows: List<LocalNotificationPreferenceEntity>) {
        database.withTransaction {
            rows.forEach { row ->
                dao.applyServerPreference(
                    row.userId, row.appKey, row.category, row.enabled,
                    row.quietHoursStart, row.quietHoursEnd, row.quietHoursTimezone, row.updatedAt,
                )
            }
        }
    }

    suspend fun savePreference(row: LocalNotificationPreferenceEntity) {
        require(row.category in NotificationCategories.all && row.appKey.isNotBlank())
        require(row.category != NotificationCategories.CRITICAL || row.enabled)
        dao.savePreference(row.copy(updatedAt = clock().toEpochMilli(), pendingSync = true))
    }

    suspend fun markPreferenceSynced(row: LocalNotificationPreferenceEntity, serverUpdatedAt: String) {
        dao.markPreferenceSynced(row.userId, row.appKey, row.category, row.updatedAt, Instant.parse(serverUpdatedAt).toEpochMilli())
    }

    suspend fun updateThreshold(metricKey: String, aboveThreshold: Boolean, eventBase: NotificationEvent): NotificationEvent? {
        var crossing: NotificationEvent? = null
        database.withTransaction {
            val (next, transition) = AlertThresholdStateMachine.transition(dao.thresholdState(metricKey), metricKey, aboveThreshold, clock().toString())
            dao.saveThresholdState(next)
            if (transition.isCrossing && transition.eventKey != null) crossing = eventBase.copy(eventKey = transition.eventKey)
        }
        return crossing
    }
}

interface NotificationReceiptReporter {
    suspend fun received(notificationId: String)
    suspend fun read(notificationId: String)
    suspend fun actionDone(notificationId: String)
}
