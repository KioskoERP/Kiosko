package com.naxa.core.ai

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Optional AI transport. Only allow-listed numeric aggregates can leave the device. */
class AssistantApiClient(private val supabaseUrl: String, private val publishableKey: String) {
    fun ask(accessToken: String, metrics: Map<String, Any?>): RemoteAssistantDraft {
        require(supabaseUrl.startsWith("https://") && publishableKey.isNotBlank() && accessToken.isNotBlank())
        val safeMetrics = AssistantPayloadSanitizer.sanitize(metrics)
        val connection = (URL("${supabaseUrl.trimEnd('/')}/functions/v1/ai-insights").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 15_000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            val body = JSONObject().put("metrics", JSONObject(safeMetrics)).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("AI_API_HTTP_$status")
            val json = JSONObject(response)
            val mode = json.optString("mode", "offline")
            val suggestion = json.optString("suggestion").takeIf { it.isNotBlank() && it != "null" }
            val message = json.optString("message").takeIf { it.isNotBlank() && it != "null" }
            return RemoteAssistantDraft(mode, suggestion ?: message.orEmpty(), true)
        } finally {
            connection.disconnect()
        }
    }
}

data class RemoteAssistantDraft(val mode: String, val text: String, val requiresHumanConfirmation: Boolean)
