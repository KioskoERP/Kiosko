package com.naxa.core.ui.localization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.naxa.core.R

/** Reuse this section in the settings route after first launch. */
@Composable
fun LanguageSettingsSection(onLanguageChanged: (String) -> Unit = {}) {
    val context = LocalContext.current
    var current by remember(context) { mutableStateOf(AppLocaleRepository.currentTag(context)) }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { AppLocaleRepository.save(context, "fr"); current = "fr"; onLanguageChanged("fr") }, enabled = current != "fr") {
            Text(stringResource(R.string.language_french))
        }
        OutlinedButton(onClick = { AppLocaleRepository.save(context, "en"); current = "en"; onLanguageChanged("en") }, enabled = current != "en") {
            Text(stringResource(R.string.language_english))
        }
    }
}
