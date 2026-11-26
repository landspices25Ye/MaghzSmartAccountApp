package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.AiChatSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiChatSessionDao {
    @Query("SELECT * FROM ai_chat_sessions ORDER BY isPinned DESC, updatedAt DESC")
    fun getAllSessionsFlow(): Flow<List<AiChatSessionEntity>>

    @Query("SELECT * FROM ai_chat_sessions ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllSessions(): List<AiChatSessionEntity>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): AiChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: AiChatSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<AiChatSessionEntity>)

    @Update
    suspend fun update(session: AiChatSessionEntity)

    @Query("DELETE FROM ai_chat_sessions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_chat_sessions")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM ai_chat_sessions")
    suspend fun getSessionCount(): Int
}
