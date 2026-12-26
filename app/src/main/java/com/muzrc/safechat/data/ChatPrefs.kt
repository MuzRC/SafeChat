package com.muzrc.safechat.data

import android.content.Context
import android.content.SharedPreferences

class ChatPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var apiKey: String
        get() {
            val raw = prefs.getString(KEY_API_KEY, "") ?: ""
            if (raw.isEmpty()) return ""
            return SecureStore.decrypt(raw) ?: ""
        }
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(KEY_API_KEY).apply()
            } else {
                prefs.edit().putString(KEY_API_KEY, SecureStore.encrypt(value.trim())).apply()
            }
        }

    var isDarkTheme: Boolean
        get() = prefs.getBoolean(KEY_DARK_THEME, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_THEME, value).apply()

    var currentSessionId: String
        get() = prefs.getString(KEY_SESSION_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SESSION_ID, value).apply()

    var customFilterJson: String
        get() {
            val raw = prefs.getString(KEY_CUSTOM_FILTER_JSON, "") ?: ""
            if (raw.isEmpty()) return ""
            return SecureStore.decrypt(raw) ?: ""
        }
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(KEY_CUSTOM_FILTER_JSON).apply()
            } else {
                prefs.edit().putString(KEY_CUSTOM_FILTER_JSON, SecureStore.encrypt(value)).apply()
            }
        }

    fun getEncryptedHistory(): String {
        val raw = prefs.getString(KEY_HISTORY_LOGS, "") ?: ""
        if (raw.isEmpty()) return "[]"
        return SecureStore.decrypt(raw) ?: "[]"
    }

    fun saveEncryptedHistory(jsonArrayText: String) {
        prefs.edit().putString(KEY_HISTORY_LOGS, SecureStore.encrypt(jsonArrayText)).apply()
    }

    companion object {
        private const val PREFS_NAME = "safechat_prefs"
        private const val KEY_API_KEY = "enc_api_key"
        private const val KEY_DARK_THEME = "is_dark_theme"
        private const val KEY_SESSION_ID = "current_session_id"
        private const val KEY_CUSTOM_FILTER_JSON = "enc_custom_filter_json"
        private const val KEY_HISTORY_LOGS = "enc_history_logs"
    }
}
