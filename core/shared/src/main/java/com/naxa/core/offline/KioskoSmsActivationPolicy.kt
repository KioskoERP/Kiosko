package com.naxa.core.offline

enum class KioskoSmsActivationDecision {
    HISTORICAL,
    NEEDS_REVIEW,
    CONTINUE_CLASSIFICATION,
}

/**
 * Applies the accounting cut-off before requiring structured fields.
 * Imported SMS without a parsed transaction ID are still preserved as historical;
 * current unknown formats remain review-only and can never post to the ledger.
 */
object KioskoSmsActivationPolicy {
    fun decide(
        transactionAtEpochMs: Long,
        accountingStartedAtEpochMs: Long,
        hasRequiredTransactionFields: Boolean,
    ): KioskoSmsActivationDecision = when {
        transactionAtEpochMs <= 0L || accountingStartedAtEpochMs <= 0L ->
            KioskoSmsActivationDecision.NEEDS_REVIEW
        transactionAtEpochMs < accountingStartedAtEpochMs -> KioskoSmsActivationDecision.HISTORICAL
        !hasRequiredTransactionFields -> KioskoSmsActivationDecision.NEEDS_REVIEW
        else -> KioskoSmsActivationDecision.CONTINUE_CLASSIFICATION
    }
}
