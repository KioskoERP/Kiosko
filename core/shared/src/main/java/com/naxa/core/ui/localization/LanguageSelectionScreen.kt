package com.naxa.core.ui.localization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.naxa.core.R
import com.naxa.core.ui.components.LargePrimaryButton

@Composable
fun FirstLaunchLanguageScreen(onContinue: (String) -> Unit) {
    val context = LocalContext.current
    var selected by remember(context) { mutableStateOf(AppLocaleRepository.currentTag(context)) }
    Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(stringResource(R.string.language_selection_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.language_selection_description))
        if (selected == "fr") {
            LargePrimaryButton(stringResource(R.string.language_french_selected), onClick = { AppLocaleRepository.save(context, "fr"); selected = "fr"; onContinue("fr") })
            OutlinedButton(onClick = { AppLocaleRepository.save(context, "en"); selected = "en"; onContinue("en") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.language_english)) }
        } else {
            LargePrimaryButton(stringResource(R.string.language_english_selected), onClick = { AppLocaleRepository.save(context, "en"); selected = "en"; onContinue("en") })
            OutlinedButton(onClick = { AppLocaleRepository.save(context, "fr"); selected = "fr"; onContinue("fr") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.language_french)) }
        }
    }
}
