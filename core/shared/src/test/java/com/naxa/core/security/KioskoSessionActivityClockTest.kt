package com.naxa.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoSessionActivityClockTest {
    @Test
    fun acceptsActivityTimestampOnSameBoot() {
        assertTrue(
            isSessionActivityClockValid(
                lastActivityElapsedRealtime = 12_000L,
                lastActivityBootCount = 42,
                nowElapsedRealtime = 13_000L,
                currentBootCount = 42,
            ),
        )
    }

    @Test
    fun rejectsTimestampAfterDeviceReboot() {
        assertFalse(
            isSessionActivityClockValid(
                lastActivityElapsedRealtime = 9_000_000L,
                lastActivityBootCount = 42,
                nowElapsedRealtime = 30_000L,
                currentBootCount = 43,
            ),
        )
    }

    @Test
    fun rejectsElapsedRealtimeRollbackEvenWhenBootCountMatches() {
        assertFalse(
            isSessionActivityClockValid(
                lastActivityElapsedRealtime = 50_000L,
                lastActivityBootCount = 42,
                nowElapsedRealtime = 10_000L,
                currentBootCount = 42,
            ),
        )
    }

    @Test
    fun rejectsMissingOrUnavailableBootMetadata() {
        assertFalse(
            isSessionActivityClockValid(
                lastActivityElapsedRealtime = 10_000L,
                lastActivityBootCount = -1,
                nowElapsedRealtime = 11_000L,
                currentBootCount = 42,
            ),
        )
        assertFalse(
            isSessionActivityClockValid(
                lastActivityElapsedRealtime = 10_000L,
                lastActivityBootCount = 42,
                nowElapsedRealtime = 11_000L,
                currentBootCount = -1,
            ),
        )
    }
}
