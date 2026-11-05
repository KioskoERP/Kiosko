package com.naxa.core.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoOrangeMoneySmsParserTest {
    private val sample = """
        Depot effectue par 698354639 PATRICIA ATEBA SALOME EPSE GBETNKOM to 658174722 NUMKOU.
        Informations detaillees: Montant de transaction : 1100 FCFA, ID transaction : CI240405.1603.B97002,
        Frais : 0 FCFA, Commission : 0 FCFA, Montant Net du Credit : 1100 FCFA,
        Nouveau Solde : 1105.75 FCFA.
    """.trimIndent()

    @Test
    fun parsesTheOrangeMoneyDepositFormatProvidedForKiosko() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample,
        )

        assertTrue(result is KioskoOrangeMoneyParseResult.Parsed)
        result as KioskoOrangeMoneyParseResult.Parsed
        assertEquals("CI240405.1603.B97002", result.transactionId)
        assertEquals(KioskoOrangeMoneyOperationLabel.DEPOSIT, result.operationLabel)
        assertEquals(KioskoOrangeMoneyTransactionStatus.CONFIRMED, result.status)
        assertEquals("698354639", result.emitter.phoneNumber)
        assertEquals("PATRICIA ATEBA SALOME EPSE GBETNKOM", result.emitter.accountName)
        assertEquals("658174722", result.beneficiary.phoneNumber)
        assertEquals("NUMKOU", result.beneficiary.accountName)
        assertEquals(1_100L, result.amountXaf)
        assertEquals(0L, result.clientFeeXaf)
        assertEquals(0L, result.commissionXaf)
        assertEquals("1105.75", result.balanceAfterXaf)
    }

    @Test
    fun officialSenderMustMatchExactConfiguredString() {
        val result = KioskoOrangeMoneySmsParser.parse("orangemoney", sample)
        assertTrue(result is KioskoOrangeMoneyParseResult.Ignored)
    }

    @Test
    fun unsupportedOfficialSenderTemplateIsHeldForReview() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            "Votre solde Orange Money est disponible.",
        )

        assertEquals(
            KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.UNSUPPORTED_MESSAGE_FORMAT,
            ),
            result,
        )
    }

    @Test
    fun missingTransactionIdIsHeldForReview() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample.replace(Regex("ID transaction\\s*:\\s*CI[^,]+,?"), ""),
        )

        assertEquals(
            KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.MISSING_TRANSACTION_ID,
            ),
            result,
        )
    }

    @Test
    fun malformedAmountsAreHeldForReview() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample.replace("1100 FCFA", "1.100 FCFA"),
        )

        assertEquals(
            KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.INVALID_AMOUNT,
            ),
            result,
        )
    }

    @Test
    fun zeroAmountIsHeldForReview() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample.replace("1100 FCFA", "0 FCFA"),
        )

        assertEquals(
            KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.INVALID_AMOUNT,
            ),
            result,
        )
    }

    @Test
    fun cancelledFailedAndPendingMessagesAreNeverMarkedConfirmed() {
        val cancelled = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample + " Statut: Annule.",
        )
        val failed = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample + " Echec de la transaction.",
        )
        val pending = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample + " Transaction en attente.",
        )

        assertEquals(
            KioskoOrangeMoneyTransactionStatus.CANCELLED,
            (cancelled as KioskoOrangeMoneyParseResult.Parsed).status,
        )
        assertEquals(
            KioskoOrangeMoneyTransactionStatus.FAILED,
            (failed as KioskoOrangeMoneyParseResult.Parsed).status,
        )
        assertEquals(
            KioskoOrangeMoneyTransactionStatus.PENDING,
            (pending as KioskoOrangeMoneyParseResult.Parsed).status,
        )
    }

    @Test
    fun commissionAndClientFeeMayBeAbsentAndRemainNull() {
        val body = sample
            .replace(Regex("Frais : 0 FCFA,?"), "")
            .replace(Regex("Commission : 0 FCFA,?"), "")
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            body,
        )

        assertTrue(result is KioskoOrangeMoneyParseResult.Parsed)
        result as KioskoOrangeMoneyParseResult.Parsed
        assertNull(result.clientFeeXaf)
        assertNull(result.commissionXaf)
    }

    @Test
    fun otpAndPinMessagesAreIgnoredBeforeAnyTransactionParsing() {
        val otp = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            "Votre code OTP est 123456. Ne le communiquez à personne.",
        )
        val pin = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            "Votre PIN Orange Money est confidentiel.",
        )

        assertEquals(
            KioskoOrangeMoneyIgnoreReason.OTP_OR_PIN_CONTENT,
            (otp as KioskoOrangeMoneyParseResult.Ignored).reason,
        )
        assertEquals(
            KioskoOrangeMoneyIgnoreReason.OTP_OR_PIN_CONTENT,
            (pin as KioskoOrangeMoneyParseResult.Ignored).reason,
        )
    }

    @Test
    fun balanceAfterOperationIsPreservedAsAnExactDecimalString() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample,
        ) as KioskoOrangeMoneyParseResult.Parsed

        assertEquals("1105.75", result.balanceAfterXaf)
    }

    @Test
    fun malformedBalanceAfterOperationIsHeldForReview() {
        val result = KioskoOrangeMoneySmsParser.parse(
            KioskoOrangeMoneySmsParser.OFFICIAL_SENDER,
            sample.replace("1105.75 FCFA", "solde inconnu FCFA"),
        )

        assertEquals(
            KioskoOrangeMoneyParseResult.NeedsReview(KioskoOrangeMoneyParseIssue.INVALID_BALANCE_AFTER),
            result,
        )
    }

}
