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
        val system = buildString {
            append("<|im_start|>system\n")
            append("Anda adalah EDU BRAIN. Jawab langsung menggunakan ")
            append(if (intent.language == "en") "Bahasa Inggris." else "Bahasa Indonesia.")
            append(" Jangan tampilkan proses berpikir internal. Jangan mengarang sumber.")
            append("<|im_end|>\n<|im_start|>user\n")
        }
        val suffix = "\n/no_think<|im_end|>\n<|im_start|>assistant\n"
        val bodyBudget = maximumCharacters - system.length - suffix.length

        val mandatorySections = listOf(
            "Perintah pengguna:\n$command",
            "Langkah saat ini: ${step.title}\nMasukan: ${step.input}\n" +
                "Hasil yang diharapkan: ${step.expectedOutput}\n" +
                "Kriteria keberhasilan: ${step.successCriteria}",
        )
        val mandatoryBody = mandatorySections.joinToString("\n\n")
        require(mandatoryBody.length <= bodyBudget) {
            "Perintah dan langkah aktif terlalu panjang untuk batas konteks $maximumCharacters karakter."
        }

        val optionalSections = buildList {
            if (previousResults.isNotEmpty()) {
                add("Hasil langkah sebelumnya:\n" + previousResults.joinToString("\n\n"))
            }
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
        }

        val body = StringBuilder(mandatoryBody)
        for (section in optionalSections) {
            val separator = "\n\n"
            val remaining = bodyBudget - body.length
            if (remaining <= separator.length) break
            val availableForSection = remaining - separator.length
            body.append(separator)
            if (section.length <= availableForSection) {
                body.append(section)
            } else {
                if (availableForSection > 1) {
                    body.append(section.take(availableForSection - 1)).append('…')
                }
                break
            }
        }

        return system + body + suffix
    }
}
