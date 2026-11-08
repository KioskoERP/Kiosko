package com.naxa.core.accounting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoMultiServiceAccountingEngineTest {
    @Test fun networkFloatsRemainSeparateAndNetworkCodesAreNormalized() {
        assertEquals("OM_FLOAT", KioskoMultiServiceAccountingEngine.floatAccount("orange_money"))
        assertEquals("FLOAT_MTN_MOBILE_MONEY", KioskoMultiServiceAccountingEngine.floatAccount("mtn_mobile_money"))
        assertEquals(
            KioskoMultiServiceAccountingEngine.floatAccount("mtn_mobile_money"),
            KioskoMultiServiceAccountingEngine.floatAccount("MTN_MOBILE_MONEY"),
        )
        val opening = KioskoMultiServiceBalances(mapOf(
            "OM_FLOAT" to 50_000L,
            "FLOAT_MTN_MOBILE_MONEY" to 30_000L,
            "CASH_STOCK" to 100_000L,
        ))
        val result = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("mtn-deposit-1", KioskoMultiServiceOperationType.CUSTOMER_DEPOSIT,
                KioskoMultiServiceStatus.CONFIRMED, 5_000L, networkCode = "mtn_mobile_money"),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(25_000L, result.balances.balance("FLOAT_MTN_MOBILE_MONEY"))
        assertEquals(50_000L, result.balances.balance("OM_FLOAT"))
        assertEquals(105_000L, result.balances.balance("CASH_STOCK"))
    }

    @Test fun creditPurchaseAndSaleTrackStockCostAndMarginSeparately() {
        val opening = KioskoMultiServiceBalances(mapOf(
            "OM_FLOAT" to 20_000L, "CASH_STOCK" to 10_000L,
        ))
        val purchase = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("credit-buy", KioskoMultiServiceOperationType.CREDIT_STOCK_PURCHASE,
                KioskoMultiServiceStatus.CONFIRMED, 5_000L, networkCode = "orange_money"),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(15_000L, purchase.balances.balance("OM_FLOAT"))
        assertEquals(5_000L, purchase.balances.balance("CREDIT_STOCK_ORANGE_MONEY"))
        val sale = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("credit-sell", KioskoMultiServiceOperationType.CREDIT_STOCK_SALE,
                KioskoMultiServiceStatus.CONFIRMED, 5_500L, networkCode = "orange_money", costPriceXaf = 5_000L),
            purchase.balances, setOf("credit-buy"),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(0L, sale.balances.balance("CREDIT_STOCK_ORANGE_MONEY"))
        assertEquals(15_500L, sale.balances.balance("CASH_STOCK"))
        assertEquals(500L, sale.balances.balance("COMMISSION"))
    }

    @Test fun utilityAndTvServiceBalancesAreIndependent() {
        val opening = KioskoMultiServiceBalances(mapOf(
            "SERVICE_BALANCE_ENEO" to 20_000L,
            "SERVICE_BALANCE_CANAL_PLUS" to 12_000L,
            "CASH_STOCK" to 0L,
        ))
        val result = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("eneo-payment", KioskoMultiServiceOperationType.SERVICE_PAYMENT,
                KioskoMultiServiceStatus.CONFIRMED, 3_000L, serviceCode = "eneo", commissionXaf = 100L),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(17_000L, result.balances.balance("SERVICE_BALANCE_ENEO"))
        assertEquals(12_000L, result.balances.balance("SERVICE_BALANCE_CANAL_PLUS"))
        assertEquals(3_000L, result.balances.balance("CASH_STOCK"))
        assertEquals(100L, result.balances.balance("COMMISSION"))
    }

    @Test fun ambiguousFailedOrDuplicatedOperationsNeverPost() {
        val opening = KioskoMultiServiceBalances(mapOf("FLOAT_MTN_MOBILE_MONEY" to 10_000L))
        val operation = KioskoMultiServiceOperation("failed-1", KioskoMultiServiceOperationType.CUSTOMER_DEPOSIT,
            KioskoMultiServiceStatus.FAILED, 1_000L, networkCode = "mtn_mobile_money")
        val failed = KioskoMultiServiceAccountingEngine.post(operation, opening, emptySet())
        assertTrue(failed is KioskoMultiServicePostingResult.Rejected)
        val duplicate = KioskoMultiServiceAccountingEngine.post(operation.copy(status = KioskoMultiServiceStatus.CONFIRMED), opening, setOf("failed-1"))
        assertEquals(KioskoMultiServiceRejection.ALREADY_POSTED,
            (duplicate as KioskoMultiServicePostingResult.Rejected).reason)
    }

    @Test fun crossNetworkTransferMovesFloatWithoutCommission() {
        val opening = KioskoMultiServiceBalances(mapOf(
            "OM_FLOAT" to 8_000L, "FLOAT_MTN_MOBILE_MONEY" to 2_000L,
        ))
        val result = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("om-to-mtn", KioskoMultiServiceOperationType.CROSS_NETWORK_TRANSFER,
                KioskoMultiServiceStatus.CONFIRMED, 1_500L,
                fromNetworkCode = "orange_money", toNetworkCode = "mtn_mobile_money"),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(6_500L, result.balances.balance("OM_FLOAT"))
        assertEquals(3_500L, result.balances.balance("FLOAT_MTN_MOBILE_MONEY"))
        assertEquals(0L, result.balances.balance("COMMISSION"))
    }

    @Test fun mtnMerchantPaymentCreditsMtnFloatWithoutChangingCashOrCommission() {
        val opening = KioskoMultiServiceBalances(mapOf("FLOAT_MTN_MOBILE_MONEY" to 43L, "CASH_STOCK" to 8_000L, "COMMISSION" to 700L))
        val result = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("mtn-merchant-payment", KioskoMultiServiceOperationType.MERCHANT_PAYMENT_RECEIVED, KioskoMultiServiceStatus.CONFIRMED, 2_550L, networkCode = "mtn_mobile_money"),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(2_593L, result.balances.balance("FLOAT_MTN_MOBILE_MONEY"))
        assertEquals(8_000L, result.balances.balance("CASH_STOCK"))
        assertEquals(700L, result.balances.balance("COMMISSION"))
    }

    @Test fun floatAndServiceReplenishmentsRejectUnexpectedCommission() {
        val opening = KioskoMultiServiceBalances(mapOf("FLOAT_MTN_MOBILE_MONEY" to 10_000L, "CASH_STOCK" to 10_000L, "SERVICE_BALANCE_ENEO" to 10_000L))
        val operations = listOf(
            KioskoMultiServiceOperation("float-supply-fee", KioskoMultiServiceOperationType.FLOAT_SUPPLY, KioskoMultiServiceStatus.CONFIRMED, 100L, networkCode = "mtn_mobile_money", commissionXaf = 1L),
            KioskoMultiServiceOperation("float-destock-fee", KioskoMultiServiceOperationType.FLOAT_DESTOCK, KioskoMultiServiceStatus.CONFIRMED, 100L, networkCode = "mtn_mobile_money", commissionXaf = 1L),
            KioskoMultiServiceOperation("service-supply-fee", KioskoMultiServiceOperationType.SERVICE_FLOAT_SUPPLY, KioskoMultiServiceStatus.CONFIRMED, 100L, serviceCode = "eneo", commissionXaf = 1L),
            KioskoMultiServiceOperation("service-destock-fee", KioskoMultiServiceOperationType.SERVICE_FLOAT_DESTOCK, KioskoMultiServiceStatus.CONFIRMED, 100L, serviceCode = "eneo", commissionXaf = 1L),
        )
        operations.forEach { operation ->
            val rejected = KioskoMultiServiceAccountingEngine.post(operation, opening, emptySet()) as KioskoMultiServicePostingResult.Rejected
            assertEquals(KioskoMultiServiceRejection.INVALID_COMMISSION, rejected.reason)
            assertEquals(opening, rejected.unchangedBalances)
        }
    }

    @Test fun commissionsCannotExceedOperationAmount() {
        val opening = KioskoMultiServiceBalances(mapOf("SERVICE_BALANCE_ENEO" to 500L))
        val rejected = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("eneo-commission", KioskoMultiServiceOperationType.SERVICE_PAYMENT, KioskoMultiServiceStatus.CONFIRMED, 100L, serviceCode = "eneo", commissionXaf = 101L),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Rejected
        assertEquals(KioskoMultiServiceRejection.INVALID_COMMISSION, rejected.reason)
        assertEquals(opening, rejected.unchangedBalances)
    }

    @Test fun crossNetworkTransferRejectsCommissionWithoutChangingBalances() {
        val opening = KioskoMultiServiceBalances(mapOf("OM_FLOAT" to 2_000L, "FLOAT_MTN_MOBILE_MONEY" to 1_000L))
        val rejected = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation("om-to-mtn-with-fee", KioskoMultiServiceOperationType.CROSS_NETWORK_TRANSFER, KioskoMultiServiceStatus.CONFIRMED, 100L, fromNetworkCode = "orange_money", toNetworkCode = "mtn_mobile_money", commissionXaf = 1L),
            opening, emptySet(),
        ) as KioskoMultiServicePostingResult.Rejected
        assertEquals(KioskoMultiServiceRejection.INVALID_COMMISSION, rejected.reason)
        assertEquals(opening, rejected.unchangedBalances)
    }
    @Test fun merchantReceiptDoesNotUsePayerWalletBalanceOrTouchCashAndCommission() {
        val opening = KioskoMultiServiceBalances(mapOf(
            "FLOAT_MTN_MOBILE_MONEY" to 12_000L,
            "CASH_STOCK" to 25_000L,
            "COMMISSION" to 800L,
        ))
        val result = KioskoMultiServiceAccountingEngine.post(
            KioskoMultiServiceOperation(
                sourceTransactionId = "mtn-axx-merchant-verified",
                type = KioskoMultiServiceOperationType.MERCHANT_PAYMENT_RECEIVED,
                status = KioskoMultiServiceStatus.CONFIRMED,
                amountXaf = 2_550L,
                networkCode = "mtn_mobile_money",
                commissionXaf = null,
            ),
            opening,
            emptySet(),
        ) as KioskoMultiServicePostingResult.Posted
        assertEquals(14_550L, result.balances.balance("FLOAT_MTN_MOBILE_MONEY"))
        assertEquals(25_000L, result.balances.balance("CASH_STOCK"))
        assertEquals(800L, result.balances.balance("COMMISSION"))
        assertEquals(listOf("FLOAT_MTN_MOBILE_MONEY"), result.entries.map { it.accountCode })
    }


}
