package com.naxa.core.offline

import java.time.Instant

/**
 * Persist the greatest wall-clock value seen by the application. This survives device reboot,
 * unlike elapsedRealtime, and lets the policy detect a backward clock adjustment on next launch.
 */
class OfflineClockGuard(private val database: KioskoOfflineDatabase) {
    @Synchronized
    fun evaluate(tierCode: String, nowWallMs: Long = System.currentTimeMillis(), nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()): OfflineAccessDecision {
        val dao = database.syncClockDao()
        val checkpoint = dao.getCheckpoint()
        val previousHighWater = dao.getGuardState()?.lastObservedWallMs
        val decision = OfflineAccessPolicy.evaluate(
            tierCode = tierCode,
            checkpoint = checkpoint,
            lastObservedWallMs = previousHighWater,
            currentWallMs = nowWallMs,
            currentElapsedMs = nowElapsedMs,
        )
        // Never lower the high-water mark, even after a detected rollback.
        if (decision.state != OfflineAccessState.CLOCK_ROLLBACK) {
            dao.advanceGuardState(
                wallMs = nowWallMs,
                updatedAt = Instant.ofEpochMilli(nowWallMs).toString(),
            )
        }
        return decision
    }
}
