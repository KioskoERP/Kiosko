package com.naxa.core.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoSmsServiceCatalogTest {
    @Test fun exactConfirmedSenderNamesAreCaseSensitive() {
        assertEquals("orangemoney", KioskoSmsServiceCatalog.resolve("OrangeMoney", "transaction")?.providerCode)
        assertEquals("mtn_mobile_money", KioskoSmsServiceCatalog.resolve("MobileMoney", "transaction")?.providerCode)
        assertFalse(KioskoSmsServiceCatalog.isServiceCandidate("mobilemoney", "transaction 1000 XAF"))
    }

    @Test fun utilityAndAirtimeServicesAreDiscoverableFromBody() {
        assertEquals(KioskoSmsService.ENEO, KioskoSmsServiceCatalog.resolve("ENEO", "Paiement facture 15000 FCFA")?.service)
        assertEquals(KioskoSmsService.CANAL_PLUS, KioskoSmsServiceCatalog.resolve("CANAL", "Votre réabonnement Canal Plus 12000 XAF")?.service)
        assertEquals(KioskoSmsService.CAMWATER, KioskoSmsServiceCatalog.resolve("CAMWATER", "Paiement facture eau 3000 FCFA")?.service)
        assertEquals(KioskoSmsService.AIRTIME_CREDIT, KioskoSmsServiceCatalog.resolve("Operateur", "Vente de crédit téléphonique 1000 FCFA")?.service)
    }

    @Test fun supportedOperationsMatrixIncludesTheRequiredFlows() {
        val walletOps = KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.MTN_MOBILE_MONEY].orEmpty()
        assertTrue(walletOps.contains(KioskoSmsOperationCode.MERCHANT_PAYMENT))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.FLOAT_SUPPLY))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.COMMISSION_TRANSFER))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.AIRTIME_SALE))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.ENEO].orEmpty().contains(KioskoSmsOperationCode.ELECTRICITY_BILL_PAYMENT))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.CAMWATER].orEmpty().contains(KioskoSmsOperationCode.WATER_BILL_PAYMENT))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.CANAL_PLUS].orEmpty().contains(KioskoSmsOperationCode.TV_SUBSCRIPTION))
    }
}
