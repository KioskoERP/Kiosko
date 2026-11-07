package com.naxa.core.offline

import com.naxa.core.security.KioskoAuthSession
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class KioskoSmsRecoverySummary(
    val pagesRead: Int,
    val recordsRestored: Int,
    val moreRecordsPending: Boolean,
)

/**
 * Downloads only immutable Kiosko documents from the authenticated device's own outlet.
 * Each server page is committed locally before its cursor is persisted, so a process death
 * replays at most one page and Room's unique IDs make that replay idempotent.
 */
class KioskoSmsRecoveryClient(
    supabaseUrl: String,
    private val publishableKey: String,
    private val deviceId: String,
    private val tokenProvider: AccessTokenProvider,
) {
    private val baseUrl = supabaseUrl.trimEnd('/')

    init {
        require(baseUrl.startsWith("https://"))
        require(publishableKey.isNotBlank())
        require(deviceId.isNotBlank())
    }

    suspend fun recoverAll(
        session: KioskoAuthSession,
        repository: KioskoSmsAccountingRepository,
        pageSize: Int = 100,
    ): KioskoSmsRecoverySummary = withContext(Dispatchers.IO) {
        require(session.appCode == "kiosko")
        require(session.organizationId.isNotBlank() && session.outletId.isNotBlank())
        require(pageSize in 1..100)

        var cursor = repository.serverRecoveryCursor(session)
        var pagesRead = 0
        var recordsRestored = 0
        var hasMore = false

        do {
            val token = tokenProvider.currentAccessToken()
                ?: throw IllegalStateException("AUTH_TOKEN_REQUIRED_FOR_SMS_RECOVERY")
            val response = postPage(token, cursor, pageSize)
            val items = response.optJSONArray("items") ?: JSONArray()
            val documents = buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    add(item)
                }
            }

            // Commit each page to Room before persisting its cursor. A crash between these
            // operations simply replays the page; immutable IDs suppress duplicate inserts.
            recordsRestored += repository.restoreSynchronizedDocuments(session, documents)
            pagesRead++

            val nextCursor = response.optString("next_cursor")
                .takeUnless { it.isBlank() || it == "null" }
            if (nextCursor != null) {
                repository.saveServerRecoveryCursor(session, nextCursor)
                cursor = nextCursor
            }
            hasMore = response.optBoolean("has_more")
            if (hasMore && nextCursor == null) {
                throw IllegalStateException("SMS_RECOVERY_CURSOR_MISSING")
            }
        } while (hasMore)

        KioskoSmsRecoverySummary(
            pagesRead = pagesRead,
            recordsRestored = recordsRestored,
            moreRecordsPending = hasMore,
        )
    }

    private fun postPage(accessToken: String, cursor: String?, limit: Int): JSONObject {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$baseUrl/functions/v1/kiosko-sms-recovery").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", publishableKey)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val payload = JSONObject().apply {
                put("device_id", deviceId)
                put("app_code", "kiosko")
                put("limit", limit)
                if (cursor != null) put("cursor", cursor)
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val code = runCatching {
                    JSONObject(responseText).optString("error").ifBlank { "HTTP_$status" }
                }.getOrDefault("HTTP_$status")
                throw IllegalStateException("KIOSKO_SMS_RECOVERY_$code")
            }
            JSONObject(responseText)
        } finally {
            connection?.disconnect()
        }
    }
}
