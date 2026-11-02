package com.naxa.core.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.naxa.core.R

@Composable
fun NotificationPreferencesScreen(
    enabledCategories: Set<String>,
    onToggle: (category: String, enabled: Boolean) -> Unit,
    quietHoursStart: String? = null,
    quietHoursEnd: String? = null,
    quietHoursTimezone: String = "Africa/Douala",
    onQuietHoursSave: (start: String?, end: String?, timezone: String) -> Unit = { _, _, _ -> },
) {
    var start by remember(quietHoursStart) { mutableStateOf(quietHoursStart.orEmpty()) }
    var end by remember(quietHoursEnd) { mutableStateOf(quietHoursEnd.orEmpty()) }
    val timePattern = Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")
    val quietHoursValid = (start.isBlank() && end.isBlank()) || (timePattern.matches(start) && timePattern.matches(end))
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.notification_preferences_title), style = MaterialTheme.typography.headlineSmall)
        NotificationCategories.all.forEach { category ->
            val critical = category == NotificationCategories.CRITICAL
            val label = when (category) {
                NotificationCategories.OPERATIONS -> stringResource(R.string.notification_category_operations)
                NotificationCategories.SUBSCRIPTION -> stringResource(R.string.notification_category_subscription)
                NotificationCategories.AI_COACHING -> stringResource(R.string.notification_category_ai)
                NotificationCategories.CRITICAL -> stringResource(R.string.notification_category_critical)
                else -> stringResource(R.string.notification_category_information)
            }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        if (critical) Text(stringResource(R.string.notification_critical_mandatory), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = critical || category in enabledCategories, enabled = !critical,
                        onCheckedChange = { onToggle(category, it) })
                }
            }
        }
        Text(stringResource(R.string.notification_quiet_hours_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = start, onValueChange = { start = it }, singleLine = true,
            label = { Text(stringResource(R.string.notification_quiet_hours_start)) },
            placeholder = { Text("22:00") }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = end, onValueChange = { end = it }, singleLine = true,
            label = { Text(stringResource(R.string.notification_quiet_hours_end)) },
            placeholder = { Text("07:00") }, modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.notification_quiet_hours_timezone), style = MaterialTheme.typography.bodySmall)
        Button(
            onClick = { onQuietHoursSave(start.ifBlank { null }, end.ifBlank { null }, quietHoursTimezone) },
            enabled = quietHoursValid, modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.notification_quiet_hours_save)) }
    }
}
