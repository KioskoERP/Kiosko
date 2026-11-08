package com.naxa.core.accounting

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface KioskoAccountingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveOutletSettings(settings: KioskoSmsOutletSettingsEntity)

    @Update
    fun updateOutletSettings(settings: KioskoSmsOutletSettingsEntity)

    @Query(
        "SELECT * FROM kiosko_sms_outlet_settings WHERE organization_id=:organizationId AND outlet_id=:outletId LIMIT 1",
    )
    fun getOutletSettings(organizationId: String, outletId: String): KioskoSmsOutletSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun createOpening(opening: KioskoAccountingOpeningEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertMultiServiceOpenings(openings: List<KioskoMultiServiceOpeningEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertMultiServiceOpening(opening: KioskoMultiServiceOpeningEntity)

    @Query("SELECT * FROM kiosko_multi_service_openings WHERE organization_id=:organizationId AND outlet_id=:outletId ORDER BY account_code")
    fun multiServiceOpenings(organizationId: String, outletId: String): List<KioskoMultiServiceOpeningEntity>

    @Query("SELECT * FROM kiosko_multi_service_openings WHERE organization_id=:organizationId AND outlet_id=:outletId AND account_code=:accountCode LIMIT 1")
    fun multiServiceOpening(organizationId: String, outletId: String, accountCode: String): KioskoMultiServiceOpeningEntity?

    @Query(
        "SELECT * FROM kiosko_accounting_openings WHERE organization_id=:organizationId AND outlet_id=:outletId LIMIT 1",
    )
    fun getOpening(organizationId: String, outletId: String): KioskoAccountingOpeningEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSmsTransaction(transaction: KioskoSmsTransactionEntity): Long

    @Update
    fun updateSmsTransaction(transaction: KioskoSmsTransactionEntity)

    @Query("SELECT * FROM kiosko_sms_transactions WHERE id=:id LIMIT 1")
    fun getSmsTransaction(id: String): KioskoSmsTransactionEntity?

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND provider_code=:providerCode AND transaction_id=:transactionId
             AND is_duplicate=0 AND id != :excludedId LIMIT 1""",
    )
    fun findCanonicalTransaction(
        organizationId: String,
        outletId: String,
        providerCode: String,
        transactionId: String,
        excludedId: String,
    ): KioskoSmsTransactionEntity?

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND record_status='PENDING_ACTIVATION'
           ORDER BY transaction_at_epoch_ms, received_at_epoch_ms, id""",
    )
    fun pendingActivationTransactions(
        organizationId: String,
        outletId: String,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND transaction_id IS NULL AND sync_enqueued=0
           ORDER BY transaction_at_epoch_ms, received_at_epoch_ms, id""",
    )
    fun pendingSyncReviewTransactions(
        organizationId: String,
        outletId: String,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND sync_enqueued=0 AND transaction_id IS NOT NULL
           ORDER BY transaction_at_epoch_ms, received_at_epoch_ms, id""",
    )
    fun pendingSyncTransactions(
        organizationId: String,
        outletId: String,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
           ORDER BY transaction_at_epoch_ms DESC, received_at_epoch_ms DESC, id DESC
           LIMIT :limit""",
    )
    fun recentTransactions(
        organizationId: String,
        outletId: String,
        limit: Int = 200,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND record_status IN (
               'PENDING_ACTIVATION','PENDING_CLASSIFICATION','NEEDS_REVIEW',
               'FAILED','CANCELLED','PENDING','DUPLICATE_FRAUD'
             )
           ORDER BY transaction_at_epoch_ms DESC, received_at_epoch_ms DESC, id DESC
           LIMIT :limit""",
    )
    fun reviewQueue(
        organizationId: String,
        outletId: String,
        limit: Int = 100,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT * FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId
             AND (
               REPLACE(REPLACE(REPLACE(COALESCE(emitter_phone, ''), '+', ''), ' ', ''), '-', '') LIKE '%' || :phone
               OR REPLACE(REPLACE(REPLACE(COALESCE(beneficiary_phone, ''), '+', ''), ' ', ''), '-', '') LIKE '%' || :phone
             )
           ORDER BY transaction_at_epoch_ms DESC, received_at_epoch_ms DESC
           LIMIT :limit""",
    )
    fun searchByClientPhone(
        organizationId: String,
        outletId: String,
        phone: String,
        limit: Int = 100,
    ): List<KioskoSmsTransactionEntity>

    @Query(
        """SELECT DISTINCT source_transaction_id FROM kiosko_ledger_entries
           WHERE organization_id=:organizationId AND outlet_id=:outletId""",
    )
    fun postedSourceTransactionIds(organizationId: String, outletId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertLedgerEntries(entries: List<KioskoLedgerEntryEntity>)

    @Query(
        """SELECT COALESCE(SUM(delta_xaf), 0) FROM kiosko_ledger_entries
           WHERE organization_id=:organizationId AND outlet_id=:outletId AND account=:account""",
    )
    fun sumLedgerAccount(
        organizationId: String,
        outletId: String,
        account: String,
    ): Long

    @Query(
        """SELECT * FROM kiosko_ledger_entries
           WHERE organization_id=:organizationId AND outlet_id=:outletId
           ORDER BY created_at_epoch_ms, entry_id""",
    )
    fun ledgerEntries(organizationId: String, outletId: String): List<KioskoLedgerEntryEntity>

    @Query(
        """SELECT COUNT(*) FROM kiosko_sms_transactions
           WHERE organization_id=:organizationId AND outlet_id=:outletId AND record_status=:status""",
    )
    fun countByStatus(organizationId: String, outletId: String, status: String): Int
}
