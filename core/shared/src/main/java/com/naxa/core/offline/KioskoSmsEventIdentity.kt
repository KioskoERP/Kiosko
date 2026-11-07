package com.naxa.core.offline

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/**
 * Device-independent identity for one Android SMS event.
 *
 * The Android inbox row ID and hardware ID are local to one installation, so neither
 * participates in this fingerprint. The sender, provider timestamp, organization/outlet
 * scope and message content produce the same ID when the same SIM history is imported
 * on another authorized device or after reinstall. The body contributes only to SHA-256;
 * it is never returned, logged, persisted, or sent to the server.
 */
object KioskoSmsEventIdentity {
    @Suppress("UNUSED_PARAMETER")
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

        val normalizedSender = sender.trim().lowercase(Locale.ROOT)
        val normalizedBody = Normalizer.normalize(
            body.replace(Regex("\\s+"), " ").trim(),
            Normalizer.Form.NFC,
        )
        val material = "$organizationId|$outletId|$normalizedSender|$timestampEpochMs|$normalizedBody"
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }
}
