package com.naxa.core.briefing

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val APP_KIOSKO = "kiosko"
const val APP_BOOTIK = "bootik"
const val APP_ZIPPLE = "zipple"
const val APP_NAXA_SERVICES = "naxa_services"
const val APP_COTIZ = "cotiz"
const val APP_LOYABLE = "loyable"
const val APP_NAXA_HOTEL = "naxa_hotel"
val KIOSKO_APP_KEYS = setOf(APP_KIOSKO, APP_BOOTIK, APP_ZIPPLE, APP_NAXA_SERVICES, APP_COTIZ, APP_LOYABLE, APP_NAXA_HOTEL)

enum class BriefingKind { MORNING, EVENING }
enum class BriefingSectionKind { KEY_METRICS, ALERTS, TASKS, DEADLINES }

data class BriefingSection(
    val key: String,
    val kind: BriefingSectionKind,
    val title: String,
    val items: List<String>,
    val order: Int = 0,
)

data class BriefingLabels(
    val morningTitle: String,
    val eveningTitle: String,
    val dateLabel: String,
    val noActivity: String,
)

object BriefingEngine {
    private val order = listOf(
        BriefingSectionKind.KEY_METRICS,
        BriefingSectionKind.ALERTS,
        BriefingSectionKind.TASKS,
        BriefingSectionKind.DEADLINES,
    )

    fun compose(
        appName: String,
        kind: BriefingKind,
        date: LocalDate,
        sections: List<BriefingSection>,
        locale: Locale,
        labels: BriefingLabels,
    ): String {
        require(appName.isNotBlank())
        require(sections.size <= 24) { "A briefing may contain at most 24 sections" }
        require(sections.map { it.key }.distinct().size == sections.size) { "Duplicate briefing section key" }
        val dateText = date.format(DateTimeFormatter.ofPattern(if (locale.language == "fr") "d MMMM yyyy" else "MMMM d, yyyy", locale))
        val title = if (kind == BriefingKind.MORNING) labels.morningTitle else labels.eveningTitle
        val lines = mutableListOf("$title — $appName", "${labels.dateLabel} : $dateText")
        val sorted = sections.sortedWith(compareBy<BriefingSection> { order.indexOf(it.kind) }.thenBy { it.order }.thenBy { it.key })
        sorted.forEach { section ->
            require(section.title.isNotBlank())
            require(section.items.size <= 30)
            lines += ""
            lines += "${section.title} :"
            if (section.items.isEmpty()) {
                lines += "• ${labels.noActivity}"
            } else {
                section.items.forEach { item ->
                    require(item.isNotBlank() && item.length <= 240)
                    lines += "• ${item.trim()}"
                }
            }
        }
        val message = lines.joinToString("\n")
        WhatsAppMessageSecurity.requireSafe(message)
        return message
    }
}

data class BriefingSectionDefinition(
    val key: String,
    val kind: BriefingSectionKind,
    val titleResourceName: String,
    val order: Int,
)

data class AppBriefingContract(
    val appKey: String,
    val sections: List<BriefingSectionDefinition>,
)

/** Stable section vocabulary; each product maps its own local business data to these slots. */
object AppBriefingContracts {
    private fun sections(prefix: String) = listOf(
        BriefingSectionDefinition("$prefix.metrics", BriefingSectionKind.KEY_METRICS, "briefing_${prefix}_metrics", 0),
        BriefingSectionDefinition("$prefix.alerts", BriefingSectionKind.ALERTS, "briefing_${prefix}_alerts", 1),
        BriefingSectionDefinition("$prefix.tasks", BriefingSectionKind.TASKS, "briefing_${prefix}_tasks", 2),
        BriefingSectionDefinition("$prefix.deadlines", BriefingSectionKind.DEADLINES, "briefing_${prefix}_deadlines", 3),
    )

    val all: Map<String, AppBriefingContract> = listOf(
        AppBriefingContract(APP_KIOSKO, sections("kiosko")),
        AppBriefingContract(APP_BOOTIK, sections("bootik")),
        AppBriefingContract(APP_ZIPPLE, sections("zipple")),
        AppBriefingContract(APP_NAXA_SERVICES, sections("naxa_services")),
        AppBriefingContract(APP_COTIZ, sections("cotiz")),
        AppBriefingContract(APP_LOYABLE, sections("loyable")),
        AppBriefingContract(APP_NAXA_HOTEL, sections("naxa_hotel")),
    ).associateBy { it.appKey }

    fun require(appKey: String): AppBriefingContract =
        all[appKey] ?: throw IllegalArgumentException("Unsupported app key")
}
