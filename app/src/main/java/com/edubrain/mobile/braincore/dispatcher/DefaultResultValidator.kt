package com.edubrain.mobile.braincore.dispatcher

class DefaultResultValidator : ResultValidator {
    override fun validate(result: String, intent: TaskIntent): ValidationResult {
        val trimmed = result.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult(false, null, error = "Model tidak menghasilkan jawaban final.")
        }
        if (THINKING_MARKERS.any(trimmed::contains)) {
            return ValidationResult(false, null, error = "Output berisi penanda kanal internal dan ditolak.")
        }
        val warnings = buildList {
            if (intent.category == TaskCategory.RESEARCH) {
                add("Informasi belum diverifikasi menggunakan sumber eksternal.")
            }
            if (intent.language == "id" && looksMostlyEnglish(trimmed)) {
                add("Jawaban tampak berbahasa Inggris; periksa kesesuaiannya dengan permintaan.")
            }
        }
        return ValidationResult(true, trimmed, warnings)
    }

    private fun looksMostlyEnglish(text: String): Boolean {
        val markers = listOf(" the ", " this ", " are ", " with ", " and ")
        val normalized = " ${text.lowercase()} "
        return markers.count(normalized::contains) >= 2
    }

    private companion object {
        val THINKING_MARKERS = listOf("<think>", "</think>", "<|channel|>analysis")
    }
}
