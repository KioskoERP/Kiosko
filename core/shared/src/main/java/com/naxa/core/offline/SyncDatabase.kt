package com.naxa.core.offline

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.ColumnInfo
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.naxa.core.notifications.AlertThresholdStateEntity
import com.naxa.core.notifications.LocalNotificationEntity
import com.naxa.core.notifications.LocalNotificationPreferenceEntity
import com.naxa.core.notifications.LocalNotificationRetryEntity
import com.naxa.core.notifications.NotificationDao
import com.naxa.core.briefing.BriefingDao
import com.naxa.core.briefing.BriefingPreferenceEntity
import com.naxa.core.briefing.LocalWhatsAppTemplateEntity
import com.naxa.core.briefing.BriefingSectionSnapshotEntity
import com.naxa.core.briefing.BriefingRunEntity
import com.naxa.core.subscription.SubscriptionAccessSnapshotEntity
import com.naxa.core.subscription.SubscriptionAccessSnapshotDao
import com.naxa.core.accounting.KioskoAccountingDao
import com.naxa.core.accounting.KioskoAccountingOpeningEntity
import com.naxa.core.accounting.KioskoLedgerEntryEntity
import com.naxa.core.accounting.KioskoMultiServiceOpeningEntity
import com.naxa.core.accounting.KioskoSmsOutletSettingsEntity
import com.naxa.core.accounting.KioskoSmsTransactionEntity

@Dao
interface SyncQueueDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun enqueue(row: SyncQueueEntity)

    @Query("""SELECT * FROM sync_queue
        WHERE ((status IN ('pending','retry') AND (next_attempt_at IS NULL OR next_attempt_at <= :now))
           OR (status='processing' AND processing_lease_until <= :now))
        ORDER BY created_at_device, operation_id LIMIT 1""")
    fun nextReady(now: String): SyncQueueEntity?

    @Query("""SELECT * FROM sync_queue
        WHERE organization_id=:organizationId AND outlet_id IS :outletId
          AND device_id=:deviceId AND app_key=:appKey
          AND ((status IN ('pending','retry') AND (next_attempt_at IS NULL OR next_attempt_at <= :now))
           OR (status='processing' AND processing_lease_until <= :now))
        ORDER BY created_at_device, operation_id LIMIT :limit""")
    fun selectReadyForScope(
        now: String, organizationId: String, outletId: String?, deviceId: String, appKey: String, limit: Int,
    ): List<SyncQueueEntity>

    @Query("UPDATE sync_queue SET status='processing', attempts=attempts+1, processing_lease_until=:lease WHERE operation_id IN (:ids)")
    fun markProcessing(ids: List<String>, lease: String)

    @Query("SELECT * FROM sync_queue WHERE operation_id IN (:ids) ORDER BY created_at_device, operation_id")
    fun getByIds(ids: List<String>): List<SyncQueueEntity>

    @Transaction
    fun claimBatch(now: String, leaseUntil: String, limit: Int = 50): List<SyncQueueEntity> {
        require(limit in 1..50) { "Batch size must be 1..50" }
        val first = nextReady(now) ?: return emptyList()
        val ready = selectReadyForScope(now, first.organizationId, first.outletId, first.deviceId, first.appKey, limit)
        if (ready.isEmpty()) return emptyList()
        val ids = ready.map { it.operationId }
        markProcessing(ids, leaseUntil)
        return getByIds(ids)
    }

    @Query("""UPDATE sync_queue SET status='retry', next_attempt_at=:nextAttempt,
        processing_lease_until=NULL, last_error_code=:code WHERE operation_id=:id AND status='processing'""")
    fun markRetry(id: String, nextAttempt: String, code: String)

    @Query("""UPDATE sync_queue SET status=:status, processing_lease_until=NULL,
        last_error_code=:errorCode, server_record_id=:serverRecordId, server_version=:serverVersion,
        server_created_at=:serverCreatedAt, server_payload_json=:serverPayload,
        completed_at=:completedAt WHERE operation_id=:id""")
    fun applyResult(
        id: String, status: String, errorCode: String?, serverRecordId: String?,
        serverVersion: Long?, serverCreatedAt: String?, serverPayload: String?, completedAt: String,
    )

    @Query("""SELECT EXISTS(SELECT 1 FROM sync_queue
        WHERE (status IN ('pending','retry') AND (next_attempt_at IS NULL OR next_attempt_at <= :now))
           OR (status='processing' AND processing_lease_until <= :now))""")
    fun hasReadyRows(now: String): Boolean
}

@Dao
interface LocalRecordsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putKiosko(row: KioskoRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putBootik(row: BootikRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putZipple(row: ZippleRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putNaxaServices(row: NaxaServicesRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putCotiz(row: CotizRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putLoyable(row: LoyableRecordEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putNaxaHotel(row: NaxaHotelRecordEntity)

    @Query("SELECT payload_json FROM kiosko_records WHERE id=:id") fun getKiosko(id: String): String?
    @Query("SELECT payload_json FROM bootik_records WHERE id=:id") fun getBootik(id: String): String?
    @Query("SELECT payload_json FROM zipple_records WHERE id=:id") fun getZipple(id: String): String?
    @Query("SELECT payload_json FROM naxa_services_records WHERE id=:id") fun getNaxaServices(id: String): String?
    @Query("SELECT payload_json FROM cotiz_records WHERE id=:id") fun getCotiz(id: String): String?
    @Query("SELECT payload_json FROM loyable_records WHERE id=:id") fun getLoyable(id: String): String?
    @Query("SELECT payload_json FROM naxa_hotel_records WHERE id=:id") fun getNaxaHotel(id: String): String?

    @Query("SELECT immutable_source FROM kiosko_records WHERE id=:id") fun isKioskoImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM bootik_records WHERE id=:id") fun isBootikImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM zipple_records WHERE id=:id") fun isZippleImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM naxa_services_records WHERE id=:id") fun isNaxaServicesImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM cotiz_records WHERE id=:id") fun isCotizImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM loyable_records WHERE id=:id") fun isLoyableImmutable(id: String): Boolean?
    @Query("SELECT immutable_source FROM naxa_hotel_records WHERE id=:id") fun isNaxaHotelImmutable(id: String): Boolean?

    @Query("SELECT server_version, immutable_source FROM kiosko_records WHERE id=:id") fun getKioskoState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM bootik_records WHERE id=:id") fun getBootikState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM zipple_records WHERE id=:id") fun getZippleState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM naxa_services_records WHERE id=:id") fun getNaxaServicesState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM cotiz_records WHERE id=:id") fun getCotizState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM loyable_records WHERE id=:id") fun getLoyableState(id: String): LocalRecordState?
    @Query("SELECT server_version, immutable_source FROM naxa_hotel_records WHERE id=:id") fun getNaxaHotelState(id: String): LocalRecordState?
}

data class LocalRecordState(
    @ColumnInfo(name = "server_version") val serverVersion: Long,
    @ColumnInfo(name = "immutable_source") val immutableSource: Boolean,
)

@Dao
interface SyncClockDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun saveCheckpoint(row: SyncClockCheckpointEntity)
    @Query("SELECT * FROM sync_clock_checkpoint WHERE singleton_id=1") fun getCheckpoint(): SyncClockCheckpointEntity?
    @Query("SELECT * FROM sync_clock_guard WHERE singleton_id=1") fun getGuardState(): SyncClockGuardEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertGuardState(row: SyncClockGuardEntity)
    @Update fun updateGuardState(row: SyncClockGuardEntity)
    @Transaction
    fun advanceGuardState(wallMs: Long, updatedAt: String) {
        val previous = getGuardState()
        when {
            previous == null -> insertGuardState(SyncClockGuardEntity(lastObservedWallMs = wallMs, updatedAt = updatedAt))
            wallMs > previous.lastObservedWallMs -> updateGuardState(previous.copy(lastObservedWallMs = wallMs, updatedAt = updatedAt))
        }
    }
}

@Database(
    entities = [
        SyncQueueEntity::class, SyncClockCheckpointEntity::class, SyncClockGuardEntity::class,
        KioskoRecordEntity::class, BootikRecordEntity::class, ZippleRecordEntity::class,
        NaxaServicesRecordEntity::class, CotizRecordEntity::class,
        LoyableRecordEntity::class, NaxaHotelRecordEntity::class,
        LocalNotificationEntity::class, LocalNotificationPreferenceEntity::class,
        AlertThresholdStateEntity::class, LocalNotificationRetryEntity::class,
        BriefingPreferenceEntity::class, LocalWhatsAppTemplateEntity::class,
        BriefingSectionSnapshotEntity::class, BriefingRunEntity::class,
        SubscriptionAccessSnapshotEntity::class,
        KioskoSmsOutletSettingsEntity::class, KioskoAccountingOpeningEntity::class,
        KioskoSmsTransactionEntity::class, KioskoLedgerEntryEntity::class,
        KioskoMultiServiceOpeningEntity::class,
    ],
    version = 11,
    exportSchema = false,
)
abstract class KioskoOfflineDatabase : RoomDatabase() {
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun localRecordsDao(): LocalRecordsDao
    abstract fun syncClockDao(): SyncClockDao
    abstract fun notificationDao(): NotificationDao
    abstract fun briefingDao(): BriefingDao
    abstract fun subscriptionAccessSnapshotDao(): SubscriptionAccessSnapshotDao
    abstract fun kioskoAccountingDao(): KioskoAccountingDao

    companion object {
        const val FILE_NAME = "kiosko_offline.db"
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS local_notifications (id TEXT NOT NULL PRIMARY KEY, user_id TEXT NOT NULL, app_key TEXT NOT NULL, event_key TEXT NOT NULL, category TEXT NOT NULL, title_key TEXT NOT NULL, body_key TEXT NOT NULL, action_key TEXT, action_payload_json TEXT NOT NULL, critical INTEGER NOT NULL, source TEXT NOT NULL, created_at TEXT NOT NULL, read_at TEXT, action_done_at TEXT)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_local_notifications_user_id_app_key_event_key ON local_notifications(user_id, app_key, event_key)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_local_notifications_created_at ON local_notifications(created_at)")
                db.execSQL("CREATE TABLE IF NOT EXISTS local_notification_preferences (user_id TEXT NOT NULL, app_key TEXT NOT NULL, category TEXT NOT NULL, enabled INTEGER NOT NULL, quiet_hours_start TEXT, quiet_hours_end TEXT, quiet_hours_timezone TEXT NOT NULL, updated_at INTEGER NOT NULL, pending_sync INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(user_id, app_key, category))")
                db.execSQL("CREATE TABLE IF NOT EXISTS alert_threshold_state (metric_key TEXT NOT NULL PRIMARY KEY, active INTEGER NOT NULL, rearm_sequence INTEGER NOT NULL, updated_at TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS notification_retry_queue (notification_id TEXT NOT NULL PRIMARY KEY, next_attempt_at TEXT NOT NULL, attempts INTEGER NOT NULL, status TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_notification_retry_queue_next_attempt_at_status ON notification_retry_queue(next_attempt_at, status)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS briefing_preferences_local (user_id TEXT NOT NULL, app_key TEXT NOT NULL, morning_enabled INTEGER NOT NULL, morning_time TEXT NOT NULL, evening_enabled INTEGER NOT NULL, evening_time TEXT NOT NULL, timezone TEXT NOT NULL, locale TEXT NOT NULL, updated_at_epoch_ms INTEGER NOT NULL, pending_sync INTEGER NOT NULL, PRIMARY KEY(user_id, app_key))")
                db.execSQL("CREATE TABLE IF NOT EXISTS whatsapp_templates_local (user_id TEXT NOT NULL, app_key TEXT NOT NULL, template_key TEXT NOT NULL, locale TEXT NOT NULL, body_template TEXT NOT NULL, updated_at_epoch_ms INTEGER NOT NULL, pending_sync INTEGER NOT NULL, PRIMARY KEY(user_id, app_key, template_key, locale))")
                db.execSQL("CREATE TABLE IF NOT EXISTS briefing_sections_local (user_id TEXT NOT NULL, app_key TEXT NOT NULL, section_key TEXT NOT NULL, category TEXT NOT NULL, title_key TEXT NOT NULL, items_json TEXT NOT NULL, section_order INTEGER NOT NULL, updated_at_epoch_ms INTEGER NOT NULL, PRIMARY KEY(user_id, app_key, section_key))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_briefing_sections_local_user_id_app_key_section_order ON briefing_sections_local(user_id, app_key, section_order)")
                db.execSQL("CREATE TABLE IF NOT EXISTS briefing_runs_local (run_key TEXT NOT NULL PRIMARY KEY, user_id TEXT NOT NULL, app_key TEXT NOT NULL, kind TEXT NOT NULL, local_date TEXT NOT NULL, state TEXT NOT NULL, lease_until_epoch_ms INTEGER NOT NULL, completed_at_epoch_ms INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_briefing_runs_local_user_id_app_key_local_date ON briefing_runs_local(user_id, app_key, local_date)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS subscription_access_snapshot (app_key TEXT NOT NULL PRIMARY KEY, subscription_id TEXT NOT NULL, status TEXT NOT NULL, starts_at_epoch_ms INTEGER NOT NULL, expires_at_epoch_ms INTEGER NOT NULL, grace_days INTEGER NOT NULL CHECK(grace_days BETWEEN 0 AND 90), capture_limit_days INTEGER NOT NULL DEFAULT 60 CHECK(capture_limit_days BETWEEN 0 AND 60), provisional_access_until_epoch_ms INTEGER, last_observed_wall_ms INTEGER, refreshed_at_epoch_ms INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscription_access_snapshot_subscription_id ON subscription_access_snapshot(subscription_id)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS kiosko_sms_outlet_settings (organization_id TEXT NOT NULL, outlet_id TEXT NOT NULL, commercial_phone TEXT NOT NULL, commercial_account_name TEXT NOT NULL, sms_consent_at_epoch_ms INTEGER NOT NULL, updated_at_epoch_ms INTEGER NOT NULL, PRIMARY KEY(organization_id, outlet_id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS kiosko_accounting_openings (organization_id TEXT NOT NULL, outlet_id TEXT NOT NULL, accounting_started_at_epoch_ms INTEGER NOT NULL, opening_om_xaf INTEGER NOT NULL, opening_cash_xaf INTEGER NOT NULL, opening_commission_xaf INTEGER NOT NULL, created_by_user_id TEXT NOT NULL, created_at_epoch_ms INTEGER NOT NULL, PRIMARY KEY(organization_id, outlet_id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS kiosko_sms_transactions (id TEXT NOT NULL PRIMARY KEY, organization_id TEXT NOT NULL, outlet_id TEXT NOT NULL, provider_code TEXT NOT NULL, sender_address TEXT NOT NULL, transaction_id TEXT, transaction_at_epoch_ms INTEGER NOT NULL, received_at_epoch_ms INTEGER NOT NULL, operation_label TEXT, source_status TEXT, record_status TEXT NOT NULL, issue_code TEXT, identity_outcome TEXT, accounting_kind TEXT, emitter_phone TEXT, emitter_name TEXT, beneficiary_phone TEXT, beneficiary_name TEXT, amount_xaf INTEGER, client_fee_xaf INTEGER, commission_xaf INTEGER, is_duplicate INTEGER NOT NULL, is_imported INTEGER NOT NULL, is_historical INTEGER NOT NULL, count_for_balances INTEGER NOT NULL, parser_version INTEGER NOT NULL, created_at_epoch_ms INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kiosko_sms_transactions_organization_id_outlet_id_provider_code_transaction_id ON kiosko_sms_transactions(organization_id, outlet_id, provider_code, transaction_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kiosko_sms_transactions_organization_id_outlet_id_transaction_at_epoch_ms ON kiosko_sms_transactions(organization_id, outlet_id, transaction_at_epoch_ms)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kiosko_sms_transactions_organization_id_outlet_id_record_status ON kiosko_sms_transactions(organization_id, outlet_id, record_status)")
                db.execSQL("CREATE TABLE IF NOT EXISTS kiosko_ledger_entries (entry_id TEXT NOT NULL PRIMARY KEY, organization_id TEXT NOT NULL, outlet_id TEXT NOT NULL, source_transaction_id TEXT NOT NULL, transaction_id TEXT NOT NULL, account TEXT NOT NULL, delta_xaf INTEGER NOT NULL, created_at_epoch_ms INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kiosko_ledger_entries_organization_id_outlet_id_source_transaction_id ON kiosko_ledger_entries(organization_id, outlet_id, source_transaction_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kiosko_ledger_entries_organization_id_outlet_id_account ON kiosko_ledger_entries(organization_id, outlet_id, account)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_kiosko_ledger_entries_source_transaction_id_account ON kiosko_ledger_entries(source_transaction_id, account)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kiosko_sms_transactions ADD COLUMN sync_enqueued INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kiosko_sms_outlet_settings ADD COLUMN history_import_completed_at_epoch_ms INTEGER")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kiosko_sms_transactions ADD COLUMN balance_after_xaf TEXT")
            }
        }
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kiosko_sms_outlet_settings ADD COLUMN history_imported_through_epoch_ms INTEGER")
            }
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kiosko_sms_outlet_settings ADD COLUMN server_recovery_cursor TEXT")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS kiosko_multi_service_openings (organization_id TEXT NOT NULL, outlet_id TEXT NOT NULL, account_code TEXT NOT NULL, opening_xaf INTEGER NOT NULL CHECK(opening_xaf >= 0), created_by_user_id TEXT NOT NULL, created_at_epoch_ms INTEGER NOT NULL, PRIMARY KEY(organization_id, outlet_id, account_code))")
            }
        }
    }
}

/** Stores a domain record and its outbox command in the same SQLite transaction. */
class OfflineWriteRepository(
    context: android.content.Context,
    private val database: KioskoOfflineDatabase,
) {
    private val appContext = context.applicationContext

    fun write(appKey: String, record: LocalRecord, operation: SyncQueueEntity) {
        require(appKey == operation.appKey) { "Record and outbox app keys differ" }
        require(record.id == operation.entityLocalId) { "Record and outbox IDs differ" }
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        SyncPayloadSafety.requireSafe(operation.payloadJson)
        SyncPayloadSafety.requireSafe(record.payloadJson)
        val incomingImmutable = record.immutableSource || record.entityType.lowercase() in setOf("sms_transaction", "sms_import", "sms_ledger_entry")
        require(!incomingImmutable || operation.operationType == "insert") {
            "SMS-derived source rows are created once and remain append-only"
        }
        database.runInTransaction {
            val dao = database.localRecordsDao()
            val existing = when (appKey) {
                "kiosko" -> dao.getKioskoState(record.id)
                "bootik" -> dao.getBootikState(record.id)
                "zipple" -> dao.getZippleState(record.id)
                "naxa_services" -> dao.getNaxaServicesState(record.id)
                "cotiz" -> dao.getCotizState(record.id)
                "loyable" -> dao.getLoyableState(record.id)
                "naxa_hotel" -> dao.getNaxaHotelState(record.id)
                else -> null
            }
            when (operation.operationType) {
                "insert" -> require(existing == null) { "A local record with this ID already exists" }
                "update", "delete" -> {
                    require(existing != null) { "Cannot mutate a local record that does not exist" }
                    require(!existing.immutableSource) { "SMS-derived source rows are immutable; append a correction" }
                    require(operation.baseServerVersion == existing.serverVersion) {
                        "Local base version is stale; reload the record before editing"
                    }
                }
                "append_correction" -> {
                    require(existing == null) { "A correction is a new append-only record" }
                    val targetId = requireNotNull(operation.correctionOf) { "Correction target is required" }
                    val target = when (appKey) {
                        "kiosko" -> dao.getKioskoState(targetId)
                        "bootik" -> dao.getBootikState(targetId)
                        "zipple" -> dao.getZippleState(targetId)
                        "naxa_services" -> dao.getNaxaServicesState(targetId)
                        "cotiz" -> dao.getCotizState(targetId)
                        "loyable" -> dao.getLoyableState(targetId)
                        "naxa_hotel" -> dao.getNaxaHotelState(targetId)
                        else -> null
                    }
                    require(target?.immutableSource == true) { "A correction must target an immutable source row" }
                    require(!operation.correctionReason.isNullOrBlank()) { "A correction reason is mandatory" }
                }
                else -> error("Unsupported sync operation type")
            }
            val row = record
            when (appKey) {
                "kiosko" -> database.localRecordsDao().putKiosko(row.toKiosko())
                "bootik" -> database.localRecordsDao().putBootik(row.toBootik())
                "zipple" -> database.localRecordsDao().putZipple(row.toZipple())
                "naxa_services" -> database.localRecordsDao().putNaxaServices(row.toNaxaServices())
                "cotiz" -> database.localRecordsDao().putCotiz(row.toCotiz())
                "loyable" -> database.localRecordsDao().putLoyable(row.toLoyable())
                "naxa_hotel" -> database.localRecordsDao().putNaxaHotel(row.toNaxaHotel())
            }
            database.syncQueueDao().enqueue(operation)
        }
        // The outbox row is committed before scheduling; process death cannot lose the operation.
        SyncScheduler.schedule(appContext)
    }
}

data class LocalRecord(
    val id: String, val organizationId: String, val outletId: String?,
    val entityType: String, val payloadJson: String, val updatedAt: String,
    val serverVersion: Long = 0, val serverCreatedAt: String? = null,
    val deletedAt: String? = null, val immutableSource: Boolean = false,
) {
    private val sourceIsImmutable: Boolean get() = immutableSource || entityType.lowercase() in setOf("sms_transaction", "sms_import", "sms_ledger_entry")
    fun toKiosko() = KioskoRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toBootik() = BootikRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toZipple() = ZippleRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toNaxaServices() = NaxaServicesRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toCotiz() = CotizRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toLoyable() = LoyableRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
    fun toNaxaHotel() = NaxaHotelRecordEntity(id,organizationId,outletId,entityType,payloadJson,serverVersion,serverCreatedAt,updatedAt,deletedAt,sourceIsImmutable)
}


object KioskoOfflineDatabaseFactory {
    fun open(context: android.content.Context): KioskoOfflineDatabase {
        val appContext = context.applicationContext
        val databaseFile = appContext.getDatabasePath(KioskoOfflineDatabase.FILE_NAME)
        val encryptedFactory = EncryptedDatabaseSupport.openHelperFactory(appContext, databaseFile)
        return androidx.room.Room.databaseBuilder(
            appContext,
            KioskoOfflineDatabase::class.java,
            KioskoOfflineDatabase.FILE_NAME,
        )
            .openHelperFactory(encryptedFactory)
            .addMigrations(
                KioskoOfflineDatabase.MIGRATION_1_2,
                KioskoOfflineDatabase.MIGRATION_2_3,
                KioskoOfflineDatabase.MIGRATION_3_4,
                KioskoOfflineDatabase.MIGRATION_4_5,
                KioskoOfflineDatabase.MIGRATION_5_6,
                KioskoOfflineDatabase.MIGRATION_6_7,
                KioskoOfflineDatabase.MIGRATION_7_8,
                KioskoOfflineDatabase.MIGRATION_8_9,
                KioskoOfflineDatabase.MIGRATION_9_10,
                KioskoOfflineDatabase.MIGRATION_10_11,
            )
            .build()
            .also { database ->
                // Force the encrypted open now: do not allow callers to use a plaintext fallback.
                database.openHelper.writableDatabase
            }
    }
}
