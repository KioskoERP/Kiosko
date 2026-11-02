package com.naxa.core.briefing

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.NumberFormat
import java.util.Locale

object WhatsAppTemplateEngine {
    private val placeholder = Regex("\\{\\{([a-z_]+)}}")
    private val allowedVariables = setOf("name", "amount", "date", "app", "summary")

    fun render(template: String, variables: Map<String, String>): String {
        require(template.isNotBlank() && template.length <= 4096) { "Template must contain 1–4096 characters" }
        val keys = placeholder.findAll(template).map { it.groupValues[1] }.toSet()
        require(keys.all { it in allowedVariables }) { "Unknown template variable" }
        val rendered = placeholder.replace(template) { match ->
            val key = match.groupValues[1]
            require(variables.containsKey(key)) { "Missing template variable: $key" }
            variables.getValue(key).trim()
        }
        require(!rendered.contains("{{") && !rendered.contains("}}")) { "Malformed or unresolved template variable" }
        WhatsAppMessageSecurity.requireSafe(rendered)
        return rendered
    }

    /** Exact integer XAF formatting; no floating-point conversion. */
    fun formatXaf(amountXaf: Long, locale: Locale): String {
        require(amountXaf >= 0) { "Amount cannot be negative" }
        val formatter = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = true; maximumFractionDigits = 0 }
        return "${formatter.format(amountXaf)} F"
    }
}

object WhatsAppLinkBuilder {
    /** Uses wa.me's contact picker; no recipient phone number is put in the URL. */
    fun build(message: String): String {
        WhatsAppMessageSecurity.requireSafe(message)
        val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")
        return "https://wa.me/?text=$encoded"
    }
}
