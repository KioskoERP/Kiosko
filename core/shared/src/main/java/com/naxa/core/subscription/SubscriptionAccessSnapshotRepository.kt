package com.naxa.core.subscription

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

fun interface SubscriptionSnapshotTokenProvider { fun currentToken(): String? }

/** Downloads the authoritative snapshot, then persists it for offline-first access decisions. Call on IO. */
class SubscriptionAccessSnapshotRepository(
    private val supabaseUrl: String,
    private val publishableKey: String,
    private val tokenProvider: SubscriptionSnapshotTokenProvider,
    private val database: com.naxa.core.offline.KioskoOfflineDatabase,
) {
    fun refresh(subscriptionId: String, appKey: String): SubscriptionAccessSnapshotEntity {
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        val token = tokenProvider.currentToken() ?: error("AUTHENTICATION_REQUIRED")
        val url = URL("${supabaseUrl.trimEnd('/')}/rest/v1/rpc/subscription_get_access_snapshot")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $token")
        }
        val response = try {
            connection.outputStream.use {
                it.write(JSONObject().put("p_subscription_id", subscriptionId).toString().toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("SUBSCRIPTION_SNAPSHOT_HTTP_$code")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
        require(response.getString("app") == appKey) { "SUBSCRIPTION_APP_MISMATCH" }
        val provisional = response.optString("provisional_access_until").takeIf { it.isNotBlank() && it != "null" }
            ?.let(Instant::parse)?.toEpochMilli()
        val prior = database.subscriptionAccessSnapshotDao().get(appKey)
        val snapshot = SubscriptionAccessSnapshotEntity(
            appKey = appKey,
            subscriptionId = response.getString("subscription_id"),
            status = response.getString("status").uppercase(),
            startsAtEpochMs = Instant.parse(response.getString("starts_at")).toEpochMilli(),
            expiresAtEpochMs = Instant.parse(response.getString("expires_at")).toEpochMilli(),
            graceDays = response.getInt("grace_days"),
            captureLimitDays = response.optInt("capture_limit_days", 60),
            provisionalAccessUntilEpochMs = provisional,
            lastObservedWallMs = prior?.lastObservedWallMs,
            refreshedAtEpochMs = Instant.parse(response.getString("server_time")).toEpochMilli(),
        )
        database.subscriptionAccessSnapshotDao().save(snapshot)
        SubscriptionAccessRuntime.install(appKey)
        SubscriptionAccessRuntime.refresh(database, appKey, System.currentTimeMillis())
        return snapshot
    }
}
