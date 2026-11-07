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
import com.naxa.core.sms.KioskoSmsServiceCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Receives Android SMS broadcasts and forwards only service candidates. No SMS content is logged or persisted in raw form.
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
        

        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        if (body.isBlank() || !KioskoSmsServiceCatalog.isServiceCandidate(sender, body)) return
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

                // Wait briefly for the platform SMS provider to persist the message, then
                // reuse its row ID so a later history import does not flag the same SMS as fraud.
                delay(500L)
                val inboxReference = findInboxMessageReference(
                    context = appContext,
                    sender = sender,
                    body = body,
                    eventTimestamp = messageTimestamp,
                )
                val database = KioskoOfflineDatabaseFactory.open(appContext)
                KioskoSmsAccountingRepository(appContext, database).captureIncomingMessage(
                    session = session,
                    senderAddress = sender,
                    body = body,
                    // Historical import uses Telephony.Sms.DATE. Reuse that exact provider
                    // timestamp so live reception and later import converge on one stable ID.
                    receivedAtEpochMs = inboxReference?.receivedAtEpochMs ?: messageTimestamp,
                    sourceMessageId = inboxReference?.rowId,
                )
            } catch (failure: Exception) {
                // Deliberately exclude sender payload/body, phone numbers, and tokens from logs.
                Log.w(TAG, "Service SMS intake failed (${failure.javaClass.simpleName})")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private data class InboxMessageReference(
        val rowId: String,
        val receivedAtEpochMs: Long,
    )

    private fun findInboxMessageReference(
        context: Context,
        sender: String,
        body: String,
        eventTimestamp: Long,
    ): InboxMessageReference? {
        val toleranceMs = 10 * 60 * 1000L
        val start = (eventTimestamp - toleranceMs).coerceAtLeast(0L).toString()
        val end = (eventTimestamp + toleranceMs).toString()
        val projection = arrayOf(Telephony.Sms._ID, Telephony.Sms.DATE)
        return runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.ADDRESS}=? AND ${Telephony.Sms.BODY}=? AND ${Telephony.Sms.DATE} BETWEEN ? AND ?",
                arrayOf(sender, body, start, end),
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val dateColumn = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                var nearest: InboxMessageReference? = null
                var nearestDistance = Long.MAX_VALUE
                while (cursor.moveToNext()) {
                    val rowTimestamp = cursor.getLong(dateColumn)
                    val distance = kotlin.math.abs(rowTimestamp - eventTimestamp)
                    if (distance < nearestDistance) {
                        nearestDistance = distance
                        nearest = InboxMessageReference(
                            rowId = cursor.getLong(idColumn).toString(),
                            receivedAtEpochMs = rowTimestamp,
                        )
                    }
                }
                nearest
            }
        }.getOrNull()
    }

    private companion object {
        const val TAG = "KioskoSmsReceiver"
    }
}
