package com.naxa.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class KioskoAuthSession(
    val userId: String,
    val phoneE164: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val appCode: String,
    val organizationId: String,
    val organizationName: String,
    val outletId: String,
    val outletCode: String,
    val outletName: String,
    val roleCode: String,
    val smsImportSinceEpochMs: Long = 0L,
)

/**
 * Stores the Supabase session only as AES-GCM ciphertext. The wrapping key is non-exportable
 * in Android Keystore; no password, PIN, access token, or refresh token is stored in cleartext.
 */
class KioskoAuthSessionVault(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("kiosko_auth_session_v1", Context.MODE_PRIVATE)

    @Synchronized
    fun save(session: KioskoAuthSession) {
        require(session.userId.isNotBlank() && session.accessToken.isNotBlank() && session.refreshToken.isNotBlank())
        require(session.organizationId.isNotBlank() && session.outletId.isNotBlank())
        val json = JSONObject().apply {
            put("user_id", session.userId)
            put("phone_e164", session.phoneE164)
            put("access_token", session.accessToken)
            put("refresh_token", session.refreshToken)
            put("expires_at", session.expiresAtEpochSeconds)
            put("app_code", session.appCode)
            put("organization_id", session.organizationId)
            put("organization_name", session.organizationName)
            put("outlet_id", session.outletId)
            put("outlet_code", session.outletCode)
            put("outlet_name", session.outletName)
            put("role_code", session.roleCode)
            put("sms_import_since_epoch_ms", session.smsImportSinceEpochMs)
        }.toString().toByteArray(Charsets.UTF_8)

        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = cipher.doFinal(json)
            val committed = preferences.edit()
                .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .commit()
            check(committed) { "Unable to persist the encrypted authentication session" }
        } finally {
            json.fill(0)
        }
    }

    @Synchronized
    fun load(): KioskoAuthSession? {
        val ivValue = preferences.getString("iv", null) ?: return null
        val ciphertextValue = preferences.getString("ciphertext", null) ?: return null
        val plaintext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(ivValue, Base64.NO_WRAP)),
            )
            cipher.doFinal(Base64.decode(ciphertextValue, Base64.NO_WRAP))
        } catch (_: Exception) {
            return null
        }

        return try {
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            KioskoAuthSession(
                userId = json.getString("user_id"),
                phoneE164 = json.optString("phone_e164"),
                accessToken = json.getString("access_token"),
                refreshToken = json.getString("refresh_token"),
                expiresAtEpochSeconds = json.getLong("expires_at"),
                appCode = json.getString("app_code"),
                organizationId = json.getString("organization_id"),
                organizationName = json.optString("organization_name"),
                outletId = json.getString("outlet_id"),
                outletCode = json.optString("outlet_code"),
                outletName = json.optString("outlet_name"),
                roleCode = json.optString("role_code"),
                smsImportSinceEpochMs = json.optLong("sms_import_since_epoch_ms", 0L).coerceAtLeast(0L),
            )
        } catch (_: Exception) {
            null
        } finally {
            plaintext.fill(0)
        }
    }

    @Synchronized
    fun updateTokens(accessToken: String, refreshToken: String, expiresAtEpochSeconds: Long): KioskoAuthSession? {
        val current = load() ?: return null
        return current.copy(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSeconds = expiresAtEpochSeconds,
        ).also(::save)
    }

    @Synchronized
    fun clear() {
        check(preferences.edit().clear().commit()) { "Unable to clear the encrypted authentication session" }
    }

    fun hasSession(): Boolean =
        preferences.contains("iv") && preferences.contains("ciphertext")

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "com.naxa.kiosko.auth-session.v1"
    }
}
