package com.naxa.core.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.naxa.core.ai.LocalAssistantScreen
import com.naxa.core.distribution.RemoteAppVersionChecker
import com.naxa.core.distribution.VersionDecision
import com.naxa.core.security.KioskoAuthenticationGate
import com.naxa.core.security.KioskoAuthSession
import com.naxa.core.security.KioskoSessionSecuritySettingsSection
import com.naxa.core.sms.KioskoSmsAccountingSetupSection
import com.naxa.core.ui.localization.AppLocaleRepository
import com.naxa.core.ui.localization.FirstLaunchLanguageScreen
import com.naxa.core.ui.localization.LanguageSettingsSection
import com.naxa.core.ui.localization.LocalizedAppContent
import com.naxa.core.ui.theme.AppAppearanceRepository
import com.naxa.core.ui.theme.ProductTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shared, offline-first themed shell used by all seven Android application entry points. */
@Composable
fun ProductAppRoot(
    appKey: String,
    appTitle: String,
    currentVersionCode: Long = 1L,
    supabaseUrl: String = "",
    publishableKey: String = "",
) {
    require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
    val context = LocalContext.current
    var language by remember(context) { mutableStateOf(AppLocaleRepository.currentTag(context)) }
    var hasChosenLanguage by remember(context) { mutableStateOf(AppLocaleRepository.hasExplicitChoice(context)) }
    var darkMode by remember(context, appKey) { mutableStateOf(AppAppearanceRepository.isDark(context, appKey)) }
    var updateDecision by remember(appKey) { mutableStateOf<VersionDecision?>(null) }

    LaunchedEffect(appKey, currentVersionCode, supabaseUrl, publishableKey) {
        if (supabaseUrl.startsWith("https://") && publishableKey.isNotBlank()) {
            updateDecision = withContext(Dispatchers.IO) {
                runCatching {
                    RemoteAppVersionChecker(supabaseUrl, publishableKey)
                        .checkWithCache(context, appKey, currentVersionCode)
                }.getOrNull()
            }
        }
    }

    ProductTheme(appKey = appKey, darkTheme = darkMode) {
        LocalizedAppContent(languageTag = language) {
            when {
                updateDecision?.updateRequired == true -> {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(stringResource(R.string.build_update_required), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.build_update_detail), style = MaterialTheme.typography.bodyLarge)
                        updateDecision?.downloadUrl?.let { link ->
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                                },
                            ) {
                                Text(stringResource(R.string.build_update_download))
                            }
                        }
                    }
                }
                !hasChosenLanguage -> {
                    FirstLaunchLanguageScreen(onContinue = { selected ->
                        language = selected
                        hasChosenLanguage = true
                    })
                }
                appKey == "kiosko" -> {
                    if (!supabaseUrl.startsWith("https://") || publishableKey.isBlank()) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(appTitle, style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(R.string.kiosko_auth_configuration_required))
                        }
                    } else {
                        KioskoAuthenticationGate(
                            appCode = appKey,
                            appTitle = appTitle,
                            supabaseUrl = supabaseUrl,
                            publishableKey = publishableKey,
                        ) { session ->
                            ProductWorkspaceContent(
                                appKey = appKey,
                                appTitle = appTitle,
                                outletName = session.outletName,
                                session = session,
                                language = language,
                                darkMode = darkMode,
                                onLanguageChanged = { language = it },
                                onDarkModeChanged = {
                                    darkMode = it
                                    AppAppearanceRepository.save(context, appKey, it)
                                },
                            )
                        }
                    }
                }
                else -> {
                    ProductWorkspaceContent(
                        appKey = appKey,
                        appTitle = appTitle,
                        outletName = null,
                        session = null,
                        language = language,
                        darkMode = darkMode,
                        onLanguageChanged = { language = it },
                        onDarkModeChanged = {
                            darkMode = it
                            AppAppearanceRepository.save(context, appKey, it)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductWorkspaceContent(
    appKey: String,
    appTitle: String,
    outletName: String?,
    session: KioskoAuthSession?,
    language: String,
    darkMode: Boolean,
    onLanguageChanged: (String) -> Unit,
    onDarkModeChanged: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(appTitle, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        if (!outletName.isNullOrBlank()) {
            Text(outletName, style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(R.string.product_workspace_title), style = MaterialTheme.typography.titleLarge)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.product_workspace_description), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.product_offline_ready),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(
            stringResource(R.string.assistant_metrics_not_connected),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LocalAssistantScreen(appKey = appKey, metrics = emptyMap(), languageTag = language)
        if (appKey == "kiosko" && session != null) {
            KioskoSmsAccountingSetupSection(session)
        }
        Text(
            stringResource(R.string.product_settings_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        LanguageSettingsSection(onLanguageChanged = onLanguageChanged)
        if (appKey == "kiosko") KioskoSessionSecuritySettingsSection()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onDarkModeChanged(!darkMode) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(if (darkMode) R.string.appearance_switch_light else R.string.appearance_switch_dark))
            }
        }
    }
}
