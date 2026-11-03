package com.naxa.core.offline

import org.json.JSONArray
import org.json.JSONObject

/** Reject credentials, raw messages and authentication material before writing any payload locally. */
object SyncPayloadSafety {
    private val forbiddenKey = Regex("(raw.?sms|sms.?body|(^|_)pin($|_)|(^|_)otp($|_)|password|access.?token|refresh.?token|service.?role|secret)", RegexOption.IGNORE_CASE)

    fun requireSafe(json: String) {
        val value = JSONObject(json)
        inspect(value, "payload")
    }

    private fun inspect(value: Any?, path: String) {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    require(!forbiddenKey.containsMatchIn(key)) { "Sensitive field is not allowed: $path.$key" }
                    inspect(value.opt(key), "$path.$key")
                }
            }
            is JSONArray -> for (index in 0 until value.length()) inspect(value.opt(index), "$path[$index]")
        }
    }
}
