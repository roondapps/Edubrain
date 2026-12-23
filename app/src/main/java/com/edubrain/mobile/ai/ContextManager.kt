package com.edubrain.mobile.ai

import com.edubrain.mobile.database.ConversationMessageEntity

class ContextManager(
    private val maximumCharacters: Int = 8_000,
) {
    fun buildPrompt(history: List<ConversationMessageEntity>, userMessage: String): String {
        val prompt = StringBuilder()
        prompt.append("<|im_start|>system\n")
            .append("Anda adalah EDU BRAIN, asisten yang membantu. Jawab langsung dan ringkas dalam Bahasa Indonesia.")
            .append("<|im_end|>\n")
        val availableForHistory = (maximumCharacters - userMessage.length.coerceAtMost(maximumCharacters / 2))
            .coerceAtLeast(0)
        var used = 0
        val selected = mutableListOf<ConversationMessageEntity>()
        for (message in history.asReversed()) {
            val renderedLength = message.content.length + message.role.length + 32
            if (used + renderedLength > availableForHistory) break
            selected += message
            used += renderedLength
        }
        selected.asReversed().forEach { message ->
            val role = if (message.role == "assistant") "assistant" else "user"
            prompt.append("<|im_start|>").append(role).append('\n')
                .append(message.content).append("<|im_end|>\n")
        }
        prompt.append("<|im_start|>user\n")
            .append(userMessage.take(maximumCharacters / 2))
            .append("\n/no_think")
            .append("<|im_end|>\n<|im_start|>assistant\n")
        return prompt.toString()
    }
}
