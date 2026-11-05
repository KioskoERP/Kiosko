package com.naxa.core.accounting

import java.util.Locale

enum class KioskoMultiServiceOperationType {
    CUSTOMER_DEPOSIT, CUSTOMER_WITHDRAWAL, FLOAT_SUPPLY, FLOAT_DESTOCK,
    C2C_SENT, C2C_RECEIVED, MERCHANT_PAYMENT_RECEIVED, CROSS_NETWORK_TRANSFER, COMMISSION_SWEEP_TO_FLOAT,
    CREDIT_STOCK_PURCHASE, CREDIT_STOCK_SALE, GOOD_DEAL_STOCK_PURCHASE, GOOD_DEAL_STOCK_SALE,
    SIM_STOCK_PURCHASE, SIM_STOCK_SALE, SERVICE_PAYMENT, SERVICE_FLOAT_SUPPLY,
    SERVICE_FLOAT_DESTOCK, SERVICE_REVENUE,
}

enum class KioskoMultiServiceStatus { CONFIRMED, HISTORICAL, PENDING, FAILED, CANCELLED, AMBIGUOUS, DUPLICATE }

enum class KioskoMultiServiceRejection {
    INVALID_SOURCE_ID, HISTORICAL_ONLY, NOT_CONFIRMED, ALREADY_POSTED, INVALID_AMOUNT,
    INVALID_NETWORK, INVALID_SERVICE, INVALID_COST, NEGATIVE_MARGIN, COMMISSION_MISMATCH,
    INSUFFICIENT_BALANCE, ARITHMETIC_OVERFLOW, INVALID_COMMISSION,
}

data class KioskoMultiServiceBalances(val amounts: Map<String, Long> = emptyMap()) {
    init {
        require(amounts.keys.all(::isValidAccountCode)) { "Invalid ledger account code" }
        require(amounts.values.all { it >= 0L }) { "Ledger balances cannot be negative" }
    }
    fun balance(accountCode: String): Long = amounts[accountCode] ?: 0L
    companion object {
        fun isValidAccountCode(value: String): Boolean =
            value.matches(Regex("^[A-Z0-9][A-Z0-9_:-]{1,95}$"))
    }
}

data class KioskoMultiServiceOperation(
    val sourceTransactionId: String,
    val type: KioskoMultiServiceOperationType,
    val status: KioskoMultiServiceStatus,
    val amountXaf: Long,
    val networkCode: String? = null,
    val fromNetworkCode: String? = null,
    val toNetworkCode: String? = null,
    val serviceCode: String? = null,
    val costPriceXaf: Long? = null,
    val commissionXaf: Long? = null,
    val insideAccountingPeriod: Boolean = true,
)

data class KioskoMultiServiceLedgerEntry(
    val sourceTransactionId: String,
    val operationType: KioskoMultiServiceOperationType,
    val accountCode: String,
    val deltaXaf: Long,
)

sealed interface KioskoMultiServicePostingResult {
    data class Posted(val balances: KioskoMultiServiceBalances, val entries: List<KioskoMultiServiceLedgerEntry>) : KioskoMultiServicePostingResult
    data class Rejected(val reason: KioskoMultiServiceRejection, val unchangedBalances: KioskoMultiServiceBalances) : KioskoMultiServicePostingResult
}

/**
 * Network/service scoped balance engine. Numbers/SIMs on the same network share one float.
 * Generic balances remain separated by account code; unknown and unconfirmed operations fail closed.
 * SIM quantity is not represented as XAF: only the current cost-value subledger is covered here.
 */
object KioskoMultiServiceAccountingEngine {
    const val CASH_ACCOUNT = "CASH_STOCK"
    const val COMMISSION_ACCOUNT = "COMMISSION"
    const val ORANGE_FLOAT_ACCOUNT = "OM_FLOAT"

    fun floatAccount(networkCode: String): String {
        val network = normalizeCode(networkCode)
        return if (network == "orange_money" || network == "orangemoney") ORANGE_FLOAT_ACCOUNT
        else "FLOAT_" + network.uppercase(Locale.ROOT)
    }
    fun serviceBalanceAccount(serviceCode: String): String =
        "SERVICE_BALANCE_" + normalizeCode(serviceCode).uppercase(Locale.ROOT)
    fun creditStockAccount(networkCode: String): String =
        "CREDIT_STOCK_" + normalizeCode(networkCode).uppercase(Locale.ROOT)
    fun goodDealStockAccount(networkCode: String): String =
        "GOOD_DEAL_STOCK_" + normalizeCode(networkCode).uppercase(Locale.ROOT)
    fun simStockCostAccount(networkCode: String): String =
        "SIM_STOCK_COST_" + normalizeCode(networkCode).uppercase(Locale.ROOT)

    fun post(
        operation: KioskoMultiServiceOperation,
        balances: KioskoMultiServiceBalances,
        alreadyPostedSourceIds: Set<String>,
    ): KioskoMultiServicePostingResult {
        fun reject(reason: KioskoMultiServiceRejection) = KioskoMultiServicePostingResult.Rejected(reason, balances)
        if (operation.sourceTransactionId.isBlank()) return reject(KioskoMultiServiceRejection.INVALID_SOURCE_ID)
        if (operation.status == KioskoMultiServiceStatus.HISTORICAL || !operation.insideAccountingPeriod) return reject(KioskoMultiServiceRejection.HISTORICAL_ONLY)
        if (operation.status != KioskoMultiServiceStatus.CONFIRMED) return reject(KioskoMultiServiceRejection.NOT_CONFIRMED)
        if (operation.sourceTransactionId in alreadyPostedSourceIds) return reject(KioskoMultiServiceRejection.ALREADY_POSTED)
        if (operation.amountXaf <= 0L) return reject(KioskoMultiServiceRejection.INVALID_AMOUNT)
        if (operation.commissionXaf != null && operation.commissionXaf < 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)

        val deltas = linkedMapOf<String, Long>()
        fun add(account: String, delta: Long) {
            if (delta == 0L) return
            require(KioskoMultiServiceBalances.isValidAccountCode(account)) { "Invalid ledger account code" }
            deltas[account] = Math.addExact(deltas[account] ?: 0L, delta)
        }
        fun network(): String? = operation.networkCode?.let(::normalizeCode)
            ?.takeIf { it.matches(Regex("^[a-z0-9][a-z0-9_-]{1,63}$")) }
        fun service(): String? = operation.serviceCode?.let(::normalizeCode)
            ?.takeIf { it.matches(Regex("^[a-z0-9][a-z0-9_-]{1,63}$")) }
        val commission = operation.commissionXaf ?: 0L
        val amount = operation.amountXaf

        try {
            when (operation.type) {
                KioskoMultiServiceOperationType.CUSTOMER_DEPOSIT -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission > amount) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), -amount); add(CASH_ACCOUNT, amount); add(COMMISSION_ACCOUNT, commission)
                }
                KioskoMultiServiceOperationType.CUSTOMER_WITHDRAWAL -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission > amount) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), amount); add(CASH_ACCOUNT, -amount); add(COMMISSION_ACCOUNT, commission)
                }
                KioskoMultiServiceOperationType.FLOAT_SUPPLY -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), amount); add(CASH_ACCOUNT, -amount)
                }
                KioskoMultiServiceOperationType.FLOAT_DESTOCK -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), -amount); add(CASH_ACCOUNT, amount)
                }
                KioskoMultiServiceOperationType.C2C_SENT -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), -amount)
                }
                KioskoMultiServiceOperationType.C2C_RECEIVED,
                KioskoMultiServiceOperationType.MERCHANT_PAYMENT_RECEIVED -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), amount)
                }
                KioskoMultiServiceOperationType.CROSS_NETWORK_TRANSFER -> {
                    val from = operation.fromNetworkCode?.let(::normalizeCode)?.takeIf { it.matches(Regex("^[a-z0-9][a-z0-9_-]{1,63}$")) }
                        ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    val to = operation.toNetworkCode?.let(::normalizeCode)?.takeIf { it.matches(Regex("^[a-z0-9][a-z0-9_-]{1,63}$")) }
                        ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (from == to) return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(from), -amount); add(floatAccount(to), amount)
                }
                KioskoMultiServiceOperationType.COMMISSION_SWEEP_TO_FLOAT -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(COMMISSION_ACCOUNT, -amount); add(floatAccount(n), amount)
                }
                KioskoMultiServiceOperationType.CREDIT_STOCK_PURCHASE,
                KioskoMultiServiceOperationType.GOOD_DEAL_STOCK_PURCHASE -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    val stock = if (operation.type == KioskoMultiServiceOperationType.CREDIT_STOCK_PURCHASE) creditStockAccount(n) else goodDealStockAccount(n)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(floatAccount(n), -amount); add(stock, amount)
                }
                KioskoMultiServiceOperationType.CREDIT_STOCK_SALE,
                KioskoMultiServiceOperationType.GOOD_DEAL_STOCK_SALE,
                KioskoMultiServiceOperationType.SIM_STOCK_SALE -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    val cost = operation.costPriceXaf ?: return reject(KioskoMultiServiceRejection.INVALID_COST)
                    if (cost <= 0L || cost > amount) return reject(KioskoMultiServiceRejection.NEGATIVE_MARGIN)
                    val margin = amount - cost
                    if (operation.commissionXaf != null && operation.commissionXaf != margin) return reject(KioskoMultiServiceRejection.COMMISSION_MISMATCH)
                    val stock = when (operation.type) {
                        KioskoMultiServiceOperationType.CREDIT_STOCK_SALE -> creditStockAccount(n)
                        KioskoMultiServiceOperationType.GOOD_DEAL_STOCK_SALE -> goodDealStockAccount(n)
                        else -> simStockCostAccount(n)
                    }
                    add(stock, -cost); add(CASH_ACCOUNT, amount); add(COMMISSION_ACCOUNT, margin)
                }
                KioskoMultiServiceOperationType.SIM_STOCK_PURCHASE -> {
                    val n = network() ?: return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(CASH_ACCOUNT, -amount); add(simStockCostAccount(n), amount)
                }
                KioskoMultiServiceOperationType.SERVICE_PAYMENT -> {
                    val svc = service() ?: return reject(KioskoMultiServiceRejection.INVALID_SERVICE)
                    if (commission > amount) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(serviceBalanceAccount(svc), -amount); add(CASH_ACCOUNT, amount); add(COMMISSION_ACCOUNT, commission)
                }
                KioskoMultiServiceOperationType.SERVICE_FLOAT_SUPPLY -> {
                    val svc = service() ?: return reject(KioskoMultiServiceRejection.INVALID_SERVICE)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(serviceBalanceAccount(svc), amount); add(CASH_ACCOUNT, -amount)
                }
                KioskoMultiServiceOperationType.SERVICE_FLOAT_DESTOCK -> {
                    val svc = service() ?: return reject(KioskoMultiServiceRejection.INVALID_SERVICE)
                    if (commission != 0L) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(serviceBalanceAccount(svc), -amount); add(CASH_ACCOUNT, amount)
                }
                KioskoMultiServiceOperationType.SERVICE_REVENUE -> {
                    val svc = service() ?: return reject(KioskoMultiServiceRejection.INVALID_SERVICE)
                    if (commission > amount) return reject(KioskoMultiServiceRejection.INVALID_COMMISSION)
                    add(serviceBalanceAccount(svc), amount); add(COMMISSION_ACCOUNT, commission)
                }
            }
        } catch (_: ArithmeticException) {
            return reject(KioskoMultiServiceRejection.ARITHMETIC_OVERFLOW)
        } catch (_: IllegalArgumentException) {
            return reject(KioskoMultiServiceRejection.INVALID_NETWORK)
        }

        val next = balances.amounts.toMutableMap()
        for ((account, delta) in deltas) {
            val updated = try { Math.addExact(next[account] ?: 0L, delta) }
            catch (_: ArithmeticException) { return reject(KioskoMultiServiceRejection.ARITHMETIC_OVERFLOW) }
            if (updated < 0L) return reject(KioskoMultiServiceRejection.INSUFFICIENT_BALANCE)
            next[account] = updated
        }
        val resulting = runCatching { KioskoMultiServiceBalances(next) }.getOrElse { return reject(KioskoMultiServiceRejection.INVALID_NETWORK) }
        val entries = deltas.filterValues { it != 0L }.map { (account, delta) ->
            KioskoMultiServiceLedgerEntry(operation.sourceTransactionId, operation.type, account, delta)
        }
        return KioskoMultiServicePostingResult.Posted(resulting, entries)
    }

    private fun normalizeCode(value: String): String =
        value.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "")
}
