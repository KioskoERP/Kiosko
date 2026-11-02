package com.naxa.core.security

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores only the local account roster and active local identity, never PINs or passwords.
 * Each account's PIN verifier remains isolated in LocalUnlockPinVault(userId).
 * The app's Auth/session layer must return the selected account's own access token.
 */
class LocalAccountSwitcher(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("local_account_roster_v1", Context.MODE_PRIVATE)

    data class LocalAccount(val userId: String, val displayName: String)

    @Synchronized
    fun remember(userId: String, displayName: String) {
        require(userId.isNotBlank() && displayName.isNotBlank())
        val accounts = readRoster().associateBy { it.userId }.toMutableMap()
        accounts[userId] = LocalAccount(userId, displayName.trim())
        writeRoster(accounts.values.toList())
    }

    fun accounts(): List<LocalAccount> = readRoster()

    fun activeUserId(): String? = preferences.getString("active_user_id", null)

    /** Switch locally without signing the device out; the selected user's PIN is checked first. */
    @Synchronized
    fun switchTo(userId: String, pin: CharArray): Boolean {
        val account = readRoster().firstOrNull { it.userId == userId } ?: run {
            pin.fill('\u0000')
            return false
        }
        val accepted = LocalUnlockPinVault(appContext, account.userId).verifyPin(pin)
        if (accepted) preferences.edit().putString("active_user_id", account.userId).apply()
        return accepted
    }

    @Synchronized
    fun remove(userId: String) {
        writeRoster(readRoster().filterNot { it.userId == userId })
        if (activeUserId() == userId) preferences.edit().remove("active_user_id").apply()
        LocalUnlockPinVault(appContext, userId).clear()
    }

    fun lock() { preferences.edit().remove("active_user_id").apply() }

    private fun readRoster(): List<LocalAccount> {
        val raw = preferences.getString("roster", "[]") ?: "[]"
        val array = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val userId = item.optString("user_id")
                val displayName = item.optString("display_name")
                if (userId.isNotBlank() && displayName.isNotBlank()) add(LocalAccount(userId, displayName))
            }
        }
    }

    private fun writeRoster(accounts: List<LocalAccount>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(JSONObject().put("user_id", account.userId).put("display_name", account.displayName))
        }
        preferences.edit().putString("roster", array.toString()).apply()
    }
}
