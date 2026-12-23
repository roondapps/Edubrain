package com.edubrain.mobile.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query(
        "SELECT * FROM conversation_messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC LIMIT :limit",
    )
    fun observeRecent(conversationId: String, limit: Int): Flow<List<ConversationMessageEntity>>

    @Query(
        "SELECT * FROM conversation_messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC LIMIT :limit",
    )
    suspend fun getRecent(conversationId: String, limit: Int): List<ConversationMessageEntity>

    @Insert
    suspend fun insertAll(messages: List<ConversationMessageEntity>)
}
