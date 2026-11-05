package com.naxa.core.sms

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

enum class KioskoSmsService(val code: String) {
    ORANGE_MONEY("orange_money"), MTN_MOBILE_MONEY("mtn_mobile_money"), WAVE("wave"),
    CAMTEL("camtel"), AIRTIME_CREDIT("airtime_credit"), ENEO("eneo"),
    CANAL_PLUS("canal_plus"), CAMWATER("camwater"), STARTIMES("startimes"), DSTV("dstv"),
    ORANGE_INTERNET("orange_internet"), MTN_INTERNET("mtn_internet"),
    NEXTTEL_CREDIT("nexttel_credit"), YOOMEE_CREDIT("yoomee_credit"),
    EXPRESS_UNION("express_union"), WESTERN_UNION("western_union"), MONEYGRAM("moneygram"),
    SCHOOL_FEES("school_fees"), EXAM_FEES("exam_fees"), TRANSPORT("transport"),
    INSURANCE("insurance"), INTERNATIONAL_PAYMENT("international_payment"),
    TAXES_ADMIN("taxes_admin"), OTHER_SERVICE("other_service"),
    OTHER_MERCHANT("other_merchant"), UNKNOWN("unknown"),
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
    SIM_PURCHASE("sim_purchase"), SIM_SALE("sim_sale"),
    IDENTIFICATION_SERVICE("identification_service"), PACKAGE_PURCHASE("package_purchase"),
    PACKAGE_SALE("package_sale"), SCHOOL_FEES_PAYMENT("school_fees_payment"),
    EXAM_FEES_PAYMENT("exam_fees_payment"), TRANSPORT_TICKET_SALE("transport_ticket_sale"),
    INSURANCE_PAYMENT("insurance_payment"), REMITTANCE_SEND("remittance_send"),
    REMITTANCE_RECEIVE("remittance_receive"), TAX_PAYMENT("tax_payment"),
    OTHER_SERVICE_PAYMENT("other_service_payment"),
    ACCOUNT_BALANCE("account_balance"), FAILED("failed"), CANCELLED("cancelled"), UNKNOWN("unknown"),
}

data class KioskoSmsServiceMatch(
    val service: KioskoSmsService,
    val providerCode: String,
    val senderIsOfficial: Boolean,
    val operationHint: KioskoSmsOperationCode,
)

/**
 * Catalogue of all Kiosko service families. Only OrangeMoney and MobileMoney are confirmed
 * exact sender IDs. Other sender labels are inferred from content/name hints and need examples.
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
        KioskoSmsService.WAVE to setOf(
            KioskoSmsOperationCode.CUSTOMER_DEPOSIT, KioskoSmsOperationCode.CUSTOMER_WITHDRAWAL,
            KioskoSmsOperationCode.TRANSFER_SENT, KioskoSmsOperationCode.TRANSFER_RECEIVED,
            KioskoSmsOperationCode.MERCHANT_PAYMENT, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED,
        ),
        KioskoSmsService.AIRTIME_CREDIT to setOf(
            KioskoSmsOperationCode.CREDIT_PURCHASE, KioskoSmsOperationCode.CREDIT_SALE,
            KioskoSmsOperationCode.AIRTIME_PURCHASE, KioskoSmsOperationCode.AIRTIME_SALE,
            KioskoSmsOperationCode.STOCK_ADJUSTMENT,
        ),
        KioskoSmsService.CAMTEL to setOf(
            KioskoSmsOperationCode.CREDIT_PURCHASE, KioskoSmsOperationCode.CREDIT_SALE,
            KioskoSmsOperationCode.PACKAGE_PURCHASE, KioskoSmsOperationCode.PACKAGE_SALE,
        ),
        KioskoSmsService.NEXTTEL_CREDIT to setOf(KioskoSmsOperationCode.CREDIT_PURCHASE, KioskoSmsOperationCode.CREDIT_SALE),
        KioskoSmsService.YOOMEE_CREDIT to setOf(KioskoSmsOperationCode.CREDIT_PURCHASE, KioskoSmsOperationCode.CREDIT_SALE),
        KioskoSmsService.ORANGE_INTERNET to setOf(KioskoSmsOperationCode.PACKAGE_PURCHASE, KioskoSmsOperationCode.PACKAGE_SALE),
        KioskoSmsService.MTN_INTERNET to setOf(KioskoSmsOperationCode.PACKAGE_PURCHASE, KioskoSmsOperationCode.PACKAGE_SALE),
        KioskoSmsService.ENEO to setOf(KioskoSmsOperationCode.ELECTRICITY_BILL_PAYMENT, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
        KioskoSmsService.CAMWATER to setOf(KioskoSmsOperationCode.WATER_BILL_PAYMENT, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
        KioskoSmsService.CANAL_PLUS to setOf(KioskoSmsOperationCode.TV_SUBSCRIPTION, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
        KioskoSmsService.STARTIMES to setOf(KioskoSmsOperationCode.TV_SUBSCRIPTION, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
        KioskoSmsService.DSTV to setOf(KioskoSmsOperationCode.TV_SUBSCRIPTION, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
        KioskoSmsService.EXPRESS_UNION to setOf(KioskoSmsOperationCode.REMITTANCE_SEND, KioskoSmsOperationCode.REMITTANCE_RECEIVE, KioskoSmsOperationCode.MERCHANT_PAYMENT),
        KioskoSmsService.WESTERN_UNION to setOf(KioskoSmsOperationCode.REMITTANCE_SEND, KioskoSmsOperationCode.REMITTANCE_RECEIVE),
        KioskoSmsService.MONEYGRAM to setOf(KioskoSmsOperationCode.REMITTANCE_SEND, KioskoSmsOperationCode.REMITTANCE_RECEIVE),
        KioskoSmsService.SCHOOL_FEES to setOf(KioskoSmsOperationCode.SCHOOL_FEES_PAYMENT),
        KioskoSmsService.EXAM_FEES to setOf(KioskoSmsOperationCode.EXAM_FEES_PAYMENT),
        KioskoSmsService.TRANSPORT to setOf(KioskoSmsOperationCode.TRANSPORT_TICKET_SALE),
        KioskoSmsService.INSURANCE to setOf(KioskoSmsOperationCode.INSURANCE_PAYMENT),
        KioskoSmsService.INTERNATIONAL_PAYMENT to setOf(KioskoSmsOperationCode.OTHER_SERVICE_PAYMENT),
        KioskoSmsService.TAXES_ADMIN to setOf(KioskoSmsOperationCode.TAX_PAYMENT),
        KioskoSmsService.OTHER_SERVICE to setOf(KioskoSmsOperationCode.OTHER_SERVICE_PAYMENT),
        KioskoSmsService.OTHER_MERCHANT to setOf(KioskoSmsOperationCode.MERCHANT_PAYMENT, KioskoSmsOperationCode.FAILED, KioskoSmsOperationCode.CANCELLED),
    )

    private val transactionTerms = listOf(
        "transaction", "paiement", "facture", "reglement", "abonnement", "depot", "retrait",
        "transfert", "commission", "recharge", "credit", "avoir", "approvisionnement",
        "destockage", "echec", "echoue", "annule", "cancelled", "failed", "vente",
        "recu", "reception", "confirmation",
    )
    private val moneyMarker = Regex("(?i)(?:\\bXAF\\b|\\bFCFA\\b|\\bF\\s?CFA\\b|\\bF\\s?XAF\\b)")

    fun resolve(senderAddress: String, body: String): KioskoSmsServiceMatch? {
        if (senderAddress == ORANGE_MONEY_SENDER) {
            return KioskoSmsServiceMatch(KioskoSmsService.ORANGE_MONEY, "orangemoney", true, operationHint(body))
        }
        if (senderAddress == MTN_MOBILE_MONEY_SENDER) {
            return KioskoSmsServiceMatch(KioskoSmsService.MTN_MOBILE_MONEY, "mtn_mobile_money", true, operationHint(body))
        }
        val senderHint = normalize(senderAddress)
        val normalized = normalize(body)
        val service = when {
            senderHint.contains("eneo") || listOf("eneo", "electricite", "electricity", "recharge compteur").any(normalized::contains) -> KioskoSmsService.ENEO
            senderHint.contains("camwater") || listOf("camwater", "cam water", "facture eau").any(normalized::contains) -> KioskoSmsService.CAMWATER
            senderHint.contains("canal") || listOf("canal+", "canal plus", "canalplus", "reabonnement canal").any(normalized::contains) -> KioskoSmsService.CANAL_PLUS
            senderHint.contains("startimes") || normalized.contains("startimes") -> KioskoSmsService.STARTIMES
            senderHint.contains("dstv") || normalized.contains("dstv") -> KioskoSmsService.DSTV
            senderHint.contains("wave") || normalized.contains("wave") -> KioskoSmsService.WAVE
            senderHint.contains("camtel") || normalized.contains("camtel") -> KioskoSmsService.CAMTEL
            senderHint.contains("nexttel") || normalized.contains("nexttel") -> KioskoSmsService.NEXTTEL_CREDIT
            senderHint.contains("yoomee") || normalized.contains("yoomee") -> KioskoSmsService.YOOMEE_CREDIT
            senderHint.contains("express union") || normalized.contains("express union") -> KioskoSmsService.EXPRESS_UNION
            senderHint.contains("western union") || normalized.contains("western union") -> KioskoSmsService.WESTERN_UNION
            senderHint.contains("moneygram") || normalized.contains("moneygram") -> KioskoSmsService.MONEYGRAM
            senderHint.contains("orange") && (normalized.contains("internet") || normalized.contains("forfait")) -> KioskoSmsService.ORANGE_INTERNET
            senderHint.contains("mtn") && (normalized.contains("internet") || normalized.contains("forfait")) -> KioskoSmsService.MTN_INTERNET
            listOf("forfait orange", "internet orange", "pass internet orange").any(normalized::contains) -> KioskoSmsService.ORANGE_INTERNET
            listOf("forfait mtn", "internet mtn", "mtn data").any(normalized::contains) -> KioskoSmsService.MTN_INTERNET
            listOf("achat credit", "achat de credit", "vente de credit", "recharge credit", "recharge airtime", "erecharge", "credit telephonique").any(normalized::contains) -> KioskoSmsService.AIRTIME_CREDIT
            listOf("frais scolaire", "frais de scolarite", "paiement ecole").any(normalized::contains) -> KioskoSmsService.SCHOOL_FEES
            listOf("frais concours", "inscription concours", "paiement concours").any(normalized::contains) -> KioskoSmsService.EXAM_FEES
            listOf("billet", "ticket transport", "transport interurbain").any(normalized::contains) -> KioskoSmsService.TRANSPORT
            listOf("assurance", "prime assurance").any(normalized::contains) -> KioskoSmsService.INSURANCE
            listOf("impot", "taxe", "paiement administratif").any(normalized::contains) -> KioskoSmsService.TAXES_ADMIN
            listOf("paiement international", "international payment").any(normalized::contains) -> KioskoSmsService.INTERNATIONAL_PAYMENT
            listOf("orange money", "orangemoney").any(normalized::contains) -> KioskoSmsService.ORANGE_MONEY
            listOf("mtn momo", "mobile money", "mobilemoney").any(normalized::contains) -> KioskoSmsService.MTN_MOBILE_MONEY
            listOf("paiement marchand", "merchant payment").any(normalized::contains) -> KioskoSmsService.OTHER_MERCHANT
            else -> return null
        }
        return KioskoSmsServiceMatch(service, service.code, false, operationHint(normalized))
    }

    fun isServiceCandidate(senderAddress: String, body: String): Boolean {
        if (body.isBlank()) return false
        val normalized = normalize(body)
        val transactionSignal = transactionTerms.any(normalized::contains) || moneyMarker.containsMatchIn(body)
        if (senderAddress == ORANGE_MONEY_SENDER || senderAddress == MTN_MOBILE_MONEY_SENDER) return transactionSignal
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
        return providerCode.lowercase(Locale.ROOT) + ":" +
            digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ").trim()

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
            listOf("canal+", "canal plus", "startimes", "dstv", "reabonnement", "bouquet").any(normalized::contains) -> KioskoSmsOperationCode.TV_SUBSCRIPTION
            normalized.contains("vente de credit") -> KioskoSmsOperationCode.CREDIT_SALE
            listOf("achat credit", "achat de credit").any(normalized::contains) -> KioskoSmsOperationCode.CREDIT_PURCHASE
            listOf("achat forfait", "forfait internet", "pass internet").any(normalized::contains) -> KioskoSmsOperationCode.PACKAGE_PURCHASE
            normalized.contains("vente forfait") -> KioskoSmsOperationCode.PACKAGE_SALE
            listOf("sim", "carte sim").any(normalized::contains) && normalized.contains("vente") -> KioskoSmsOperationCode.SIM_SALE
            listOf("sim", "carte sim").any(normalized::contains) && normalized.contains("achat") -> KioskoSmsOperationCode.SIM_PURCHASE
            listOf("identification", "identifie").any(normalized::contains) -> KioskoSmsOperationCode.IDENTIFICATION_SERVICE
            listOf("frais scolaire", "scolarite", "paiement ecole").any(normalized::contains) -> KioskoSmsOperationCode.SCHOOL_FEES_PAYMENT
            listOf("concours", "examen").any(normalized::contains) -> KioskoSmsOperationCode.EXAM_FEES_PAYMENT
            listOf("billet", "ticket transport").any(normalized::contains) -> KioskoSmsOperationCode.TRANSPORT_TICKET_SALE
            normalized.contains("assurance") -> KioskoSmsOperationCode.INSURANCE_PAYMENT
            listOf("western union", "moneygram", "express union").any(normalized::contains) ->
                if (listOf("retrait", "reception").any(normalized::contains)) KioskoSmsOperationCode.REMITTANCE_RECEIVE else KioskoSmsOperationCode.REMITTANCE_SEND
            listOf("impot", "taxe").any(normalized::contains) -> KioskoSmsOperationCode.TAX_PAYMENT
            normalized.contains("solde") -> KioskoSmsOperationCode.ACCOUNT_BALANCE
            else -> KioskoSmsOperationCode.UNKNOWN
        }
    }
}
