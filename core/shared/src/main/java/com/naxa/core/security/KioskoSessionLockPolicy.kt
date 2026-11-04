package com.naxa.core.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Persisted lock policy. No persistent-login opt-in is exposed. */
class KioskoSessionLockPolicy(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext
        .getSharedPreferences("kiosko_session_lock_policy_v1", Context.MODE_PRIVATE)

    fun timeoutMinutes(): Int {
        val stored = preferences.getInt(KEY_TIMEOUT_MINUTES, DEFAULT_TIMEOUT_MINUTES)
        return if (stored in ALLOWED_TIMEOUTS) stored else DEFAULT_TIMEOUT_MINUTES
    }

    fun setTimeoutMinutes(minutes: Int) {
        require(minutes in ALLOWED_TIMEOUTS) { "Unsupported session lock timeout" }
        check(preferences.edit().putInt(KEY_TIMEOUT_MINUTES, minutes).commit()) {
            "Unable to save the session lock timeout"
        }
    }

    fun lockOnAppExit(): Boolean = preferences.getBoolean(KEY_LOCK_ON_EXIT, false)

    fun setLockOnAppExit(enabled: Boolean) {
        check(preferences.edit().putBoolean(KEY_LOCK_ON_EXIT, enabled).commit()) {
            "Unable to save the lock-on-exit setting"
        }
    }

    /** Monotonic elapsed-realtime timestamp; never compare it with wall-clock time. */
    fun lastUserActivityAt(): Long =
        preferences.getLong(KEY_LAST_ACTIVITY_ELAPSED, INVALID_ACTIVITY_TIME)

    /**
     * A persisted elapsed-realtime timestamp is valid only on the same Android boot.
     * Old wall-clock-only records and records from a previous boot deliberately fail closed.
     */
    fun hasValidActivityClock(
        nowElapsedRealtime: Long = SystemClock.elapsedRealtime(),
    ): Boolean = isSessionActivityClockValid(
        lastActivityElapsedRealtime = lastUserActivityAt(),
        lastActivityBootCount = preferences.getInt(KEY_LAST_ACTIVITY_BOOT_COUNT, INVALID_BOOT_COUNT),
        nowElapsedRealtime = nowElapsedRealtime,
        currentBootCount = readBootCount(),
    )

    fun recordUserActivity(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()) {
        require(nowElapsedRealtime >= 0L) { "Invalid elapsed-realtime activity timestamp" }
        val bootCount = readBootCount()
        check(bootCount >= 0) { "Unable to verify Android boot count; refusing to persist an unlock window" }
        check(
            preferences.edit()
                .putLong(KEY_LAST_ACTIVITY_ELAPSED, nowElapsedRealtime)
                .putInt(KEY_LAST_ACTIVITY_BOOT_COUNT, bootCount)
                .commit(),
        ) { "Unable to save the session activity timestamp" }
    }

    private fun readBootCount(): Int = runCatching {
        Settings.Global.getInt(
            appContext.contentResolver,
            Settings.Global.BOOT_COUNT,
            INVALID_BOOT_COUNT,
        )
    }.getOrDefault(INVALID_BOOT_COUNT)

    companion object {
        const val DEFAULT_TIMEOUT_MINUTES = 30
        val ALLOWED_TIMEOUTS = listOf(1, 5, 10, 15, 30, 60)

        private const val KEY_TIMEOUT_MINUTES = "timeout_minutes"
        private const val KEY_LOCK_ON_EXIT = "lock_on_app_exit"
        private const val KEY_LAST_ACTIVITY_ELAPSED = "last_user_activity_elapsed_realtime"
        private const val KEY_LAST_ACTIVITY_BOOT_COUNT = "last_user_activity_boot_count"
        private const val INVALID_ACTIVITY_TIME = -1L
        private const val INVALID_BOOT_COUNT = -1
    }
}

/** Pure clock validation so reboot/rollback behavior can be unit-tested without Android. */
internal fun isSessionActivityClockValid(
    lastActivityElapsedRealtime: Long,
    lastActivityBootCount: Int,
    nowElapsedRealtime: Long,
    currentBootCount: Int,
): Boolean {
    if (lastActivityElapsedRealtime < 0L || nowElapsedRealtime < 0L) return false
    if (lastActivityBootCount < 0 || currentBootCount < 0) return false
    if (nowElapsedRealtime < lastActivityElapsedRealtime) return false
    return currentBootCount == lastActivityBootCount
}
