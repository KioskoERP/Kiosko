package com.naxa.core.briefing

import java.text.Normalizer

/** Refuses credentials before a message is rendered, persisted or opened in WhatsApp. */
object WhatsAppMessageSecurity {
    private val explicitSecret = Regex(
        "\\b(pin|otp|passcode|password|mot de passe|code secret|secret code|one time password|one time code|verification code|security code|code de verification|code de validation|code de connexion|code d acces|access token|refresh token|token)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val labelledNumericCode = Regex(
        "\\b(pin|otp|code|verification code|security code|code de verification|code de validation|code de connexion)\\s*[:#= -]?\\s*\\d{4,8}\\b",
        RegexOption.IGNORE_CASE,
    )
    private val trailingCodeLabel = Regex("\\b\\d{4,8}\\s*(pin|otp)\\b", RegexOption.IGNORE_CASE)
    // Unlabelled 4–8 digit codes are refused too. Dates must be rendered as words and
    // XAF amounts must be grouped (e.g. "45 000 F") so they are not ambiguous.
    private val bareNumericCode = Regex("\\b(?!19\\d{2}\\b|20\\d{2}\\b)\\d{4,8}\\b")
    private val internationalPhone = Regex("(?<!\\d)\\+\\s?\\d(?:[\\s().-]?\\d){6,14}(?!\\d)")
    private val cameroonPhone = Regex("(?<!\\d)(?:237[\\s().-]?)?6(?:[\\s().-]?\\d){8}(?!\\d)")

    fun isSafe(message: String): Boolean {
        if (message.isBlank() || message.length > 4096) return false
        val normalized = normalize(message)
        return !explicitSecret.containsMatchIn(normalized) &&
            !labelledNumericCode.containsMatchIn(normalized) &&
            !trailingCodeLabel.containsMatchIn(normalized) &&
            !bareNumericCode.containsMatchIn(normalized) &&
            !internationalPhone.containsMatchIn(normalized) &&
            !cameroonPhone.containsMatchIn(normalized)
    }

    fun requireSafe(message: String) {
        require(isSafe(message)) { "WhatsApp message contains a credential or an ambiguous numeric code" }
    }

    private fun normalize(value: String): String = Normalizer
        .normalize(value, Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace('\u2019', '\'')
}
