package com.naxa.core.offline

import org.junit.Assert.assertEquals
import org.junit.Test

class KioskoMtnFinalizationPolicyTest {
    @Test fun confirmedMerchantPaymentIsReadyForItsDedicatedMtnFloatLedger() {
        assertEquals(
            KioskoMtnFinalizationDecision.READY_TO_POST,
            KioskoMtnFinalizationPolicy.decide(
                sourceStatus = "CONFIRMED",
                identityOutcome = "MERCHANT_BENEFICIARY",
            ),
        )
    }

    @Test fun confirmedPaymentWithoutExactOutletIdentityStaysInReview() {
        listOf("NOT_IDENTIFIED", "AMBIGUOUS", null).forEach { identity ->
            assertEquals(
                KioskoMtnFinalizationDecision.MERCHANT_IDENTITY_UNCONFIRMED,
                KioskoMtnFinalizationPolicy.decide(
                    sourceStatus = "CONFIRMED",
                    identityOutcome = identity,
                ),
            )
        }
    }

    @Test fun failedPendingAndCancelledPaymentsNeverEnterLedger() {
        listOf("FAILED", "PENDING", "CANCELLED", null).forEach { status ->
            assertEquals(
                KioskoMtnFinalizationDecision.NOT_CONFIRMED,
                KioskoMtnFinalizationPolicy.decide(
                    sourceStatus = status,
                    identityOutcome = "MERCHANT_BENEFICIARY",
                ),
            )
        }
    }
}
