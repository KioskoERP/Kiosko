package com.naxa.core.sms

import org.junit.Assert.assertEquals
import org.junit.Test

class KioskoOutletSmsIdentityMatcherTest {
    private val identity = KioskoOutletSmsIdentity(
        phoneNumber = "+237 698 354 639",
        accountName = "PATRICIA ATEBA SALOME",
    )

    @Test
    fun identifiesEmitterOnlyWhenPhoneAndAccountNameBothMatch() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("698354639", "Patricia Ateba Salome"),
            beneficiary = KioskoSmsParty("658174722", "NUMKOU"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER, result)
    }

    @Test
    fun identifiesBeneficiaryOnlyWhenPhoneAndAccountNameBothMatch() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("698000000", "CLIENT"),
            beneficiary = KioskoSmsParty("+237-698-354-639", "PATRICIA ATEBA SALOME"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY, result)
    }

    @Test
    fun phoneOnlyMatchIsAmbiguous() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("698354639", "A DIFFERENT ACCOUNT"),
            beneficiary = KioskoSmsParty("658174722", "CLIENT"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.AMBIGUOUS, result)
    }

    @Test
    fun accountNameOnlyMatchIsAmbiguous() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("699999999", "PATRICIA ATEBA SALOME"),
            beneficiary = KioskoSmsParty("658174722", "CLIENT"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.AMBIGUOUS, result)
    }

    @Test
    fun contradictoryPartialMatchOnOtherPartyRemainsAmbiguous() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("698354639", "PATRICIA ATEBA SALOME"),
            beneficiary = KioskoSmsParty("698354639", "UNEXPECTED ACCOUNT"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.AMBIGUOUS, result)
    }

    @Test
    fun unrelatedMessageIsNotIdentified() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity,
            emitter = KioskoSmsParty("690000001", "CLIENT A"),
            beneficiary = KioskoSmsParty("690000002", "CLIENT B"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.NOT_IDENTIFIED, result)
    }

    @Test
    fun explicitlyValidatedAliasesCanBeMatched() {
        val result = KioskoOutletSmsIdentityMatcher.classify(
            identity.copy(
                validatedPhoneAliases = setOf("698354638"),
                validatedNameAliases = setOf("PATRICIA ATEBA"),
            ),
            emitter = KioskoSmsParty("698354638", "Patricia Ateba"),
            beneficiary = KioskoSmsParty("658174722", "CLIENT"),
        )

        assertEquals(KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER, result)
    }
}
