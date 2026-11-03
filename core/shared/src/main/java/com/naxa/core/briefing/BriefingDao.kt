package com.naxa.core.briefing

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface BriefingDao {
    @Query("SELECT * FROM briefing_preferences_local WHERE user_id=:userId AND app_key=:appKey LIMIT 1")
    suspend fun preference(userId: String, appKey: String): BriefingPreferenceEntity?

    @Query("SELECT * FROM briefing_preferences_local ORDER BY app_key, user_id")
    suspend fun allPreferences(): List<BriefingPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreference(row: BriefingPreferenceEntity)

    @Query("SELECT * FROM whatsapp_templates_local WHERE user_id=:userId AND app_key=:appKey AND template_key=:templateKey AND locale=:locale LIMIT 1")
    suspend fun template(userId: String, appKey: String, templateKey: String, locale: String): LocalWhatsAppTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTemplate(row: LocalWhatsAppTemplateEntity)

    @Query("SELECT * FROM briefing_sections_local WHERE user_id=:userId AND app_key=:appKey ORDER BY section_order, section_key")
    suspend fun sections(userId: String, appKey: String): List<BriefingSectionSnapshotEntity>

    @Query("DELETE FROM briefing_sections_local WHERE user_id=:userId AND app_key=:appKey")
    suspend fun clearSections(userId: String, appKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSections(rows: List<BriefingSectionSnapshotEntity>)

    @Transaction
    suspend fun replaceSections(userId: String, appKey: String, rows: List<BriefingSectionSnapshotEntity>) {
        require(rows.all { it.userId == userId && it.appKey == appKey })
        clearSections(userId, appKey)
        if (rows.isNotEmpty()) insertSections(rows)
    }

    @Query("SELECT * FROM briefing_runs_local WHERE run_key=:runKey LIMIT 1")
    suspend fun run(runKey: String): BriefingRunEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRun(row: BriefingRunEntity): Long

    @Query("UPDATE briefing_runs_local SET state='processing', lease_until_epoch_ms=:leaseUntil, completed_at_epoch_ms=NULL WHERE run_key=:runKey AND state!='completed' AND (state='failed' OR lease_until_epoch_ms<=:now)")
    suspend fun reclaimExpiredRun(runKey: String, now: Long, leaseUntil: Long): Int

    @Transaction
    suspend fun claimRun(row: BriefingRunEntity, now: Long): Boolean {
        val inserted = insertRun(row)
        if (inserted != -1L) return true
        return reclaimExpiredRun(row.runKey, now, row.leaseUntilEpochMs) == 1
    }

    @Query("UPDATE briefing_runs_local SET state='completed', lease_until_epoch_ms=0, completed_at_epoch_ms=:completedAt WHERE run_key=:runKey AND state='processing'")
    suspend fun completeRun(runKey: String, completedAt: Long)

    @Query("UPDATE briefing_runs_local SET state='failed', lease_until_epoch_ms=0 WHERE run_key=:runKey AND state='processing'")
    suspend fun failRun(runKey: String)
}
