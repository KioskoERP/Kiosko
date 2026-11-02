package com.naxa.core.notifications

import android.content.Context

object NotificationSetupState {
    private const val PREFS = "kiosko_notification_setup"
    private const val KEY_COMPLETED = "first_run_completed"

    fun shouldShowWizard(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_COMPLETED, false)

    fun markCompleted(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_COMPLETED, true).apply()
    }
}
