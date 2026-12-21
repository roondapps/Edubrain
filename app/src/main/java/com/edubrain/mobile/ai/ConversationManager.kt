package com.edubrain.mobile.ai

import com.edubrain.mobile.database.ConversationDao
import com.edubrain.mobile.database.ConversationMessageEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ConversationManager(
    private val dao: ConversationDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeMainConversation(): Flow<List<ConversationMessageEntity>> =
        dao.observeRecent(MAIN_CONVERSATION_ID, HISTORY_LIMIT).map { it.asReversed() }

    suspend fun recentMessages(): List<ConversationMessageEntity> =
        dao.getRecent(MAIN_CONVERSATION_ID, HISTORY_LIMIT).asReversed()

    suspend fun saveTurn(userText: String, assistantText: String) {
        val timestamp = clock()
        dao.insertAll(
            listOf(
                ConversationMessageEntity(
                    id = UUID.randomUUID().toString(),
                    conversationId = MAIN_CONVERSATION_ID,
                    role = "user",
                    content = userText,
                    createdAt = timestamp,
                ),
                ConversationMessageEntity(
                    id = UUID.randomUUID().toString(),
                    conversationId = MAIN_CONVERSATION_ID,
                    role = "assistant",
                    content = assistantText,
                    createdAt = timestamp + 1,
                ),
            ),
        )
    }

    private companion object {
        const val MAIN_CONVERSATION_ID = "main"
        const val HISTORY_LIMIT = 40
    }
}
