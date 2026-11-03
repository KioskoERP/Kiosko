package com.naxa.core.ai

/** Online assistant receives only a strict allow-list of numeric business aggregates. */
object AssistantPayloadSanitizer {
    private val allowed=setOf("daily_sales_xaf","daily_orders","stock_units","stock_coverage_days","cash_variance_percent","overdue_tasks","active_subscriptions")
    private val forbidden=Regex("(?i)(phone|telephone|email|name|client|customer|sms|message|otp|pin|token|password|address|device|user|transaction_id|account)")
    fun sanitize(input:Map<String,Any?>):Map<String,Double>{
        require(input.keys.none{forbidden.containsMatchIn(it)}){"PERSONAL_OR_SECRET_FIELD_REJECTED"}
        return input.filterKeys { it in allowed }.mapValues { (_, value) ->
            val number = (value as? Number)?.toDouble() ?: error("ONLY_NUMERIC_AGGREGATES_ALLOWED")
            require(number.isFinite()) { "FINITE_NUMERIC_AGGREGATES_REQUIRED" }
            number
        }.also { require(it.size == input.size) { "UNKNOWN_FIELD_REJECTED" } }
    }
}
