package com.naxa.core.offline

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.naxa.core.accounting.KioskoAccountingEngine
import com.naxa.core.accounting.KioskoAccountingOpeningEntity
import com.naxa.core.accounting.KioskoAccountingOperation
import com.naxa.core.accounting.KioskoBalances
import com.naxa.core.accounting.KioskoLedgerAccount
import com.naxa.core.accounting.KioskoLedgerEntry
import com.naxa.core.accounting.KioskoLedgerEntryEntity
import com.naxa.core.accounting.KioskoMultiServiceOpeningEntity
import com.naxa.core.accounting.KioskoMultiServiceAccountingEngine
import com.naxa.core.accounting.KioskoMultiServiceBalances
import com.naxa.core.accounting.KioskoMultiServiceOperation
import com.naxa.core.accounting.KioskoMultiServiceOperationType
import com.naxa.core.accounting.KioskoMultiServiceStatus
import com.naxa.core.accounting.KioskoPostingResult
import com.naxa.core.accounting.KioskoSmsOutletSettingsEntity
import com.naxa.core.accounting.KioskoSmsTransactionEntity
import com.naxa.core.sms.KioskoOrangeMoneyClassificationResolver
import com.naxa.core.sms.KioskoOrangeMoneyClassificationResult
import com.naxa.core.sms.KioskoOrangeMoneyOperationLabel
import com.naxa.core.sms.KioskoOrangeMoneyParseResult
import com.naxa.core.sms.KioskoOrangeMoneySmsParser
import com.naxa.core.sms.KioskoOrangeMoneyTransactionStatus
import com.naxa.core.sms.KioskoOutletSmsIdentity
import com.naxa.core.sms.KioskoOutletSmsIdentityMatcher
import com.naxa.core.sms.KioskoOutletSmsIdentityOutcome
import com.naxa.core.sms.KioskoSmsParty
import com.naxa.core.sms.KioskoSmsServiceCatalog
import com.naxa.core.sms.KioskoSmsService
import com.naxa.core.sms.KioskoSmsAiRoutingPolicy
import com.naxa.core.sms.KioskoSmsAiRoute
import com.naxa.core.sms.KioskoSmsOperationCode
import com.naxa.core.sms.KioskoMtnMobileMoneySmsParser
import java.time.ZoneId
import com.naxa.core.security.KioskoAuthSession
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

private fun JSONObject.optNullableString(name: String): String? =
    if (!has(name) || isNull(name)) null else optString(name).takeIf { it.isNotBlank() && it != "null" }

private fun JSONObject.optNullableLong(name: String): Long? =
    if (!has(name) || isNull(name)) null else optLong(name)

data class KioskoCapturedSms(
    val senderAddress: String,
    val body: String,
    val transactionAtEpochMs: Long,
    val receivedAtEpochMs: Long,
    val imported: Boolean,
    val sourceMessageId: String? = null,
)

enum class KioskoSmsIntakeOutcome {
    IGNORED_NON_SERVICE,
    STORED_FOR_REVIEW,
    STORED_PENDING_ACTIVATION,
    STORED_HISTORICAL,
    POSTED,
    STORED_NON_CONFIRMED,
    DUPLICATE_FRAUD,
    ALREADY_IMPORTED,
    NOT_CONFIGURED,
    CONSENT_REVOKED,
}

data class KioskoSmsImportSummary(
    val scanned: Int,
    val acceptedCandidates: Int,
    val ignored: Int,
    val stored: Int,
    val duplicates: Int,
    val needsReview: Int,
)

/**
 * Local OrangeMoney intake. Raw message bodies are consumed only in memory, parsed, and hashed
 * for an idempotent local event ID; neither the body nor its digest is put in the outbox payload.
 */
class KioskoSmsAccountingRepository(
    private val context: Context,
    private val database: KioskoOfflineDatabase,
) {
    private val appContext = context.applicationContext
    private val dao get() = database.kioskoAccountingDao()

    fun hasSmsPermissions(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun configureOutlet(
        session: KioskoAuthSession,
        commercialPhone: String,
        commercialAccountName: String,
        consentedAtEpochMs: Long,
    ) {
        requireKioskoSession(session)
        requireManagementRole(session)
        require(consentedAtEpochMs > 0L) { "An explicit SMS consent timestamp is required" }
        require(dao.getOpening(session.organizationId, session.outletId) == null) {
            "The commercial SMS identity is locked after accounting activation; use an audited change procedure"
        }
        require(commercialPhone.filter(Char::isDigit).length >= 9) { "A valid Orange Money commercial number is required" }
        require(commercialAccountName.isNotBlank()) { "The Orange Money account name is required" }
        require(hasSmsPermissions()) { "SMS permissions must be granted after explicit user consent" }

        dao.saveOutletSettings(
            KioskoSmsOutletSettingsEntity(
                organizationId = session.organizationId,
                outletId = session.outletId,
                commercialPhone = commercialPhone.trim(),
                commercialAccountName = commercialAccountName.trim(),
                smsConsentAtEpochMs = consentedAtEpochMs,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun revokeSmsConsent(session: KioskoAuthSession) {
        requireKioskoSession(session)
        val settings = dao.getOutletSettings(session.organizationId, session.outletId) ?: return
        dao.updateOutletSettings(
            settings.copy(
                smsConsentAtEpochMs = 0L,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun regrantSmsConsent(session: KioskoAuthSession) {
        requireKioskoSession(session)
        require(hasSmsPermissions()) { "Both SMS permissions must be granted before restoring consent" }
        val settings = requireNotNull(dao.getOutletSettings(session.organizationId, session.outletId)) {
            "Configure the OrangeMoney point-of-sale identity before restoring consent"
        }
        dao.updateOutletSettings(
            settings.copy(
                smsConsentAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Reads historical SMS in cursor order and retains local service candidates.
     * Only exact confirmed sender IDs are treated as official; inferred formats remain review-only.
     * The body is never persisted or sent to the server.
     */
    suspend fun importExistingMessages(
        session: KioskoAuthSession,
        onProgress: (scanned: Int, stored: Int) -> Unit = { _, _ -> },
    ): KioskoSmsImportSummary {
        requireKioskoSession(session)
        requireManagementRole(session)
        require(ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            "READ_SMS permission is required for historical import"
        }
        val initialSettings = requireNotNull(dao.getOutletSettings(session.organizationId, session.outletId)) {
            "The point-of-sale SMS identity and consent must be saved before import"
        }
        require(initialSettings.smsConsentAtEpochMs > 0L) {
            "An active SMS consent is required before importing the inbox"
        }

        // Re-read a seven-day overlap before the latest known cursor. This catches delayed
        // inbox rows while deterministic event IDs make the overlap idempotent.
        val resumeCursor = maxOf(
            initialSettings.historyImportedThroughEpochMs ?: 0L,
            session.smsImportSinceEpochMs,
        ).coerceAtLeast(0L)
        val importFromEpochMs = if (resumeCursor > 0L) {
            (resumeCursor - SMS_IMPORT_OVERLAP_MS).coerceAtLeast(0L)
        } else null

        var scanned = 0
        var accepted = 0
        var ignored = 0
        var stored = 0
        var duplicates = 0
        var needsReview = 0
        var maxCandidateDateEpochMs = initialSettings.historyImportedThroughEpochMs ?: 0L

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
        )
        appContext.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            importFromEpochMs?.let { "${Telephony.Sms.DATE} >= ?" },
            importFromEpochMs?.let { arrayOf(it.toString()) },
            "${Telephony.Sms.DATE} ASC",
        )?.use { cursor ->
            val sourceIdIndex = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addressIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (cursor.moveToNext()) {
                scanned++
                val sender = cursor.getString(addressIndex).orEmpty()
                val body = cursor.getString(bodyIndex).orEmpty()
                val date = cursor.getLong(dateIndex)
                if (!KioskoSmsServiceCatalog.isServiceCandidate(sender, body) || body.isBlank() || date <= 0L) {
                    ignored++
                    continue
                }
                maxCandidateDateEpochMs = maxOf(maxCandidateDateEpochMs, date)
                accepted++
                val captureOutcome = capture(
                    session = session,
                    captured = KioskoCapturedSms(
                        senderAddress = sender,
                        body = body,
                        transactionAtEpochMs = date,
                        receivedAtEpochMs = date,
                        imported = true,
                        sourceMessageId = cursor.getLong(sourceIdIndex).toString(),
                    ),
                )
                if (captureOutcome == KioskoSmsIntakeOutcome.CONSENT_REVOKED ||
                    captureOutcome == KioskoSmsIntakeOutcome.NOT_CONFIGURED
                ) {
                    throw SecurityException("SMS consent was revoked during import; the import was not marked complete")
                }
                when (captureOutcome) {
                    KioskoSmsIntakeOutcome.DUPLICATE_FRAUD -> { stored++; duplicates++ }
                    KioskoSmsIntakeOutcome.STORED_FOR_REVIEW -> { stored++; needsReview++ }
                    KioskoSmsIntakeOutcome.IGNORED_NON_SERVICE -> ignored++
                    KioskoSmsIntakeOutcome.ALREADY_IMPORTED -> Unit
                    else -> stored++
                }
                if (scanned % 100 == 0) onProgress(scanned, stored)
            }
        } ?: error("Unable to read the Android SMS inbox")

        database.withTransaction {
            val latestSettings = requireNotNull(
                dao.getOutletSettings(session.organizationId, session.outletId),
            ) { "The point-of-sale SMS identity was removed during import" }
            require(latestSettings.smsConsentAtEpochMs > 0L && hasSmsPermissions()) {
                "SMS consent or permissions were revoked before the import could be completed"
            }
            val completedAt = System.currentTimeMillis()
            dao.updateOutletSettings(
                latestSettings.copy(
                    historyImportCompletedAtEpochMs = completedAt,
                    historyImportedThroughEpochMs = maxOf(
                        latestSettings.historyImportedThroughEpochMs ?: 0L,
                        maxCandidateDateEpochMs,
                    ).takeIf { it > 0L },
                    updatedAtEpochMs = completedAt,
                ),
            )
        }
        onProgress(scanned, stored)
        return KioskoSmsImportSummary(
            scanned, accepted, ignored, stored, duplicates, needsReview,
        )
    }

    /**
     * Opens the accounting period exactly once, after historical import and reconciliation.
     * Existing messages are processed chronologically: pre-cutoff rows remain historical;
     * rows dated at/after cutoff are classified and posted once.
     */
    suspend fun activateAccounting(
        session: KioskoAuthSession,
        startedAtEpochMs: Long,
        openingOmXaf: Long,
        openingCashXaf: Long,
        openingCommissionXaf: Long,
        openingOtherAccounts: Map<String, Long> = emptyMap(),
    ) {
        requireKioskoSession(session)
        requireManagementRole(session)
        require(startedAtEpochMs > 0L && startedAtEpochMs <= System.currentTimeMillis()) {
            "The accounting cut-off must be a confirmed point in time"
        }
        require(openingOmXaf >= 0L && openingCashXaf >= 0L && openingCommissionXaf >= 0L) {
            "Opening balances cannot be negative"
        }
        require(openingOtherAccounts.all { (account, amount) ->
            KioskoMultiServiceBalances.isValidAccountCode(account) &&
                account !in setOf("OM_FLOAT", "CASH_STOCK", "COMMISSION") && amount >= 0L
        }) { "Additional opening accounts must be valid, non-core account codes with non-negative XAF balances" }

        var shouldScheduleSync = false
        database.withTransaction {
            val currentSettings = requireNotNull(
                dao.getOutletSettings(session.organizationId, session.outletId),
            ) { "Configure and import the OrangeMoney SMS history before opening the accounts" }
            require(currentSettings.historyImportCompletedAtEpochMs != null) {
                "Complete the historical SMS import before opening the accounting period"
            }
            require(currentSettings.smsConsentAtEpochMs > 0L && hasSmsPermissions()) {
                "Current SMS consent and READ_SMS/RECEIVE_SMS permissions are required to open automated accounting"
            }
            val createdAt = System.currentTimeMillis()
            dao.createOpening(
                KioskoAccountingOpeningEntity(
                    organizationId = session.organizationId,
                    outletId = session.outletId,
                    accountingStartedAtEpochMs = startedAtEpochMs,
                    openingOmXaf = openingOmXaf,
                    openingCashXaf = openingCashXaf,
                    openingCommissionXaf = openingCommissionXaf,
                    createdByUserId = session.userId,
                    createdAtEpochMs = createdAt,
                ),
            )
            if (openingOtherAccounts.isNotEmpty()) {
                dao.insertMultiServiceOpenings(
                    openingOtherAccounts.toSortedMap().map { (accountCode, amountXaf) ->
                        KioskoMultiServiceOpeningEntity(
                            organizationId = session.organizationId,
                            outletId = session.outletId,
                            accountCode = accountCode,
                            openingXaf = amountXaf,
                            createdByUserId = session.userId,
                            createdAtEpochMs = createdAt,
                        )
                    },
                )
            }
            queueAccountingOpening(
                session,
                requireNotNull(dao.getOpening(session.organizationId, session.outletId)),
            )
            shouldScheduleSync = true

            dao.pendingActivationTransactions(session.organizationId, session.outletId).forEach { pending ->
                val finalized = finalizePendingTransaction(
                    session = session,
                    settings = currentSettings,
                    opening = requireNotNull(dao.getOpening(session.organizationId, session.outletId)),
                    transaction = pending,
                )
                dao.updateSmsTransaction(finalized)
            }

            // Also queue duplicates captured during import/setup; they remain visible locally
            // and the server independently confirms the canonical transaction-ID conflict.
            dao.pendingSyncTransactions(session.organizationId, session.outletId).forEach { pending ->
                enqueueStructuredTransaction(session, pending)
                shouldScheduleSync = true
            }
            dao.pendingSyncReviewTransactions(session.organizationId, session.outletId).forEach { pending ->
                enqueueReviewEvent(session, pending)
                shouldScheduleSync = true
            }
        }
        if (shouldScheduleSync) SyncScheduler.schedule(appContext)
    }

    suspend fun captureIncomingMessage(
        session: KioskoAuthSession,
        senderAddress: String,
        body: String,
        receivedAtEpochMs: Long = System.currentTimeMillis(),
        sourceMessageId: String? = null,
    ): KioskoSmsIntakeOutcome {
        requireKioskoSession(session)
        require(KioskoSmsServiceCatalog.isServiceCandidate(senderAddress, body)) {
            "Only operational-service SMS candidates are processed"
        }
        if (!hasSmsPermissions()) return KioskoSmsIntakeOutcome.CONSENT_REVOKED
        var shouldScheduleSync = false
        val outcome = database.withTransaction {
            val settings = dao.getOutletSettings(session.organizationId, session.outletId)
                ?: return@withTransaction KioskoSmsIntakeOutcome.NOT_CONFIGURED
            if (settings.smsConsentAtEpochMs <= 0L || !hasSmsPermissions()) {
                return@withTransaction KioskoSmsIntakeOutcome.CONSENT_REVOKED
            }
            val opening = dao.getOpening(session.organizationId, session.outletId)
            val transaction = parseToEntity(
                session = session,
                settings = settings,
                captured = KioskoCapturedSms(
                    senderAddress = senderAddress,
                    body = body,
                    transactionAtEpochMs = receivedAtEpochMs,
                    receivedAtEpochMs = receivedAtEpochMs,
                    imported = false,
                    sourceMessageId = sourceMessageId,
                ),
                opening = opening,
            ) ?: return@withTransaction KioskoSmsIntakeOutcome.IGNORED_NON_SERVICE

            val inserted = dao.insertSmsTransaction(transaction)
            if (inserted == -1L) return@withTransaction KioskoSmsIntakeOutcome.ALREADY_IMPORTED

            val canonicalDuplicate = transaction.transactionId?.let {
                dao.findCanonicalTransaction(session.organizationId, session.outletId, transaction.providerCode, it, transaction.id)
            } != null

            val finalized = when {
                canonicalDuplicate -> transaction.copy(
                    recordStatus = STATUS_DUPLICATE_FRAUD,
                    issueCode = "DUPLICATE_TRANSACTION_ID",
                    isDuplicate = true,
                    countForBalances = false,
                )
                opening == null -> transaction.copy(
                    recordStatus = STATUS_PENDING_ACTIVATION,
                    isHistorical = false,
                    countForBalances = false,
                )
                else -> finalizePendingTransaction(session, settings, opening, transaction)
            }
            if (finalized != transaction) dao.updateSmsTransaction(finalized)

            if (opening != null) {
                if (finalized.transactionId != null) {
                    enqueueStructuredTransaction(session, finalized)
                } else {
                    enqueueReviewEvent(session, finalized)
                }
                shouldScheduleSync = true
            }
            outcomeFor(finalized)
        }
        if (shouldScheduleSync) SyncScheduler.schedule(appContext)
        return outcome
    }

    suspend fun outletSettings(session: KioskoAuthSession): KioskoSmsOutletSettingsEntity? {
        requireKioskoSession(session)
        return dao.getOutletSettings(session.organizationId, session.outletId)
    }

    suspend fun currentBalances(session: KioskoAuthSession): KioskoBalances? {
        requireKioskoSession(session)
        var shouldScheduleSync = false
        val opening = database.withTransaction {
            val current = dao.getOpening(session.organizationId, session.outletId) ?: return@withTransaction null
            shouldScheduleSync = queueAccountingOpening(session, current)
            current
        } ?: return null
        if (shouldScheduleSync) SyncScheduler.schedule(appContext)
        return balancesFor(opening)
    }

    suspend fun currentAccountBalances(session: KioskoAuthSession): Map<String, Long> {
        requireKioskoSession(session)
        val opening = dao.getOpening(session.organizationId, session.outletId) ?: return emptyMap()
        return multiServiceBalancesFor(opening).amounts
    }

    suspend fun serverRecoveryCursor(session: KioskoAuthSession): String? {
        requireKioskoSession(session)
        return dao.getOutletSettings(session.organizationId, session.outletId)?.serverRecoveryCursor
    }

    suspend fun saveServerRecoveryCursor(session: KioskoAuthSession, cursor: String?) {
        requireKioskoSession(session)
        val settings = dao.getOutletSettings(session.organizationId, session.outletId) ?: return
        dao.updateOutletSettings(
            settings.copy(
                serverRecoveryCursor = cursor,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Merge authoritative Kiosko records synchronized by another registered device.
     * Source transactions and opening rows remain immutable; existing local rows always win
     * unless absent, and server versions are retained in the shared offline-record index.
     */
    suspend fun restoreSynchronizedDocuments(
        session: KioskoAuthSession,
        documents: List<JSONObject>,
    ): Int {
        requireKioskoSession(session)
        var restored = 0
        database.withTransaction {
            documents.forEach { document ->
                val documentId = document.optString("id").takeIf { it.isNotBlank() } ?: return@forEach
                val entityType = document.optString("entity_type")
                val payload = document.optJSONObject("payload") ?: return@forEach
                val serverVersion = document.optLong("server_version", 1L).coerceAtLeast(1L)
                val serverCreatedAt = document.optString("server_created_at")
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: Instant.now().toString()
                val updatedAt = serverCreatedAt

                when (entityType) {
                    "accounting_opening" -> {
                        val opening = KioskoAccountingOpeningEntity(
                            organizationId = session.organizationId,
                            outletId = session.outletId,
                            accountingStartedAtEpochMs = payload.optLong("accounting_started_at_epoch_ms"),
                            openingOmXaf = payload.optLong("opening_om_xaf"),
                            openingCashXaf = payload.optLong("opening_cash_xaf"),
                            openingCommissionXaf = payload.optLong("opening_commission_xaf"),
                            createdByUserId = payload.optString("created_by_user_id"),
                            createdAtEpochMs = payload.optLong("created_at_epoch_ms"),
                        )
                        require(opening.accountingStartedAtEpochMs > 0L && opening.createdByUserId.isNotBlank()) {
                            "Server accounting opening is malformed"
                        }
                        val existingOpening = dao.getOpening(session.organizationId, session.outletId)
                        if (existingOpening == null) {
                            dao.createOpening(opening)
                        } else {
                            require(
                                existingOpening.accountingStartedAtEpochMs == opening.accountingStartedAtEpochMs &&
                                    existingOpening.openingOmXaf == opening.openingOmXaf &&
                                    existingOpening.openingCashXaf == opening.openingCashXaf &&
                                    existingOpening.openingCommissionXaf == opening.openingCommissionXaf
                            ) { "Local and server accounting openings differ; manual reconciliation is required" }
                        }

                        val multiOpenings = payload.optJSONArray("multi_service_openings") ?: JSONArray()
                        for (index in 0 until multiOpenings.length()) {
                            val item = multiOpenings.optJSONObject(index) ?: continue
                            val accountCode = item.optString("account_code")
                            val amount = item.optLong("opening_xaf", -1L)
                            require(KioskoMultiServiceBalances.isValidAccountCode(accountCode) &&
                                accountCode !in setOf("OM_FLOAT", "CASH_STOCK", "COMMISSION") && amount >= 0L) {
                                "Server multi-service opening is malformed"
                            }
                            val existingMulti = dao.multiServiceOpening(session.organizationId, session.outletId, accountCode)
                            if (existingMulti == null) {
                                dao.insertMultiServiceOpening(
                                    KioskoMultiServiceOpeningEntity(
                                        organizationId = session.organizationId,
                                        outletId = session.outletId,
                                        accountCode = accountCode,
                                        openingXaf = amount,
                                        createdByUserId = item.optString("created_by_user_id").ifBlank { opening.createdByUserId },
                                        createdAtEpochMs = item.optLong("created_at_epoch_ms", opening.createdAtEpochMs),
                                    ),
                                )
                            } else {
                                require(existingMulti.openingXaf == amount) {
                                    "Local and server multi-service openings differ; manual reconciliation is required"
                                }
                            }
                        }

                        val commercialPhone = payload.optString("commercial_phone").takeIf { it.isNotBlank() && it != "null" }
                        val commercialName = payload.optString("commercial_account_name").takeIf { it.isNotBlank() && it != "null" }
                        if (dao.getOutletSettings(session.organizationId, session.outletId) == null &&
                            commercialPhone != null && commercialName != null
                        ) {
                            dao.saveOutletSettings(
                                KioskoSmsOutletSettingsEntity(
                                    organizationId = session.organizationId,
                                    outletId = session.outletId,
                                    commercialPhone = commercialPhone,
                                    commercialAccountName = commercialName,
                                    // Each physical device must receive fresh, explicit SMS consent.
                                    smsConsentAtEpochMs = 0L,
                                    updatedAtEpochMs = System.currentTimeMillis(),
                                    historyImportCompletedAtEpochMs = null,
                                    historyImportedThroughEpochMs = session.smsImportSinceEpochMs.takeIf { it > 0L },
                                ),
                            )
                        }
                        database.localRecordsDao().putKiosko(
                            KioskoRecordEntity(
                                id = documentId,
                                organizationId = session.organizationId,
                                outletId = session.outletId,
                                entityType = entityType,
                                payloadJson = payload.toString(),
                                serverVersion = serverVersion,
                                serverCreatedAt = serverCreatedAt,
                                updatedAt = updatedAt,
                                immutableSource = true,
                            ),
                        )
                        restored++
                    }

                    "sms_transaction" -> {
                        val transactionId = payload.optString("transaction_id").takeIf { it.isNotBlank() && it != "null" }
                            ?: return@forEach
                        val receivedAt = payload.optLong("received_at_epoch_ms").takeIf { it > 0L }
                            ?: Instant.parse(serverCreatedAt).toEpochMilli()
                        val providerCode = payload.optString("provider_code").ifBlank { "unknown" }
                        val transaction = KioskoSmsTransactionEntity(
                            id = documentId,
                            organizationId = session.organizationId,
                            outletId = session.outletId,
                            providerCode = providerCode,
                            senderAddress = when (providerCode) {
                                "orange_money" -> KioskoOrangeMoneySmsParser.OFFICIAL_SENDER
                                "mtn_mobile_money" -> "MobileMoney"
                                else -> providerCode
                            },
                            transactionId = transactionId,
                            transactionAtEpochMs = payload.optLong("transaction_at_epoch_ms", receivedAt),
                            receivedAtEpochMs = receivedAt,
                            operationLabel = payload.optNullableString("operation_label"),
                            sourceStatus = payload.optNullableString("source_status"),
                            recordStatus = payload.optString("record_status").ifBlank { STATUS_NEEDS_REVIEW },
                            issueCode = payload.optNullableString("issue_code"),
                            identityOutcome = payload.optNullableString("identity_outcome"),
                            accountingKind = payload.optNullableString("accounting_kind"),
                            emitterPhone = payload.optNullableString("emitter_phone"),
                            emitterName = payload.optNullableString("emitter_name"),
                            beneficiaryPhone = payload.optNullableString("beneficiary_phone"),
                            beneficiaryName = payload.optNullableString("beneficiary_name"),
                            amountXaf = payload.optNullableLong("amount_xaf"),
                            clientFeeXaf = payload.optNullableLong("client_fee_xaf"),
                            commissionXaf = payload.optNullableLong("commission_xaf"),
                            isDuplicate = payload.optBoolean("is_duplicate"),
                            isImported = payload.optBoolean("is_imported"),
                            isHistorical = payload.optBoolean("is_historical"),
                            countForBalances = payload.optBoolean("count_for_balances"),
                            parserVersion = payload.optInt("parser_version", 1),
                            createdAtEpochMs = receivedAt,
                            syncEnqueued = true,
                            balanceAfterXaf = payload.optNullableString("balance_after_xaf"),
                        )
                        val inserted = dao.insertSmsTransaction(transaction)
                        if (inserted != -1L) {
                            val remoteLedger = payload.optJSONArray("ledger_entries") ?: JSONArray()
                            val entries = buildList {
                                for (index in 0 until remoteLedger.length()) {
                                    val entry = remoteLedger.optJSONObject(index) ?: continue
                                    val account = entry.optString("account").takeIf { it.isNotBlank() } ?: continue
                                    add(
                                        KioskoLedgerEntryEntity(
                                            entryId = stableId("$documentId:$account"),
                                            organizationId = session.organizationId,
                                            outletId = session.outletId,
                                            sourceTransactionId = documentId,
                                            transactionId = transactionId,
                                            account = account,
                                            deltaXaf = entry.optLong("delta_xaf"),
                                            createdAtEpochMs = receivedAt,
                                        ),
                                    )
                                }
                            }
                            if (entries.isNotEmpty()) dao.insertLedgerEntries(entries)
                            restored++
                        }
                        database.localRecordsDao().putKiosko(
                            KioskoRecordEntity(
                                id = documentId,
                                organizationId = session.organizationId,
                                outletId = session.outletId,
                                entityType = entityType,
                                payloadJson = payload.toString(),
                                serverVersion = serverVersion,
                                serverCreatedAt = serverCreatedAt,
                                updatedAt = updatedAt,
                                immutableSource = true,
                            ),
                        )
                    }

                    "sms_event_review" -> {
                        val receivedAt = payload.optLong("received_at_epoch_ms").takeIf { it > 0L }
                            ?: Instant.parse(serverCreatedAt).toEpochMilli()
                        val providerCode = payload.optString("provider_code").ifBlank { "unknown" }
                        val review = KioskoSmsTransactionEntity(
                            id = documentId,
                            organizationId = session.organizationId,
                            outletId = session.outletId,
                            providerCode = providerCode,
                            senderAddress = when (providerCode) {
                                "orange_money" -> KioskoOrangeMoneySmsParser.OFFICIAL_SENDER
                                "mtn_mobile_money" -> "MobileMoney"
                                else -> providerCode
                            },
                            transactionId = null,
                            transactionAtEpochMs = payload.optLong("transaction_at_epoch_ms", receivedAt),
                            receivedAtEpochMs = receivedAt,
                            operationLabel = payload.optNullableString("operation_label"),
                            sourceStatus = payload.optNullableString("source_status"),
                            recordStatus = payload.optString("record_status").ifBlank { STATUS_NEEDS_REVIEW },
                            issueCode = payload.optNullableString("issue_code"),
                            identityOutcome = payload.optNullableString("identity_outcome"),
                            accountingKind = payload.optNullableString("accounting_kind"),
                            emitterPhone = payload.optNullableString("emitter_phone"),
                            emitterName = payload.optNullableString("emitter_name"),
                            beneficiaryPhone = payload.optNullableString("beneficiary_phone"),
                            beneficiaryName = payload.optNullableString("beneficiary_name"),
                            amountXaf = payload.optNullableLong("amount_xaf"),
                            clientFeeXaf = payload.optNullableLong("client_fee_xaf"),
                            commissionXaf = payload.optNullableLong("commission_xaf"),
                            isDuplicate = payload.optBoolean("is_duplicate"),
                            isImported = payload.optBoolean("is_imported"),
                            isHistorical = payload.optBoolean("is_historical"),
                            countForBalances = false,
                            parserVersion = payload.optInt("parser_version", 1),
                            createdAtEpochMs = receivedAt,
                            syncEnqueued = true,
                            balanceAfterXaf = payload.optNullableString("balance_after_xaf"),
                        )
                        dao.insertSmsTransaction(review)
                        database.localRecordsDao().putKiosko(
                            KioskoRecordEntity(
                                id = documentId,
                                organizationId = session.organizationId,
                                outletId = session.outletId,
                                entityType = entityType,
                                payloadJson = payload.toString(),
                                serverVersion = serverVersion,
                                serverCreatedAt = serverCreatedAt,
                                updatedAt = updatedAt,
                                immutableSource = true,
                            ),
                        )
                        restored++
                    }
                }
            }
        }
        return restored
    }

    suspend fun recentTransactions(session: KioskoAuthSession, limit: Int = 200): List<KioskoSmsTransactionEntity> {
        requireKioskoSession(session)
        return dao.recentTransactions(session.organizationId, session.outletId, limit.coerceIn(1, 500))
    }

    suspend fun reviewQueue(session: KioskoAuthSession, limit: Int = 100): List<KioskoSmsTransactionEntity> {
        requireKioskoSession(session)
        return dao.reviewQueue(session.organizationId, session.outletId, limit.coerceIn(1, 200))
    }

    suspend fun searchByClientPhone(
        session: KioskoAuthSession,
        phone: String,
        limit: Int = 100,
    ): List<KioskoSmsTransactionEntity> {
        requireKioskoSession(session)
        val digits = phone.filter(Char::isDigit)
        val normalized = if (digits.length == 12 && digits.startsWith("237")) digits.drop(3) else digits
        require(normalized.length >= 8) { "Enter a client phone number" }
        return dao.searchByClientPhone(session.organizationId, session.outletId, normalized, limit.coerceIn(1, 200))
    }

    private suspend fun capture(
        session: KioskoAuthSession,
        captured: KioskoCapturedSms,
    ): KioskoSmsIntakeOutcome {
        var shouldScheduleSync = false
        val result = database.withTransaction {
        val settings = dao.getOutletSettings(session.organizationId, session.outletId)
            ?: return@withTransaction KioskoSmsIntakeOutcome.NOT_CONFIGURED
        if (settings.smsConsentAtEpochMs <= 0L || !hasSmsPermissions()) {
            return@withTransaction KioskoSmsIntakeOutcome.CONSENT_REVOKED
        }
        val opening = dao.getOpening(session.organizationId, session.outletId)
        val transaction = parseToEntity(session, settings, captured, opening)
            ?: return@withTransaction KioskoSmsIntakeOutcome.IGNORED_NON_SERVICE
        val inserted = dao.insertSmsTransaction(transaction)
        if (inserted == -1L) return@withTransaction KioskoSmsIntakeOutcome.ALREADY_IMPORTED

        val duplicate = transaction.transactionId?.let {
            dao.findCanonicalTransaction(session.organizationId, session.outletId, transaction.providerCode, it, transaction.id)
        } != null
        val finalized = when {
            duplicate -> transaction.copy(
                recordStatus = STATUS_DUPLICATE_FRAUD,
                issueCode = "DUPLICATE_TRANSACTION_ID",
                isDuplicate = true,
                countForBalances = false,
            )
            opening == null -> transaction.copy(recordStatus = STATUS_PENDING_ACTIVATION)
            else -> finalizePendingTransaction(session, settings, opening, transaction)
        }
        if (finalized != transaction) dao.updateSmsTransaction(finalized)
        if (opening != null) {
            if (finalized.transactionId != null) {
                enqueueStructuredTransaction(session, finalized)
            } else {
                enqueueReviewEvent(session, finalized)
            }
            shouldScheduleSync = true
        }
        outcomeFor(finalized)
        }
        if (shouldScheduleSync) SyncScheduler.schedule(appContext)
        return result
    }

    private fun parseToEntity(
        session: KioskoAuthSession,
        settings: KioskoSmsOutletSettingsEntity,
        captured: KioskoCapturedSms,
        opening: KioskoAccountingOpeningEntity?,
    ): KioskoSmsTransactionEntity? {
        if (!KioskoSmsServiceCatalog.isServiceCandidate(captured.senderAddress, captured.body)) return null
        val serviceMatch = KioskoSmsServiceCatalog.resolve(captured.senderAddress, captured.body)
        val id = KioskoSmsEventIdentity.create(
            organizationId = session.organizationId,
            outletId = session.outletId,
            deviceId = DeviceIdentity.get(appContext),
            sender = captured.senderAddress,
            timestampEpochMs = captured.receivedAtEpochMs,
            body = captured.body,
            sourceMessageId = captured.sourceMessageId,
        )
        if (serviceMatch?.providerCode == "mtn_mobile_money") {
            return when (val parsed = KioskoMtnMobileMoneySmsParser.parse(captured.senderAddress, captured.body)) {
                is KioskoMtnMobileMoneySmsParser.Result.NeedsReview -> {
                    val route = KioskoSmsAiRoutingPolicy.route(
                        sender = captured.senderAddress,
                        body = captured.body,
                        outletName = settings.commercialAccountName,
                        outletPhone = settings.commercialPhone,
                    )
                    val issue = when {
                        route is KioskoSmsAiRoute.RequiresManualReview -> route.issueCode
                        parsed.issue == KioskoMtnMobileMoneySmsParser.Issue.UNSUPPORTED_FORMAT &&
                            route is KioskoSmsAiRoute.CallAi -> "AI_CLASSIFICATION_REQUIRED"
                        else -> parsed.issue.name
                    }
                    genericServiceReviewEntity(session, captured, id, serviceMatch.providerCode, issue)
                }
                is KioskoMtnMobileMoneySmsParser.Result.Success -> {
                    val value = parsed.value
                    val identity = value.matchOutlet(settings.commercialAccountName, settings.commercialPhone)
                    val transactionAt = value.transactionAt.atZone(ZoneId.of("Africa/Douala")).toInstant().toEpochMilli()
                    val beforeCutoff = opening != null && transactionAt < opening.accountingStartedAtEpochMs
                    val status = value.status.name
                    KioskoSmsTransactionEntity(
                        id = id,
                        organizationId = session.organizationId,
                        outletId = session.outletId,
                        providerCode = serviceMatch.providerCode,
                        senderAddress = captured.senderAddress,
                        transactionId = value.transactionId,
                        transactionAtEpochMs = transactionAt,
                        receivedAtEpochMs = captured.receivedAtEpochMs,
                        operationLabel = KioskoSmsOperationCode.MERCHANT_PAYMENT.code,
                        sourceStatus = status,
                        recordStatus = when {
                            beforeCutoff -> STATUS_HISTORICAL
                            status != KioskoMtnMobileMoneySmsParser.Status.CONFIRMED.name -> status
                            else -> STATUS_NEEDS_REVIEW
                        },
                        issueCode = when {
                            beforeCutoff || status != KioskoMtnMobileMoneySmsParser.Status.CONFIRMED.name -> null
                            identity == KioskoMtnMobileMoneySmsParser.OutletPerspective.MERCHANT_BENEFICIARY -> "MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED"
                            else -> "MTN_MERCHANT_IDENTITY_NOT_CONFIRMED"
                        },
                        identityOutcome = identity.name,
                        accountingKind = "MERCHANT_PAYMENT_RECEIVED",
                        emitterPhone = null,
                        emitterName = null,
                        beneficiaryPhone = value.merchantPhone,
                        beneficiaryName = listOfNotNull(value.merchantName, value.merchantLegalName).joinToString(" "),
                        amountXaf = value.amountXaf,
                        clientFeeXaf = value.feesXaf,
                        commissionXaf = null,
                        balanceAfterXaf = null,
                        isDuplicate = false,
                        isImported = captured.imported,
                        isHistorical = beforeCutoff,
                        countForBalances = false,
                        parserVersion = MTN_PARSER_VERSION,
                        createdAtEpochMs = System.currentTimeMillis(),
                    )
                }
            }
        }
        if (serviceMatch?.service != KioskoSmsService.ORANGE_MONEY || captured.senderAddress != KioskoOrangeMoneySmsParser.OFFICIAL_SENDER) {
            val providerCode = serviceMatch?.providerCode ?: "unknown"
            val route = KioskoSmsAiRoutingPolicy.route(
                sender = captured.senderAddress,
                body = captured.body,
                outletName = settings.commercialAccountName,
                outletPhone = settings.commercialPhone,
            )
            val issue = when (route) {
                is KioskoSmsAiRoute.CallAi -> "AI_CLASSIFICATION_REQUIRED"
                is KioskoSmsAiRoute.RequiresManualReview -> route.issueCode
                is KioskoSmsAiRoute.UseLocalRule -> "LOCAL_RULE_NOT_CONNECTED_TO_ACCOUNTING"
                KioskoSmsAiRoute.Ignore -> "SERVICE_NOT_IDENTIFIED"
            }
            return genericServiceReviewEntity(session, captured, id, providerCode, issue)
        }
        return when (val parsed = KioskoOrangeMoneySmsParser.parse(captured.senderAddress, captured.body)) {
            is KioskoOrangeMoneyParseResult.Ignored -> null
            is KioskoOrangeMoneyParseResult.NeedsReview -> KioskoSmsTransactionEntity(
                id = id,
                organizationId = session.organizationId,
                outletId = session.outletId,
                providerCode = PROVIDER_CODE,
                senderAddress = captured.senderAddress,
                transactionId = null,
                transactionAtEpochMs = captured.transactionAtEpochMs,
                receivedAtEpochMs = captured.receivedAtEpochMs,
                operationLabel = null,
                sourceStatus = null,
                recordStatus = STATUS_NEEDS_REVIEW,
                issueCode = parsed.issue.name,
                identityOutcome = null,
                accountingKind = null,
                emitterPhone = null,
                emitterName = null,
                beneficiaryPhone = null,
                beneficiaryName = null,
                amountXaf = null,
                clientFeeXaf = null,
                commissionXaf = null,
                isDuplicate = false,
                isImported = captured.imported,
                isHistorical = false,
                countForBalances = false,
                parserVersion = PARSER_VERSION,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            is KioskoOrangeMoneyParseResult.Parsed -> {
                val identity = KioskoOutletSmsIdentity(
                    phoneNumber = settings.commercialPhone,
                    accountName = settings.commercialAccountName,
                )
                val identityOutcome = KioskoOutletSmsIdentityMatcher.classify(
                    identity,
                    parsed.emitter,
                    parsed.beneficiary,
                )
                val kind = when (identityOutcome) {
                    KioskoOutletSmsIdentityOutcome.MATCHED_EMITTER -> when (parsed.operationLabel) {
                        KioskoOrangeMoneyOperationLabel.DEPOSIT -> "CUSTOMER_DEPOSIT"
                        KioskoOrangeMoneyOperationLabel.TRANSFER -> "TRANSFER_SENT"
                        KioskoOrangeMoneyOperationLabel.WITHDRAWAL -> null
                    }
                    KioskoOutletSmsIdentityOutcome.MATCHED_BENEFICIARY -> when (parsed.operationLabel) {
                        KioskoOrangeMoneyOperationLabel.WITHDRAWAL -> "CUSTOMER_WITHDRAWAL"
                        KioskoOrangeMoneyOperationLabel.TRANSFER -> "TRANSFER_RECEIVED"
                        KioskoOrangeMoneyOperationLabel.DEPOSIT -> null
                    }
                    else -> null
                }
                val beforeCutoff = opening != null && captured.transactionAtEpochMs < opening.accountingStartedAtEpochMs
                KioskoSmsTransactionEntity(
                    id = id,
                    organizationId = session.organizationId,
                    outletId = session.outletId,
                    providerCode = PROVIDER_CODE,
                    senderAddress = captured.senderAddress,
                    transactionId = parsed.transactionId,
                    transactionAtEpochMs = captured.transactionAtEpochMs,
                    receivedAtEpochMs = captured.receivedAtEpochMs,
                    operationLabel = parsed.operationLabel.name,
                    sourceStatus = parsed.status.name,
                    recordStatus = when {
                        beforeCutoff -> STATUS_HISTORICAL
                        opening == null -> STATUS_PENDING_ACTIVATION
                        else -> STATUS_PENDING_CLASSIFICATION
                    },
                    issueCode = null,
                    identityOutcome = identityOutcome.name,
                    accountingKind = kind,
                    emitterPhone = parsed.emitter.phoneNumber,
                    emitterName = parsed.emitter.accountName,
                    beneficiaryPhone = parsed.beneficiary.phoneNumber,
                    beneficiaryName = parsed.beneficiary.accountName,
                    amountXaf = parsed.amountXaf,
                    clientFeeXaf = parsed.clientFeeXaf,
                    commissionXaf = parsed.commissionXaf,
                    balanceAfterXaf = parsed.balanceAfterXaf,
                    isDuplicate = false,
                    isImported = captured.imported,
                    isHistorical = beforeCutoff,
                    countForBalances = false,
                    parserVersion = PARSER_VERSION,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
            }
        }
    }

    private fun genericServiceReviewEntity(
        session: KioskoAuthSession,
        captured: KioskoCapturedSms,
        id: String,
        providerCode: String,
        issueCode: String,
    ): KioskoSmsTransactionEntity = KioskoSmsTransactionEntity(
        id = id,
        organizationId = session.organizationId,
        outletId = session.outletId,
        providerCode = providerCode,
        senderAddress = captured.senderAddress,
        transactionId = null,
        transactionAtEpochMs = captured.transactionAtEpochMs,
        receivedAtEpochMs = captured.receivedAtEpochMs,
        operationLabel = KioskoSmsServiceCatalog.resolve(captured.senderAddress, captured.body)?.operationHint?.code,
        sourceStatus = null,
        recordStatus = STATUS_NEEDS_REVIEW,
        issueCode = issueCode,
        identityOutcome = null,
        accountingKind = null,
        emitterPhone = null,
        emitterName = null,
        beneficiaryPhone = null,
        beneficiaryName = null,
        amountXaf = null,
        clientFeeXaf = null,
        commissionXaf = null,
        balanceAfterXaf = null,
        isDuplicate = false,
        isImported = captured.imported,
        isHistorical = false,
        countForBalances = false,
        parserVersion = AI_ROUTER_VERSION,
        createdAtEpochMs = System.currentTimeMillis(),
    )

    private suspend fun finalizePendingTransaction(
        session: KioskoAuthSession,
        settings: KioskoSmsOutletSettingsEntity,
        opening: KioskoAccountingOpeningEntity,
        transaction: KioskoSmsTransactionEntity,
    ): KioskoSmsTransactionEntity {
        if (transaction.providerCode == "mtn_mobile_money") {
            return finalizeMtnPendingTransaction(session, opening, transaction)
        }

        when (
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = transaction.transactionAtEpochMs,
                accountingStartedAtEpochMs = opening.accountingStartedAtEpochMs,
                hasRequiredTransactionFields = transaction.transactionId != null &&
                    transaction.amountXaf != null &&
                    transaction.operationLabel != null &&
                    transaction.sourceStatus != null,
            )
        ) {
            KioskoSmsActivationDecision.HISTORICAL -> return transaction.copy(
                recordStatus = STATUS_HISTORICAL,
                isHistorical = true,
                countForBalances = false,
                issueCode = null,
            )
            KioskoSmsActivationDecision.NEEDS_REVIEW -> return transaction.copy(
                recordStatus = STATUS_NEEDS_REVIEW,
                isHistorical = false,
                countForBalances = false,
            )
            KioskoSmsActivationDecision.CONTINUE_CLASSIFICATION -> Unit
        }

        val parsed = parsedFrom(transaction)
        val identityOutcome = KioskoOutletSmsIdentityMatcher.classify(
            KioskoOutletSmsIdentity(settings.commercialPhone, settings.commercialAccountName),
            parsed.emitter,
            parsed.beneficiary,
        )
        val classification = KioskoOrangeMoneyClassificationResolver.resolve(
            parsed = parsed,
            identityOutcome = identityOutcome,
            insideAccountingPeriod = true,
        )
        if (classification is KioskoOrangeMoneyClassificationResult.NeedsReview) {
            return transaction.copy(
                recordStatus = STATUS_NEEDS_REVIEW,
                identityOutcome = identityOutcome.name,
                issueCode = classification.issue.name,
                countForBalances = false,
            )
        }
        classification as KioskoOrangeMoneyClassificationResult.Classified
        val operation = classification.accountingOperation
        if (operation.status != com.naxa.core.accounting.KioskoAccountingStatus.CONFIRMED) {
            return transaction.copy(
                recordStatus = operation.status.name,
                identityOutcome = identityOutcome.name,
                accountingKind = operation.kind.name,
                countForBalances = false,
            )
        }

        val currentBalances = balancesFor(opening)
        val posting = KioskoAccountingEngine.post(
            operation = operation,
            balances = currentBalances,
            alreadyPostedSourceIds = dao.postedSourceTransactionIds(session.organizationId, session.outletId).toSet(),
        )
        return when (posting) {
            is KioskoPostingResult.Rejected -> transaction.copy(
                recordStatus = STATUS_NEEDS_REVIEW,
                identityOutcome = identityOutcome.name,
                accountingKind = operation.kind.name,
                issueCode = posting.reason.name,
                countForBalances = false,
            )
            is KioskoPostingResult.Posted -> {
                val entries = posting.entries.map { it.toEntity(session, transaction, System.currentTimeMillis()) }
                if (entries.isNotEmpty()) dao.insertLedgerEntries(entries)
                transaction.copy(
                    recordStatus = STATUS_POSTED,
                    identityOutcome = identityOutcome.name,
                    accountingKind = operation.kind.name,
                    issueCode = null,
                    isHistorical = false,
                    countForBalances = true,
                )
            }
        }
    }

    private suspend fun finalizeMtnPendingTransaction(
        session: KioskoAuthSession,
        opening: KioskoAccountingOpeningEntity,
        transaction: KioskoSmsTransactionEntity,
    ): KioskoSmsTransactionEntity {
        when (
            KioskoSmsActivationPolicy.decide(
                transactionAtEpochMs = transaction.transactionAtEpochMs,
                accountingStartedAtEpochMs = opening.accountingStartedAtEpochMs,
                hasRequiredTransactionFields = transaction.transactionId != null &&
                    transaction.amountXaf != null &&
                    transaction.operationLabel != null &&
                    transaction.sourceStatus != null,
            )
        ) {
            KioskoSmsActivationDecision.HISTORICAL -> return transaction.copy(
                recordStatus = STATUS_HISTORICAL,
                isHistorical = true,
                countForBalances = false,
                issueCode = null,
            )
            KioskoSmsActivationDecision.NEEDS_REVIEW -> return transaction.copy(
                recordStatus = STATUS_NEEDS_REVIEW,
                isHistorical = false,
                countForBalances = false,
            )
            KioskoSmsActivationDecision.CONTINUE_CLASSIFICATION -> Unit
        }

        return when (
            KioskoMtnFinalizationPolicy.decide(
                sourceStatus = transaction.sourceStatus,
                identityOutcome = transaction.identityOutcome,
            )
        ) {
            KioskoMtnFinalizationDecision.NOT_CONFIRMED -> transaction.copy(
                recordStatus = transaction.sourceStatus ?: STATUS_NEEDS_REVIEW,
                countForBalances = false,
            )
            KioskoMtnFinalizationDecision.MERCHANT_IDENTITY_UNCONFIRMED -> transaction.copy(
                recordStatus = STATUS_NEEDS_REVIEW,
                issueCode = "MTN_MERCHANT_IDENTITY_NOT_CONFIRMED",
                countForBalances = false,
            )
            KioskoMtnFinalizationDecision.READY_TO_POST -> {
                if (dao.multiServiceOpening(
                        session.organizationId,
                        session.outletId,
                        "FLOAT_MTN_MOBILE_MONEY",
                    ) == null
                ) {
                    return transaction.copy(
                        recordStatus = STATUS_NEEDS_REVIEW,
                        issueCode = "MTN_FLOAT_OPENING_REQUIRED",
                        countForBalances = false,
                    )
                }
                val amount = transaction.amountXaf ?: return transaction.copy(
                    recordStatus = STATUS_NEEDS_REVIEW,
                    issueCode = "MTN_AMOUNT_MISSING",
                    countForBalances = false,
                )
                val operation = KioskoMultiServiceOperation(
                    sourceTransactionId = transaction.id,
                    type = KioskoMultiServiceOperationType.MERCHANT_PAYMENT_RECEIVED,
                    status = KioskoMultiServiceStatus.CONFIRMED,
                    amountXaf = amount,
                    networkCode = "mtn_mobile_money",
                    commissionXaf = null,
                )
                val posting = KioskoMultiServiceAccountingEngine.post(
                    operation = operation,
                    balances = multiServiceBalancesFor(opening),
                    alreadyPostedSourceIds = dao.postedSourceTransactionIds(
                        session.organizationId,
                        session.outletId,
                    ).toSet(),
                )
                when (posting) {
                    is com.naxa.core.accounting.KioskoMultiServicePostingResult.Rejected -> transaction.copy(
                        recordStatus = STATUS_NEEDS_REVIEW,
                        accountingKind = operation.type.name,
                        issueCode = posting.reason.name,
                        countForBalances = false,
                    )
                    is com.naxa.core.accounting.KioskoMultiServicePostingResult.Posted -> {
                        val createdAt = System.currentTimeMillis()
                        val entries = posting.entries.map { entry ->
                            KioskoLedgerEntryEntity(
                                entryId = stableId("${transaction.id}:${entry.accountCode}"),
                                organizationId = session.organizationId,
                                outletId = session.outletId,
                                sourceTransactionId = transaction.id,
                                transactionId = transaction.transactionId
                                    ?: error("MTN ledger entry requires the provider transaction ID"),
                                account = entry.accountCode,
                                deltaXaf = entry.deltaXaf,
                                createdAtEpochMs = createdAt,
                            )
                        }
                        if (entries.isNotEmpty()) dao.insertLedgerEntries(entries)
                        transaction.copy(
                            recordStatus = STATUS_POSTED,
                            accountingKind = operation.type.name,
                            issueCode = null,
                            isHistorical = false,
                            countForBalances = true,
                        )
                    }
                }
            }
        }
    }

    /**
     * All network/service balances are reconstructed from immutable opening snapshots and
     * append-only ledger entries. Missing network openings are not inferred from customer SMS
     * balances and therefore remain zero until an operator reconciles the point-of-sale float.
     */
    private fun multiServiceBalancesFor(opening: KioskoAccountingOpeningEntity): KioskoMultiServiceBalances {
        val amounts = linkedMapOf(
            KioskoMultiServiceAccountingEngine.ORANGE_FLOAT_ACCOUNT to opening.openingOmXaf,
            KioskoMultiServiceAccountingEngine.CASH_ACCOUNT to opening.openingCashXaf,
            KioskoMultiServiceAccountingEngine.COMMISSION_ACCOUNT to opening.openingCommissionXaf,
        )
        dao.multiServiceOpenings(opening.organizationId, opening.outletId).forEach { row ->
            amounts[row.accountCode] = row.openingXaf
        }
        dao.ledgerEntries(opening.organizationId, opening.outletId)
            .groupBy { it.account }
            .forEach { (accountCode, entries) ->
                val delta = entries.fold(0L) { total, entry -> Math.addExact(total, entry.deltaXaf) }
                amounts[accountCode] = Math.addExact(amounts[accountCode] ?: 0L, delta)
            }
        return KioskoMultiServiceBalances(amounts)
    }

    private fun balancesFor(opening: KioskoAccountingOpeningEntity): KioskoBalances = KioskoBalances(
        omXaf = Math.addExact(
            opening.openingOmXaf,
            dao.sumLedgerAccount(opening.organizationId, opening.outletId, KioskoLedgerAccount.OM_FLOAT.name),
        ),
        cashXaf = Math.addExact(
            opening.openingCashXaf,
            dao.sumLedgerAccount(opening.organizationId, opening.outletId, KioskoLedgerAccount.CASH_STOCK.name),
        ),
        commissionXaf = Math.addExact(
            opening.openingCommissionXaf,
            dao.sumLedgerAccount(opening.organizationId, opening.outletId, KioskoLedgerAccount.COMMISSION.name),
        ),
    )

    private fun parsedFrom(transaction: KioskoSmsTransactionEntity): KioskoOrangeMoneyParseResult.Parsed =
        KioskoOrangeMoneyParseResult.Parsed(
            transactionId = requireNotNull(transaction.transactionId),
            operationLabel = KioskoOrangeMoneyOperationLabel.valueOf(requireNotNull(transaction.operationLabel)),
            status = KioskoOrangeMoneyTransactionStatus.valueOf(requireNotNull(transaction.sourceStatus)),
            emitter = KioskoSmsParty(transaction.emitterPhone, transaction.emitterName),
            beneficiary = KioskoSmsParty(transaction.beneficiaryPhone, transaction.beneficiaryName),
            amountXaf = requireNotNull(transaction.amountXaf),
            clientFeeXaf = transaction.clientFeeXaf,
            commissionXaf = transaction.commissionXaf,
            balanceAfterXaf = transaction.balanceAfterXaf,
        )

    private fun queueAccountingOpening(
        session: KioskoAuthSession,
        opening: KioskoAccountingOpeningEntity,
    ): Boolean {
        val openingId = stableId("kiosko-accounting-opening:${session.organizationId}:${session.outletId}")
        val localState = database.localRecordsDao().getKioskoState(openingId)
        if ((localState?.serverVersion ?: 0L) > 0L) return false
        if (database.syncQueueDao().getByIds(listOf(openingId)).isNotEmpty()) return false

        val settings = dao.getOutletSettings(session.organizationId, session.outletId) ?: return false
        val payload = JSONObject().apply {
            put("accounting_started_at_epoch_ms", opening.accountingStartedAtEpochMs)
            put("opening_om_xaf", opening.openingOmXaf)
            put("opening_cash_xaf", opening.openingCashXaf)
            put("opening_commission_xaf", opening.openingCommissionXaf)
            put("created_by_user_id", opening.createdByUserId)
            put("created_at_epoch_ms", opening.createdAtEpochMs)
            put("commercial_phone", settings.commercialPhone)
            put("commercial_account_name", settings.commercialAccountName)
            put("multi_service_openings", JSONArray().apply {
                dao.multiServiceOpenings(session.organizationId, session.outletId).forEach { account ->
                    put(JSONObject().apply {
                        put("account_code", account.accountCode)
                        put("opening_xaf", account.openingXaf)
                        put("created_by_user_id", account.createdByUserId)
                        put("created_at_epoch_ms", account.createdAtEpochMs)
                    })
                }
            })
        }.toString()
        SyncPayloadSafety.requireSafe(payload)
        val now = Instant.ofEpochMilli(opening.createdAtEpochMs).toString()
        database.localRecordsDao().putKiosko(
            KioskoRecordEntity(
                id = openingId,
                organizationId = session.organizationId,
                outletId = session.outletId,
                entityType = "accounting_opening",
                payloadJson = payload,
                updatedAt = now,
                immutableSource = true,
            ),
        )
        database.syncQueueDao().enqueue(
            SyncQueueEntity(
                operationId = openingId,
                organizationId = session.organizationId,
                outletId = session.outletId,
                deviceId = DeviceIdentity.get(appContext),
                appKey = "kiosko",
                entityType = "accounting_opening",
                entityLocalId = openingId,
                entityKey = "accounting-opening",
                operationType = "insert",
                payloadJson = payload,
                baseServerVersion = null,
                createdAtDevice = now,
                correctionOf = null,
                correctionReason = null,
                immutableSource = true,
            ),
        )
        return true
    }

    /**
     * Uploads a sanitized, immutable review record for SMS events without provider transaction
     * IDs. It preserves the review queue across phones but never creates ledger entries.
     */
    private suspend fun enqueueReviewEvent(
        session: KioskoAuthSession,
        transaction: KioskoSmsTransactionEntity,
    ) {
        if (transaction.transactionId != null || transaction.syncEnqueued) return
        val payload = JSONObject().apply {
            put("provider_code", transaction.providerCode)
            put("transaction_at_epoch_ms", transaction.transactionAtEpochMs)
            put("received_at_epoch_ms", transaction.receivedAtEpochMs)
            put("operation_label", transaction.operationLabel ?: JSONObject.NULL)
            put("source_status", transaction.sourceStatus ?: JSONObject.NULL)
            put("record_status", transaction.recordStatus)
            put("issue_code", transaction.issueCode ?: JSONObject.NULL)
            put("identity_outcome", transaction.identityOutcome ?: JSONObject.NULL)
            put("accounting_kind", transaction.accountingKind ?: JSONObject.NULL)
            put("emitter_phone", transaction.emitterPhone ?: JSONObject.NULL)
            put("emitter_name", transaction.emitterName ?: JSONObject.NULL)
            put("beneficiary_phone", transaction.beneficiaryPhone ?: JSONObject.NULL)
            put("beneficiary_name", transaction.beneficiaryName ?: JSONObject.NULL)
            put("amount_xaf", transaction.amountXaf ?: JSONObject.NULL)
            put("client_fee_xaf", transaction.clientFeeXaf ?: JSONObject.NULL)
            put("commission_xaf", transaction.commissionXaf ?: JSONObject.NULL)
            put("balance_after_xaf", transaction.balanceAfterXaf ?: JSONObject.NULL)
            put("is_duplicate", transaction.isDuplicate)
            put("is_imported", transaction.isImported)
            put("is_historical", transaction.isHistorical)
            put("count_for_balances", false)
            put("parser_version", transaction.parserVersion)
            put("ledger_entries", JSONArray())
        }.toString()
        SyncPayloadSafety.requireSafe(payload)
        val now = Instant.ofEpochMilli(transaction.receivedAtEpochMs).toString()
        val queueRow = SyncQueueEntity(
            operationId = transaction.id,
            organizationId = session.organizationId,
            outletId = session.outletId,
            deviceId = DeviceIdentity.get(appContext),
            appKey = "kiosko",
            entityType = ENTITY_TYPE_SMS_EVENT_REVIEW,
            entityLocalId = transaction.id,
            entityKey = "sms-event:${transaction.id}",
            operationType = "insert",
            payloadJson = payload,
            baseServerVersion = null,
            createdAtDevice = now,
            correctionOf = null,
            correctionReason = null,
            immutableSource = true,
        )
        database.localRecordsDao().putKiosko(
            KioskoRecordEntity(
                id = transaction.id,
                organizationId = session.organizationId,
                outletId = session.outletId,
                entityType = ENTITY_TYPE_SMS_EVENT_REVIEW,
                payloadJson = payload,
                updatedAt = now,
                immutableSource = true,
            ),
        )
        database.syncQueueDao().enqueue(queueRow)
        dao.updateSmsTransaction(transaction.copy(syncEnqueued = true))
    }

    private suspend fun enqueueStructuredTransaction(
        session: KioskoAuthSession,
        transaction: KioskoSmsTransactionEntity,
    ) {
        val transactionId = transaction.transactionId ?: return
        val eventPayload = JSONObject().apply {
            put("provider_code", transaction.providerCode)
            put("transaction_id", transactionId)
            put("transaction_at_epoch_ms", transaction.transactionAtEpochMs)
            put("received_at_epoch_ms", transaction.receivedAtEpochMs)
            put("operation_label", transaction.operationLabel ?: JSONObject.NULL)
            put("source_status", transaction.sourceStatus ?: JSONObject.NULL)
            put("record_status", transaction.recordStatus)
            put("issue_code", transaction.issueCode ?: JSONObject.NULL)
            put("identity_outcome", transaction.identityOutcome ?: JSONObject.NULL)
            put("accounting_kind", transaction.accountingKind ?: JSONObject.NULL)
            put("emitter_phone", transaction.emitterPhone ?: JSONObject.NULL)
            put("emitter_name", transaction.emitterName ?: JSONObject.NULL)
            put("beneficiary_phone", transaction.beneficiaryPhone ?: JSONObject.NULL)
            put("beneficiary_name", transaction.beneficiaryName ?: JSONObject.NULL)
            put("amount_xaf", transaction.amountXaf ?: JSONObject.NULL)
            put("client_fee_xaf", transaction.clientFeeXaf ?: JSONObject.NULL)
            put("commission_xaf", transaction.commissionXaf ?: JSONObject.NULL)
            put("balance_after_xaf", transaction.balanceAfterXaf ?: JSONObject.NULL)
            put("is_duplicate", transaction.isDuplicate)
            put("is_imported", transaction.isImported)
            put("is_historical", transaction.isHistorical)
            put("count_for_balances", transaction.countForBalances)
            put("parser_version", transaction.parserVersion)
            put("ledger_entries", JSONArray().apply {
                dao.ledgerEntries(session.organizationId, session.outletId)
                    .filter { it.sourceTransactionId == transaction.id }
                    .forEach { entry ->
                        put(JSONObject().apply {
                            put("account", entry.account)
                            put("delta_xaf", entry.deltaXaf)
                        })
                    }
            })
        }
        val payload = eventPayload.toString()
        SyncPayloadSafety.requireSafe(payload)
        val now = Instant.ofEpochMilli(transaction.receivedAtEpochMs).toString()
        val deviceId = DeviceIdentity.get(appContext)
        val queueRow = SyncQueueEntity(
            operationId = transaction.id,
            organizationId = session.organizationId,
            outletId = session.outletId,
            deviceId = deviceId,
            appKey = "kiosko",
            entityType = ENTITY_TYPE_SMS_TRANSACTION,
            entityLocalId = transaction.id,
            entityKey = "sms:" + transaction.providerCode + ":" + transactionId,
            operationType = "insert",
            payloadJson = payload,
            baseServerVersion = null,
            createdAtDevice = now,
            correctionOf = null,
            correctionReason = null,
            immutableSource = true,
        )
        SyncPayloadSafety.requireSafe(queueRow.payloadJson)
        database.localRecordsDao().putKiosko(
            KioskoRecordEntity(
                id = transaction.id,
                organizationId = session.organizationId,
                outletId = session.outletId,
                entityType = ENTITY_TYPE_SMS_TRANSACTION,
                payloadJson = payload,
                updatedAt = now,
                immutableSource = true,
            ),
        )
        database.syncQueueDao().enqueue(queueRow)
        dao.updateSmsTransaction(transaction.copy(syncEnqueued = true))
    }

    private fun KioskoLedgerEntry.toEntity(
        session: KioskoAuthSession,
        transaction: KioskoSmsTransactionEntity,
        createdAtEpochMs: Long,
    ) = KioskoLedgerEntryEntity(
        entryId = stableId("${transaction.id}:${account.name}"),
        organizationId = session.organizationId,
        outletId = session.outletId,
        sourceTransactionId = transaction.id,
        transactionId = transaction.transactionId ?: error("Ledger entry requires a transaction ID"),
        account = account.name,
        deltaXaf = deltaXaf,
        createdAtEpochMs = createdAtEpochMs,
    )

    /** Stable UUID for a ledger line derived from its immutable source and account. */
    private fun stableId(value: String): String =
        java.util.UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8)).toString()

    private fun requireKioskoSession(session: KioskoAuthSession) {
        require(session.appCode == "kiosko") { "SMS accounting is available only in Kiosko" }
        require(session.organizationId.isNotBlank() && session.outletId.isNotBlank()) {
            "An authenticated organization and point of sale are required"
        }
    }

    private fun requireManagementRole(session: KioskoAuthSession) {
        val role = session.roleCode.trim().lowercase(java.util.Locale.ROOT)
        require(role in MANAGEMENT_ROLES) {
            "Only an outlet owner, parent account, organization administrator or manager may configure SMS and open accounting"
        }
    }

    private fun outcomeFor(transaction: KioskoSmsTransactionEntity): KioskoSmsIntakeOutcome =
        when (transaction.recordStatus) {
            STATUS_DUPLICATE_FRAUD -> KioskoSmsIntakeOutcome.DUPLICATE_FRAUD
            STATUS_POSTED -> KioskoSmsIntakeOutcome.POSTED
            STATUS_HISTORICAL -> KioskoSmsIntakeOutcome.STORED_HISTORICAL
            STATUS_PENDING_ACTIVATION -> KioskoSmsIntakeOutcome.STORED_PENDING_ACTIVATION
            STATUS_NEEDS_REVIEW -> KioskoSmsIntakeOutcome.STORED_FOR_REVIEW
            "FAILED", "CANCELLED", "PENDING" -> KioskoSmsIntakeOutcome.STORED_NON_CONFIRMED
            else -> KioskoSmsIntakeOutcome.STORED_FOR_REVIEW
        }

    companion object {
        const val PROVIDER_CODE = "orangemoney"
        const val PARSER_VERSION = 2
        const val MTN_PARSER_VERSION = 1
        const val AI_ROUTER_VERSION = 1
        const val STATUS_PENDING_ACTIVATION = "PENDING_ACTIVATION"
        const val STATUS_PENDING_CLASSIFICATION = "PENDING_CLASSIFICATION"
        const val STATUS_POSTED = "POSTED"
        const val STATUS_HISTORICAL = "HISTORICAL"
        const val STATUS_NEEDS_REVIEW = "NEEDS_REVIEW"
        const val STATUS_DUPLICATE_FRAUD = "DUPLICATE_FRAUD"
        const val ENTITY_TYPE_SMS_TRANSACTION = "sms_transaction"
        const val ENTITY_TYPE_SMS_EVENT_REVIEW = "sms_event_review"
        private const val SMS_IMPORT_OVERLAP_MS = 7L * 24L * 60L * 60L * 1000L
        private val MANAGEMENT_ROLES = setOf("owner", "mother_account", "org_admin", "manager")
    }
}
