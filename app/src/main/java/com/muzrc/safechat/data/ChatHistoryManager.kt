package com.muzrc.safechat.data

import com.muzrc.safechat.model.ChatMessage
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ChatHistoryManager(private val prefs: ChatPrefs) {

    fun getOrCreateCurrentSessionId(): String {
        val existing = prefs.currentSessionId
        if (existing.isNotBlank()) return existing
        return startNewSession()
    }

    fun startNewSession(): String {
        val newId = "ses_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        prefs.currentSessionId = newId
        return newId
    }

    fun getAllMessages(): List<ChatMessage> {
        val raw = prefs.getEncryptedHistory()
        val result = mutableListOf<ChatMessage>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    ChatMessage(
                        id = obj.optString("id"),
                        sessionId = obj.optString("sessionId"),
                        role = obj.optString("role"),
                        text = obj.optString("text"),
                        timestamp = obj.optLong("timestamp"),
                        blockedReason = if (obj.has("blockedReason") && !obj.isNull("blockedReason")) {
                            obj.optString("blockedReason")
                        } else null
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    fun getMessagesForSession(sessionId: String): List<ChatMessage> {
        return getAllMessages().filter { it.sessionId == sessionId }
    }

    fun appendMessage(message: ChatMessage) {
        val current = getAllMessages().toMutableList()
        current.add(message)
        val trimmed = if (current.size > 500) current.takeLast(500) else current
        val arr = JSONArray()
        for (m in trimmed) {
            val obj = JSONObject().apply {
                put("id", m.id)
                put("sessionId", m.sessionId)
                put("role", m.role)
                put("text", m.text)
                put("timestamp", m.timestamp)
                if (m.blockedReason != null) {
                    put("blockedReason", m.blockedReason)
                }
            }
            arr.put(obj)
        }
        prefs.saveEncryptedHistory(arr.toString())
    }
}
