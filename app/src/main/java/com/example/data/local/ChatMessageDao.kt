package com.example.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM ai_chat_messages WHERE provider = :provider ORDER BY timestamp ASC")
    fun getMessagesForProvider(provider: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE provider = :provider ORDER BY timestamp ASC")
    suspend fun getMessagesSnapshot(provider: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM ai_chat_messages WHERE provider = :provider")
    suspend fun clearMessagesForProvider(provider: String)

    @Query("DELETE FROM ai_chat_messages")
    suspend fun clearAllMessages()
}
