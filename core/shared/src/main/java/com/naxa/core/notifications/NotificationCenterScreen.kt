package com.naxa.core.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.naxa.core.R

@Composable
fun NotificationCenterScreen(
    notifications: List<LocalNotificationEntity>,
    onMarkRead: (LocalNotificationEntity) -> Unit,
    onReplayAction: (LocalNotificationEntity) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.notification_center_title), style = MaterialTheme.typography.headlineSmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notifications, key = { it.id }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val categoryLabel = when (item.category) {
                            NotificationCategories.CRITICAL -> stringResource(R.string.notification_category_critical)
                            NotificationCategories.OPERATIONS -> stringResource(R.string.notification_category_operations)
                            NotificationCategories.SUBSCRIPTION -> stringResource(R.string.notification_category_subscription)
                            NotificationCategories.AI_COACHING -> stringResource(R.string.notification_category_ai)
                            else -> stringResource(R.string.notification_category_information)
                        }
                        Text(categoryLabel, style = MaterialTheme.typography.labelMedium)
                        Text(localizedResource(item.titleKey, R.string.notification_generic_title), style = MaterialTheme.typography.titleMedium)
                        Text(localizedResource(item.bodyKey, R.string.notification_generic_body), style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (item.readAt == null) Button(onClick = { onMarkRead(item) }) { Text(stringResource(R.string.notification_mark_read)) }
                            if (item.actionKey != null && item.actionDoneAt == null) Button(onClick = { onReplayAction(item) }) { Text(stringResource(R.string.notification_replay_action)) }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun localizedResource(key: String, fallback: Int): String {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(key, "string", context.packageName)
    return if (id != 0) stringResource(id) else stringResource(fallback)
}
