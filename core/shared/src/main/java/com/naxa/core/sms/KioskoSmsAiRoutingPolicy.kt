package com.naxa.core.sms

import java.text.Normalizer
import java.util.Locale

sealed interface KioskoSmsAiRoute {
    data class UseLocalRule(val service: KioskoSmsServiceMatch, val fingerprint: String) : KioskoSmsAiRoute
    data class CallAi(
        val service: KioskoSmsServiceMatch,
        val fingerprint: String,
        val redactedMessage: String,
    ) : KioskoSmsAiRoute
    data object Ignore : KioskoSmsAiRoute
}

/** Local-first routing: known built-in formats and cached rule fingerprints never call AI. */
object KioskoSmsAiRoutingPolicy {
    fun route(
        sender: String,
        body: String,
        cachedRuleFingerprints: Set<String> = emptySet(),
        outletName: String? = null,
        outletPhone: String? = null,
    ): KioskoSmsAiRoute {
        if (!KioskoSmsServiceCatalog.isServiceCandidate(sender, body)) return KioskoSmsAiRoute.Ignore
        val service = KioskoSmsServiceCatalog.resolve(sender, body)
            ?: KioskoSmsServiceMatch(KioskoSmsService.UNKNOWN, "unknown", false, KioskoSmsOperationCode.UNKNOWN)
        val redacted = KioskoSmsMessageRedactor.redact(body, outletName, outletPhone)
        val fingerprint = KioskoSmsServiceCatalog.fingerprint(service.providerCode, redacted)
        return if (KioskoSmsServiceCatalog.isKnownLocalTemplate(service, body) || fingerprint in cachedRuleFingerprints) {
            KioskoSmsAiRoute.UseLocalRule(service, fingerprint)
        } else {
            KioskoSmsAiRoute.CallAi(service, fingerprint, redacted)
        }
    }
}

/** PII minimization before a potential remote-model call. */
object KioskoSmsMessageRedactor {
    private val longNumber = Regex("(?<![A-Za-z0-9])[+]?[0-9][0-9 .()-]{7,}[0-9](?![A-Za-z0-9])")
    private val isoDate = Regex("\\b[0-9]{4}-[0-9]{2}-[0-9]{2}(?:\\s+[0-9]{2}:[0-9]{2}:[0-9]{2})?\\b")
    private val capitalizedEntity = Regex("\\b[A-ZÀ-Ý][a-zà-ÿ]{2,}(?:\\s+[A-ZÀ-Ý][a-zà-ÿ]{2,}){1,4}\\b")

    fun redact(body: String, outletName: String? = null, outletPhone: String? = null): String {
        var value = body.take(4_000)
        value = isoDate.replace(value, "[DATE]")
        if (!outletPhone.isNullOrBlank()) value = value.replace(outletPhone, "[OUTLET_PHONE]", ignoreCase = true)
        if (!outletName.isNullOrBlank()) value = value.replace(outletName, "[OUTLET_NAME]", ignoreCase = true)
        value = longNumber.replace(value) { match ->
            if (match.value.filter(Char::isDigit).length >= 8) "[PHONE_OR_ID]" else match.value
        }
        value = capitalizedEntity.replace(value, "[ENTITY]")
        return value.replace(Regex("[\\r\\t]+"), " ").replace(Regex(" {2,}"), " ").trim()
    }

    fun isSafeToTransmit(redactedMessage: String): Boolean =
        redactedMessage.length in 1..4_000 &&
            !Regex("(?<![0-9])[0-9]{8,}(?![0-9])").containsMatchIn(redactedMessage) &&
            !Regex("(?i)\\b(?:otp|pin|code secret|mot de passe)\\b").containsMatchIn(redactedMessage)
}
