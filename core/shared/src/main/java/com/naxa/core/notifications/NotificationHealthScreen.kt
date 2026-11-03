package com.naxa.core.notifications
import com.naxa.core.R

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.app.ActivityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

 data class NotificationHealthSnapshot(
    val permissionGranted: Boolean,
    val notificationsEnabled: Boolean,
    val batteryOptimized: Boolean,
    val backgroundRestricted: Boolean,
    val lastSyncAt: String?,
    val manufacturer: String,
)

object NotificationHealthMonitor {
    fun snapshot(context: Context, lastSyncAt: String?): NotificationHealthSnapshot {
        val permission = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryOptimized = Build.VERSION.SDK_INT >= 23 && !power.isIgnoringBatteryOptimizations(context.packageName)
        val backgroundRestricted = if (Build.VERSION.SDK_INT >= 28) {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isBackgroundRestricted
        } else false
        return NotificationHealthSnapshot(
            permissionGranted = permission,
            notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            batteryOptimized = batteryOptimized,
            backgroundRestricted = backgroundRestricted,
            lastSyncAt = lastSyncAt,
            manufacturer = Build.MANUFACTURER.orEmpty().lowercase(),
        )
    }
}

object DeviceConfigurationGuide {
    fun steps(manufacturer: String): List<Int> = when {
        listOf("xiaomi", "redmi", "poco").any { it in manufacturer } -> listOf(R.string.setup_xiaomi_1, R.string.setup_xiaomi_2, R.string.setup_xiaomi_3)
        listOf("oppo", "realme", "oneplus").any { it in manufacturer } -> listOf(R.string.setup_oppo_1, R.string.setup_oppo_2, R.string.setup_oppo_3)
        listOf("vivo", "iqoo").any { it in manufacturer } -> listOf(R.string.setup_vivo_1, R.string.setup_vivo_2)
        listOf("huawei", "honor").any { it in manufacturer } -> listOf(R.string.setup_huawei_1, R.string.setup_huawei_2, R.string.setup_huawei_3)
        "samsung" in manufacturer -> listOf(R.string.setup_samsung_1, R.string.setup_samsung_2)
        listOf("tecno", "infinix", "itel", "transsion").any { it in manufacturer } -> listOf(R.string.setup_transsion_1, R.string.setup_transsion_2, R.string.setup_transsion_3)
        else -> listOf(R.string.setup_generic_1, R.string.setup_generic_2)
    }
}

@Composable
fun NotificationHealthScreen(lastSyncAt: String?, onOpenNotificationSettings: () -> Unit = {}, onOpenBatterySettings: () -> Unit = {}) {
    val context = LocalContext.current
    val health = NotificationHealthMonitor.snapshot(context, lastSyncAt)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val steps = DeviceConfigurationGuide.steps(health.manufacturer)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.notification_health_title), style = MaterialTheme.typography.headlineSmall)
        HealthRow(stringResource(R.string.notification_health_permission), if (health.permissionGranted) stringResource(R.string.notification_health_ok) else stringResource(R.string.notification_health_missing))
        HealthRow(stringResource(R.string.notification_health_enabled), if (health.notificationsEnabled) stringResource(R.string.notification_health_ok) else stringResource(R.string.notification_health_missing))
        HealthRow(stringResource(R.string.notification_health_battery), if (health.batteryOptimized) stringResource(R.string.notification_health_restricted) else stringResource(R.string.notification_health_ok))
        HealthRow(stringResource(R.string.notification_health_background), if (health.backgroundRestricted) stringResource(R.string.notification_health_restricted) else stringResource(R.string.notification_health_ok))
        HealthRow(stringResource(R.string.notification_health_last_sync), health.lastSyncAt ?: stringResource(R.string.notification_health_never))
        if (!health.permissionGranted && Build.VERSION.SDK_INT >= 33) {
            Button(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.notification_health_enable)) }
        }
        Button(onClick = { onOpenNotificationSettings(); context.openNotificationSettings() }) { Text(stringResource(R.string.notification_health_open_settings)) }
        Button(onClick = { onOpenBatterySettings(); context.openBatterySettings() }) { Text(stringResource(R.string.notification_health_battery_settings)) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.notification_setup_guide), style = MaterialTheme.typography.titleMedium)
                steps.forEach { Text("• ${stringResource(it)}", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun HealthRow(label: String, value: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun Context.openNotificationSettings() {
    val intent = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
}

private fun Context.openBatterySettings() {
    val intent = if (Build.VERSION.SDK_INT >= 23) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
}

@Composable
fun NotificationSetupWizard(onFinish: () -> Unit) {
    val context = LocalContext.current
    val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val permissionGranted = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.notification_setup_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.notification_setup_intro))
        if (!permissionGranted && Build.VERSION.SDK_INT >= 33) {
            Button(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.notification_health_enable))
            }
        }
        DeviceConfigurationGuide.steps(manufacturer).forEachIndexed { index, resource ->
            Text("${index + 1}. ${stringResource(resource)}")
        }
        Button(onClick = { context.openNotificationSettings() }) { Text(stringResource(R.string.notification_health_open_settings)) }
        Button(onClick = { NotificationSetupState.markCompleted(context); onFinish() }) { Text(stringResource(R.string.notification_setup_done)) }
    }
}


/** Place this gate around the first authenticated app destination on first launch. */
@Composable
fun NotificationFirstRunGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var showWizard by remember { mutableStateOf(NotificationSetupState.shouldShowWizard(context)) }
    if (showWizard) {
        NotificationSetupWizard(onFinish = { showWizard = false })
    } else {
        content()
    }
}
