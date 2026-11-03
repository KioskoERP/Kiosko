package com.naxa.core.briefing

import android.content.Context
import androidx.room.withTransaction
import com.naxa.core.offline.KioskoOfflineDatabase
import org.json.JSONArray
import java.time.ZoneId

class BriefingRepository(
    private val context: Context,
    private val database: KioskoOfflineDatabase,
    private val scheduler: BriefingWorkScheduler = BriefingWorkScheduler,
) {
    private val dao get() = database.briefingDao()

    suspend fun ensureDefaults(userId: String, appKey: String, locale: String = "fr"): BriefingPreferenceEntity {
        require(appKey in KIOSKO_APP_KEYS && locale in setOf("fr", "en"))
        val existing = dao.preference(userId, appKey)
        if (existing != null) {
            scheduler.schedule(context, existing)
            return existing
        }
        val created = BriefingPreferenceEntity(
            userId = userId, appKey = appKey, locale = locale,
            timezone = ZoneId.systemDefault().id,
        )
        dao.savePreference(created)
        scheduler.schedule(context, created)
        return created
    }

    suspend fun savePreferences(row: BriefingPreferenceEntity) {
        require(row.appKey in KIOSKO_APP_KEYS)
        require(row.locale in setOf("fr", "en"))
        BriefingSchedule.parseTime(row.morningTime)
        BriefingSchedule.parseTime(row.eveningTime)
        ZoneId.of(row.timezone)
        val normalized = row.copy(morningTime = BriefingSchedule.DEFAULT_MORNING, pendingSync = true, updatedAtEpochMs = System.currentTimeMillis())
        dao.savePreference(normalized)
        scheduler.schedule(context, normalized, replaceExisting = true)
    }

    /** Call from each app's local business layer after computing its current offline snapshot. */
    suspend fun publishLocalSections(userId: String, appKey: String, sections: List<BriefingSection>) {
        require(appKey in KIOSKO_APP_KEYS)
        val contract = AppBriefingContracts.require(appKey)
        val allowed = contract.sections.associateBy { it.key }
        require(sections.all { it.key in allowed }) { "Section key is not declared by this application" }
        require(sections.map { it.key }.distinct().size == sections.size)
        sections.forEach { section ->
            val definition = allowed.getValue(section.key)
            require(section.kind == definition.kind) { "Section category does not match the application contract" }
            require(section.items.size <= 30)
            section.items.forEach(WhatsAppMessageSecurity::requireSafe)
        }
        val now = System.currentTimeMillis()
        val rows = sections.map { section ->
            BriefingSectionSnapshotEntity(
                userId = userId, appKey = appKey, sectionKey = section.key,
                category = section.kind.name.lowercase(), titleKey = allowed.getValue(section.key).titleResourceName,
                itemsJson = JSONArray(section.items).toString(), sectionOrder = allowed.getValue(section.key).order,
                updatedAtEpochMs = now,
            )
        }
        database.withTransaction { dao.replaceSections(userId, appKey, rows) }
    }

    suspend fun saveWhatsAppTemplate(row: LocalWhatsAppTemplateEntity) {
        require(row.appKey in KIOSKO_APP_KEYS && row.locale in setOf("fr", "en"))
        require(row.templateKey in setOf("payment_reminder", "morning_briefing", "evening_briefing"))
        require(row.bodyTemplate.isNotBlank() && row.bodyTemplate.length <= 4096)
        // Render placeholders with inert, safe values to validate syntax and run the credential filter.
        val placeholders = Regex("\\{\\{([a-z_]+)}}").findAll(row.bodyTemplate).map { it.groupValues[1] }.toSet()
        val safeValues = placeholders.associateWith { key -> when (key) {
            "name" -> "Client"; "amount" -> "45 000 F"; "date" -> "2 novembre 2026"
            "app" -> "Kiosko"; "summary" -> "Aucune activité à signaler"; else -> ""
        } }
        WhatsAppTemplateEngine.render(row.bodyTemplate, safeValues)
        dao.saveTemplate(row.copy(pendingSync = true, updatedAtEpochMs = System.currentTimeMillis()))
    }
}
