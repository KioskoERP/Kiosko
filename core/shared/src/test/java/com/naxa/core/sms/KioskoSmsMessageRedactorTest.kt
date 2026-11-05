package com.naxa.core.sms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoSmsMessageRedactorTest {
    @Test fun redactsPhonesUppercaseNamesAndFinancialTransactionIds() {
        val sms = "Depot effectue par 699123456 ALICE TEST CLIENT to 677123456 MARTIN DOE. ID transaction : CI240405.1603.B97002. Montant : 1100 FCFA."
        val redacted = KioskoSmsMessageRedactor.redact(sms)
        listOf("699123456", "677123456", "ALICE", "CLIENT", "MARTIN", "DOE", "CI240405").forEach {
            assertFalse("Sensitive value remained: $it", redacted.contains(it, ignoreCase = true))
        }
        assertTrue(redacted.contains("1100 FCFA"))
        assertTrue(KioskoSmsMessageRedactor.isSafeToTransmit(redacted))
    }

    @Test fun redactsEmailGenericReferencesAndConfiguredOutletIdentity() {
        val sms = "Payment to KIOSKO OUTLET +237 699123456 reference AB123456789 contact customer@example.cm"
        val redacted = KioskoSmsMessageRedactor.redact(sms, "KIOSKO OUTLET", "+237 699123456")
        assertFalse(redacted.contains("KIOSKO OUTLET"))
        assertFalse(redacted.contains("699123456"))
        assertFalse(redacted.contains("AB123456789"))
        assertFalse(redacted.contains("customer@example.cm"))
        assertTrue(KioskoSmsMessageRedactor.isSafeToTransmit(redacted))
    }

    @Test fun secretBearingMessagesAreNotSafeToTransmitEvenAfterRedaction() {
        val redactedPin = KioskoSmsMessageRedactor.redact("Votre code PIN 1234 est confidentiel")
        val redactedOtp = KioskoSmsMessageRedactor.redact("Votre OTP 8271")
        assertFalse(KioskoSmsMessageRedactor.isSafeToTransmit(redactedPin))
        assertFalse(KioskoSmsMessageRedactor.isSafeToTransmit(redactedOtp))
    }
}
