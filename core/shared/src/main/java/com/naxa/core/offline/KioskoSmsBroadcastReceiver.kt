package com.naxa.core.offline

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import com.naxa.core.security.KioskoAuthSessionVault
import com.naxa.core.sms.KioskoOrangeMoneySmsParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives only the Android SMS broadcast. No SMS content is logged or persisted in raw form.
 * The event is processed only after explicit consent, permissions, and an authenticated Kiosko
 * point-of-sale session have been configured.
 */
class KioskoSmsBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }
            .getOrNull()
            .orEmpty()
        if (messages.isEmpty()) return

        val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
        if (sender != KioskoOrangeMoneySmsParser.OFFICIAL_SENDER) return

        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        if (body.isBlank()) return
        val messageTimestamp = messages.minOfOrNull { it.timestampMillis }
            ?.takeIf { it > 0L }
            ?: System.currentTimeMillis()

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED
                ) return@launch

                val session = KioskoAuthSessionVault(appContext).load() ?: return@launch
                if (session.appCode != "kiosko") return@launch

                val database = KioskoOfflineDatabaseFactory.open(appContext)
                KioskoSmsAccountingRepository(appContext, database).captureIncomingMessage(
                    session = session,
                    senderAddress = sender,
                    body = body,
                    receivedAtEpochMs = messageTimestamp,
                )
            } catch (failure: Exception) {
                // Deliberately exclude sender payload/body, phone numbers, and tokens from logs.
                Log.w(TAG, "OrangeMoney SMS intake failed (${failure.javaClass.simpleName})")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "KioskoSmsReceiver"
    }
}
