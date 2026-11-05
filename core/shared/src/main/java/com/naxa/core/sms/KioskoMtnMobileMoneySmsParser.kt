package com.naxa.core.sms

import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object KioskoMtnMobileMoneySmsParser {
    const val OFFICIAL_SENDER = "MobileMoney"

    enum class Status { CONFIRMED, FAILED, CANCELLED, PENDING }
    enum class OutletPerspective { MERCHANT_BENEFICIARY, NOT_IDENTIFIED, AMBIGUOUS }

    data class Parsed(
        val transactionId: String,
        val amountXaf: Long,
        val merchantName: String,
        val merchantLegalName: String?,
        val merchantPhone: String,
        val status: Status,
        val transactionAt: LocalDateTime,
        /** This is the payer's wallet balance from this customer-originated SMS, not the outlet's balance. */
        val senderWalletBalanceAfterXaf: String?,
        val feesXaf: Long?,
        val reductionXaf: Long?,
    ) {
        fun matchOutlet(outletName: String, outletPhone: String): OutletPerspective {
            val phoneMatches = normalizePhone(merchantPhone) == normalizePhone(outletPhone)
            val expectedName = normalizeName(outletName)
            val merchant = normalizeName(merchantName)
            val nameMatches = expectedName.isNotBlank() && (merchant == expectedName || merchant.contains(expectedName))
            return when {
                phoneMatches && nameMatches -> OutletPerspective.MERCHANT_BENEFICIARY
                phoneMatches || nameMatches -> OutletPerspective.AMBIGUOUS
                else -> OutletPerspective.NOT_IDENTIFIED
            }
        }
    }

    enum class Issue { WRONG_SENDER, UNSUPPORTED_FORMAT, MISSING_TRANSACTION_ID, INVALID_AMOUNT, INVALID_TIMESTAMP }
    sealed interface Result {
        data class Success(val value: Parsed) : Result
        data class NeedsReview(val issue: Issue) : Result
    }

    private val PAYMENT = Regex(
        """(?is)Votre\s+paiement\s+de\s+([0-9][0-9\s.,]*)\s*XAF\s+a\s+(.+?)\s+\(?([+]?[0-9]{8,15})\)?\s+a\s+ete\s+finalise\s+a\s+(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2})""",
    )
    private val FINANCIAL_ID = Regex("""(?i)Identifiant\s+de\s+transaction\s+financi[eè]re\s*:\s*([A-Z0-9.-]+)""")
    private val FEES = Regex("""(?i)Les\s+frais\s+s['’]elevaient\s+a\s+([0-9][0-9\s.,]*)\s*XAF""")
    private val REDUCTION = Regex("""(?i)reduction\s+de\s+([0-9][0-9\s.,]*)\s*XAF""")
    private val BALANCE = Regex("""(?i)nouveau\s+solde\s*:\s*([0-9][0-9\s.,]*)\s*XAF""")
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun parse(sender: String, body: String): Result {
        if (sender != OFFICIAL_SENDER) return Result.NeedsReview(Issue.WRONG_SENDER)
        val normalized = KioskoSmsServiceCatalog.normalize(body)
        val payment = PAYMENT.find(body) ?: return Result.NeedsReview(Issue.UNSUPPORTED_FORMAT)
        val txId = FINANCIAL_ID.find(body)?.groupValues?.get(1)?.trimEnd('.')?.takeIf { it != "-" }
            ?: return Result.NeedsReview(Issue.MISSING_TRANSACTION_ID)
        val amount = parseAmount(payment.groupValues[1])?.takeIf { it > 0 }
            ?: return Result.NeedsReview(Issue.INVALID_AMOUNT)
        val timestamp = runCatching { LocalDateTime.parse(payment.groupValues[4].trim(), DATE_FORMAT) }.getOrNull()
            ?: return Result.NeedsReview(Issue.INVALID_TIMESTAMP)

        val merchantRaw = payment.groupValues[2].trim().trimEnd('?').trim()
        val legal = Regex("""(?is)^(.*)\s+\(([^()]*)\)$""").find(merchantRaw)
        val merchantName = (legal?.groupValues?.get(1) ?: merchantRaw).trim()
        val legalName = legal?.groupValues?.get(2)?.trim()?.takeIf(String::isNotBlank)
        val merchantPhone = payment.groupValues[3].trim()
        val fees = FEES.find(body)?.groupValues?.get(1)?.let(::parseAmount)
        val reduction = REDUCTION.find(body)?.groupValues?.get(1)?.let(::parseAmount)
        val walletBalance = BALANCE.find(body)?.groupValues?.get(1)?.let(::parseDecimal)
        val status = when {
            listOf("annule", "annulation", "cancelled", "canceled").any(normalized::contains) -> Status.CANCELLED
            listOf("echec", "echoue", "failed", "rejete").any(normalized::contains) -> Status.FAILED
            listOf("en attente", "pending").any(normalized::contains) -> Status.PENDING
            normalized.contains("a ete finalise") -> Status.CONFIRMED
            else -> Status.PENDING
        }
        return Result.Success(
            Parsed(
                transactionId = txId.uppercase(Locale.ROOT),
                amountXaf = amount,
                merchantName = merchantName,
                merchantLegalName = legalName,
                merchantPhone = merchantPhone,
                status = status,
                transactionAt = timestamp,
                senderWalletBalanceAfterXaf = walletBalance,
                feesXaf = fees,
                reductionXaf = reduction,
            ),
        )
    }

    private fun parseAmount(raw: String): Long? =
        raw.filterNot(Char::isWhitespace).replace(",", ".")
            .let { runCatching { BigDecimal(it).longValueExact() }.getOrNull() }

    private fun parseDecimal(raw: String): String? = runCatching {
        BigDecimal(raw.filterNot(Char::isWhitespace).replace(',', '.'))
            .takeIf { it.signum() >= 0 && it.scale() <= 2 }
            ?.stripTrailingZeros()?.toPlainString()
    }.getOrNull()

    private fun normalizePhone(value: String): String {
        val digits = value.filter(Char::isDigit)
        return if (digits.startsWith("237") && digits.length == 12) digits.drop(3) else digits
    }

    private fun normalizeName(value: String): String = KioskoSmsServiceCatalog.normalize(value)
        .replace(Regex("[^a-z0-9 ]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
