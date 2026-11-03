package com.naxa.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import com.naxa.core.R
import androidx.compose.ui.unit.dp
import com.naxa.core.ui.theme.SemanticStatusKind
import com.naxa.core.ui.theme.SemanticStatusColor

@Composable
fun LargePrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SemanticStatusLabel(label: String, kind: SemanticStatusKind, modifier: Modifier = Modifier) {
    val (background, foreground) = SemanticStatusColor(kind)
    val icon = when (kind) {
        SemanticStatusKind.SUCCESS -> "✓"
        SemanticStatusKind.ALERT -> "!"
        SemanticStatusKind.WARNING -> "!"
    }
    Card(
        modifier = modifier.semantics { contentDescription = "$icon $label" },
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(icon, color = foreground, fontWeight = FontWeight.Bold)
            Text(label, color = foreground, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SyncStateIndicator(label: String, synced: Boolean, modifier: Modifier = Modifier) {
    val icon = if (synced) "✓" else "!"
    val description = stringResource(if (synced) R.string.sync_status_done_accessibility else R.string.sync_status_waiting_accessibility, label)
    Row(
        modifier = modifier.semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(icon, color = if (synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun LargeInputField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp), singleLine = true,
    )
}

@Composable
fun SimpleSettingsSection(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        content()
    }
}
