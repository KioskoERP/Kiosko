package com.naxa.core.briefing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Restores the next local WorkManager jobs after reboot, timezone or wall-clock changes. */
class BriefingTimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                BriefingWorkScheduler.rescheduleAll(
                    context.applicationContext,
                    refreshTimezone = intent?.action == Intent.ACTION_TIMEZONE_CHANGED,
                )
            } finally { pending.finish() }
        }
    }
}
