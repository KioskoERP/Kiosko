package com.naxa.core.offline

import android.content.Context
import android.provider.Settings
import java.security.MessageDigest

/** Pseudonymous stable device key. Never uploads the raw Android ID. */
object DeviceIdentity {
    fun get(context: Context): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?: throw IllegalStateException("Stable Android device identifier unavailable")
        val material = "naxa-kiosko-family-device-v1:$androidId".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(material)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
