package com.naxa.core.offline

import org.junit.Assert.assertEquals
import org.junit.Test

class KioskoSmsActivationPolicyTest {
    @Test fun importedNoIdMessageBeforeOpeningRemainsHistorical() {
        assertEquals(
            KioskoSmsActivationDecision.HISTORICAL,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 100L,
                accountingStartedAtEpochMs = 200L,
                hasRequiredTransactionFields = false,
            ),
        )
    }

    @Test fun currentNoIdMessageStaysInReviewAndNeverPosts() {
        assertEquals(
            KioskoSmsActivationDecision.NEEDS_REVIEW,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 200L,
                accountingStartedAtEpochMs = 200L,
                hasRequiredTransactionFields = false,
            ),
        )
    }

    @Test fun completeTransactionAtCutoffCanContinueClassification() {
        assertEquals(
            KioskoSmsActivationDecision.CONTINUE_CLASSIFICATION,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 200L,
                accountingStartedAtEpochMs = 200L,
                hasRequiredTransactionFields = true,
            ),
        )
    }

    @Test fun completeTransactionBeforeCutoffIsNeverReplayed() {
        assertEquals(
            KioskoSmsActivationDecision.HISTORICAL,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 199L,
                accountingStartedAtEpochMs = 200L,
                hasRequiredTransactionFields = true,
            ),
        )
    }

    @Test fun invalidEventOrOpeningTimestampStaysInReview() {
        assertEquals(
            KioskoSmsActivationDecision.NEEDS_REVIEW,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 0L,
                accountingStartedAtEpochMs = 200L,
                hasRequiredTransactionFields = true,
            ),
        )
        assertEquals(
            KioskoSmsActivationDecision.NEEDS_REVIEW,
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = 200L,
                accountingStartedAtEpochMs = 0L,
                hasRequiredTransactionFields = true,
            ),
        )
    }

}
