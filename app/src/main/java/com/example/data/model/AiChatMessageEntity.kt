package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ai_chat_messages",
    indices = [Index(value = ["sessionId"])]
)
data class AiChatMessageEntity(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val sessionId: String = "legacy_default",
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isSuccess: Boolean = true,
    val actionType: String? = null, // "TRANSACTION", "QUERY", "QUESTION", "CHAT", "REMEMBER"
    val relatedTransactionId: Long? = null,
    val learnedMemoryText: String? = null // إذا تضمنت الرسالة حفظ معلومة جديدة في الذاكرة
)
