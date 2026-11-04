package com.naxa.core.sms

import java.text.Normalizer
import java.util.Locale

enum class KioskoOrangeMoneyOperationLabel {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER,
}

enum class KioskoOrangeMoneyTransactionStatus {
    CONFIRMED,
    FAILED,
    CANCELLED,
    PENDING,
}

enum class KioskoOrangeMoneyParseIssue {
    UNSUPPORTED_MESSAGE_FORMAT,
    MISSING_TRANSACTION_ID,
    MISSING_AMOUNT,
    INVALID_AMOUNT,
    INVALID_COMMISSION,
    INVALID_CLIENT_FEE,
}

sealed interface KioskoOrangeMoneyParseResult {
    data class Ignored(val senderAddress: String) : KioskoOrangeMoneyParseResult

    data class NeedsReview(
        val issue: KioskoOrangeMoneyParseIssue,
    ) : KioskoOrangeMoneyParseResult

    data class Parsed(
        val transactionId: String,
        val operationLabel: KioskoOrangeMoneyOperationLabel,
        val status: KioskoOrangeMoneyTransactionStatus,
        val emitter: KioskoSmsParty,
        val beneficiary: KioskoSmsParty,
        val amountXaf: Long,
        /** Client fee is display-only and must never be passed to the accounting engine. */
        val clientFeeXaf: Long?,
        /** Null means no commission was explicitly supplied by this SMS. */
        val commissionXaf: Long?,
    ) : KioskoOrangeMoneyParseResult
}

/**
 * Conservative parser for the confirmed OrangeMoney sender and the transaction SMS shape
 * supplied for Kiosko. Unknown templates are sent to review; this parser never guesses.
 *
 * Raw SMS bodies are input-only and are not returned or stored in the parsed result.
 */
object KioskoOrangeMoneySmsParser {
    const val OFFICIAL_SENDER = "OrangeMoney"

    private val HEADER = Regex(
        """^\s*(D[eé]p[oô]t|Retrait|Transfert)\s+effectu[eé]\s+par\s+([+]?[0-9]{8,15})\s+(.+?)\s+to\s+([+]?[0-9]{8,15})\s+(.+?)\.\s*""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TRANSACTION_ID = Regex(
        """\bID\s+transaction\s*:\s*((?:CI|CO|PP|MP)[A-Z0-9.-]+)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(senderAddress: String, body: String): KioskoOrangeMoneyParseResult {
        if (senderAddress != OFFICIAL_SENDER) {
            return KioskoOrangeMoneyParseResult.Ignored(senderAddress)
        }

        val header = HEADER.find(body)
            ?: return KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.UNSUPPORTED_MESSAGE_FORMAT,
            )

        val transactionId = TRANSACTION_ID.find(body)?.groupValues?.get(1)
            ?.uppercase(Locale.ROOT)
            ?: return KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.MISSING_TRANSACTION_ID,
            )

        val amount = readMoneyField(body, "Montant de transaction")
            ?: return KioskoOrangeMoneyParseResult.NeedsReview(
                if (hasFieldLabel(body, "Montant de transaction")) {
                    KioskoOrangeMoneyParseIssue.INVALID_AMOUNT
                } else {
                    KioskoOrangeMoneyParseIssue.MISSING_AMOUNT
                },
            )
        if (amount <= 0L) {
            return KioskoOrangeMoneyParseResult.NeedsReview(
                KioskoOrangeMoneyParseIssue.INVALID_AMOUNT,
            )
        }
        val commission = readOptionalMoneyField(body, "Commission")
            ?: if (hasFieldLabel(body, "Commission")) {
                return KioskoOrangeMoneyParseResult.NeedsReview(
                    KioskoOrangeMoneyParseIssue.INVALID_COMMISSION,
                )
            } else {
                null
            }
        val clientFee = readOptionalMoneyField(body, "Frais")
            ?: if (hasFieldLabel(body, "Frais")) {
                return KioskoOrangeMoneyParseResult.NeedsReview(
                    KioskoOrangeMoneyParseIssue.INVALID_CLIENT_FEE,
                )
            } else {
                null
            }

        val normalizedBody = normalizeText(body)
        val status = when {
            containsAny(normalizedBody, "annule", "annulation", "cancelled", "canceled") ->
                KioskoOrangeMoneyTransactionStatus.CANCELLED
            containsAny(normalizedBody, "echec", "echoue", "failed") ->
                KioskoOrangeMoneyTransactionStatus.FAILED
            containsAny(normalizedBody, "en attente", "pending", "non recu") ->
                KioskoOrangeMoneyTransactionStatus.PENDING
            else -> KioskoOrangeMoneyTransactionStatus.CONFIRMED
        }

        val operationLabel = when (normalizeText(header.groupValues[1])) {
            "depot" -> KioskoOrangeMoneyOperationLabel.DEPOSIT
            "retrait" -> KioskoOrangeMoneyOperationLabel.WITHDRAWAL
            else -> KioskoOrangeMoneyOperationLabel.TRANSFER
        }

        return KioskoOrangeMoneyParseResult.Parsed(
            transactionId = transactionId,
            operationLabel = operationLabel,
            status = status,
            emitter = KioskoSmsParty(
                phoneNumber = header.groupValues[2],
                accountName = header.groupValues[3].trim(),
            ),
            beneficiary = KioskoSmsParty(
                phoneNumber = header.groupValues[4],
                accountName = header.groupValues[5].trim(),
            ),
            amountXaf = amount,
            clientFeeXaf = clientFee,
            commissionXaf = commission,
        )
    }

    private fun readOptionalMoneyField(body: String, label: String): Long? {
        if (!hasFieldLabel(body, label)) return null
        return readMoneyField(body, label)
    }

    private fun readMoneyField(body: String, label: String): Long? {
        val pattern = Regex(
            """${Regex.escape(label)}\s*:\s*([0-9][0-9\s]*)\s*FCFA\b""",
            RegexOption.IGNORE_CASE,
        )
        val raw = pattern.find(body)?.groupValues?.get(1) ?: return null
        return raw.filterNot(Char::isWhitespace).toLongOrNull()
            ?.takeIf { it >= 0L }
    }

    private fun hasFieldLabel(body: String, label: String): Boolean =
        Regex("""${Regex.escape(label)}\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(body)

    private fun normalizeText(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(ACCENT_MARKS, "")
            .lowercase(Locale.ROOT)

    private fun containsAny(value: String, vararg needles: String): Boolean =
        needles.any { needle -> value.contains(needle) }

    private val ACCENT_MARKS = Regex("\\p{Mn}+")
}
