package com.naxa.core.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.naxa.core.offline.AccessTokenProvider
import com.naxa.core.offline.KioskoOfflineDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private fun postFunction(
    baseUrl: String,
    publishableKey: String,
    accessToken: String,
    functionName: String,
    payload: JSONObject,
) {
    var connection: HttpURLConnection? = null
    try {
        connection = (URL("${baseUrl.trimEnd('/')}/functions/v1/$functionName").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 8_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        if (code !in 200..299) throw IllegalStateException("NOTIFICATION_ENDPOINT_HTTP_$code")
    } finally { connection?.disconnect() }
}

class HttpFcmTokenRegistrar(
    private val baseUrl: String,
    private val publishableKey: String,
    private val deviceId: String,
    private val tokenProvider: AccessTokenProvider,
) {
    suspend fun register(fcmToken: String) = withContext(Dispatchers.IO) {
        val token = tokenProvider.currentAccessToken() ?: return@withContext
        postFunction(baseUrl, publishableKey, token, "fcm-token-register", JSONObject().apply {
            put("device_id", deviceId)
            put("fcm_token", fcmToken)
        })
    }

    suspend fun revoke() = withContext(Dispatchers.IO) {
        val token = tokenProvider.currentAccessToken() ?: throw IllegalStateException("AUTH_TOKEN_REQUIRED_TO_REVOKE_FCM")
        postFunction(baseUrl, publishableKey, token, "fcm-token-revoke", JSONObject().apply { put("device_id", deviceId) })
    }
}

class HttpNotificationReceiptReporter(
    private val baseUrl: String,
    private val publishableKey: String,
    private val deviceId: String,
    private val tokenProvider: AccessTokenProvider,
) : NotificationReceiptReporter {
    private suspend fun report(notificationId: String, state: String) = withContext(Dispatchers.IO) {
        val token = tokenProvider.currentAccessToken() ?: return@withContext
        postFunction(baseUrl, publishableKey, token, "notification-receipt", JSONObject().apply {
            put("notification_id", notificationId)
            put("device_id", deviceId)
            put("state", state)
        })
    }
    override suspend fun received(notificationId: String) = report(notificationId, "received")
    override suspend fun read(notificationId: String) = report(notificationId, "read")
    override suspend fun actionDone(notificationId: String) = report(notificationId, "action_done")
}



class HttpNotificationPreferenceSync(
    private val baseUrl: String,
    private val publishableKey: String,
    private val deviceId: String,
    private val appKey: String,
    private val tokenProvider: AccessTokenProvider,
) {
    suspend fun sync(repository: NotificationRepository, rows: List<LocalNotificationPreferenceEntity>) = withContext(Dispatchers.IO) {
        val token = tokenProvider.currentAccessToken() ?: return@withContext
        rows.filter { it.appKey == appKey && it.pendingSync }.forEach { row ->
            val payload = JSONObject().apply {
                put("device_id", deviceId); put("app_code", appKey); put("category", row.category)
                put("enabled", row.enabled); put("quiet_hours_start", row.quietHoursStart)
                put("quiet_hours_end", row.quietHoursEnd); put("quiet_hours_timezone", row.quietHoursTimezone)
            }
            val response = postFunctionForBody(baseUrl, publishableKey, token, "notification-preference-save", payload)
            val serverUpdatedAt = response.optString("updated_at")
            if (serverUpdatedAt.isNotBlank() && serverUpdatedAt != "null") repository.markPreferenceSynced(row, serverUpdatedAt)
        }
    }
}

class HttpNotificationInboxSync(
    private val baseUrl: String,
    private val publishableKey: String,
    private val deviceId: String,
    private val appKey: String,
    private val tokenProvider: AccessTokenProvider,
) {
    suspend fun refresh(repository: NotificationRepository, limit: Int = 50) = withContext(Dispatchers.IO) {
        val token = tokenProvider.currentAccessToken() ?: return@withContext
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("app_code", appKey)
            put("limit", limit.coerceIn(1, 100))
        }
        val response = postFunctionForBody(baseUrl, publishableKey, token, "notification-inbox", payload)
        val rows = response.optJSONArray("items") ?: org.json.JSONArray()
        val userId = NotificationRuntime.userId ?: return@withContext
        val remotePreferences = response.optJSONArray("preferences")
        if (remotePreferences != null) {
            val preferredByCategory = linkedMapOf<String, JSONObject>()
            for (index in 0 until remotePreferences.length()) {
                val row = remotePreferences.getJSONObject(index)
                val category = row.optString("category")
                if (category !in NotificationCategories.all) continue
                val previous = preferredByCategory[category]
                // App-specific settings override global settings regardless of API row order.
                if (previous == null || row.optString("app") == appKey) preferredByCategory[category] = row
            }
            repository.applyServerPreferences(preferredByCategory.map { (category, row) ->
                LocalNotificationPreferenceEntity(
                    userId = userId, appKey = appKey, category = category,
                    enabled = row.optBoolean("enabled", true),
                    quietHoursStart = row.optString("quiet_hours_start").takeIf { it.isNotBlank() && it != "null" },
                    quietHoursEnd = row.optString("quiet_hours_end").takeIf { it.isNotBlank() && it != "null" },
                    quietHoursTimezone = row.optString("quiet_hours_timezone", "Africa/Douala").ifBlank { "Africa/Douala" },
                    updatedAt = row.optString("updated_at").takeIf { it.isNotBlank() && it != "null" }?.let { java.time.Instant.parse(it).toEpochMilli() } ?: 0L,
                    pendingSync = false,
                )
            })
        }
        val events = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                val category = row.optString("category", NotificationCategories.INFORMATION)
                    .takeIf { it in NotificationCategories.all } ?: NotificationCategories.INFORMATION
                add(NotificationEvent(
                    id = row.getString("id"), userId = userId,
                    appKey = row.optString("app_code", appKey), eventKey = row.optString("event_key", row.getString("id")),
                    category = category, titleKey = row.optString("title_key", "notification_generic_title"),
                    bodyKey = row.optString("body_key", "notification_generic_body"),
                    actionKey = row.optString("action_key").takeIf { it.isNotBlank() && it != "null" },
                    actionPayloadJson = row.optJSONObject("action_payload")?.toString() ?: "{}",
                    critical = row.optBoolean("critical") || category == NotificationCategories.CRITICAL,
                    remoteReadAt = row.optString("read_at").takeIf { it.isNotBlank() && it != "null" },
                    remoteActionDoneAt = row.optString("action_done_at").takeIf { it.isNotBlank() && it != "null" },
                    remoteCreatedAt = row.optString("created_at").takeIf { it.isNotBlank() && it != "null" },
                    remoteDeliveryState = row.optString("delivery_state").takeIf { it.isNotBlank() && it != "null" },
                ))
            }
        }
        repository.syncInbox(events)
    }
}

private suspend fun postFunctionForBody(
    baseUrl: String, publishableKey: String, accessToken: String,
    functionName: String, payload: JSONObject,
): JSONObject = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        connection = (URL("${baseUrl.trimEnd('/')}/functions/v1/$functionName").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 8_000; readTimeout = 12_000; doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("NOTIFICATION_INBOX_HTTP_$code")
        JSONObject(text)
    } finally { connection?.disconnect() }
}

object NotificationRuntime {
    @Volatile var repository: NotificationRepository? = null
    @Volatile var tokenRegistrar: HttpFcmTokenRegistrar? = null
    @Volatile var inboxSync: HttpNotificationInboxSync? = null
    @Volatile var preferenceSync: HttpNotificationPreferenceSync? = null
    @Volatile var userId: String? = null
    @Volatile var appKey: String? = null

    fun install(
        context: Context,
        database: KioskoOfflineDatabase,
        userId: String,
        appKey: String,
        supabaseUrl: String,
        publishableKey: String,
        deviceId: String,
        tokenProvider: AccessTokenProvider,
    ) {
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        require(supabaseUrl.startsWith("https://"))
        this.userId = userId
        this.appKey = appKey
        tokenRegistrar = HttpFcmTokenRegistrar(supabaseUrl, publishableKey, deviceId, tokenProvider)
        inboxSync = HttpNotificationInboxSync(supabaseUrl, publishableKey, deviceId, appKey, tokenProvider)
        preferenceSync = HttpNotificationPreferenceSync(supabaseUrl, publishableKey, deviceId, appKey, tokenProvider)
        repository = NotificationRepository(
            context.applicationContext, database,
            receiptReporter = HttpNotificationReceiptReporter(supabaseUrl, publishableKey, deviceId, tokenProvider),
        )
        KioskoNotificationChannels.create(context.applicationContext)
        // Firebase configuration is supplied per Android application by its own google-services.json.
        // Without a registered Firebase app, offline/in-app notifications still work; FCM stays disabled.
        runCatching {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { tokenRegistrar?.register(token) } }
                }
            }
        }
    }

    suspend fun refreshInbox(limit: Int = 50) {
        val currentRepository = repository ?: return
        inboxSync?.refresh(currentRepository, limit)
    }

    /** Call after Auth session activation and on foreground/network restoration. */
    suspend fun onSessionActivated() {
        runCatching { refreshInbox() }
        runCatching { syncPreferences() }
    }

    suspend fun syncPreferences() {
        val currentUser = userId ?: return
        val currentRepository = repository ?: return
        preferenceSync?.sync(currentRepository, currentRepository.preferencesForUser(currentUser))
    }

    suspend fun savePreference(row: LocalNotificationPreferenceEntity) {
        val currentUser = userId ?: throw IllegalStateException("NO_ACTIVE_NOTIFICATION_USER")
        require(row.userId == currentUser)
        val currentRepository = repository ?: throw IllegalStateException("NOTIFICATION_RUNTIME_NOT_INSTALLED")
        currentRepository.savePreference(row)
        // Local choice is durable immediately; onSessionActivated retries server sync after reconnect.
        runCatching { preferenceSync?.sync(currentRepository, currentRepository.preferencesForUser(currentUser)) }
    }

    suspend fun revokeFcmTokenBeforeLogout() {
        // Do not silently proceed when the server has not acknowledged token removal,
        // or when the host forgot to install the login-scoped notification runtime.
        val registrar = tokenRegistrar ?: throw IllegalStateException("NOTIFICATION_RUNTIME_NOT_INSTALLED")
        registrar.revoke()
        userId = null
        repository = null
        inboxSync = null
        preferenceSync = null
        tokenRegistrar = null
        appKey = null
    }
}
