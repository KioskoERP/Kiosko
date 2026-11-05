package com.naxa.core.sms

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

enum class KioskoSmsService(val code: String) {
    ORANGE_MONEY("orange_money"), MTN_MOBILE_MONEY("mtn_mobile_money"),
    AIRTIME_CREDIT("airtime_credit"), ENEO("eneo"), CANAL_PLUS("canal_plus"),
    CAMWATER("camwater"), OTHER_MERCHANT("other_merchant"), UNKNOWN("unknown"),
}

enum class KioskoSmsOperationCode(val code: String) {
    CUSTOMER_DEPOSIT("customer_deposit"), CUSTOMER_WITHDRAWAL("customer_withdrawal"),
    TRANSFER_SENT("transfer_sent"), TRANSFER_RECEIVED("transfer_received"),
    FLOAT_SUPPLY("float_supply"), FLOAT_DESTOCK("float_destock"),
    COMMISSION_TRANSFER("commission_transfer"), AIRTIME_PURCHASE("airtime_purchase"),
    AIRTIME_SALE("airtime_sale"), GOOD_DEAL("good_deal"), MERCHANT_PAYMENT("merchant_payment"),
    ELECTRICITY_BILL_PAYMENT("electricity_bill_payment"), WATER_BILL_PAYMENT("water_bill_payment"),
    TV_SUBSCRIPTION("tv_subscription"), CREDIT_PURCHASE("credit_purchase"),
    CREDIT_SALE("credit_sale"), STOCK_ADJUSTMENT("stock_adjustment"),
    ACCOUNT_BALANCE("account_balance"), FAILED("failed"), CANCELLED("cancelled"), UNKNOWN("unknown"),
}

data class KioskoSmsServiceMatch(
    val service: KioskoSmsService,
    val providerCode: String,
    val senderIsOfficial: Boolean,
    val operationHint: KioskoSmsOperationCode,
)

/**
 * Service inventory for Kiosko's SMS intake. Only sender IDs confirmed by the owner are
 * treated as exact official sender identifiers. Utility sender IDs remain discoverable.
 */
object KioskoSmsServiceCatalog {
    const val ORANGE_MONEY_SENDER = "OrangeMoney"
    const val MTN_MOBILE_MONEY_SENDER = "MobileMoney"

    val supportedOperationsByService: Map<KioskoSmsService, Set<KioskoSmsOperationCode>> = mapOf(
        KioskoSmsService.ORANGE_MONEY to setOf(
            KioskoSmsOperationCode.CUSTOMER_DEPOSIT, KioskoSmsOperationCode.CUSTOMER_WITHDRAWAL,
            KioskoSmsOperationCode.TRANSFER_SENT, KioskoSmsOperationCode.TRANSFER_RECEIVED,
            KioskoSmsOperationCode.FLOAT_SUPPLY, KioskoSmsOperationCode.FLOAT_DESTOCK,
            KioskoSmsOperationCode.COMMISSION_TRANSFER, KioskoSmsOperationCode.AIRTIME_PURCHASE,
            KioskoSmsOperationCode.AIRTIME_SALE, KioskoSmsOperationCode.GOOD_DEAL,
            KioskoSmsOperationCode.MERCHANT_PAYMENT, KioskoSmsOperationCode.ACCOUNT_BALANCE,
            KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.MTN_MOBILE_MONEY to setOf(
            KioskoSmsOperationCode.CUSTOMER_DEPOSIT, KioskoSmsOperationCode.CUSTOMER_WITHDRAWAL,
            KioskoSmsOperationCode.TRANSFER_SENT, KioskoSmsOperationCode.TRANSFER_RECEIVED,
            KioskoSmsOperationCode.FLOAT_SUPPLY, KioskoSmsOperationCode.FLOAT_DESTOCK,
            KioskoSmsOperationCode.COMMISSION_TRANSFER, KioskoSmsOperationCode.AIRTIME_PURCHASE,
            KioskoSmsOperationCode.AIRTIME_SALE, KioskoSmsOperationCode.GOOD_DEAL,
            KioskoSmsOperationCode.MERCHANT_PAYMENT, KioskoSmsOperationCode.ACCOUNT_BALANCE,
            KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.AIRTIME_CREDIT to setOf(
            KioskoSmsOperationCode.CREDIT_PURCHASE, KioskoSmsOperationCode.CREDIT_SALE,
            KioskoSmsOperationCode.STOCK_ADJUSTMENT,
        ),
        KioskoSmsService.ENEO to setOf(
            KioskoSmsOperationCode.ELECTRICITY_BILL_PAYMENT, KioskoSmsOperationCode.FAILED,
            KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.CANAL_PLUS to setOf(
            KioskoSmsOperationCode.TV_SUBSCRIPTION, KioskoSmsOperationCode.FAILED,
            KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.CAMWATER to setOf(
            KioskoSmsOperationCode.WATER_BILL_PAYMENT, KioskoSmsOperationCode.FAILED,
            KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.OTHER_MERCHANT to setOf(
            KioskoSmsOperationCode.MERCHANT_PAYMENT, KioskoSmsOperationCode.FAILED,
            KioskoSmsOperationCode.CANCELLED,
        ),
    )

    private val transactionTerms = listOf(
        "transaction", "paiement", "facture", "reglement", "abonnement", "depot", "retrait", "transfert", "commission",
        "recharge", "credit", "avoir", "approvisionnement", "destockage", "echec", "echoue", "annule", "cancelled", "failed",
    )
    private val moneyMarker = Regex("(?i)(?:\\bXAF\\b|\\bFCFA\\b|\\bF\\s?CFA\\b|\\bF\\s?XAF\\b)")

    fun resolve(senderAddress: String, body: String): KioskoSmsServiceMatch? {
        if (senderAddress == ORANGE_MONEY_SENDER) {
            return KioskoSmsServiceMatch(KioskoSmsService.ORANGE_MONEY, "orangemoney", true, operationHint(body))
        }
        if (senderAddress == MTN_MOBILE_MONEY_SENDER) {
            val service = if (isAirtimeMessage(body)) KioskoSmsService.AIRTIME_CREDIT else KioskoSmsService.MTN_MOBILE_MONEY
            return KioskoSmsServiceMatch(service, "mtn_mobile_money", true, operationHint(body))
        }
        val senderHint = normalize(senderAddress)
        val normalized = normalize(body)
        if (senderHint.contains("eneo")) {
            return KioskoSmsServiceMatch(KioskoSmsService.ENEO, "eneo", false, operationHint(body))
        }
        if (senderHint.contains("camwater")) {
            return KioskoSmsServiceMatch(KioskoSmsService.CAMWATER, "camwater", false, operationHint(body))
        }
        if (senderHint.contains("canal")) {
            return KioskoSmsServiceMatch(KioskoSmsService.CANAL_PLUS, "canal_plus", false, operationHint(body))
        }
        val service = when {
            listOf("eneo", "electricite", "electricity", "recharge compteur").any(normalized::contains) -> KioskoSmsService.ENEO
            listOf("camwater", "cam water", "facture eau", "abonnement eau").any(normalized::contains) -> KioskoSmsService.CAMWATER
            listOf("canal+", "canal plus", "canalplus", "reabonnement canal", "bouquet canal").any(normalized::contains) -> KioskoSmsService.CANAL_PLUS
            isAirtimeMessage(normalized) -> KioskoSmsService.AIRTIME_CREDIT
            listOf("orange money", "orangemoney").any(normalized::contains) -> KioskoSmsService.ORANGE_MONEY
            listOf("mtn momo", "mobile money", "mobilemoney").any(normalized::contains) -> KioskoSmsService.MTN_MOBILE_MONEY
            listOf("paiement marchand", "merchant payment").any(normalized::contains) -> KioskoSmsService.OTHER_MERCHANT
            else -> return null
        }
        val provider = when (service) {
            KioskoSmsService.ORANGE_MONEY -> "orangemoney"
            KioskoSmsService.MTN_MOBILE_MONEY -> "mtn_mobile_money"
            KioskoSmsService.AIRTIME_CREDIT -> "airtime_credit"
            KioskoSmsService.ENEO -> "eneo"
            KioskoSmsService.CANAL_PLUS -> "canal_plus"
            KioskoSmsService.CAMWATER -> "camwater"
            KioskoSmsService.OTHER_MERCHANT -> "merchant"
            KioskoSmsService.UNKNOWN -> "unknown"
        }
        return KioskoSmsServiceMatch(service, provider, false, operationHint(normalized))
    }

    fun isServiceCandidate(senderAddress: String, body: String): Boolean {
        if (body.isBlank()) return false
        val normalized = normalize(body)
        val transactionSignal = transactionTerms.any(normalized::contains) || moneyMarker.containsMatchIn(body)
        if (senderAddress == ORANGE_MONEY_SENDER || senderAddress == MTN_MOBILE_MONEY_SENDER) {
            return transactionSignal
        }
        return (resolve(senderAddress, body) != null || transactionTerms.any(normalized::contains)) &&
            (moneyMarker.containsMatchIn(body) || transactionSignal)
    }

    fun isKnownLocalTemplate(match: KioskoSmsServiceMatch, body: String): Boolean = when (match.providerCode) {
        "orangemoney" -> normalize(body).contains("id transaction") &&
            Regex("(?i)\\b(?:CI|CO|PP|MP)[A-Z0-9.-]+\\b").containsMatchIn(body) &&
            normalize(body).contains("effectue par")
        "mtn_mobile_money" -> normalize(body).contains("identifiant de transaction financiere") &&
            normalize(body).contains("votre paiement de") && normalize(body).contains("a ete finalise")
        else -> false
    }

    fun fingerprint(providerCode: String, redactedBody: String): String {
        val normalized = normalize(redactedBody)
            .replace(Regex("\\b[0-9][0-9\\s.,]*\\s*(?:xaf|fcfa)\\b"), "<amount>")
            .replace(Regex("\\s+"), " ").trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        val shortHash = digest.take(12).joinToString("") { "%02x".format(it) }
        return providerCode.lowercase(Locale.ROOT) + ":" + shortHash
    }

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ").trim()

    private fun isAirtimeMessage(value: String): Boolean {
        val normalized = normalize(value)
        return listOf("achat credit", "achat de credit", "vente de credit", "recharge credit",
            "recharge airtime", "erecharge", "credit telephonique", "communication credit").any(normalized::contains)
    }

    private fun operationHint(value: String): KioskoSmsOperationCode {
        val normalized = normalize(value)
        return when {
            listOf("annule", "annulation", "cancelled", "canceled").any(normalized::contains) -> KioskoSmsOperationCode.CANCELLED
            listOf("echec", "echoue", "failed", "rejete").any(normalized::contains) -> KioskoSmsOperationCode.FAILED
            normalized.contains("depot") -> KioskoSmsOperationCode.CUSTOMER_DEPOSIT
            normalized.contains("retrait") -> KioskoSmsOperationCode.CUSTOMER_WITHDRAWAL
            normalized.contains("transfert") -> KioskoSmsOperationCode.TRANSFER_SENT
            listOf("approvisionnement", "achat stock").any(normalized::contains) -> KioskoSmsOperationCode.FLOAT_SUPPLY
            normalized.contains("destockage") -> KioskoSmsOperationCode.FLOAT_DESTOCK
            listOf("remontee commission", "transfert commission").any(normalized::contains) -> KioskoSmsOperationCode.COMMISSION_TRANSFER
            normalized.contains("good deal") -> KioskoSmsOperationCode.GOOD_DEAL
            listOf("paiement marchand", "votre paiement de", "merchant payment").any(normalized::contains) -> KioskoSmsOperationCode.MERCHANT_PAYMENT
            listOf("eneo", "electricite", "compteur").any(normalized::contains) -> KioskoSmsOperationCode.ELECTRICITY_BILL_PAYMENT
            listOf("camwater", "facture eau").any(normalized::contains) -> KioskoSmsOperationCode.WATER_BILL_PAYMENT
            listOf("canal+", "canal plus", "reabonnement", "bouquet").any(normalized::contains) -> KioskoSmsOperationCode.TV_SUBSCRIPTION
            normalized.contains("vente de credit") -> KioskoSmsOperationCode.AIRTIME_SALE
            listOf("achat credit", "achat de credit").any(normalized::contains) -> KioskoSmsOperationCode.AIRTIME_PURCHASE
            normalized.contains("solde") -> KioskoSmsOperationCode.ACCOUNT_BALANCE
            else -> KioskoSmsOperationCode.UNKNOWN
        }
    }
}
