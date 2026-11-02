package com.naxa.core.briefing

import com.naxa.core.R

object BriefingTitleResources {
    private val ids = mapOf(
        "briefing_kiosko_metrics" to R.string.briefing_kiosko_metrics,
        "briefing_kiosko_alerts" to R.string.briefing_kiosko_alerts,
        "briefing_kiosko_tasks" to R.string.briefing_kiosko_tasks,
        "briefing_kiosko_deadlines" to R.string.briefing_kiosko_deadlines,
        "briefing_bootik_metrics" to R.string.briefing_bootik_metrics,
        "briefing_bootik_alerts" to R.string.briefing_bootik_alerts,
        "briefing_bootik_tasks" to R.string.briefing_bootik_tasks,
        "briefing_bootik_deadlines" to R.string.briefing_bootik_deadlines,
        "briefing_zipple_metrics" to R.string.briefing_zipple_metrics,
        "briefing_zipple_alerts" to R.string.briefing_zipple_alerts,
        "briefing_zipple_tasks" to R.string.briefing_zipple_tasks,
        "briefing_zipple_deadlines" to R.string.briefing_zipple_deadlines,
        "briefing_naxa_services_metrics" to R.string.briefing_naxa_services_metrics,
        "briefing_naxa_services_alerts" to R.string.briefing_naxa_services_alerts,
        "briefing_naxa_services_tasks" to R.string.briefing_naxa_services_tasks,
        "briefing_naxa_services_deadlines" to R.string.briefing_naxa_services_deadlines,
        "briefing_cotiz_metrics" to R.string.briefing_cotiz_metrics,
        "briefing_cotiz_alerts" to R.string.briefing_cotiz_alerts,
        "briefing_cotiz_tasks" to R.string.briefing_cotiz_tasks,
        "briefing_cotiz_deadlines" to R.string.briefing_cotiz_deadlines,
        "briefing_loyable_metrics" to R.string.briefing_loyable_metrics,
        "briefing_loyable_alerts" to R.string.briefing_loyable_alerts,
        "briefing_loyable_tasks" to R.string.briefing_loyable_tasks,
        "briefing_loyable_deadlines" to R.string.briefing_loyable_deadlines,
        "briefing_naxa_hotel_metrics" to R.string.briefing_naxa_hotel_metrics,
        "briefing_naxa_hotel_alerts" to R.string.briefing_naxa_hotel_alerts,
        "briefing_naxa_hotel_tasks" to R.string.briefing_naxa_hotel_tasks,
        "briefing_naxa_hotel_deadlines" to R.string.briefing_naxa_hotel_deadlines,
    )
    fun resourceId(key: String): Int = ids[key] ?: error("Unknown briefing title key: $key")
}
