package com.naxa.core.offline

import android.os.SystemClock
import java.time.Instant
import kotlin.math.ceil

private const val DAY_MS = 86_400_000L
private const val CLOCK_SKEW_MS = 300_000L

enum class OfflineAccessState {
    REQUIRE_FIRST_SYNC,
    ACTIVE_BADGE,
    CONNECT_BEFORE_DATE,
    RESTRICTED_CAPTURE_ONLY,
    CLOCK_ROLLBACK,
}

data class OfflineAccessDecision(
    val state: OfflineAccessState,
    val graceDays: Int,
    val daysRemaining: Int,
    val connectBefore: Instant?,
    val messageKey: String,
)

object OfflineAccessPolicy {
    fun graceDays(tierCode: String): Int = when (tierCode.trim().lowercase()) {
        "essentiel", "essential", "pro" -> 7
        "réseau", "reseau", "network" -> 14
        else -> throw IllegalArgumentException("Tier not supported for offline access: $tierCode")
    }

    fun evaluate(
        tierCode: String,
        checkpoint: SyncClockCheckpointEntity?,
        lastObservedWallMs: Long? = null,
        currentWallMs: Long = System.currentTimeMillis(),
        currentElapsedMs: Long = SystemClock.elapsedRealtime(),
    ): OfflineAccessDecision {
        val grace = graceDays(tierCode)
        if (lastObservedWallMs != null && currentWallMs < lastObservedWallMs - CLOCK_SKEW_MS) {
            return OfflineAccessDecision(
                OfflineAccessState.CLOCK_ROLLBACK, grace, 0, null, "offline_clock_rollback",
            )
        }
        if (checkpoint == null) return OfflineAccessDecision(
            OfflineAccessState.REQUIRE_FIRST_SYNC, grace, grace, null, "offline_first_sync_required",
        )
        val highWaterWallMs = maxOf(checkpoint.wallTimeEpochMs, lastObservedWallMs ?: Long.MIN_VALUE)
        if (currentWallMs < highWaterWallMs - CLOCK_SKEW_MS) return OfflineAccessDecision(
            OfflineAccessState.CLOCK_ROLLBACK, grace, 0, null, "offline_clock_rollback",
        )
        if (currentElapsedMs >= checkpoint.elapsedRealtimeMs) {
            val expected = checkpoint.serverTimeEpochMs + (currentElapsedMs - checkpoint.elapsedRealtimeMs)
            if (currentWallMs < expected - CLOCK_SKEW_MS) return OfflineAccessDecision(
                OfflineAccessState.CLOCK_ROLLBACK, grace, 0, null, "offline_clock_rollback",
            )
        }
        val age = (currentWallMs - checkpoint.serverTimeEpochMs).coerceAtLeast(0)
        val deadlineMs = checkpoint.serverTimeEpochMs + grace * DAY_MS
        val deadline = Instant.ofEpochMilli(deadlineMs)
        val remaining = ceil(((deadlineMs - currentWallMs).coerceAtLeast(0)).toDouble() / DAY_MS).toInt()
        val state = when {
            currentWallMs > deadlineMs -> OfflineAccessState.RESTRICTED_CAPTURE_ONLY
            age <= 3 * DAY_MS -> OfflineAccessState.ACTIVE_BADGE
            else -> OfflineAccessState.CONNECT_BEFORE_DATE
        }
        val key = when (state) {
            OfflineAccessState.ACTIVE_BADGE -> "offline_active_badge"
            OfflineAccessState.CONNECT_BEFORE_DATE -> "offline_connect_before"
            OfflineAccessState.RESTRICTED_CAPTURE_ONLY -> "offline_capture_only"
            else -> "offline_clock_rollback"
        }
        return OfflineAccessDecision(state, grace, remaining, deadline, key)
    }
}
