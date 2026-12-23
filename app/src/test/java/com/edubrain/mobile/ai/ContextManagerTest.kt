package com.edubrain.mobile.ai

import com.edubrain.mobile.database.ConversationMessageEntity
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ContextManagerTest {
    @Test
    fun promptKeepsRecentHistoryInChronologicalOrder() {
        val history = listOf(
            message("user", "pertanyaan lama", 1),
            message("assistant", "jawaban lama", 2),
            message("user", "pertanyaan baru", 3),
            message("assistant", "jawaban baru", 4),
        )

        val prompt = ContextManager().buildPrompt(history, "pertanyaan sekarang")

        assertTrue(prompt.indexOf("pertanyaan lama") < prompt.indexOf("jawaban lama"))
        assertTrue(prompt.indexOf("jawaban lama") < prompt.indexOf("pertanyaan baru"))
        assertTrue(prompt.indexOf("pertanyaan baru") < prompt.indexOf("jawaban baru"))
        assertTrue(prompt.indexOf("jawaban baru") < prompt.indexOf("pertanyaan sekarang"))
    }

    @Test
    fun oldHistoryIsDroppedWhenItExceedsContextBudget() {
        val history = listOf(message("user", "old".repeat(3000), 1))

        val prompt = ContextManager(maximumCharacters = 500).buildPrompt(history, "new")

        assertFalse(prompt.contains("oldoldold"))
        assertTrue(prompt.contains("new"))
    }

    @Test
    fun promptUsesIndonesianAndQwenNoThinkDirective() {
        val prompt = ContextManager().buildPrompt(emptyList(), "Buat rencana pembelajaran.")

        assertTrue(prompt.contains("Jawab langsung dan ringkas dalam Bahasa Indonesia."))
        assertTrue(prompt.contains("/no_think"))
    }

    private fun message(role: String, content: String, createdAt: Long) =
        ConversationMessageEntity(
            id = "$role-$createdAt",
            conversationId = "main",
            role = role,
            content = content,
            createdAt = createdAt,
        )
}
