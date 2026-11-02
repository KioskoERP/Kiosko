package com.naxa.core.subscription

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

fun interface PaymentAccessTokenProvider { fun currentToken(): String? }

data class PaymentClaimRequest(
    val subscriptionId: String,
    val provider: String,
    val transactionReference: String,
    val amountXaf: Long,
    val paymentReference: String,
    val termMonths: Int,
    val claimKind: String = "renewal",
    val targetPlanId: String? = null,
    val daysRemaining: Int? = null,
) {
    init {
        require(provider in setOf("om", "momo"))
        require(transactionReference.isNotBlank() && transactionReference.length <= 100)
        require(amountXaf > 0 && termMonths in setOf(1, 3, 6, 12))
        require(paymentReference.matches(Regex("KSK-[A-Z0-9_]+-[A-HJ-NP-Z2-9]{10}")))
        require(claimKind in setOf("renewal", "upgrade"))
        if (claimKind == "renewal") require(targetPlanId == null && daysRemaining == null)
        else require(!targetPlanId.isNullOrBlank() && daysRemaining != null && daysRemaining in 0..366 && termMonths == 1)
    }


}

data class PaymentClaimResult(val claimId: String, val paymentReference: String, val status: String)

/** Submits a customer declaration using the user's JWT; it never confirms or activates a payment. */
class SubscriptionPaymentRepository(
    private val supabaseUrl: String,
    private val publishableKey: String,
    private val tokenProvider: PaymentAccessTokenProvider,
) {
    fun submitClaim(request: PaymentClaimRequest): PaymentClaimResult {
        val token = tokenProvider.currentToken() ?: error("AUTHENTICATION_REQUIRED")
        val url = URL("${supabaseUrl.trimEnd('/')}/rest/v1/rpc/subscription_submit_payment_claim")
        val payload = JSONObject().apply {
            put("p_subscription_id", request.subscriptionId)
            put("p_provider", request.provider)
            put("p_transaction_reference", request.transactionReference)
            put("p_amount_xaf", request.amountXaf)
            put("p_payment_reference", request.paymentReference)
            put("p_term_months", request.termMonths)
            put("p_customer_note", JSONObject.NULL)
            put("p_claim_kind", request.claimKind)
            put("p_target_plan_id", request.targetPlanId?.let { it } ?: JSONObject.NULL)
            put("p_days_remaining", request.daysRemaining?.let { it } ?: JSONObject.NULL)
        }
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("PAYMENT_CLAIM_HTTP_$code")
            val json = JSONObject(response)
            PaymentClaimResult(
                claimId = json.getString("claim_id"),
                paymentReference = json.getString("payment_reference"),
                status = json.getString("status"),
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Submits a claim and, when selected, asks the server to reserve a validated offer.
     * The claim remains pending for human review; an offer reservation never approves it.
     */
    fun submitClaimWithVerifiedOffer(
        request: PaymentClaimRequest,
        offerPurpose: String?,
        offerCode: String? = null,
    ): PaymentClaimResult {
        if (offerPurpose == null) require(offerCode.isNullOrBlank())
        else {
            require(offerPurpose in setOf("welcome", "referral", "promo"))
            if (offerPurpose == "welcome") require(offerCode.isNullOrBlank())
            else require(!offerCode.isNullOrBlank())
        }
        val claim = submitClaim(request)
        if (offerPurpose != null) reserveVerifiedOffer(claim.claimId, offerPurpose, offerCode)
        return claim
    }

    /** Reserves a server-validated welcome, referral or promo offer; this never approves the payment. */
    fun reserveVerifiedOffer(claimId: String, purpose: String, code: String? = null): String {
        require(claimId.isNotBlank())
        require(purpose in setOf("welcome", "referral", "promo"))
        if (purpose == "welcome") require(code.isNullOrBlank()) else require(!code.isNullOrBlank())
        val token = tokenProvider.currentToken() ?: error("AUTHENTICATION_REQUIRED")
        val url = URL("${supabaseUrl.trimEnd('/')}/rest/v1/rpc/subscription_reserve_verified_offer")
        val payload = JSONObject().put("p_claim_id", claimId).put("p_purpose", purpose)
            .put("p_code", code?.trim()?.uppercase() ?: JSONObject.NULL)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val codeHttp = connection.responseCode
            val body = (if (codeHttp in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (codeHttp !in 200..299) error("VERIFIED_OFFER_HTTP_$codeHttp")
            body.trim().trim('"')
        } finally {
            connection.disconnect()
        }
    }

    /** Gets/creates one shareable referral code for an active subscription. */
    fun createReferralCode(subscriptionId: String): String {
        require(subscriptionId.isNotBlank())
        val token = tokenProvider.currentToken() ?: error("AUTHENTICATION_REQUIRED")
        val url = URL("${supabaseUrl.trimEnd('/')}/rest/v1/rpc/subscription_create_referral_code")
        val payload = JSONObject().put("p_subscription_id", subscriptionId)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val codeHttp = connection.responseCode
            val body = (if (codeHttp in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (codeHttp !in 200..299) error("REFERRAL_CODE_HTTP_$codeHttp")
            body.trim().trim('"')
        } finally {
            connection.disconnect()
        }
    }

}
