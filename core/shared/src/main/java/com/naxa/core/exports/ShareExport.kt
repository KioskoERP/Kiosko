package com.naxa.core.exports

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens Android's share sheet (including WhatsApp when installed) without hard-coding one target app. */
fun sharePdfReceipt(context: Context, uri: Uri, chooserTitle: String) {
    require(chooserTitle.isNotBlank()) { "LOCALIZED_CHOOSER_TITLE_REQUIRED" }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, chooserTitle))
}
