package com.naxa.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Local-only four-digit unlock credential. A non-exportable Android Keystore HMAC key protects the verifier. */
class LocalUnlockPinVault(context: Context, private val userId: String) {
    private val preferences = context.getSharedPreferences("local_unlock_v1", Context.MODE_PRIVATE)
    private val alias = "com.naxa.local_unlock.${MessageDigest.getInstance("SHA-256")
        .digest(userId.toByteArray(Charsets.UTF_8)).take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }}"
    private val random = SecureRandom()

    private companion object {
        const val MAX_FAILURES_BEFORE_DELAY = 5
        const val INITIAL_LOCKOUT_MS = 30_000L
        const val MAX_LOCKOUT_MS = 15 * 60_000L
    }

    @Synchronized
    fun setPin(pin: CharArray) {
        try {
            require(pin.size == 4 && pin.all { it in '0'..'9' }) { "PIN must contain exactly four digits" }
            val salt = ByteArray(32).also(random::nextBytes)
            val pinMaterial = pinBytes(pin)
            val input = salt + pinMaterial
            val verifier = try { hmac(getOrCreateKey(), input) } finally {
                pinMaterial.fill(0)
                input.fill(0)
            }
            val saved = preferences.edit()
                .putString("$userId.salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("$userId.verifier", Base64.encodeToString(verifier, Base64.NO_WRAP))
                .remove("$userId.failed_attempts")
                .remove("$userId.locked_until")
                .commit()
            check(saved) { "Unable to save the local PIN verifier" }
        } finally {
            pin.fill('\u0000')
        }
    }

    @Synchronized
    fun verifyPin(pin: CharArray): Boolean {
        try {
            if (pin.size != 4 || pin.any { it !in '0'..'9' } || !hasPin()) return false

            val now = System.currentTimeMillis()
            if (now < preferences.getLong("$userId.locked_until", 0L)) return false

            val saltEncoded = preferences.getString("$userId.salt", null) ?: return false
            val verifierEncoded = preferences.getString("$userId.verifier", null) ?: return false
            val salt = Base64.decode(saltEncoded, Base64.NO_WRAP)
            val expected = Base64.decode(verifierEncoded, Base64.NO_WRAP)
            val pinMaterial = pinBytes(pin)
            val input = salt + pinMaterial
            val actual = try { hmac(getOrCreateKey(), input) } finally {
                pinMaterial.fill(0)
                input.fill(0)
            }

            val accepted = MessageDigest.isEqual(expected, actual)
            if (accepted) {
                preferences.edit()
                    .remove("$userId.failed_attempts")
                    .remove("$userId.locked_until")
                    .apply()
            } else {
                val failures = preferences.getInt("$userId.failed_attempts", 0) + 1
                val delayMillis = if (failures < MAX_FAILURES_BEFORE_DELAY) {
                    0L
                } else {
                    val exponent = (failures - MAX_FAILURES_BEFORE_DELAY).coerceAtMost(5)
                    minOf(MAX_LOCKOUT_MS, INITIAL_LOCKOUT_MS * (1L shl exponent))
                }
                preferences.edit()
                    .putInt("$userId.failed_attempts", failures)
                    .putLong("$userId.locked_until", if (delayMillis == 0L) 0L else now + delayMillis)
                    .apply()
            }
            return accepted
        } finally {
            pin.fill('\u0000')
        }
    }

    private fun pinBytes(pin: CharArray): ByteArray = ByteArray(pin.size) { pin[it].code.toByte() }

    fun hasPin(): Boolean = preferences.contains("$userId.verifier")

    @Synchronized
    fun clear() {
        preferences.edit()
            .remove("$userId.salt")
            .remove("$userId.verifier")
            .remove("$userId.failed_attempts")
            .remove("$userId.locked_until")
            .commit()
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun hmac(key: SecretKey, input: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(key); doFinal(input) }
}
