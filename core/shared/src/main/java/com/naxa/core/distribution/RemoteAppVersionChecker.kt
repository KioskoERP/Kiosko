package com.naxa.core.distribution

import android.content.Context
import com.naxa.core.offline.DeviceIdentity
import com.naxa.core.security.AndroidBuildAttestation
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Startup gate bound to the installed package certificate, not a caller-supplied fingerprint. */
class RemoteAppVersionChecker(private val supabaseUrl: String, private val publishableKey: String) {
    fun check(context: Context, app: String, currentVersionCode: Long): VersionDecision {
        require(supabaseUrl.startsWith("https://") && publishableKey.isNotBlank())
        val attestation = AndroidBuildAttestation.from(context)
        require(attestation.appCode == app) { "APP_BUILD_IDENTITY_MISMATCH" }
        val deviceId = DeviceIdentity.get(context)
        val connection = (URL("${supabaseUrl.trimEnd('/')}/functions/v1/app-version-check").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 8_000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $publishableKey")
        }
        try {
            val body = JSONObject()
                .put("app", app)
                .put("current_version_code", currentVersionCode)
                .put("apk_signature_sha256", attestation.certificateSha256)
                .put("device_id", deviceId)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val code = runCatching { JSONObject(responseText).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(code.ifBlank { "VERSION_CHECK_HTTP_$status" })
            }
            val remote = parseRemoteVersion(JSONObject(responseText))
            return evaluateVersion(currentVersionCode, remote)
        } finally {
            connection.disconnect()
        }
    }

    /** Reuses a verified policy for at most 30 days, only for the same installed certificate and device. */
    fun checkWithCache(context: Context, app: String, currentVersionCode: Long): VersionDecision? {
        require(app.matches(Regex("[a-z_]{2,32}")))
        val attestation = runCatching { AndroidBuildAttestation.from(context) }.getOrNull() ?: return null
        if (attestation.appCode != app) return null
        val deviceId = runCatching { DeviceIdentity.get(context) }.getOrNull() ?: return null
        val preferences = context.getSharedPreferences("kiosko_version_policy", Context.MODE_PRIVATE)
        return try {
            val decision = check(context, app, currentVersionCode)
            val stored = JSONObject()
                .put("version_code", decision.latestVersionCode)
                .put("min_supported_version_code", decision.minSupportedVersionCode)
                .put("is_mandatory", decision.mandatory)
                .put("download_url", decision.downloadUrl)
                .put("apk_sha256", decision.apkSha256)
                .put("certificate_sha256", attestation.certificateSha256)
                .put("device_id", deviceId)
            preferences.edit().putString(app, stored.toString())
                .putLong("${app}_fetched_at", System.currentTimeMillis()).apply()
            decision
        } catch (_: Exception) {
            val fetchedAt = preferences.getLong("${app}_fetched_at", 0L)
            if (fetchedAt <= 0L || System.currentTimeMillis() - fetchedAt > 30L * 24 * 60 * 60 * 1000) return null
            val cached = preferences.getString(app, null) ?: return null
            runCatching {
                val json = JSONObject(cached)
                if (!json.optString("certificate_sha256").equals(attestation.certificateSha256, true)) return null
                if (json.optString("device_id") != deviceId) return null
                evaluateVersion(currentVersionCode, parseRemoteVersion(json))
            }.getOrNull()
        }
    }

    private fun parseRemoteVersion(json: JSONObject): RemoteAppVersion {
        val download = json.optString("download_url").takeIf { it.startsWith("https://") }
        return RemoteAppVersion(
            json.getLong("version_code"),
            json.getLong("min_supported_version_code"),
            json.optBoolean("is_mandatory"),
            download,
            json.optString("apk_sha256").takeIf { it.matches(Regex("(?i)[0-9a-f]{64}")) },
        )
    }
}
