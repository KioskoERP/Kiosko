package com.naxa.core.notifications
import com.naxa.core.R

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object KioskoNotificationChannels {
    const val CRITICAL = "kiosko_critical"
    const val OPERATIONS = "kiosko_operations"
    const val SUBSCRIPTION = "kiosko_subscription"
    const val INFORMATION = "kiosko_information"
    const val AI_COACHING = "kiosko_ai_coaching"

    fun id(category: String) = when (category) {
        NotificationCategories.CRITICAL -> CRITICAL
        NotificationCategories.OPERATIONS -> OPERATIONS
        NotificationCategories.SUBSCRIPTION -> SUBSCRIPTION
        NotificationCategories.AI_COACHING -> AI_COACHING
        else -> INFORMATION
    }

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channels = listOf(
            NotificationChannel(CRITICAL, context.getString(R.string.notification_channel_critical), NotificationManager.IMPORTANCE_HIGH).apply { description = context.getString(R.string.notification_channel_critical_desc) },
            NotificationChannel(OPERATIONS, context.getString(R.string.notification_channel_operations), NotificationManager.IMPORTANCE_DEFAULT).apply { description = context.getString(R.string.notification_channel_operations_desc) },
            NotificationChannel(SUBSCRIPTION, context.getString(R.string.notification_channel_subscription), NotificationManager.IMPORTANCE_DEFAULT).apply { description = context.getString(R.string.notification_channel_subscription_desc) },
            NotificationChannel(INFORMATION, context.getString(R.string.notification_channel_information), NotificationManager.IMPORTANCE_LOW).apply { description = context.getString(R.string.notification_channel_information_desc) },
            NotificationChannel(AI_COACHING, context.getString(R.string.notification_channel_ai), NotificationManager.IMPORTANCE_LOW).apply { description = context.getString(R.string.notification_channel_ai_desc) },
        )
        manager.createNotificationChannels(channels)
    }
}

class LocalNotificationPublisher(private val context: Context) {
    fun post(event: NotificationEvent): Boolean {
        KioskoNotificationChannels.create(context)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = launch?.let {
            it.putExtra("notification_id", event.id)
            PendingIntent.getActivity(context, event.id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, KioskoNotificationChannels.id(event.category))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getStringResourceOrFallback(event.titleKey, R.string.notification_generic_title))
            .setContentText(context.getStringResourceOrFallback(event.bodyKey, R.string.notification_generic_body))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getStringResourceOrFallback(event.bodyKey, R.string.notification_generic_body)))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setCategory(if (event.critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setPriority(if (event.critical) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(event.id.hashCode(), notification)
        return true
    }

    private fun Context.getStringResourceOrFallback(key: String, fallback: Int): String {
        val resourceId = resources.getIdentifier(key, "string", packageName)
        return if (resourceId != 0) getString(resourceId) else getString(fallback)
    }
}
