package com.naxa.core.sms

import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoSmsAiRoutingPolicyTest {
    @Test fun knownOrangeMoneyTemplateUsesLocalPathWithoutRequestingAi() {
        val body = "Depot effectue par 699123456 ALICE TEST to 677123456 KIOSKO. ID transaction : CI240405.1603.B97002. Montant de transaction : 1100 FCFA."
        val route = KioskoSmsAiRoutingPolicy.route(
            sender = KioskoSmsServiceCatalog.ORANGE_MONEY_SENDER,
            body = body,
        )
        assertTrue(route is KioskoSmsAiRoute.UseLocalRule)
    }

    @Test fun unknownTransactionTemplateIsOnlyMarkedForAiAfterLocalRouting() {
        val body = "Depot effectue par 699123456 ALICE TEST to 677123456 KIOSKO. ID transaction : ZZ240405.1603.B97002. Montant : 1100 FCFA."
        val first = KioskoSmsAiRoutingPolicy.route(
            sender = KioskoSmsServiceCatalog.ORANGE_MONEY_SENDER,
            body = body,
        )
        assertTrue(first is KioskoSmsAiRoute.CallAi)
        first as KioskoSmsAiRoute.CallAi
        assertTrue(KioskoSmsMessageRedactor.isSafeToTransmit(first.redactedMessage))

        val cached = KioskoSmsAiRoutingPolicy.route(
            sender = KioskoSmsServiceCatalog.ORANGE_MONEY_SENDER,
            body = body,
            cachedRuleFingerprints = setOf(first.fingerprint),
        )
        assertTrue(cached is KioskoSmsAiRoute.UseLocalRule)
    }

    @Test fun unrelatedSmsIsIgnored() {
        val route = KioskoSmsAiRoutingPolicy.route(sender = "UnknownSender", body = "Bonjour, comment allez-vous ?")
        assertTrue(route is KioskoSmsAiRoute.Ignore)
    }

    @Test fun secretBearingTransactionRequiresManualReviewAndCannotReachAiRoute() {
        val body = "Votre paiement Orange Money. transaction en attente. Code PIN 1234."
        val route = KioskoSmsAiRoutingPolicy.route(
            sender = KioskoSmsServiceCatalog.ORANGE_MONEY_SENDER,
            body = body,
        )
        assertTrue(route is KioskoSmsAiRoute.RequiresManualReview)
        route as KioskoSmsAiRoute.RequiresManualReview
        assertTrue(route.issueCode == "AI_BLOCKED_SENSITIVE_CONTENT")
    }

}
