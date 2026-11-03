package com.naxa.core.briefing

import android.content.Context
import android.content.res.Configuration
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.naxa.core.R
import com.naxa.core.offline.KioskoOfflineDatabaseFactory
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.json.JSONArray

object BriefingWorkScheduler {
    private fun workName(userId: String, appKey: String, kind: BriefingKind) =
        "briefing:$userId:$appKey:${kind.name.lowercase()}"

    /** Initial/foreground ensure uses KEEP so it cannot cancel a briefing that is starting now. */
    fun schedule(context: Context, preference: BriefingPreferenceEntity, replaceExisting: Boolean = false) {
        BriefingKind.entries.forEach { kind -> enqueue(context, preference, kind, replaceExisting) }
    }

    private fun enqueue(context: Context, preference: BriefingPreferenceEntity, kind: BriefingKind, replaceExisting: Boolean) {
        val enabled = if (kind == BriefingKind.MORNING) preference.morningEnabled else preference.eveningEnabled
        val name = workName(preference.userId, preference.appKey, kind)
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(name)
            return
        }
        val time = if (kind == BriefingKind.MORNING) BriefingSchedule.DEFAULT_MORNING else preference.eveningTime
        val zone = ZoneId.of(preference.timezone)
        val delay = BriefingSchedule.delayMillis(ZonedDateTime.now(zone), time)
        val data = Data.Builder()
            .putString(BriefingWorker.KEY_USER_ID, preference.userId)
            .putString(BriefingWorker.KEY_APP_KEY, preference.appKey)
            .putString(BriefingWorker.KEY_KIND, kind.name)
            .build()
        val request = OneTimeWorkRequestBuilder<BriefingWorker>()
            .setInputData(data)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(
            name,
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** The running worker appends exactly one next-day occurrence to its own unique chain. */
    fun scheduleNext(context: Context, preference: BriefingPreferenceEntity, kind: BriefingKind) {
        val enabled = if (kind == BriefingKind.MORNING) preference.morningEnabled else preference.eveningEnabled
        if (!enabled) return
        val time = if (kind == BriefingKind.MORNING) BriefingSchedule.DEFAULT_MORNING else preference.eveningTime
        val zone = ZoneId.of(preference.timezone)
        val delay = BriefingSchedule.delayMillis(ZonedDateTime.now(zone), time)
        val data = Data.Builder()
            .putString(BriefingWorker.KEY_USER_ID, preference.userId)
            .putString(BriefingWorker.KEY_APP_KEY, preference.appKey)
            .putString(BriefingWorker.KEY_KIND, kind.name)
            .build()
        val request = OneTimeWorkRequestBuilder<BriefingWorker>()
            .setInputData(data)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        val operation = WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            workName(preference.userId, preference.appKey, kind),
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
        // Ensure the successor is persisted before this worker reports success.
        operation.result.get(10, TimeUnit.SECONDS)
    }

    suspend fun rescheduleAll(context: Context, refreshTimezone: Boolean = false) {
        val db = KioskoOfflineDatabaseFactory.open(context)
        try {
            val dao = db.briefingDao()
            dao.allPreferences().forEach { old ->
                val row = if (refreshTimezone) old.copy(
                    timezone = ZoneId.systemDefault().id,
                    pendingSync = true,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ) else old
                if (refreshTimezone) dao.savePreference(row)
                schedule(context, row, replaceExisting = true)
            }
        } finally { db.close() }
    }
}

class BriefingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val userId = inputData.getString(KEY_USER_ID) ?: return Result.failure()
        val appKey = inputData.getString(KEY_APP_KEY) ?: return Result.failure()
        val kind = runCatching { BriefingKind.valueOf(inputData.getString(KEY_KIND) ?: "") }.getOrNull() ?: return Result.failure()
        if (appKey !in KIOSKO_APP_KEYS) return Result.failure()

        val db = KioskoOfflineDatabaseFactory.open(applicationContext)
        val dao = db.briefingDao()
        try {
            val pref = dao.preference(userId, appKey) ?: return Result.success()
            val enabled = if (kind == BriefingKind.MORNING) pref.morningEnabled else pref.eveningEnabled
            if (!enabled) return Result.success()
            val zone = runCatching { ZoneId.of(pref.timezone) }.getOrDefault(ZoneId.of("Africa/Douala"))
            val date = ZonedDateTime.now(zone).toLocalDate()
            val runKey = "$userId:$appKey:${kind.name.lowercase()}:$date"
            val epoch = System.currentTimeMillis()
            val claimed = dao.claimRun(
                BriefingRunEntity(runKey, userId, appKey, kind.name.lowercase(), date.toString(), "processing", epoch + LEASE_MS),
                epoch,
            )
            if (!claimed) {
                val previous = dao.run(runKey)
                return if (previous?.state == "completed") Result.success() else Result.retry()
            }

            try {
                val contract = AppBriefingContracts.require(appKey)
                val snapshots = dao.sections(userId, appKey).associateBy { it.sectionKey }
                val locale = if (pref.locale == "en") Locale.ENGLISH else Locale.FRENCH
                val configuration = Configuration(applicationContext.resources.configuration).apply { setLocale(locale) }
                val localized = applicationContext.createConfigurationContext(configuration)
                val sections = contract.sections.map { definition ->
                    val row = snapshots[definition.key]
                    val items = row?.let {
                        runCatching {
                            val json = JSONArray(it.itemsJson)
                            (0 until json.length()).map { index -> json.getString(index) }
                        }.getOrElse { emptyList() }
                    }.orEmpty()
                    BriefingSection(
                        key = definition.key,
                        kind = definition.kind,
                        title = localized.getString(BriefingTitleResources.resourceId(definition.titleResourceName)),
                        items = items,
                        order = definition.order,
                    )
                }
                val labels = BriefingLabels(
                    morningTitle = localized.getString(R.string.briefing_morning_title),
                    eveningTitle = localized.getString(R.string.briefing_evening_title),
                    dateLabel = localized.getString(R.string.briefing_date_label),
                    noActivity = localized.getString(R.string.briefing_no_activity),
                )
                val appName = applicationContext.applicationInfo.loadLabel(applicationContext.packageManager).toString()
                val summary = BriefingEngine.compose(appName, kind, date, sections, locale, labels)
                val templateKey = if (kind == BriefingKind.MORNING) "morning_briefing" else "evening_briefing"
                val storedTemplate = dao.template(userId, appKey, templateKey, pref.locale)?.bodyTemplate
                val defaultTemplate = if (kind == BriefingKind.MORNING) R.string.whatsapp_template_morning else R.string.whatsapp_template_evening
                val dateText = date.format(DateTimeFormatter.ofPattern(if (pref.locale == "fr") "d MMMM yyyy" else "MMMM d, yyyy", locale))
                val rendered = WhatsAppTemplateEngine.render(
                    storedTemplate ?: localized.getString(defaultTemplate),
                    mapOf(
                        "name" to localized.getString(R.string.briefing_default_name),
                        "amount" to "", "date" to dateText, "app" to appName, "summary" to summary,
                    ),
                )
                WhatsAppMessageSecurity.requireSafe(rendered)
                BriefingNotificationPublisher(applicationContext).post(runKey, summary, rendered, kind)
                // Append the next occurrence before marking this run complete. If the
                // process dies immediately afterwards, the unique work chain survives.
                BriefingWorkScheduler.scheduleNext(applicationContext, pref, kind)
                dao.completeRun(runKey, System.currentTimeMillis())
                return Result.success()
            } catch (error: Exception) {
                dao.failRun(runKey)
                return Result.retry()
            }
        } finally {
            db.close()
        }
    }

    companion object {
        const val KEY_USER_ID = "briefing_user_id"
        const val KEY_APP_KEY = "briefing_app_key"
        const val KEY_KIND = "briefing_kind"
        private const val LEASE_MS = 5 * 60 * 1000L
    }
}
