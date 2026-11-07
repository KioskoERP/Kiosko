package com.naxa.core.accounting

/**
 * Kiosko's deterministic posting rules for the three independently tracked XAF balances.
 *
 * This pure engine intentionally does not read SMS text, persist rows, or synchronize data.
 * A caller must pass a transaction already classified as confirmed and inside the active
 * accounting period, then persist the returned entries atomically with a unique source ID.
 */
enum class KioskoTransactionKind {
    CUSTOMER_DEPOSIT,
    CUSTOMER_WITHDRAWAL,
    TRANSFER_RECEIVED,
    TRANSFER_SENT,
    COMMISSION_SWEEP,
}

enum class KioskoAccountingStatus {
    CONFIRMED,
    HISTORICAL,
    PENDING,
    FAILED,
    CANCELLED,
    AMBIGUOUS,
    DUPLICATE,
}

enum class KioskoLedgerAccount {
    OM_FLOAT,
    CASH_STOCK,
    COMMISSION,
}

enum class KioskoPostingRejection {
    INVALID_SOURCE_ID,
    HISTORICAL_ONLY,
    NOT_CONFIRMED,
    ALREADY_POSTED,
    INVALID_AMOUNT,
    INVALID_COMMISSION,
    INSUFFICIENT_BALANCE,
    ARITHMETIC_OVERFLOW,
}

data class KioskoBalances(
    val omXaf: Long,
    val cashXaf: Long,
    val commissionXaf: Long,
) {
    init {
        require(omXaf >= 0L) { "OM balance cannot be negative" }
        require(cashXaf >= 0L) { "Cash stock cannot be negative" }
        require(commissionXaf >= 0L) { "Commission balance cannot be negative" }
    }
}

data class KioskoAccountingOperation(
    val sourceTransactionId: String,
    val kind: KioskoTransactionKind,
    val amountXaf: Long,
    val status: KioskoAccountingStatus,
    /** Null means the source message did not explicitly provide an acquired commission. */
    val commissionXaf: Long? = null,
    /** False for messages dated before the confirmed accounting cut-off. */
    val insideAccountingPeriod: Boolean = true,
)

data class KioskoLedgerEntry(
    val sourceTransactionId: String,
    val operationKind: KioskoTransactionKind,
    val account: KioskoLedgerAccount,
    /** Signed integer XAF movement for this one account. */
    val deltaXaf: Long,
)

sealed interface KioskoPostingResult {
    data class Posted(
        val balances: KioskoBalances,
        val entries: List<KioskoLedgerEntry>,
    ) : KioskoPostingResult

    data class Rejected(
        val reason: KioskoPostingRejection,
        val unchangedBalances: KioskoBalances,
    ) : KioskoPostingResult
}

/**
 * Computes a posting without mutating its inputs.
 *
 * Client fees are deliberately absent from this API: they are display-only and cannot
 * affect OM, cash or commission. A commission is posted only when explicitly supplied.
 */
object KioskoAccountingEngine {
    fun post(
        operation: KioskoAccountingOperation,
        balances: KioskoBalances,
        alreadyPostedSourceIds: Set<String>,
    ): KioskoPostingResult {
        fun reject(reason: KioskoPostingRejection) =
            KioskoPostingResult.Rejected(reason, balances)

        if (operation.sourceTransactionId.isBlank()) {
            return reject(KioskoPostingRejection.INVALID_SOURCE_ID)
        }
        if (operation.status == KioskoAccountingStatus.HISTORICAL || !operation.insideAccountingPeriod) {
            return reject(KioskoPostingRejection.HISTORICAL_ONLY)
        }
        if (operation.status != KioskoAccountingStatus.CONFIRMED) {
            return reject(KioskoPostingRejection.NOT_CONFIRMED)
        }
        if (operation.sourceTransactionId in alreadyPostedSourceIds) {
            return reject(KioskoPostingRejection.ALREADY_POSTED)
        }
        if (operation.amountXaf <= 0L) {
            return reject(KioskoPostingRejection.INVALID_AMOUNT)
        }
        if (operation.commissionXaf != null &&
            (operation.commissionXaf < 0L || operation.commissionXaf > operation.amountXaf)
        ) {
            return reject(KioskoPostingRejection.INVALID_COMMISSION)
        }
        if (
            (operation.kind == KioskoTransactionKind.TRANSFER_RECEIVED ||
                operation.kind == KioskoTransactionKind.TRANSFER_SENT) &&
            (operation.commissionXaf ?: 0L) > 0L
        ) {
            return reject(KioskoPostingRejection.INVALID_COMMISSION)
        }
        if (
            operation.kind == KioskoTransactionKind.COMMISSION_SWEEP &&
            (operation.commissionXaf ?: 0L) != 0L
        ) {
            return reject(KioskoPostingRejection.INVALID_COMMISSION)
        }

        val amount = operation.amountXaf
        val acquiredCommission = operation.commissionXaf ?: 0L
        val (omDelta, cashDelta, commissionDelta) = when (operation.kind) {
            KioskoTransactionKind.CUSTOMER_DEPOSIT ->
                Triple(-amount, amount, acquiredCommission)
            KioskoTransactionKind.CUSTOMER_WITHDRAWAL ->
                Triple(amount, -amount, acquiredCommission)
            // Commercial-to-commercial transfers never earn commission. The SMS
            // counterpart cannot yet be resolved against a complete outlet directory,
            // so the posting engine fails closed rather than crediting it speculatively.
            KioskoTransactionKind.TRANSFER_RECEIVED ->
                Triple(amount, 0L, 0L)
            KioskoTransactionKind.TRANSFER_SENT ->
                Triple(-amount, 0L, 0L)
            KioskoTransactionKind.COMMISSION_SWEEP ->
                Triple(amount, 0L, -amount)
        }

        val nextBalances = try {
            KioskoBalances(
                omXaf = Math.addExact(balances.omXaf, omDelta),
                cashXaf = Math.addExact(balances.cashXaf, cashDelta),
                commissionXaf = Math.addExact(balances.commissionXaf, commissionDelta),
            )
        } catch (_: IllegalArgumentException) {
            return reject(KioskoPostingRejection.INSUFFICIENT_BALANCE)
        } catch (_: ArithmeticException) {
            return reject(KioskoPostingRejection.ARITHMETIC_OVERFLOW)
        }

        val entries = buildList {
            if (omDelta != 0L) {
                add(
                    KioskoLedgerEntry(
                        operation.sourceTransactionId,
                        operation.kind,
                        KioskoLedgerAccount.OM_FLOAT,
                        omDelta,
                    ),
                )
            }
            if (cashDelta != 0L) {
                add(
                    KioskoLedgerEntry(
                        operation.sourceTransactionId,
                        operation.kind,
                        KioskoLedgerAccount.CASH_STOCK,
                        cashDelta,
                    ),
                )
            }
            if (commissionDelta != 0L) {
                add(
                    KioskoLedgerEntry(
                        operation.sourceTransactionId,
                        operation.kind,
                        KioskoLedgerAccount.COMMISSION,
                        commissionDelta,
                    ),
                )
            }
        }

        return KioskoPostingResult.Posted(nextBalances, entries)
    }
}
