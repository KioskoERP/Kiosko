package com.naxa.core.sms

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

enum class KioskoSmsAiProvider(val wireValue: String) {
    GEMINI("gemini"), GROQ("groq"), OPENROUTER("openrouter"),
}

data class KioskoSmsAiDraft(
    val provider: String,
    val serviceCode: String,
    val operationCode: String,
    val status: String,
    val confidence: Double,
    val extractedFields: JSONObject,
    val templateProposal: JSONObject?,
    val ruleCandidateSaved: Boolean = false,
    val ruleCandidateEnabled: Boolean = false,
)

/** Provider credentials stay on the trusted backend; the Android app never embeds API keys. */
class KioskoSmsIntelligenceApiClient(
    private val supabaseUrl: String,
    private val publishableKey: String,
) {
    fun classifyUnknownMessage(
        accessToken: String,
        preferredProvider: KioskoSmsAiProvider,
        serviceHint: String,
        senderLabel: String,
        redactedMessage: String,
        aiConsentGranted: Boolean,
    ): KioskoSmsAiDraft {
        require(supabaseUrl.startsWith("https://") && publishableKey.isNotBlank() && accessToken.isNotBlank())
        require(aiConsentGranted) { "SMS_AI_PROCESSING_CONSENT_REQUIRED" }
        require(serviceHint.length in 1..64 && senderLabel.length in 1..80)
        require(KioskoSmsMessageRedactor.isSafeToTransmit(redactedMessage)) {
            "UNREDACTED_SMS_CONTENT_REJECTED"
        }
        val endpoint = supabaseUrl.trimEnd('/') + "/functions/v1/sms-intelligence"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 20_000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer " + accessToken)
        }
        try {
            val requestBody = JSONObject()
                .put("provider", preferredProvider.wireValue)
                .put("service_hint", serviceHint)
                .put("sender_label", senderLabel)
                .put("redacted_message", redactedMessage)
                .put("schema_version", 1)
                .put("ai_consent", true)
                .toString()
            connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) throw IllegalStateException("SMS_AI_HTTP_" + statusCode)
            val json = JSONObject(responseText)
            val confidence = json.optDouble("confidence", Double.NaN)
            require(confidence.isFinite() && confidence in 0.0..1.0) { "INVALID_SMS_AI_CONFIDENCE" }
            val serviceCode = json.optString("service_code")
            val operationCode = json.optString("operation_code")
            val messageStatus = json.optString("status")
            require(serviceCode in ALLOWED_SERVICES && operationCode in ALLOWED_OPERATIONS && messageStatus in ALLOWED_STATUSES) {
                "INVALID_SMS_AI_CLASSIFICATION"
            }
            return KioskoSmsAiDraft(
                provider = json.optString("provider", preferredProvider.wireValue),
                serviceCode = serviceCode,
                operationCode = operationCode,
                status = messageStatus,
                confidence = confidence,
                extractedFields = json.optJSONObject("extracted_fields") ?: JSONObject(),
                templateProposal = json.optJSONObject("template_proposal"),
                ruleCandidateSaved = json.optBoolean("rule_candidate_saved", false),
                ruleCandidateEnabled = json.optBoolean("rule_candidate_enabled", false),
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Reads active shared Kiosko rules; row visibility is enforced by parser_rules RLS. */
    fun fetchActiveSharedRules(accessToken: String): org.json.JSONArray {
        require(supabaseUrl.startsWith("https://") && publishableKey.isNotBlank() && accessToken.isNotBlank())
        val endpoint = supabaseUrl.trimEnd('/') + "/rest/v1/parser_rules?select=id,provider_code,version,rule_name,rule_definition,effective_from,effective_until&app=eq.kiosko&enabled=eq.true&deleted_at=is.null&order=provider_code.asc,version.desc"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 15_000
            instanceFollowRedirects = false
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer " + accessToken)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) throw IllegalStateException("SMS_RULE_CATALOG_HTTP_" + statusCode)
            return org.json.JSONArray(responseText)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val ALLOWED_SERVICES = KioskoSmsService.entries.map { it.code }.toSet()
        val ALLOWED_OPERATIONS = KioskoSmsOperationCode.entries.map { it.code }.toSet()
        val ALLOWED_STATUSES = setOf("confirmed", "failed", "cancelled", "pending", "unknown")
    }
}
