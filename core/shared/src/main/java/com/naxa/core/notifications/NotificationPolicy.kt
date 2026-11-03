package com.naxa.core.notifications

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

object NotificationCategories {
    const val CRITICAL = "critical"
    const val OPERATIONS = "operations"
    const val SUBSCRIPTION = "subscription"
    const val INFORMATION = "information"
    const val AI_COACHING = "ai_coaching"
    val all = setOf(CRITICAL, OPERATIONS, SUBSCRIPTION, INFORMATION, AI_COACHING)
}

data class NotificationEvent(
    val id: String,
    val userId: String,
    val appKey: String,
    val eventKey: String,
    val category: String,
    val titleKey: String,
    val bodyKey: String,
    val actionKey: String? = null,
    val actionPayloadJson: String = "{}",
    val critical: Boolean = category == NotificationCategories.CRITICAL,
    val remoteReadAt: String? = null,
    val remoteActionDoneAt: String? = null,
    val remoteCreatedAt: String? = null,
    val remoteDeliveryState: String? = null,
)

data class NotificationPreference(
    val enabled: Boolean = true,
    val quietHoursStart: String? = null,
    val quietHoursEnd: String? = null,
    val timezone: String = "Africa/Douala",
)

object NotificationPolicy {
    /** Critical alerts are never suppressed by a category switch or quiet hours. */
    fun shouldAlertNow(
        critical: Boolean,
        preference: NotificationPreference?,
        now: Instant = Instant.now(),
    ): Boolean {
        if (critical) return true
        if (preference?.enabled == false) return false
        val startText = preference?.quietHoursStart ?: return true
        val endText = preference.quietHoursEnd ?: return true
        if (startText == endText) return true
        return try {
            val zone = ZoneId.of(preference.timezone)
            val local = now.atZone(zone).toLocalTime()
            val start = LocalTime.parse(startText)
            val end = LocalTime.parse(endText)
            val quiet = if (start < end) !local.isBefore(start) && local.isBefore(end)
            else !local.isBefore(start) || local.isBefore(end)
            !quiet
        } catch (_: Exception) {
            // Invalid/missing timezone must not suppress ordinary notifications indefinitely.
            true
        }
    }
}

data class ThresholdTransition(val isCrossing: Boolean, val eventKey: String?, val sequence: Int)

object AlertThresholdStateMachine {
    fun transition(previous: AlertThresholdStateEntity?, metricKey: String, aboveThreshold: Boolean, at: String): Pair<AlertThresholdStateEntity, ThresholdTransition> {
        require(metricKey.isNotBlank())
        val oldActive = previous?.active ?: false
        val sequence = when {
            aboveThreshold && !oldActive -> (previous?.rearmSequence ?: 0) + 1
            else -> previous?.rearmSequence ?: 0
        }
        val next = AlertThresholdStateEntity(metricKey, aboveThreshold, sequence, at)
        val crossing = aboveThreshold && !oldActive
        val eventKey = if (crossing) "threshold:$metricKey:$sequence" else null
        return next to ThresholdTransition(crossing, eventKey, sequence)
    }
}
