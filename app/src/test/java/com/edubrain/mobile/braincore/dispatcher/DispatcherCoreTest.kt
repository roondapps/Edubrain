package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.storage.DeviceSnapshot
import com.edubrain.mobile.database.ConversationMessageEntity
import com.edubrain.mobile.database.DispatcherMemoryDao
import com.edubrain.mobile.database.DispatcherMemoryEntity
import com.edubrain.mobile.database.DispatcherMemoryType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatcherCoreTest {
    private val intents = IndonesianIntentEngine()

    @Test fun classifiesIndonesianCommandsAndPriority() {
        val intent = intents.understand("Tolong buatkan rencana pembelajaran tata surya segera")
        assertEquals(TaskCategory.PLANNING, intent.category)
        assertEquals(TaskPriority.CRITICAL, intent.priority)
        assertEquals("id", intent.language)
    }

    @Test fun honorsExplicitEnglishLanguageRequest() {
        assertEquals("en", intents.understand("Answer in English: explain gravity").language)
    }

    @Test fun recognizesEducationResearchCodeAndProjects() {
        assertEquals(TaskCategory.EDUCATION, intents.understand("Buat materi untuk siswa SD").category)
        assertEquals(TaskCategory.RESEARCH, intents.understand("Lakukan penelitian tentang energi").category)
        assertEquals(TaskCategory.CODING, intents.understand("Perbaiki kode Kotlin").category)
        assertEquals(
            TaskCategory.PROJECT_MANAGEMENT,
            intents.understand("Kelola proyek dan jadwal tugas").category,
        )
    }

    @Test fun plansOrderedSubtasksFromExplicitSteps() {
        val planner = StructuredTaskPlanner { "id-${ids++}" }
        ids = 0
        val intent = intents.understand("1. Teliti topik\n2. Tulis ringkasan\n3. Periksa hasil")
        val plan = planner.plan("1. Teliti topik\n2. Tulis ringkasan\n3. Periksa hasil", intent)
        assertEquals(3, plan.subtasks.size)
        assertTrue(plan.subtasks[0].dependencies.isEmpty())
        assertEquals(setOf(plan.subtasks[0].id), plan.subtasks[1].dependencies)
        assertEquals(setOf(plan.subtasks[1].id), plan.subtasks[2].dependencies)
    }

    @Test fun validatorRejectsEmptyAndThinkingOutputButPreservesFinal() {
        val validator = DefaultResultValidator()
        val intent = intents.understand("Jelaskan fotosintesis")
        assertFalse(validator.validate("  ", intent).isValid)
        assertFalse(validator.validate("<think>private</think>", intent).isValid)
        assertEquals("Fotosintesis mengubah energi cahaya menjadi energi kimia.", validator
            .validate("Fotosintesis mengubah energi cahaya menjadi energi kimia.", intent).result)
    }

    @Test fun researchResultsCarryUnverifiedSourceWarning() {
        val intent = intents.understand("Lakukan penelitian tentang energi surya")
        val result = DefaultResultValidator().validate("Energi surya berasal dari Matahari.", intent)
        assertTrue(result.isValid)
        assertTrue(result.warnings.any { it.contains("belum diverifikasi") })
    }

    @Test fun contextIncludesRecentConversationAndStaysWithinBudget() {
        val context = DispatcherContextManager(maximumCharacters = 700)
        val intent = intents.understand("Jelaskan fotosintesis")
        val step = PlannedSubtask("one", "Langkah", "Jelaskan", "Jawaban", "Tidak kosong", emptySet())
        val history = listOf(
            ConversationMessageEntity("id-1", "main", "user", "Apa itu tumbuhan?", 1L),
            ConversationMessageEntity("id-2", "main", "assistant", "Makhluk hidup.", 2L),
        )
        val prompt = context.buildPrompt(
            "Jelaskan fotosintesis",
            intent,
            step,
            emptyList(),
            emptyList(),
            history,
        )
        assertTrue(prompt.contains("Makhluk hidup."))
        assertTrue(prompt.contains("/no_think"))
        assertTrue(prompt.length <= 800)
    }

    @Test fun memoryManagerRanksRelevantMemoryAheadOfRecentNoise() = runBlocking {
        val dao = InMemoryMemoryDao()
        val manager = DispatcherMemoryManager(dao)
        manager.remember(DispatcherMemoryType.KNOWLEDGE, "Tata surya memiliki delapan planet.")
        manager.remember(DispatcherMemoryType.TASK, "Buat daftar kegiatan untuk akhir pekan.")
        val results = manager.retrieve("Jelaskan planet dalam tata surya")
        assertTrue(results.first().content.contains("delapan planet"))
    }

    @Test fun resourceManagerRejectsLowMemoryDevice() {
        val snapshot = DeviceSnapshot(
            deviceModel = "test",
            androidSdk = 33,
            supportedAbis = listOf("arm64-v8a"),
            totalRamBytes = 2L * MIB,
            availRamBytes = 512L * 1024L,
            lowMemory = true,
            storageTotalBytes = 1L,
            storageFreeBytes = 1L,
        )
        val model = com.edubrain.mobile.ai.LocalModel("model.gguf", java.io.File("model.gguf"), MIB, true)
        val result = DispatcherResourceManager { snapshot }.assess(model)
        assertFalse(result.canLoad)
        assertEquals(769L * MIB, result.estimatedWorkingSetBytes)
    }

    private companion object {
        const val MIB = 1024L * 1024L
        var ids: Int = 0
    }

    private class InMemoryMemoryDao : DispatcherMemoryDao {
        private val records = mutableListOf<DispatcherMemoryEntity>()

        override suspend fun getRecent(limit: Int) = records.takeLast(limit).reversed()
        override suspend fun getForProject(projectId: String, limit: Int) =
            records.filter { it.projectId == projectId }.takeLast(limit).reversed()
        override suspend fun upsert(memory: DispatcherMemoryEntity) {
            records.removeAll { it.id == memory.id }
            records += memory
        }
        override suspend fun delete(id: String) {
            records.removeAll { it.id == id }
        }
    }
}
