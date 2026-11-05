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

    @Test fun utilityTvAndRemittanceServicesAreRecognizedByHints() {
        assertEquals(KioskoSmsService.ENEO, KioskoSmsServiceCatalog.resolve("ENEO", "Paiement facture 15000 FCFA")?.service)
        assertEquals(KioskoSmsService.CANAL_PLUS, KioskoSmsServiceCatalog.resolve("CANAL", "Votre réabonnement Canal Plus 12000 XAF")?.service)
        assertEquals(KioskoSmsService.CAMWATER, KioskoSmsServiceCatalog.resolve("CAMWATER", "Paiement facture eau 3000 FCFA")?.service)
        assertEquals(KioskoSmsService.CAMTEL, KioskoSmsServiceCatalog.resolve("Camtel", "Achat crédit 1000 FCFA")?.service)
        assertEquals(KioskoSmsService.STARTIMES, KioskoSmsServiceCatalog.resolve("Startimes", "Abonnement 6000 FCFA")?.service)
        assertEquals(KioskoSmsService.DSTV, KioskoSmsServiceCatalog.resolve("DSTV", "Réabonnement 15000 FCFA")?.service)
        assertEquals(KioskoSmsService.WAVE, KioskoSmsServiceCatalog.resolve("Wave", "Paiement 3000 FCFA")?.service)
        assertEquals(KioskoSmsService.EXPRESS_UNION, KioskoSmsServiceCatalog.resolve("Express Union", "Transfert 10000 FCFA")?.service)
        assertEquals(KioskoSmsService.WESTERN_UNION, KioskoSmsServiceCatalog.resolve("Western Union", "Réception 20000 FCFA")?.service)
        assertEquals(KioskoSmsService.MONEYGRAM, KioskoSmsServiceCatalog.resolve("MoneyGram", "Réception 20000 FCFA")?.service)
    }

    @Test fun airtimeInternetAndOtherServiceFamiliesAreRecognized() {
        assertEquals(KioskoSmsService.AIRTIME_CREDIT, KioskoSmsServiceCatalog.resolve("Operateur", "Vente de crédit téléphonique 1000 FCFA")?.service)
        assertEquals(KioskoSmsService.ORANGE_INTERNET, KioskoSmsServiceCatalog.resolve("Orange", "Achat forfait Internet 2000 FCFA")?.service)
        assertEquals(KioskoSmsService.MTN_INTERNET, KioskoSmsServiceCatalog.resolve("MTN", "Achat forfait Internet 2000 FCFA")?.service)
        assertEquals(KioskoSmsService.NEXTTEL_CREDIT, KioskoSmsServiceCatalog.resolve("Nexttel", "Achat crédit 1000 FCFA")?.service)
        assertEquals(KioskoSmsService.YOOMEE_CREDIT, KioskoSmsServiceCatalog.resolve("Yoomee", "Achat crédit 1000 FCFA")?.service)
        assertEquals(KioskoSmsService.SCHOOL_FEES, KioskoSmsServiceCatalog.resolve("Etablissement", "Paiement frais scolaire 50000 FCFA")?.service)
        assertEquals(KioskoSmsService.EXAM_FEES, KioskoSmsServiceCatalog.resolve("Concours", "Paiement frais concours 10000 FCFA")?.service)
        assertEquals(KioskoSmsService.TRANSPORT, KioskoSmsServiceCatalog.resolve("Transport", "Achat billet 8000 FCFA")?.service)
        assertEquals(KioskoSmsService.INSURANCE, KioskoSmsServiceCatalog.resolve("Assurance", "Paiement assurance 20000 FCFA")?.service)
        assertEquals(KioskoSmsService.TAXES_ADMIN, KioskoSmsServiceCatalog.resolve("DGI", "Paiement taxe 5000 FCFA")?.service)
    }

    @Test fun supportedOperationMatrixIncludesRequiredFlowsAndSeparateServiceAccounts() {
        val walletOps = KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.MTN_MOBILE_MONEY].orEmpty()
        assertTrue(walletOps.contains(KioskoSmsOperationCode.MERCHANT_PAYMENT))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.FLOAT_SUPPLY))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.COMMISSION_TRANSFER))
        assertTrue(walletOps.contains(KioskoSmsOperationCode.AIRTIME_SALE))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.ENEO].orEmpty().contains(KioskoSmsOperationCode.ELECTRICITY_BILL_PAYMENT))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.CAMWATER].orEmpty().contains(KioskoSmsOperationCode.WATER_BILL_PAYMENT))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.CANAL_PLUS].orEmpty().contains(KioskoSmsOperationCode.TV_SUBSCRIPTION))
        assertTrue(KioskoSmsServiceCatalog.supportedOperationsByService[KioskoSmsService.CAMTEL].orEmpty().contains(KioskoSmsOperationCode.CREDIT_SALE))
    }
}
