package com.muzrc.safechat.data

import com.muzrc.safechat.model.ChatMessage
import com.muzrc.safechat.safety.KidPromptConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

sealed class GeminiResult {
    data class Success(val text: String) : GeminiResult()
    object BlockedBySafety : GeminiResult()
    object Error : GeminiResult()
}

class GeminiApiClient {

    fun sendMessage(
        apiKey: String,
        history: List<ChatMessage>,
        personaId: String = "cikgu",
        appLanguage: String = "ms"
    ): GeminiResult {
        if (apiKey.isBlank()) return GeminiResult.Error

        return try {
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/${KidPromptConfig.MODEL_NAME}:generateContent?key=$apiKey"
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val payload = buildPayload(history, personaId, appLanguage)
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                return GeminiResult.Error
            }

            parseResponse(body)
        } catch (_: Exception) {
            GeminiResult.Error
        }
    }

    private fun buildPayload(
        history: List<ChatMessage>,
        personaId: String,
        appLanguage: String
    ): JSONObject {
        val sysObj = JSONObject().apply {
            put(
                "parts",
                JSONArray().put(
                    JSONObject().put(
                        "text",
                        KidPromptConfig.buildSystemInstruction(personaId, appLanguage)
                    )
                )
            )
        }

        val contentsArr = JSONArray()
        val recent = history.filter { it.blockedReason == null }.takeLast(12)
        for (msg in recent) {
            val role = if (msg.role == "user") "user" else "model"
            contentsArr.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                }
            )
        }

        val safetyArr = JSONArray().apply {
            put(safetyRule("HARM_CATEGORY_HARASSMENT"))
            put(safetyRule("HARM_CATEGORY_HATE_SPEECH"))
            put(safetyRule("HARM_CATEGORY_SEXUALLY_EXPLICIT"))
            put(safetyRule("HARM_CATEGORY_DANGEROUS_CONTENT"))
        }

        return JSONObject().apply {
            put("system_instruction", sysObj)
            put("contents", contentsArr)
            put("safetySettings", safetyArr)
        }
    }

    private fun safetyRule(category: String): JSONObject {
        return JSONObject().apply {
            put("category", category)
            put("threshold", "BLOCK_LOW_AND_ABOVE")
        }
    }

    private fun parseResponse(body: String): GeminiResult {
        val json = JSONObject(body)

        val promptFeedback = json.optJSONObject("promptFeedback")
        if (promptFeedback != null && promptFeedback.has("blockReason")) {
            return GeminiResult.BlockedBySafety
        }

        val candidates = json.optJSONArray("candidates") ?: return GeminiResult.Error
        if (candidates.length() == 0) return GeminiResult.BlockedBySafety

        val first = candidates.getJSONObject(0)
        val finishReason = first.optString("finishReason", "")
        if (finishReason == "SAFETY") {
            return GeminiResult.BlockedBySafety
        }

        val content = first.optJSONObject("content") ?: return GeminiResult.BlockedBySafety
        val parts = content.optJSONArray("parts") ?: return GeminiResult.Error
        if (parts.length() == 0) return GeminiResult.Error

        val replyText = parts.getJSONObject(0).optString("text", "").trim()
        return if (replyText.isNotEmpty()) {
            GeminiResult.Success(replyText)
        } else {
            GeminiResult.Error
        }
    }
}
