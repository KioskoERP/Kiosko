package com.naxa.core.sms

import java.util.Locale


sealed interface KioskoSmsAiRoute {
    data class UseLocalRule(val service: KioskoSmsServiceMatch, val fingerprint: String) : KioskoSmsAiRoute
    data class CallAi(
        val service: KioskoSmsServiceMatch,
        val fingerprint: String,
        val redactedMessage: String,
    ) : KioskoSmsAiRoute
    data class RequiresManualReview(
        val service: KioskoSmsServiceMatch,
        val fingerprint: String,
        val issueCode: String,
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
        if (!KioskoSmsMessageRedactor.isSafeToTransmit(redacted)) {
            return KioskoSmsAiRoute.RequiresManualReview(service, fingerprint, "AI_BLOCKED_SENSITIVE_CONTENT")
        }
        return if (KioskoSmsServiceCatalog.isKnownLocalTemplate(service, body) || fingerprint in cachedRuleFingerprints) {
            KioskoSmsAiRoute.UseLocalRule(service, fingerprint)
        } else {
            KioskoSmsAiRoute.CallAi(service, fingerprint, redacted)
        }
    }
}

/** PII minimization before a potential remote-model call. Never treat redaction as proof of consent. */
object KioskoSmsMessageRedactor {
    private val secretContent = Regex("(?i)\\b(?:otp|pin|code secret|mot de passe|one[- ]time password|verification code|code de verification|code de validation)\\b")
    private val longNumber = Regex("(?<![A-Za-z0-9])[+]?[0-9][0-9 .()-]{7,}[0-9](?![A-Za-z0-9])")
    private val isoDate = Regex("\\b[0-9]{4}-[0-9]{2}-[0-9]{2}(?:\\s+[0-9]{2}:[0-9]{2}:[0-9]{2})?\\b")
    private val capitalizedEntity = Regex("\\b[A-ZÀ-Ý][a-zà-ÿ]{2,}(?:\\s+[A-ZÀ-Ý][a-zà-ÿ]{2,}){1,6}\\b")
    private val transactionReference = Regex("(?i)(?<![A-Z0-9])(?:CI|CO|PP|MP)[A-Z0-9]+(?:[.-][A-Z0-9]+)*(?![A-Z0-9])")
    private val genericReference = Regex("(?i)\\b[A-Z]{2,}[0-9][A-Z0-9.-]{5,}\\b")
    private val emailAddress = Regex("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b")
    private val uppercaseEntity = Regex("(?<!\\[)\\b[A-ZÀ-ÖØ-Þ][A-ZÀ-ÖØ-Þ'’.-]{2,}(?:\\s+[A-ZÀ-ÖØ-Þ][A-ZÀ-ÖØ-Þ'’.-]{1,}){0,5}\\b(?!\\])")
    private val safeUppercaseTokens = setOf("XAF", "FCFA", "CFA", "MTN", "OM", "SIM", "OTP", "PIN", "ID")

    fun redact(body: String, outletName: String? = null, outletPhone: String? = null): String {
        var value = body.take(4_000)
        value = secretContent.replace(value, "[SECRET_DATA]")
        value = emailAddress.replace(value, "[EMAIL]")
        value = isoDate.replace(value, "[DATE]")
        if (!outletPhone.isNullOrBlank()) value = value.replace(outletPhone, "[OUTLET_PHONE]", ignoreCase = true)
        if (!outletName.isNullOrBlank()) value = value.replace(outletName, "[OUTLET_NAME]", ignoreCase = true)
        value = transactionReference.replace(value, "[TRANSACTION_ID]")
        value = genericReference.replace(value, "[REFERENCE]")
        value = longNumber.replace(value) { match ->
            if (match.value.filter(Char::isDigit).length >= 8) "[PHONE_OR_ID]" else match.value
        }
        value = uppercaseEntity.replace(value) { match ->
            val tokens = match.value.split(Regex("\\s+")).map { it.trim('.').uppercase(Locale.ROOT) }
            if (tokens.all { it in safeUppercaseTokens }) match.value else "[ENTITY]"
        }
        value = capitalizedEntity.replace(value, "[ENTITY]")
        return value.replace(Regex("[\\r\\t]+"), " ").replace(Regex(" {2,}"), " ").trim()
    }

    fun isSafeToTransmit(redactedMessage: String): Boolean =
        redactedMessage.length in 1..4_000 &&
            !Regex("(?<![0-9])[0-9]{8,}(?![0-9])").containsMatchIn(redactedMessage) &&
            !redactedMessage.contains("[SECRET_DATA]") &&
            !secretContent.containsMatchIn(redactedMessage) &&
            !transactionReference.containsMatchIn(redactedMessage) &&
            !genericReference.containsMatchIn(redactedMessage) &&
            !emailAddress.containsMatchIn(redactedMessage)
}
