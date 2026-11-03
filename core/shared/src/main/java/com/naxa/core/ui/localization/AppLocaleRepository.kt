package com.naxa.core.ui.localization

import android.content.Context
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object AppLocaleRepository {
    private const val PREFS = "kiosko_preferences"
    private const val KEY_LANGUAGE = "app_language"

    fun hasExplicitChoice(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_LANGUAGE, null) in setOf("fr", "en")

    fun currentTag(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_LANGUAGE, null)?.takeIf { it == "fr" || it == "en" } ?: deviceDefaultTag()

    fun deviceDefaultTag(): String = if (Locale.getDefault().language.equals("fr", ignoreCase = true)) "fr" else "en"

    fun save(context: Context, languageTag: String) {
        require(languageTag == "fr" || languageTag == "en")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANGUAGE, languageTag).apply()
    }

    fun locale(context: Context): Locale = Locale.forLanguageTag(currentTag(context))
}

object LocalizedFormatters {
    fun xaf(amount: Long, locale: Locale): String =
        NumberFormat.getIntegerInstance(locale).format(amount).replace('\u202F', ' ').replace('\u00A0', ' ') + " F"

    fun date(instant: Instant, locale: Locale, zoneId: ZoneId = ZoneId.of("Africa/Douala")): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zoneId).format(instant)
}

/** Applies the selected locale to Compose resource lookup for the enclosed application content. */
@androidx.compose.runtime.Composable
fun LocalizedAppContent(languageTag: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    require(languageTag == "fr" || languageTag == "en")
    val base = androidx.compose.ui.platform.LocalContext.current
    val currentConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val configuration = android.content.res.Configuration(currentConfiguration).apply {
        setLocale(Locale.forLanguageTag(languageTag))
    }
    val localizedContext = androidx.compose.runtime.remember(base, languageTag, currentConfiguration) {
        base.createConfigurationContext(configuration)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalConfiguration provides configuration,
        androidx.compose.ui.platform.LocalContext provides localizedContext,
        content = content,
    )
}
