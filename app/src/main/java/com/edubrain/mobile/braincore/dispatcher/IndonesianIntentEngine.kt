package com.edubrain.mobile.braincore.dispatcher

class IndonesianIntentEngine : IntentUnderstandingEngine {
    override fun understand(command: String): TaskIntent {
        require(command.isNotBlank()) { "Perintah tidak boleh kosong." }
        val text = command.lowercase()
        val category = when {
            containsAny(text, "jadwal proyek", "atur proyek", "kelola proyek", "tugas proyek") ->
                TaskCategory.PROJECT_MANAGEMENT
            containsAny(text, "kode", "coding", "program", "debug", "fungsi kotlin") ->
                TaskCategory.CODING
            containsAny(text, "rencana", "rencanakan", "susun langkah", "jadwalkan") ->
                TaskCategory.PLANNING
            containsAny(text, "analisis", "bandingkan", "evaluasi", "telaah") ->
                TaskCategory.ANALYSIS
            containsAny(text, "riset", "penelitian", "sumber", "referensi") ->
                TaskCategory.RESEARCH
            containsAny(text, "cerita", "puisi", "ide kreatif", "desain", "slogan") ->
                TaskCategory.CREATIVE
            containsAny(text, "pelajaran", "pembelajaran", "siswa", "anak sd", "kurikulum", "mengajar") ->
                TaskCategory.EDUCATION
            containsAny(text, "tulis", "buatkan", "buat ", "ringkas", "parafrase") ->
                TaskCategory.WRITING
            else -> TaskCategory.QUESTION
        }
        val priority = when {
            containsAny(text, "darurat", "segera", "urgent", "secepatnya") -> TaskPriority.CRITICAL
            containsAny(text, "penting", "prioritas tinggi") -> TaskPriority.HIGH
            containsAny(text, "nanti saja", "tidak mendesak") -> TaskPriority.LOW
            else -> TaskPriority.NORMAL
        }
        val language = when {
            containsAny(text, "in english", "answer in english", "bahasa inggris", "dalam bahasa inggris") -> "en"
            else -> "id"
        }
        return TaskIntent(category, priority, language = language, confidence = 0.75f)
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any(text::contains)
}
