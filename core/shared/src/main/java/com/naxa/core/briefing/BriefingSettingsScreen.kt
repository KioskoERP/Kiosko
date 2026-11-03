package com.naxa.core.briefing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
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
fun BriefingSettingsScreen(
    current: BriefingPreferenceEntity,
    onSave: (BriefingPreferenceEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var morningEnabled by remember(current) { mutableStateOf(current.morningEnabled) }
    var eveningEnabled by remember(current) { mutableStateOf(current.eveningEnabled) }
    var eveningTime by remember(current) { mutableStateOf(current.eveningTime) }
    val validTime = runCatching { BriefingSchedule.parseTime(eveningTime); true }.getOrDefault(false)
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.briefing_settings_title))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Text(stringResource(R.string.briefing_morning_title)); Text(stringResource(R.string.briefing_morning_fixed_time)) }
            Switch(checked = morningEnabled, onCheckedChange = { morningEnabled = it })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.briefing_evening_title))
            Switch(checked = eveningEnabled, onCheckedChange = { eveningEnabled = it })
        }
        OutlinedTextField(
            value = eveningTime, onValueChange = { eveningTime = it },
            label = { Text(stringResource(R.string.briefing_evening_time)) },
            isError = !validTime, singleLine = true,
            supportingText = { if (!validTime) Text(stringResource(R.string.briefing_time_invalid)) },
        )
        Button(
            enabled = validTime,
            onClick = { onSave(current.copy(
                morningEnabled = morningEnabled,
                morningTime = BriefingSchedule.DEFAULT_MORNING,
                eveningEnabled = eveningEnabled,
                eveningTime = eveningTime,
            )) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.briefing_save)) }
    }
}

@Composable
fun WhatsAppTemplateEditor(
    initialTemplate: String,
    onSave: (String) -> Unit,
    onPreview: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var value by remember(initialTemplate) { mutableStateOf(initialTemplate) }
    val safe = runCatching {
        val keys = Regex("\\{\\{([a-z_]+)}}").findAll(value).map { it.groupValues[1] }.toSet()
        val variables = keys.associateWith { key -> when (key) {
            "name" -> "Client"; "amount" -> "45 000 F"; "date" -> "2 novembre 2026"
            "app" -> "Kiosko"; "summary" -> "Aucune activité à signaler"; else -> ""
        } }
        WhatsAppTemplateEngine.render(value, variables)
        true
    }.getOrDefault(false)
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.whatsapp_template_editor_title))
        Text(stringResource(R.string.whatsapp_template_variables))
        OutlinedTextField(
            value = value, onValueChange = { value = it },
            label = { Text(stringResource(R.string.whatsapp_template_body)) },
            minLines = 5, modifier = Modifier.fillMaxWidth(),
            isError = !safe,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = safe, onClick = { onSave(value) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.whatsapp_template_save))
            }
            Button(enabled = safe, onClick = { onPreview(value) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.whatsapp_template_preview))
            }
        }
    }
}
