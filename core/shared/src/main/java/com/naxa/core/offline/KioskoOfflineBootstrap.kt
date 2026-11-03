package com.naxa.core.offline

import android.content.Context
import com.naxa.core.security.AndroidBuildAttestation

/** Call from each app's Application.onCreate using that app's Auth token provider. */
object KioskoOfflineBootstrap {
    fun install(
        context: Context,
        supabaseUrl: String,
        publishableKey: String,
        tokenProvider: AccessTokenProvider,
    ): KioskoOfflineDatabase {
        require(supabaseUrl.startsWith("https://")) { "Supabase URL must use HTTPS" }
        require(publishableKey.isNotBlank()) { "Supabase publishable key is required" }
        val database = KioskoOfflineDatabaseFactory.open(context)
        SyncRuntime.runner = HttpSyncBatchRunner(database, supabaseUrl, publishableKey, tokenProvider, AndroidBuildAttestation.from(context))
        SyncScheduler.installPeriodicRecovery(context.applicationContext)
        return database
    }
}
