package com.naxa.core.sms

import java.text.Normalizer
import java.util.Locale

data class KioskoSmsParty(
    val phoneNumber: String?,
    val accountName: String?,
)

data class KioskoOutletSmsIdentity(
    val phoneNumber: String,
    val accountName: String,
    /** Aliases must be explicitly validated and versioned by an authorized administrator. */
    val validatedPhoneAliases: Set<String> = emptySet(),
    val validatedNameAliases: Set<String> = emptySet(),
)

enum class KioskoOutletSmsRole {
    EMITTER,
    BENEFICIARY,
}

enum class KioskoOutletSmsIdentityOutcome {
    MATCHED_EMITTER,
    MATCHED_BENEFICIARY,
    AMBIGUOUS,
    NOT_IDENTIFIED,
}

/**
 * Matches the configured point of sale using both its commercial number and account name.
 * A phone-only or name-only match is deliberately ambiguous and must never authorize posting.
 */
object KioskoOutletSmsIdentityMatcher {
    fun classify(
        identity: KioskoOutletSmsIdentity,
        emitter: KioskoSmsParty,
        beneficiary: KioskoSmsParty,
    ): KioskoOutletSmsIdentityOutcome {
        require(identity.phoneNumber.isNotBlank()) { "Configured outlet phone number is required" }
        require(identity.accountName.isNotBlank()) { "Configured outlet account name is required" }

        val emitterMatch = matchParty(identity, emitter)
        val beneficiaryMatch = matchParty(identity, beneficiary)

        return when {
            emitterMatch == PartyMatch.FULL && beneficiaryMatch == PartyMatch.NONE ->
                KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER
            beneficiaryMatch == PartyMatch.FULL && emitterMatch == PartyMatch.NONE ->
                KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY
            emitterMatch == PartyMatch.NONE && beneficiaryMatch == PartyMatch.NONE ->
                KioskoOutletSmsIdentityOutcome.NOT_IDENTIFIED
            else -> KioskoOutletSmsIdentityOutcome.AMBIGUOUS
        }
    }

    private fun matchParty(
        identity: KioskoOutletSmsIdentity,
        party: KioskoSmsParty,
    ): PartyMatch {
        val configuredPhones = (identity.validatedPhoneAliases + identity.phoneNumber)
            .mapNotNull(::normalizePhone)
            .toSet()
        val configuredNames = (identity.validatedNameAliases + identity.accountName)
            .mapNotNull(::normalizeName)
            .toSet()

        val phone = normalizePhone(party.phoneNumber)
        val name = normalizeName(party.accountName)
        val phoneMatches = phone != null && phone in configuredPhones
        val nameMatches = name != null && name in configuredNames

        return when {
            phoneMatches && nameMatches -> PartyMatch.FULL
            phoneMatches || nameMatches -> PartyMatch.PARTIAL
            else -> PartyMatch.NONE
        }
    }

    private fun normalizePhone(value: String?): String? {
        val digits = value.orEmpty().filter(Char::isDigit)
        // Cameroon messages may render the same nine-digit line with or without +237.
        val nationalNumber = if (digits.length == 12 && digits.startsWith("237")) {
            digits.drop(3)
        } else {
            digits
        }
        return nationalNumber.takeIf(String::isNotEmpty)
    }

    private fun normalizeName(value: String?): String? {
        val normalized = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFD)
            .replace(ACCENT_MARKS, "")
            .trim()
            .replace(WHITESPACE, " ")
            .uppercase(Locale.ROOT)
        return normalized.takeIf(String::isNotEmpty)
    }

    private enum class PartyMatch { FULL, PARTIAL, NONE }

    private val ACCENT_MARKS = Regex("\\p{Mn}+")
    private val WHITESPACE = Regex("\\s+")
}
