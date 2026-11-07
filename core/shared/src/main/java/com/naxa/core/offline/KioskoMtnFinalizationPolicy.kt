package com.naxa.core.offline

enum class KioskoMtnFinalizationDecision {
    NOT_CONFIRMED,
    MERCHANT_LEDGER_NOT_READY,
    MERCHANT_IDENTITY_UNCONFIRMED,
}

/**
 * The AXX message is a customer-originated merchant payment.
 * It is not an OrangeMoney deposit/withdrawal and must never be sent
 * through the OrangeMoney parser or ledger.
 */
object KioskoMtnFinalizationPolicy {
    fun decide(
        sourceStatus: String?,
        identityOutcome: String?,
    ): KioskoMtnFinalizationDecision = when {
        sourceStatus != "CONFIRMED" -> KioskoMtnFinalizationDecision.NOT_CONFIRMED
        identityOutcome == "MERCHANT_BENEFICIARY" -> KioskoMtnFinalizationDecision.MERCHANT_LEDGER_NOT_READY
        else -> KioskoMtnFinalizationDecision.MERCHANT_IDENTITY_UNCONFIRMED
    }
}
