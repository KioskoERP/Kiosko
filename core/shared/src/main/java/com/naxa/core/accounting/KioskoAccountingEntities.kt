package com.naxa.core.accounting

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "kiosko_sms_outlet_settings",
    primaryKeys = ["organization_id", "outlet_id"],
)
data class KioskoSmsOutletSettingsEntity(
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String,
    @ColumnInfo(name = "commercial_phone") val commercialPhone: String,
    @ColumnInfo(name = "commercial_account_name") val commercialAccountName: String,
    @ColumnInfo(name = "sms_consent_at_epoch_ms") val smsConsentAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "history_import_completed_at_epoch_ms") val historyImportCompletedAtEpochMs: Long? = null,
    @ColumnInfo(name = "history_imported_through_epoch_ms") val historyImportedThroughEpochMs: Long? = null,
    @ColumnInfo(name = "server_recovery_cursor") val serverRecoveryCursor: String? = null,
)

@Entity(
    tableName = "kiosko_accounting_openings",
    primaryKeys = ["organization_id", "outlet_id"],
)
data class KioskoAccountingOpeningEntity(
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String,
    @ColumnInfo(name = "accounting_started_at_epoch_ms") val accountingStartedAtEpochMs: Long,
    @ColumnInfo(name = "opening_om_xaf") val openingOmXaf: Long,
    @ColumnInfo(name = "opening_cash_xaf") val openingCashXaf: Long,
    @ColumnInfo(name = "opening_commission_xaf") val openingCommissionXaf: Long,
    @ColumnInfo(name = "created_by_user_id") val createdByUserId: String,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)

@Entity(
    tableName = "kiosko_sms_transactions",
    indices = [
        Index(value = ["organization_id", "outlet_id", "provider_code", "transaction_id"]),
        Index(value = ["organization_id", "outlet_id", "transaction_at_epoch_ms"]),
        Index(value = ["organization_id", "outlet_id", "record_status"]),
    ],
)
data class KioskoSmsTransactionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String,
    @ColumnInfo(name = "provider_code") val providerCode: String,
    @ColumnInfo(name = "sender_address") val senderAddress: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String?,
    @ColumnInfo(name = "transaction_at_epoch_ms") val transactionAtEpochMs: Long,
    @ColumnInfo(name = "received_at_epoch_ms") val receivedAtEpochMs: Long,
    @ColumnInfo(name = "operation_label") val operationLabel: String?,
    @ColumnInfo(name = "source_status") val sourceStatus: String?,
    @ColumnInfo(name = "record_status") val recordStatus: String,
    @ColumnInfo(name = "issue_code") val issueCode: String?,
    @ColumnInfo(name = "identity_outcome") val identityOutcome: String?,
    @ColumnInfo(name = "accounting_kind") val accountingKind: String?,
    @ColumnInfo(name = "emitter_phone") val emitterPhone: String?,
    @ColumnInfo(name = "emitter_name") val emitterName: String?,
    @ColumnInfo(name = "beneficiary_phone") val beneficiaryPhone: String?,
    @ColumnInfo(name = "beneficiary_name") val beneficiaryName: String?,
    @ColumnInfo(name = "amount_xaf") val amountXaf: Long?,
    @ColumnInfo(name = "client_fee_xaf") val clientFeeXaf: Long?,
    @ColumnInfo(name = "commission_xaf") val commissionXaf: Long?,
    @ColumnInfo(name = "is_duplicate") val isDuplicate: Boolean,
    @ColumnInfo(name = "is_imported") val isImported: Boolean,
    @ColumnInfo(name = "is_historical") val isHistorical: Boolean,
    @ColumnInfo(name = "count_for_balances") val countForBalances: Boolean,
    @ColumnInfo(name = "parser_version") val parserVersion: Int,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "sync_enqueued", defaultValue = "0") val syncEnqueued: Boolean = false,
    @ColumnInfo(name = "balance_after_xaf") val balanceAfterXaf: String? = null,
)

@Entity(
    tableName = "kiosko_ledger_entries",
    indices = [
        Index(value = ["organization_id", "outlet_id", "source_transaction_id"]),
        Index(value = ["organization_id", "outlet_id", "account"]),
        Index(value = ["source_transaction_id", "account"], unique = true),
    ],
)
data class KioskoLedgerEntryEntity(
    @PrimaryKey @ColumnInfo(name = "entry_id") val entryId: String,
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String,
    @ColumnInfo(name = "source_transaction_id") val sourceTransactionId: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    val account: String,
    @ColumnInfo(name = "delta_xaf") val deltaXaf: Long,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)


/**
 * Immutable XAF opening snapshots for network/service subledgers. Values are kept per
 * network/service, never per SIM number. Core OM, cash and commission use the legacy opening.
 */
@Entity(
    tableName = "kiosko_multi_service_openings",
    primaryKeys = ["organization_id", "outlet_id", "account_code"],
)
data class KioskoMultiServiceOpeningEntity(
    @ColumnInfo(name = "organization_id") val organizationId: String,
    @ColumnInfo(name = "outlet_id") val outletId: String,
    @ColumnInfo(name = "account_code") val accountCode: String,
    @ColumnInfo(name = "opening_xaf") val openingXaf: Long,
    @ColumnInfo(name = "created_by_user_id") val createdByUserId: String,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)
