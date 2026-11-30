package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ai_chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val provider: String, // GROQ, OPENROUTER, OLLAMA, GEMINI, GROK, CUSTOM
    val sender: String,   // USER, AI, SYSTEM
    val text: String,
    val model: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
