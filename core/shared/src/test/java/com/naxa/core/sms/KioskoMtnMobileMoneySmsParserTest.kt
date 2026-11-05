package com.naxa.core.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoMtnMobileMoneySmsParserTest {
    private val sample = "Votre paiement de 2550 XAF a Station AXX Nkolbisson (SOPROPEC S.A)? (237671870136) a ete finalise a 2026-10-06 21:29:59. Message : . Votre nouveau solde : 43 XAF. Les frais s'elevaient a 0 XAF. Le montant faisait l'objet d'une reduction de 0 XAF et de coupons d'une valeur de . Identifiant de transaction financiere : 19112393907. ID de transaction externe : -. C'est la Rentrée...MoMo Te Gère !"

    @Test fun parsesConfirmedMerchantPaymentAndSeparatesPayerWalletBalance() {
        val result = KioskoMtnMobileMoneySmsParser.parse("MobileMoney", sample)
        assertTrue(result is KioskoMtnMobileMoneySmsParser.Result.Success)
        val parsed = (result as KioskoMtnMobileMoneySmsParser.Result.Success).value
        assertEquals("19112393907", parsed.transactionId)
        assertEquals(2550L, parsed.amountXaf)
        assertEquals("Station AXX Nkolbisson", parsed.merchantName)
        assertEquals("SOPROPEC S.A", parsed.merchantLegalName)
        assertEquals("237671870136", parsed.merchantPhone)
        assertEquals("43", parsed.senderWalletBalanceAfterXaf)
        assertEquals(0L, parsed.feesXaf)
        assertEquals(KioskoMtnMobileMoneySmsParser.Status.CONFIRMED, parsed.status)
        assertEquals(
            KioskoMtnMobileMoneySmsParser.OutletPerspective.MERCHANT_BENEFICIARY,
            parsed.matchOutlet("Station AXX Nkolbisson", "237671870136"),
        )
    }

    @Test fun exactSenderIsRequired() {
        assertEquals(
            KioskoMtnMobileMoneySmsParser.Issue.WRONG_SENDER,
            (KioskoMtnMobileMoneySmsParser.parse("mobilemoney", sample) as KioskoMtnMobileMoneySmsParser.Result.NeedsReview).issue,
        )
    }
}
