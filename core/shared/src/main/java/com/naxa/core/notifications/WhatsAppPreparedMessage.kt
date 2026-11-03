package com.naxa.core.notifications

import android.content.Context
import android.content.Intent
import com.naxa.core.briefing.WhatsAppLinkBuilder
import com.naxa.core.briefing.WhatsAppMessageSecurity

/** Prepares a user-reviewed WhatsApp message. It never sends automatically or carries secrets/phone numbers. */
object WhatsAppPreparedMessage {
    fun openContactPicker(context: Context, localizedMessage: String) {
        WhatsAppMessageSecurity.requireSafe(localizedMessage)
        val url = WhatsAppLinkBuilder.build(localizedMessage)
        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(context: Context, localizedMessage: String) = openContactPicker(context, localizedMessage)
}
