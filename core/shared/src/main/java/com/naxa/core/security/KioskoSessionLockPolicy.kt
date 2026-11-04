package com.naxa.core.security

import android.content.Context

/** Persisted lock policy. No persistent-login opt-in is exposed. */
class KioskoSessionLockPolicy(context: Context) {
    private val preferences = context.applicationContext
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

    fun lastUserActivityAt(): Long =
        preferences.getLong(KEY_LAST_ACTIVITY, System.currentTimeMillis())

    fun recordUserActivity(nowMillis: Long = System.currentTimeMillis()) {
        preferences.edit().putLong(KEY_LAST_ACTIVITY, nowMillis).apply()
    }

    companion object {
        const val DEFAULT_TIMEOUT_MINUTES = 30
        val ALLOWED_TIMEOUTS = listOf(1, 5, 10, 15, 30, 60)
        private const val KEY_TIMEOUT_MINUTES = "timeout_minutes"
        private const val KEY_LOCK_ON_EXIT = "lock_on_app_exit"
        private const val KEY_LAST_ACTIVITY = "last_user_activity_at"
    }
}
