package com.naxa.core.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

/** Localized, reusable display for the rules engine outputs. */
@Composable
fun LocalInsightPanel(score: HealthScore, forecast: StockForecast, anomalies: List<Anomaly>, suggestions: List<CoachSuggestion>, languageTag: String) {
    val locale = insightLocale(languageTag)
    fun n(value: Double): String = NumberFormat.getNumberInstance(locale).format(value)
    val band = when (score.bandKey) {
        "insight.health.healthy" -> com.naxa.core.R.string.insight_health_healthy
        "insight.health.watch" -> com.naxa.core.R.string.insight_health_watch
        else -> com.naxa.core.R.string.insight_health_critical
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(com.naxa.core.R.string.insight_health_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(com.naxa.core.R.string.insight_health_score, score.score, stringResource(band)), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(com.naxa.core.R.string.insight_health_breakdown, score.stockScore, score.salesScore, score.cashScore, score.operationsScore))
            Text(stringResource(com.naxa.core.R.string.insight_forecast_title), style = MaterialTheme.typography.titleMedium)
            if (forecast.daysUntilEmpty == null) {
                Text(stringResource(com.naxa.core.R.string.insight_forecast_no_consumption))
            } else {
                Text(stringResource(com.naxa.core.R.string.insight_forecast_estimate,
                    n(forecast.averageDailyUse), n(forecast.currentStock), n(forecast.daysUntilEmpty), forecast.estimatedEmptyDay.orEmpty(),
                    stringResource(if (forecast.seasonalityApplied) com.naxa.core.R.string.insight_seasonality_on else com.naxa.core.R.string.insight_seasonality_off)))
            }
            if (anomalies.isNotEmpty()) {
                Text(stringResource(com.naxa.core.R.string.insight_anomalies_title), style = MaterialTheme.typography.titleMedium)
                anomalies.forEach { anomaly ->
                    Text(stringResource(com.naxa.core.R.string.insight_anomaly, anomaly.day, n(anomaly.value), n(anomaly.expected), n(kotlin.math.abs(anomaly.zScore))))
                }
            }
            if (suggestions.isNotEmpty()) {
                Text(stringResource(com.naxa.core.R.string.insight_coach_title), style = MaterialTheme.typography.titleMedium)
                suggestions.forEach { suggestion ->
                    val title = when (suggestion.titleKey) {
                        "insight.coach.weak_title" -> com.naxa.core.R.string.insight_coach_weak_title
                        "insight.coach.anomaly_title" -> com.naxa.core.R.string.insight_coach_anomaly_title
                        "insight.coach.restock_title" -> com.naxa.core.R.string.insight_coach_restock_title
                        else -> com.naxa.core.R.string.insight_coach_stable_title
                    }
                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(when (suggestion.explanationKey) {
                        "insight.anomaly.deviation" -> com.naxa.core.R.string.insight_coach_anomaly_reason
                        "insight.forecast.estimate" -> com.naxa.core.R.string.insight_coach_restock_reason
                        else -> com.naxa.core.R.string.insight_coach_health_reason
                    }))
                }
            }
        }
    }
}

private fun insightLocale(languageTag: String): Locale =
    if (languageTag.startsWith("en", true)) Locale.US else Locale.FRANCE
