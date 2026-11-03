package com.naxa.core.ui.theme

import android.content.Context

object AppAppearanceRepository {
    private const val PREFS = "kiosko_preferences"
    private fun key(appKey: String) = "dark_theme_$appKey"

    fun isDark(context: Context, appKey: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(key(appKey), ProductPalettes.get(appKey).defaultDark)

    fun save(context: Context, appKey: String, enabled: Boolean) {
        require(appKey in ProductPalettes.all.keys)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(key(appKey), enabled).apply()
    }
}
