package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.database.DispatcherMemoryEntity
import com.edubrain.mobile.database.ConversationMessageEntity

class DispatcherContextManager(
    private val maximumCharacters: Int = 8_000,
) {
    init {
        require(maximumCharacters >= 512)
    }

    fun buildPrompt(
        command: String,
        intent: TaskIntent,
        step: PlannedSubtask,
        memories: List<DispatcherMemoryEntity>,
        previousResults: List<String>,
        conversationHistory: List<ConversationMessageEntity> = emptyList(),
    ): String {
        val prompt = StringBuilder()
        prompt.append("<|im_start|>system\n")
            .append("Anda adalah EDU BRAIN. Jawab langsung menggunakan ")
            .append(if (intent.language == "en") "Bahasa Inggris." else "Bahasa Indonesia.")
            .append(" Jangan tampilkan proses berpikir internal. Jangan mengarang sumber.")
            .append("<|im_end|>\n")
        val sections = buildList {
            add("Perintah pengguna:\n$command")
            if (memories.isNotEmpty()) {
                add("Konteks relevan:\n" + memories.joinToString("\n") { "- ${it.content}" })
            }
            if (conversationHistory.isNotEmpty()) {
                add(
                    "Riwayat percakapan terbaru:\n" +
                        conversationHistory.takeLast(6).joinToString("\n") {
                            "${it.role}: ${it.content}"
                        },
                )
            }
            if (previousResults.isNotEmpty()) {
                add("Hasil langkah sebelumnya:\n" + previousResults.joinToString("\n\n"))
            }
            add(
                "Langkah saat ini: ${step.title}\nMasukan: ${step.input}\n" +
                    "Hasil yang diharapkan: ${step.expectedOutput}\n" +
                    "Kriteria keberhasilan: ${step.successCriteria}",
            )
        }
        val available = (maximumCharacters - prompt.length - 96).coerceAtLeast(0)
        val body = sections.joinToString("\n\n").take(available)
        prompt.append("<|im_start|>user\n")
            .append(body)
            .append("\n/no_think<|im_end|>\n<|im_start|>assistant\n")
        return prompt.toString()
    }
}
