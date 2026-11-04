package com.naxa.core.security

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.naxa.core.R

@Composable
fun KioskoSessionSecuritySettingsSection() {
    val context = LocalContext.current.applicationContext
    val policy = remember(context) { KioskoSessionLockPolicy(context) }
    var selectedTimeout by remember(policy) { mutableIntStateOf(policy.timeoutMinutes()) }
    var lockOnExit by remember(policy) { mutableStateOf(policy.lockOnAppExit()) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.kiosko_session_security_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.kiosko_session_timeout_label), style = MaterialTheme.typography.bodyMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KioskoSessionLockPolicy.ALLOWED_TIMEOUTS.forEach { minutes ->
                OutlinedButton(
                    onClick = {
                        policy.setTimeoutMinutes(minutes)
                        selectedTimeout = minutes
                    },
                    enabled = selectedTimeout != minutes,
                ) {
                    Text("$minutes min")
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = lockOnExit,
                onCheckedChange = {
                    policy.setLockOnAppExit(it)
                    lockOnExit = it
                },
            )
            Text(stringResource(R.string.kiosko_session_lock_on_exit), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.kiosko_session_security_note), style = MaterialTheme.typography.bodySmall)
    }
}
