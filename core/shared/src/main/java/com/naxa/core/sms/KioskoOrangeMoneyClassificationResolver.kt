package com.naxa.core.sms

import com.naxa.core.accounting.KioskoAccountingOperation
import com.naxa.core.accounting.KioskoAccountingStatus
import com.naxa.core.accounting.KioskoTransactionKind

enum class KioskoOrangeMoneyClassificationIssue {
    OUTLET_IDENTITY_AMBIGUOUS,
    OUTLET_NOT_PRESENT_IN_TRANSACTION,
    OPERATION_DIRECTION_CONTRADICTION,
}

sealed interface KioskoOrangeMoneyClassificationResult {
    data class Classified(
        val accountingOperation: KioskoAccountingOperation,
        /** Informational only; never forwarded to the accounting engine. */
        val clientFeeXaf: Long?,
    ) : KioskoOrangeMoneyClassificationResult

    data class NeedsReview(
        val issue: KioskoOrangeMoneyClassificationIssue,
    ) : KioskoOrangeMoneyClassificationResult
}

/**
 * Connects the parsed SMS label and the dual identity match to the point-of-sale perspective.
 * It is deliberately strict: a deposit label requires the outlet as emitter, a withdrawal
 * label requires the outlet as beneficiary, while generic transfers follow the matched side.
 */
object KioskoOrangeMoneyClassificationResolver {
    fun resolve(
        parsed: KioskoOrangeMoneyParseResult.Parsed,
        identityOutcome: KioskoOutletSmsIdentityOutcome,
        insideAccountingPeriod: Boolean,
    ): KioskoOrangeMoneyClassificationResult {
        val kind = when (identityOutcome) {
            KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER -> when (parsed.operationLabel) {
                KioskoOrangeMoneyOperationLabel.DEPOSIT -> KioskoTransactionKind.CUSTOMER_DEPOSIT
                KioskoOrangeMoneyOperationLabel.TRANSFER -> KioskoTransactionKind.TRANSFER_SENT
                KioskoOrangeMoneyOperationLabel.WITHDRAWAL -> return contradiction()
            }
            KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY -> when (parsed.operationLabel) {
                KioskoOrangeMoneyOperationLabel.WITHDRAWAL -> KioskoTransactionKind.CUSTOMER_WITHDRAWAL
                KioskoOrangeMoneyOperationLabel.TRANSFER -> KioskoTransactionKind.TRANSFER_RECEIVED
                KioskoOrangeMoneyOperationLabel.DEPOSIT -> return contradiction()
            }
            KioskoOutletSmsIdentityOutcome.AMBIGUOUS ->
                return KioskoOrangeMoneyClassificationResult.NeedsReview(
                    KioskoOrangeMoneyClassificationIssue.OUTLET_IDENTITY_AMBIGUOUS,
                )
            KioskoOutletSmsIdentityOutcome.NOT_IDENTIFIED ->
                return KioskoOrangeMoneyClassificationResult.NeedsReview(
                    KioskoOrangeMoneyClassificationIssue.OUTLET_NOT_PRESENT_IN_TRANSACTION,
                )
        }

        val accountingStatus = when (parsed.status) {
            KioskoOrangeMoneyTransactionStatus.CONFIRMED -> KioskoAccountingStatus.CONFIRMED
            KioskoOrangeMoneyTransactionStatus.FAILED -> KioskoAccountingStatus.FAILED
            KioskoOrangeMoneyTransactionStatus.CANCELLED -> KioskoAccountingStatus.CANCELLED
            KioskoOrangeMoneyTransactionStatus.PENDING -> KioskoAccountingStatus.PENDING
        }

        return KioskoOrangeMoneyClassificationResult.Classified(
            accountingOperation = KioskoAccountingOperation(
                sourceTransactionId = parsed.transactionId,
                kind = kind,
                amountXaf = parsed.amountXaf,
                status = accountingStatus,
                // Transfer commission is deliberately suppressed until the counterpart
                // can be authoritatively identified as a non-commercial customer.
                commissionXaf = when (kind) {
                    KioskoTransactionKind.TRANSFER_SENT,
                    KioskoTransactionKind.TRANSFER_RECEIVED -> null
                    else -> parsed.commissionXaf
                },
                insideAccountingPeriod = insideAccountingPeriod,
            ),
            clientFeeXaf = parsed.clientFeeXaf,
        )
    }

    private fun contradiction() = KioskoOrangeMoneyClassificationResult.NeedsReview(
        KioskoOrangeMoneyClassificationIssue.OPERATION_DIRECTION_CONTRADICTION,
    )
}
