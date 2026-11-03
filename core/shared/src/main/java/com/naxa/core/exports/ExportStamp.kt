package com.naxa.core.exports

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ExportStamp(val outletName: String, val exportedAt: Instant, val timeZone: ZoneId = ZoneId.of("Africa/Douala")) {
    fun footer(language: String = "fr"): String {
        val label=if(language.lowercase(Locale.ROOT).startsWith("en")) "Outlet" else "Point de vente"
        val date=DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm",Locale.FRANCE).withZone(timeZone).format(exportedAt)
        return "$label: ${outletName.trim()}  •  $date"
    }
}
