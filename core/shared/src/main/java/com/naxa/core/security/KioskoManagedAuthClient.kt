package com.naxa.core.security

import android.content.Context
import com.naxa.core.offline.AccessTokenProvider
import com.naxa.core.offline.DeviceIdentity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class KioskoOutletOption(
    val organizationId: String,
    val organizationName: String,
    val outletId: String,
    val outletCode: String,
    val outletName: String,
    val roleCode: String,
    val subscriptionId: String,
    val tierCode: String,
    val subscriptionStatus: String,
    val expiresAt: String?,
    val graceDays: Int,
    val smsImportSinceEpochMs: Long = 0L,
)

data class KioskoManagedLoginResult(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val mustChangePassword: Boolean,
    val outlets: List<KioskoOutletOption>,
)

data class KioskoRefreshedTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
)

class KioskoAuthException(val errorCode: String, cause: Throwable? = null) :
    Exception(errorCode, cause)

/** HTTP client for the managed Supabase login and post-login outlet/device steps. */
class KioskoManagedAuthClient(
    supabaseUrl: String,
    private val publishableKey: String,
    private val appCode: String,
) {
    private val baseUrl = supabaseUrl.trimEnd('/')

    init {
        require(baseUrl.startsWith("https://")) { "Supabase URL must use HTTPS" }
        require(publishableKey.isNotBlank())
        require(appCode in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
    }

    fun login(phoneE164: String, password: String): KioskoManagedLoginResult {
        val response = post(
            "/functions/v1/managed-login",
            JSONObject()
                .put("phone_e164", phoneE164.trim())
                .put("password", password)
                .put("app_code", appCode),
            bearer = null,
        )
        val outletsJson = response.optJSONArray("outlets") ?: JSONArray()
        val outlets = buildList {
            for (index in 0 until outletsJson.length()) {
                val item = outletsJson.optJSONObject(index) ?: continue
                add(
                    KioskoOutletOption(
                        organizationId = item.getString("organization_id"),
                        organizationName = item.optString("organization_name"),
                        outletId = item.getString("outlet_id"),
                        outletCode = item.optString("outlet_code"),
                        outletName = item.optString("outlet_name"),
                        roleCode = item.optString("role_code"),
                        subscriptionId = item.optString("subscription_id"),
                        tierCode = item.optString("tier_code"),
                        subscriptionStatus = item.optString("subscription_status"),
                        expiresAt = item.optString("expires_at").takeUnless { it.isBlank() || it == "null" },
                        graceDays = item.optInt("grace_days"),
                    ),
                )
            }
        }
        return KioskoManagedLoginResult(
            userId = response.getString("user_id"),
            accessToken = response.getString("access_token"),
            refreshToken = response.getString("refresh_token"),
            expiresAtEpochSeconds = response.optLong("expires_at"),
            mustChangePassword = response.optBoolean("must_change_password"),
            outlets = outlets,
        )
    }

    fun completeFirstPasswordChange(accessToken: String, newPassword: String) {
        post(
            "/functions/v1/complete-first-password-change",
            JSONObject().put("new_password", newPassword),
            bearer = accessToken,
        )
    }

    fun registerCurrentDevice(
        context: Context,
        accessToken: String,
        outlet: KioskoOutletOption,
    ): Long {
        val attestation = AndroidBuildAttestation.from(context)
        val deviceId = DeviceIdentity.get(context)
        post(
            "/rest/v1/rpc/register_current_device",
            JSONObject()
                .put("p_device_id", deviceId)
                .put("p_app_code", appCode)
                .put("p_organization_id", outlet.organizationId)
                .put("p_outlet_id", outlet.outletId)
                .put("p_app_version_code", attestation.versionCode)
                .put("p_apk_signature_sha256", attestation.certificateSha256),
            bearer = accessToken,
        )
        return refreshSmsImportWatermark(
            context = context,
            accessToken = accessToken,
            organizationId = outlet.organizationId,
            outletId = outlet.outletId,
        )
    }

    /**
     * Refresh the outlet-level server cursor on every foreground session open. This matters
     * when the original device returns from a SIM swap without repeating the password login.
     */
    fun refreshSmsImportWatermark(
        context: Context,
        accessToken: String,
        organizationId: String,
        outletId: String,
    ): Long {
        val checkpoint = post(
            "/rest/v1/rpc/kiosko_sms_import_watermark",
            JSONObject()
                .put("p_device_id", DeviceIdentity.get(context))
                .put("p_organization_id", organizationId)
                .put("p_outlet_id", outletId),
            bearer = accessToken,
        )
        return checkpoint.optLong("resume_sms_since_epoch_ms", 0L).coerceAtLeast(0L)
    }

    fun refresh(refreshToken: String): KioskoRefreshedTokens {
        val response = post(
            "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refreshToken),
            bearer = null,
        )
        val nowSeconds = System.currentTimeMillis() / 1000L
        val expiresAt = response.optLong("expires_at").takeIf { it > nowSeconds }
            ?: (nowSeconds + response.optLong("expires_in", 3600L))
        return KioskoRefreshedTokens(
            accessToken = response.getString("access_token"),
            refreshToken = response.getString("refresh_token"),
            expiresAtEpochSeconds = expiresAt,
        )
    }

    private fun post(path: String, body: JSONObject, bearer: String?): JSONObject {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", publishableKey)
                if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val code = runCatching { JSONObject(responseText).optString("error").ifBlank { "HTTP_$status" } }
                    .getOrDefault("HTTP_$status")
                throw KioskoAuthException(code)
            }
            if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
        } catch (failure: KioskoAuthException) {
            throw failure
        } catch (failure: Exception) {
            throw KioskoAuthException("NETWORK_OR_SERVER_ERROR", failure)
        } finally {
            connection?.disconnect()
        }
    }
}

/** WorkManager uses the same encrypted user session and refreshes expired access tokens off the UI thread. */
class KioskoRefreshingAccessTokenProvider(
    context: Context,
    private val authClient: KioskoManagedAuthClient,
) : AccessTokenProvider {
    private val vault = KioskoAuthSessionVault(context.applicationContext)

    override fun currentAccessToken(): String? {
        val session = vault.load() ?: return null
        val now = System.currentTimeMillis() / 1000L
        if (session.expiresAtEpochSeconds > now + 60L) return session.accessToken
        return try {
            val refreshed = authClient.refresh(session.refreshToken)
            vault.updateTokens(
                accessToken = refreshed.accessToken,
                refreshToken = refreshed.refreshToken,
                expiresAtEpochSeconds = refreshed.expiresAtEpochSeconds,
            )?.accessToken
        } catch (_: Exception) {
            null
        }
    }
}
