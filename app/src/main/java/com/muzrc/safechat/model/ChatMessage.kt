package com.muzrc.safechat.model

data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: String, // "user" atau "model"
    val text: String,
    val timestamp: Long,
    val blockedReason: String? = null
)
