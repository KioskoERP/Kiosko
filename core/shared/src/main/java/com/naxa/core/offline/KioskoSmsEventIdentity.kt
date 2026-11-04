package com.naxa.core.offline

import java.security.MessageDigest

/**
 * Stable local identity for one Android SMS event.
 *
 * The Android provider row ID lets the history importer and the live receiver converge on
 * the same event on one device. Device/org/outlet scope prevents local collisions across
 * independent installations or accounts. The source body contributes only to the digest and
 * is never returned, logged, or stored.
 */
object KioskoSmsEventIdentity {
    fun create(
        organizationId: String,
        outletId: String,
        deviceId: String,
        sender: String,
        timestampEpochMs: Long,
        body: String,
        sourceMessageId: String? = null,
    ): String {
        require(organizationId.isNotBlank())
        require(outletId.isNotBlank())
        require(deviceId.isNotBlank())
        require(sender.isNotBlank())
        require(timestampEpochMs > 0L)
        require(body.isNotBlank())

        val material = if (!sourceMessageId.isNullOrBlank()) {
            "$organizationId|$outletId|$deviceId|$sender|android-sms:$sourceMessageId|$body"
        } else {
            "$organizationId|$outletId|$deviceId|$sender|$timestampEpochMs|$body"
        }
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }
}
