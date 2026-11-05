package com.naxa.core.sms

import com.naxa.core.accounting.KioskoAccountingStatus
import com.naxa.core.accounting.KioskoTransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoOrangeMoneyClassificationResolverTest {
    private fun parsed(
        label: KioskoOrangeMoneyOperationLabel,
        status: KioskoOrangeMoneyTransactionStatus = KioskoOrangeMoneyTransactionStatus.CONFIRMED,
        commissionXaf: Long? = 0L,
    ) = KioskoOrangeMoneyParseResult.Parsed(
        transactionId = "CI240405.1603.B97002",
        operationLabel = label,
        status = status,
        emitter = KioskoSmsParty("698354639", "PATRICIA ATEBA SALOME"),
        beneficiary = KioskoSmsParty("658174722", "NUMKOU"),
        amountXaf = 1_100L,
        clientFeeXaf = 50L,
        commissionXaf = commissionXaf,
    )

    @Test
    fun depositRequiresTheOutletAsEmitter() {
        val result = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.DEPOSIT),
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
            insideAccountingPeriod = true,
        )

        assertTrue(result is KioskoOrangeMoneyClassificationResult.Classified)
        result as KioskoOrangeMoneyClassificationResult.Classified
        assertEquals(KioskoTransactionKind.CUSTOMER_DEPOSIT, result.accountingOperation.kind)
        assertEquals(KioskoAccountingStatus.CONFIRMED, result.accountingOperation.status)
        assertEquals(50L, result.clientFeeXaf)
        assertEquals(0L, result.accountingOperation.commissionXaf)
    }

    @Test
    fun withdrawalRequiresTheOutletAsBeneficiary() {
        val result = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.WITHDRAWAL),
            KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY,
            insideAccountingPeriod = true,
        )

        assertTrue(result is KioskoOrangeMoneyClassificationResult.Classified)
        result as KioskoOrangeMoneyClassificationResult.Classified
        assertEquals(KioskoTransactionKind.CUSTOMER_WITHDRAWAL, result.accountingOperation.kind)
    }

    @Test
    fun genericTransferUsesOutletRole() {
        val sent = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER),
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
            insideAccountingPeriod = true,
        )
        val received = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER),
            KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY,
            insideAccountingPeriod = true,
        )

        val sentOperation = (sent as KioskoOrangeMoneyClassificationResult.Classified).accountingOperation
        val receivedOperation = (received as KioskoOrangeMoneyClassificationResult.Classified).accountingOperation
        assertEquals(KioskoTransactionKind.TRANSFER_SENT, sentOperation.kind)
        assertEquals(KioskoTransactionKind.TRANSFER_RECEIVED, receivedOperation.kind)
        assertEquals(null, sentOperation.commissionXaf)
        assertEquals(null, receivedOperation.commissionXaf)
    }

    @Test
    fun transferCommissionFromSmsIsSuppressed() {
        val sent = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER, commissionXaf = 125L),
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
            insideAccountingPeriod = true,
        )
        val received = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER, commissionXaf = 125L),
            KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY,
            insideAccountingPeriod = true,
        )

        assertEquals(
            null,
            (sent as KioskoOrangeMoneyClassificationResult.Classified).accountingOperation.commissionXaf,
        )
        assertEquals(
            null,
            (received as KioskoOrangeMoneyClassificationResult.Classified).accountingOperation.commissionXaf,
        )
    }

    @Test
    fun contradictoryDepositOrWithdrawalDirectionNeedsReview() {
        val depositContradiction = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.DEPOSIT),
            KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY,
            insideAccountingPeriod = true,
        )
        val withdrawalContradiction = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.WITHDRAWAL),
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
            insideAccountingPeriod = true,
        )

        assertEquals(
            KioskoOrangeMoneyClassificationIssue.OPERATION_DIRECTION_CONTRADICTION,
            (depositContradiction as KioskoOrangeMoneyClassificationResult.NeedsReview).issue,
        )
        assertEquals(
            KioskoOrangeMoneyClassificationIssue.OPERATION_DIRECTION_CONTRADICTION,
            (withdrawalContradiction as KioskoOrangeMoneyClassificationResult.NeedsReview).issue,
        )
    }

    @Test
    fun ambiguousOrMissingIdentityCannotBeClassified() {
        val ambiguous = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER),
            KioskoOutletSmsIdentityOutcome.AMBIGUOUS,
            insideAccountingPeriod = true,
        )
        val absent = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.TRANSFER),
            KioskoOutletSmsIdentityOutcome.NOT_IDENTIFIED,
            insideAccountingPeriod = true,
        )

        assertEquals(
            KioskoOrangeMoneyClassificationIssue.OUTLET_IDENTITY_AMBIGUOUS,
            (ambiguous as KioskoOrangeMoneyClassificationResult.NeedsReview).issue,
        )
        assertEquals(
            KioskoOrangeMoneyClassificationIssue.OUTLET_NOT_PRESENT_IN_TRANSACTION,
            (absent as KioskoOrangeMoneyClassificationResult.NeedsReview).issue,
        )
    }

    @Test
    fun failedPendingAndCancelledStatusesArePreservedForNonPosting() {
        val cases = listOf(
            KioskoOrangeMoneyTransactionStatus.FAILED to KioskoAccountingStatus.FAILED,
            KioskoOrangeMoneyTransactionStatus.CANCELLED to KioskoAccountingStatus.CANCELLED,
            KioskoOrangeMoneyTransactionStatus.PENDING to KioskoAccountingStatus.PENDING,
        )

        cases.forEach { (sourceStatus, expectedStatus) ->
            val result = KioskoOrangeMoneyClassificationResolver.resolve(
                parsed(KioskoOrangeMoneyOperationLabel.DEPOSIT, sourceStatus),
                KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
                insideAccountingPeriod = true,
            )
            assertEquals(
                expectedStatus,
                (result as KioskoOrangeMoneyClassificationResult.Classified).accountingOperation.status,
            )
        }
    }

    @Test
    fun historicalTransactionsCarryOutOfPeriodFlagToAccountingEngine() {
        val result = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed(KioskoOrangeMoneyOperationLabel.DEPOSIT),
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER,
            insideAccountingPeriod = false,
        )

        assertTrue(result is KioskoOrangeMoneyClassificationResult.Classified)
        result as KioskoOrangeMoneyClassificationResult.Classified
        assertEquals(false, result.accountingOperation.insideAccountingPeriod)
    }
}
