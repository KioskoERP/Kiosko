package com.naxa.core.notifications

import com.naxa.core.subscription.SubscriptionRuntimeGate

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

class KioskoFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        CoroutineScope(Dispatchers.IO).launch { runCatching { NotificationRuntime.tokenRegistrar?.register(token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        // Never surface business notifications when the local subscription gate is closed or unknown.
        if (!SubscriptionRuntimeGate.canReceiveBusinessNotifications()) return
        val data = message.data
        val notificationId = data["notification_id"] ?: return
        val userId = NotificationRuntime.userId ?: return
        val appKey = data["app_code"] ?: NotificationRuntime.appKey ?: return
        val category = data["category"]?.takeIf { it in NotificationCategories.all } ?: NotificationCategories.INFORMATION
        val event = NotificationEvent(
            id = notificationId,
            userId = userId,
            appKey = appKey,
            eventKey = data["event_key"] ?: notificationId,
            category = category,
            titleKey = data["title_key"] ?: "notification_generic_title",
            bodyKey = data["body_key"] ?: "notification_generic_body",
            critical = data["critical"] == "true" || category == NotificationCategories.CRITICAL,
        )
        CoroutineScope(Dispatchers.IO).launch {
            val repository = NotificationRuntime.repository
            val activeUser = NotificationRuntime.userId
            if (repository != null && activeUser != null) {
                runCatching { repository.receive(event.copy(userId = activeUser), online = true) }
            } else {
                // FCM may cold-start the process before a login-scoped runtime is installed.
                // The push contains only localization keys and a server UUID, never business data.
                // Display the generic/localized alert now; the inbox is recovered from the API after login.
                runCatching { LocalNotificationPublisher(applicationContext).post(event) }
            }
        }
    }
}
