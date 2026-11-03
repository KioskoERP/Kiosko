package com.naxa.core.offline

import android.content.Context
import android.os.SystemClock
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import com.naxa.core.subscription.SubscriptionRuntimeGate
import com.naxa.core.security.AndroidBuildAttestation

interface AccessTokenProvider {
    /** Return the current user access token from secure session storage; never use a service-role key here. */
    fun currentAccessToken(): String?
}

sealed interface SyncRunResult {
    data class Completed(val accepted: Int, val conflicts: Int, val rejected: Int) : SyncRunResult
    data object NoSession : SyncRunResult
    data class TemporaryFailure(val code: String) : SyncRunResult
}

interface SyncBatchRunner {
    fun runOneBatch(): SyncRunResult
    fun hasReadyRows(): Boolean
}

/** Install an application-owned runner at startup. No credentials are persisted in WorkManager input data. */
object SyncRuntime {
    @Volatile var runner: SyncBatchRunner? = null
}

private val queueTimestampFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
    .withZone(ZoneOffset.UTC)
private fun queueTimestamp(instant: Instant): String = queueTimestampFormatter.format(instant)

class HttpSyncBatchRunner(
    private val database: KioskoOfflineDatabase,
    private val supabaseUrl: String,
    private val publishableKey: String,
    private val tokenProvider: AccessTokenProvider,
    private val buildAttestation: AndroidBuildAttestation,
) : SyncBatchRunner {
    private fun retryDelaySeconds(attempt: Int): Long = minOf(6 * 60 * 60L, 30L * (1L shl (attempt.coerceIn(1, 10) - 1)))

    override fun hasReadyRows(): Boolean = database.syncQueueDao().hasReadyRows(queueTimestamp(Instant.now()))

    override fun runOneBatch(): SyncRunResult {
        val accessToken = tokenProvider.currentAccessToken() ?: return SyncRunResult.NoSession
        val now = Instant.now()
        val queue = database.syncQueueDao()
        val rows = queue.claimBatch(queueTimestamp(now), queueTimestamp(now.plusSeconds(120)), 50)
        if (rows.isEmpty()) return SyncRunResult.Completed(0, 0, 0)
        val first = rows.first()
        if (first.appKey != buildAttestation.appCode) {
            rows.forEach { queue.markRetry(it.operationId, queueTimestamp(now.plusSeconds(300)), "APP_BUILD_IDENTITY_MISMATCH") }
            return SyncRunResult.TemporaryFailure("APP_BUILD_IDENTITY_MISMATCH")
        }
        if (rows.any { it.organizationId != first.organizationId || it.outletId != first.outletId ||
                it.deviceId != first.deviceId || it.appKey != first.appKey }) {
            rows.forEach { queue.markRetry(it.operationId, queueTimestamp(now.plusSeconds(60)), "MIXED_SYNC_SCOPE") }
            return SyncRunResult.TemporaryFailure("MIXED_SYNC_SCOPE")
        }

        val operations = JSONArray()
        rows.forEach { row ->
            operations.put(JSONObject().apply {
                put("operation_id", row.operationId)
                put("entity_id", row.entityLocalId)
                put("entity_type", row.entityType)
                put("entity_key", row.entityKey)
                put("operation_type", row.operationType)
                put("payload", JSONObject(row.payloadJson))
                put("base_server_version", row.baseServerVersion ?: JSONObject.NULL)
                put("immutable_source", row.immutableSource)
                put("correction_of", row.correctionOf ?: JSONObject.NULL)
                put("correction_reason", row.correctionReason ?: JSONObject.NULL)
            })
        }
        val body = JSONObject().apply {
            put("device_id", first.deviceId)
            put("organization_id", first.organizationId)
            put("outlet_id", first.outletId ?: JSONObject.NULL)
            put("app_code", first.appKey)
            put("app_version_code", buildAttestation.versionCode)
            put("apk_signature_sha256", buildAttestation.certificateSha256)
            put("operations", operations)
        }

        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("${supabaseUrl.trimEnd('/')}/functions/v1/sync-batch").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", publishableKey)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                rows.forEach { row -> queue.markRetry(row.operationId, queueTimestamp(Instant.now().plusSeconds(retryDelaySeconds(row.attempts))), "HTTP_$status") }
                return SyncRunResult.TemporaryFailure("HTTP_$status")
            }
            val response = JSONObject(responseText)
            val serverTime = Instant.parse(response.getString("server_time"))
            val results = response.getJSONArray("results")
            var accepted = 0
            var conflicts = 0
            var rejected = 0
            for (index in 0 until results.length()) {
                val item = results.getJSONObject(index)
                val operationId = item.getString("operation_id")
                val outcome = item.getString("outcome")
                val localStatus = when (outcome) {
                    "accepted" -> "succeeded"
                    "conflict" -> "conflict"
                    "rejected" -> "dead_letter"
                    else -> "retry"
                }
                when (outcome) {
                    "accepted" -> accepted++
                    "conflict" -> conflicts++
                    "rejected" -> rejected++
                }
                queue.applyResult(
                    id = operationId,
                    status = localStatus,
                    errorCode = item.optString("error_code").takeUnless { it == "null" || it.isBlank() },
                    serverRecordId = item.optString("server_record_id").takeUnless { it == "null" || it.isBlank() },
                    serverVersion = item.optLong("server_version").takeIf { item.has("server_version") && !item.isNull("server_version") },
                    serverCreatedAt = item.optString("server_created_at").takeUnless { it == "null" || it.isBlank() },
                    serverPayload = item.optJSONObject("server_payload")?.toString(),
                    completedAt = Instant.now().toString(),
                )
            }
            val currentWall = System.currentTimeMillis()
            database.syncClockDao().saveCheckpoint(
                SyncClockCheckpointEntity(
                    serverTimeEpochMs = serverTime.toEpochMilli(),
                    elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    wallTimeEpochMs = currentWall,
                    recordedAt = serverTime.toString(),
                ),
            )
            SyncRunResult.Completed(accepted, conflicts, rejected)
        } catch (_: Exception) {
            rows.forEach { row -> queue.markRetry(row.operationId, queueTimestamp(Instant.now().plusSeconds(retryDelaySeconds(row.attempts))), "NETWORK_OR_RESPONSE_ERROR") }
            SyncRunResult.TemporaryFailure("NETWORK_OR_RESPONSE_ERROR")
        } finally {
            connection?.disconnect()
        }
    }
}

class KioskoSyncWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val access = SubscriptionRuntimeGate.currentDecision() ?: return Result.retry()
        if (!access.canSynchronize) return Result.success() // keep the pending outbox untouched until reactivation
        val runner = SyncRuntime.runner ?: return Result.retry()
        // Bound a worker execution to 10 batches (500 rows) on inexpensive phones.
        repeat(10) {
            when (val result = runner.runOneBatch()) {
                is SyncRunResult.Completed -> if (result.accepted + result.conflicts + result.rejected == 0) return Result.success()
                SyncRunResult.NoSession -> return Result.success()
                is SyncRunResult.TemporaryFailure -> return Result.retry()
            }
        }
        // A large backlog is continued by WorkManager with exponential backoff, not abandoned.
        return if (runner.hasReadyRows()) Result.retry() else Result.success()
    }
}

object SyncScheduler {
    private const val UNIQUE_WORK = "kiosko-sync-now"
    private const val UNIQUE_PERIODIC = "kiosko-sync-periodic"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<KioskoSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun installPeriodicRecovery(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<KioskoSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }
}
