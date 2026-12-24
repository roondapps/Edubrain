package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.database.ConversationMessageEntity
import com.edubrain.mobile.database.DispatcherMemoryEntity
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class DispatcherContextManagerTest {
    private val intent = TaskIntent(
        category = TaskCategory.PLANNING,
        priority = TaskPriority.NORMAL,
        language = "id",
        confidence = 0.9f,
    )
    private val step = PlannedSubtask(
        id = "step-2",
        title = "Susun rencana implementasi",
        input = "Buat urutan implementasi fitur utama",
        expectedOutput = "Rencana teknis bertahap",
        successCriteria = "Setiap tahap memiliki hasil dan pengujian",
        dependencies = setOf("step-1"),
    )

    @Test
    fun keepsCommandAndActiveStepWhenOptionalContextIsVeryLong() {
        val prompt = DispatcherContextManager(700).buildPrompt(
            command = "Bangun aplikasi offline secara bertahap",
            intent = intent,
            step = step,
            memories = listOf(memory("M".repeat(2_000))),
            previousResults = listOf("R".repeat(2_000)),
            conversationHistory = listOf(message("H".repeat(2_000))),
        )

        assertTrue(prompt.contains("Bangun aplikasi offline secara bertahap"))
        assertTrue(prompt.contains(step.title))
        assertTrue(prompt.contains(step.input))
        assertTrue(prompt.contains(step.expectedOutput))
        assertTrue(prompt.contains(step.successCriteria))
    }

    @Test
    fun promptNeverExceedsConfiguredCharacterBudget() {
        val limit = 900
        val prompt = DispatcherContextManager(limit).buildPrompt(
            command = "Analisis kebutuhan sistem",
            intent = intent,
            step = step,
            memories = (1..10).map { memory("Konteks memori $it ".repeat(20)) },
            previousResults = listOf("Hasil sebelumnya ".repeat(40)),
            conversationHistory = (1..8).map { message("Riwayat $it ".repeat(30)) },
        )

        assertTrue(prompt.length <= limit)
        assertTrue(prompt.contains(step.title))
    }

    @Test
    fun rejectsMandatoryContentThatCannotFitInsteadOfSilentlyCuttingIt() {
        val failure = runCatching {
            DispatcherContextManager(512).buildPrompt(
                command = "Perintah ".repeat(100),
                intent = intent,
                step = step,
                memories = emptyList(),
                previousResults = emptyList(),
            )
        }.exceptionOrNull()

        assertEquals(
            "Perintah dan langkah aktif terlalu panjang untuk batas konteks 512 karakter.",
            failure?.message,
        )
    }

    private fun memory(content: String) = DispatcherMemoryEntity(
        id = "memory",
        type = "KNOWLEDGE",
        content = content,
        projectId = null,
        createdAt = 1L,
    )

    private fun message(content: String) = ConversationMessageEntity(
        id = "message",
        conversationId = "conversation",
        role = "user",
        content = content,
        createdAt = 1L,
    )
}
