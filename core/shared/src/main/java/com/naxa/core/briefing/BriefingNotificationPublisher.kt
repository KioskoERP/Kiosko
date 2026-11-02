package com.naxa.core.briefing

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.naxa.core.R
import com.naxa.core.notifications.KioskoNotificationChannels

class BriefingNotificationPublisher(private val context: Context) {
    fun post(runKey: String, summary: String, whatsappMessage: String, kind: BriefingKind): Boolean {
        WhatsAppMessageSecurity.requireSafe(summary)
        WhatsAppMessageSecurity.requireSafe(whatsappMessage)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        KioskoNotificationChannels.create(context)
        val shareIntent = Intent(context, BriefingShareReceiver::class.java)
            .setAction(BriefingShareReceiver.ACTION_SHARE)
            .putExtra(BriefingShareReceiver.EXTRA_MESSAGE, whatsappMessage)
        val sharePending = PendingIntent.getBroadcast(
            context, runKey.hashCode(), shareIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(if (kind == BriefingKind.MORNING) R.string.briefing_morning_title else R.string.briefing_evening_title)
        val notification = NotificationCompat.Builder(context, KioskoNotificationChannels.INFORMATION)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(summary.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .addAction(android.R.drawable.ic_menu_share, context.getString(R.string.briefing_send_whatsapp), sharePending)
            .build()
        NotificationManagerCompat.from(context).notify(runKey.hashCode(), notification)
        return true
    }
}

class BriefingShareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val message = intent?.getStringExtra(EXTRA_MESSAGE) ?: return
        runCatching {
            WhatsAppMessageSecurity.requireSafe(message)
            val url = WhatsAppLinkBuilder.build(message)
            context.startActivity(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    companion object {
        const val ACTION_SHARE = "com.naxa.core.briefing.SHARE_WHATSAPP"
        const val EXTRA_MESSAGE = "briefing_whatsapp_message"
    }
}
