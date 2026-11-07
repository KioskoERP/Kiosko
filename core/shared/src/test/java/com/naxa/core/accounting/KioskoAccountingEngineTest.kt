package com.naxa.core.accounting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoAccountingEngineTest {
    private fun post(
        operation: KioskoAccountingOperation,
        balances: KioskoBalances,
        alreadyPostedSourceIds: Set<String> = emptySet(),
    ) = KioskoAccountingEngine.post(operation, balances, alreadyPostedSourceIds)
    @Test
    fun customerDepositReducesOmIncreasesCashAndPostsOnlyExplicitCommission() {
        val result = post(
            operation = KioskoAccountingOperation(
                sourceTransactionId = "sms-1",
                kind = KioskoTransactionKind.CUSTOMER_DEPOSIT,
                amountXaf = 30_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                commissionXaf = 750L,
            ),
            balances = KioskoBalances(100_000L, 20_000L, 5_000L),
        )

        assertTrue(result is KioskoPostingResult.Posted)
        result as KioskoPostingResult.Posted
        assertEquals(KioskoBalances(70_000L, 50_000L, 5_750L), result.balances)
        assertEquals(
            listOf(
                KioskoLedgerAccount.OM_FLOAT to -30_000L,
                KioskoLedgerAccount.CASH_STOCK to 30_000L,
                KioskoLedgerAccount.COMMISSION to 750L,
            ),
            result.entries.map { it.account to it.deltaXaf },
        )
    }

    @Test
    fun customerWithdrawalIncreasesOmReducesCashAndDoesNotInventCommission() {
        val result = post(
            operation = KioskoAccountingOperation(
                sourceTransactionId = "sms-2",
                kind = KioskoTransactionKind.CUSTOMER_WITHDRAWAL,
                amountXaf = 30_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                commissionXaf = null,
            ),
            balances = KioskoBalances(10_000L, 50_000L, 2_000L),
        )

        assertTrue(result is KioskoPostingResult.Posted)
        result as KioskoPostingResult.Posted
        assertEquals(KioskoBalances(40_000L, 20_000L, 2_000L), result.balances)
        assertFalse(result.entries.any { it.account == KioskoLedgerAccount.COMMISSION })
    }

    @Test
    fun commissionSweepTransfersExistingCommissionToOmWithoutEarningNewCommission() {
        val result = post(
            operation = KioskoAccountingOperation(
                sourceTransactionId = "sweep-1",
                kind = KioskoTransactionKind.COMMISSION_SWEEP,
                amountXaf = 1_200L,
                status = KioskoAccountingStatus.CONFIRMED,
            ),
            balances = KioskoBalances(1_000L, 500L, 2_000L),
        )

        assertTrue(result is KioskoPostingResult.Posted)
        result as KioskoPostingResult.Posted
        assertEquals(KioskoBalances(2_200L, 500L, 800L), result.balances)
        assertEquals(
            setOf(
                KioskoLedgerAccount.OM_FLOAT,
                KioskoLedgerAccount.COMMISSION,
            ),
            result.entries.map { it.account }.toSet(),
        )
    }

    @Test
    fun transfersAffectOnlyOmAndNeverCommission() {
        val received = post(
            KioskoAccountingOperation(
                sourceTransactionId = "transfer-in",
                kind = KioskoTransactionKind.TRANSFER_RECEIVED,
                amountXaf = 5_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                commissionXaf = null,
            ),
            KioskoBalances(10_000L, 8_000L, 300L),
        )
        assertTrue(received is KioskoPostingResult.Posted)
        received as KioskoPostingResult.Posted
        assertEquals(KioskoBalances(15_000L, 8_000L, 300L), received.balances)
        assertFalse(received.entries.any { it.account == KioskoLedgerAccount.COMMISSION })

        val sent = post(
            KioskoAccountingOperation(
                sourceTransactionId = "transfer-out",
                kind = KioskoTransactionKind.TRANSFER_SENT,
                amountXaf = 4_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                commissionXaf = null,
            ),
            KioskoBalances(10_000L, 8_000L, 300L),
        )
        assertTrue(sent is KioskoPostingResult.Posted)
        sent as KioskoPostingResult.Posted
        assertEquals(KioskoBalances(6_000L, 8_000L, 300L), sent.balances)
        assertFalse(sent.entries.any { it.account == KioskoLedgerAccount.COMMISSION })
    }

    @Test
    fun explicitCommissionOnTransferIsRejectedWithoutChangingBalances() {
        val balances = KioskoBalances(10_000L, 8_000L, 300L)
        listOf(KioskoTransactionKind.TRANSFER_RECEIVED, KioskoTransactionKind.TRANSFER_SENT).forEachIndexed { i, kind ->
            val result = post(
                KioskoAccountingOperation(
                    sourceTransactionId = "transfer-with-commission-$i",
                    kind = kind,
                    amountXaf = 1_000L,
                    status = KioskoAccountingStatus.CONFIRMED,
                    commissionXaf = 100L,
                ),
                balances,
            )
            assertTrue(result is KioskoPostingResult.Rejected)
            result as KioskoPostingResult.Rejected
            assertEquals(KioskoPostingRejection.INVALID_COMMISSION, result.reason)
            assertEquals(balances, result.unchangedBalances)
        }
    }

    @Test
    fun historicalOrNonConfirmedOperationsNeverCreateEntries() {
        val excludedStatuses = listOf(
            KioskoAccountingStatus.HISTORICAL,
            KioskoAccountingStatus.PENDING,
            KioskoAccountingStatus.FAILED,
            KioskoAccountingStatus.CANCELLED,
            KioskoAccountingStatus.AMBIGUOUS,
            KioskoAccountingStatus.DUPLICATE,
        )
        val balances = KioskoBalances(100_000L, 100_000L, 10_000L)

        excludedStatuses.forEachIndexed { index, status ->
            val result = post(
                KioskoAccountingOperation(
                    sourceTransactionId = "excluded-$index",
                    kind = KioskoTransactionKind.CUSTOMER_DEPOSIT,
                    amountXaf = 1_000L,
                    status = status,
                ),
                balances,
            )
            assertTrue(result is KioskoPostingResult.Rejected)
            result as KioskoPostingResult.Rejected
            assertEquals(balances, result.unchangedBalances)
            assertTrue(result.reason == KioskoPostingRejection.HISTORICAL_ONLY ||
                result.reason == KioskoPostingRejection.NOT_CONFIRMED)
        }

        val outsidePeriod = post(
            KioskoAccountingOperation(
                sourceTransactionId = "before-cutoff",
                kind = KioskoTransactionKind.CUSTOMER_DEPOSIT,
                amountXaf = 1_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                insideAccountingPeriod = false,
            ),
            balances,
        )
        assertTrue(outsidePeriod is KioskoPostingResult.Rejected)
        outsidePeriod as KioskoPostingResult.Rejected
        assertEquals(KioskoPostingRejection.HISTORICAL_ONLY, outsidePeriod.reason)
        assertEquals(balances, outsidePeriod.unchangedBalances)
    }

    @Test
    fun duplicateSourceIdIsRejectedAsIdempotentRetry() {
        val balances = KioskoBalances(10_000L, 10_000L, 500L)
        val result = post(
            KioskoAccountingOperation(
                sourceTransactionId = "already-posted",
                kind = KioskoTransactionKind.TRANSFER_RECEIVED,
                amountXaf = 1_000L,
                status = KioskoAccountingStatus.CONFIRMED,
            ),
            balances,
            alreadyPostedSourceIds = setOf("already-posted"),
        )

        assertTrue(result is KioskoPostingResult.Rejected)
        result as KioskoPostingResult.Rejected
        assertEquals(KioskoPostingRejection.ALREADY_POSTED, result.reason)
        assertEquals(balances, result.unchangedBalances)
    }

    @Test
    fun insufficientOmCashOrCommissionNeverProducesNegativeBalances() {
        val deposit = post(
            KioskoAccountingOperation(
                sourceTransactionId = "not-enough-om",
                kind = KioskoTransactionKind.CUSTOMER_DEPOSIT,
                amountXaf = 11_000L,
                status = KioskoAccountingStatus.CONFIRMED,
            ),
            KioskoBalances(10_000L, 1_000L, 0L),
        )
        val withdrawal = post(
            KioskoAccountingOperation(
                sourceTransactionId = "not-enough-cash",
                kind = KioskoTransactionKind.CUSTOMER_WITHDRAWAL,
                amountXaf = 11_000L,
                status = KioskoAccountingStatus.CONFIRMED,
            ),
            KioskoBalances(0L, 10_000L, 0L),
        )
        val sweep = post(
            KioskoAccountingOperation(
                sourceTransactionId = "not-enough-commission",
                kind = KioskoTransactionKind.COMMISSION_SWEEP,
                amountXaf = 11_000L,
                status = KioskoAccountingStatus.CONFIRMED,
            ),
            KioskoBalances(0L, 0L, 10_000L),
        )

        listOf(deposit, withdrawal, sweep).forEach { result ->
            assertTrue(result is KioskoPostingResult.Rejected)
            result as KioskoPostingResult.Rejected
            assertEquals(KioskoPostingRejection.INSUFFICIENT_BALANCE, result.reason)
        }
    }

    @Test
    fun invalidAmountsCommissionsAndSourceIdsAreRejected() {
        val balances = KioskoBalances(10_000L, 10_000L, 1_000L)
        val invalid = listOf(
            KioskoAccountingOperation("", KioskoTransactionKind.TRANSFER_RECEIVED, 1L, KioskoAccountingStatus.CONFIRMED),
            KioskoAccountingOperation("zero", KioskoTransactionKind.TRANSFER_RECEIVED, 0L, KioskoAccountingStatus.CONFIRMED),
            KioskoAccountingOperation("negative", KioskoTransactionKind.TRANSFER_RECEIVED, -1L, KioskoAccountingStatus.CONFIRMED),
            KioskoAccountingOperation("negative-commission", KioskoTransactionKind.TRANSFER_RECEIVED, 1L, KioskoAccountingStatus.CONFIRMED, -1L),
            KioskoAccountingOperation("sweep-extra-commission", KioskoTransactionKind.COMMISSION_SWEEP, 1L, KioskoAccountingStatus.CONFIRMED, 1L),
        )
        val expected = listOf(
            KioskoPostingRejection.INVALID_SOURCE_ID,
            KioskoPostingRejection.INVALID_AMOUNT,
            KioskoPostingRejection.INVALID_AMOUNT,
            KioskoPostingRejection.INVALID_COMMISSION,
            KioskoPostingRejection.INVALID_COMMISSION,
        )

        invalid.zip(expected).forEach { (operation, reason) ->
            val result = post(operation, balances)
            assertTrue(result is KioskoPostingResult.Rejected)
            result as KioskoPostingResult.Rejected
            assertEquals(reason, result.reason)
            assertEquals(balances, result.unchangedBalances)
        }
    }

    @Test
    fun commissionCannotExceedTransactionAmount() {
        val balances = KioskoBalances(20_000L, 20_000L, 500L)
        val result = post(
            KioskoAccountingOperation(
                sourceTransactionId = "invalid-high-commission",
                kind = KioskoTransactionKind.CUSTOMER_DEPOSIT,
                amountXaf = 1_000L,
                status = KioskoAccountingStatus.CONFIRMED,
                commissionXaf = 1_001L,
            ),
            balances,
        )
        assertTrue(result is KioskoPostingResult.Rejected)
        result as KioskoPostingResult.Rejected
        assertEquals(KioskoPostingRejection.INVALID_COMMISSION, result.reason)
        assertEquals(balances, result.unchangedBalances)
    }

}
