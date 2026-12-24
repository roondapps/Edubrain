package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.ConversationManager
import com.edubrain.mobile.ai.LocalInferenceEngine
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.ai.ModelIntegrityChecker
import com.edubrain.mobile.ai.ModelManager
import com.edubrain.mobile.database.ConversationDao
import com.edubrain.mobile.database.ConversationMessageEntity
import com.edubrain.mobile.database.DispatcherDao
import com.edubrain.mobile.database.DispatcherMemoryDao
import com.edubrain.mobile.database.DispatcherMemoryEntity
import com.edubrain.mobile.database.DispatcherTaskEntity
import com.edubrain.mobile.storage.DeviceSnapshot
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DispatcherExecutionEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test fun executesPlanPersistsFinalConversationAndEmitsTerminalProgress() = runBlocking {
        val directory = temporaryFolder.newFolder("models")
        val modelFile = File(directory, "valid.gguf").apply { writeBytes("GGUFdata".toByteArray()) }
        File(directory, "${modelFile.name}.sha256").writeText(ModelIntegrityChecker.sha256(modelFile))
        val conversations = FakeConversationDao()
        val tasks = FakeDispatcherDao()
        val inference = FakeInferenceEngine()
        val router = DispatcherModelRouter(
            ModelManager(directory),
            inference,
            DispatcherResourceManager {
                DeviceSnapshot(
                    "test",
                    33,
                    listOf("arm64-v8a"),
                    8L * 1024 * MIB,
                    8L * 1024 * MIB,
                    false,
                    1L,
                    1L,
                )
            },
        )
        val engine = DispatcherExecutionEngine(
            intentEngine = IndonesianIntentEngine(),
            planner = StructuredTaskPlanner { "step-${nextId++}" }.also { nextId = 0 },
            queueFactory = ::PriorityTaskQueue,
            router = router,
            contextManager = DispatcherContextManager(),
            memoryManager = DispatcherMemoryManager(FakeMemoryDao()),
            validator = DefaultResultValidator(),
            taskDao = tasks,
            conversationManager = ConversationManager(conversations),
        )

        val progress = engine.execute("1. Tentukan tujuan\n2. Tulis ringkasan").toList()

        assertEquals(2, inference.generationCalls)
        assertTrue(progress.any { it.status == DispatcherTaskStatus.RUNNING && it.streamedOutput == "Jawaban 1" })
        assertEquals(DispatcherTaskStatus.COMPLETED, progress.last().status)
        assertEquals("Jawaban 1\n\nJawaban 2", tasks.records.values.single { it.subtaskId == null }.output)
        assertEquals("Jawaban 1\n\nJawaban 2", conversations.records.last().content)
        assertTrue(tasks.records.values.filter { it.subtaskId != null }
            .all { it.status == DispatcherTaskStatus.COMPLETED.name })
    }

    private class FakeDispatcherDao : DispatcherDao {
        val records = linkedMapOf<String, DispatcherTaskEntity>()

        override fun observeTaskHistory(limit: Int): Flow<List<DispatcherTaskEntity>> =
            MutableStateFlow(records.values.filter { it.subtaskId == null }.take(limit))

        override fun observeTask(taskId: String): Flow<List<DispatcherTaskEntity>> =
            MutableStateFlow(records.values.filter { it.taskId == taskId })

        override suspend fun upsert(task: DispatcherTaskEntity) {
            records[task.id] = task
        }

        override suspend fun upsertAll(tasks: List<DispatcherTaskEntity>) {
            tasks.forEach { records[it.id] = it }
        }

        override suspend fun updateResult(
            id: String,
            status: String,
            output: String?,
            modelName: String?,
            updatedAt: Long,
            error: String?,
            warnings: String,
        ) {
            records[id]?.let {
                records[id] = it.copy(
                    status = status,
                    output = output,
                    modelName = modelName,
                    updatedAt = updatedAt,
                    error = error,
                    warnings = warnings,
                )
            }
        }

        override suspend fun deleteTask(taskId: String) {
            records.entries.removeAll { it.value.taskId == taskId }
        }

        override suspend fun updateQueuedSubtasks(taskId: String, status: String, updatedAt: Long, error: String?) {
            records.values.filter { it.taskId == taskId && it.status == "QUEUED" }.forEach {
                records[it.id] = it.copy(status = status, updatedAt = updatedAt, error = error)
            }
        }
    }

    private class FakeMemoryDao : DispatcherMemoryDao {
        private val records = mutableListOf<DispatcherMemoryEntity>()
        override suspend fun getRecent(limit: Int) = records.take(limit)
        override suspend fun getForProject(projectId: String, limit: Int) =
            records.filter { it.projectId == projectId }.take(limit)
        override suspend fun upsert(memory: DispatcherMemoryEntity) {
            records.removeAll { it.id == memory.id }
            records += memory
        }
        override suspend fun delete(id: String) {
            records.removeAll { it.id == id }
        }
    }

    private class FakeConversationDao : ConversationDao {
        val records = mutableListOf<ConversationMessageEntity>()
        override fun observeRecent(conversationId: String, limit: Int): Flow<List<ConversationMessageEntity>> =
            MutableStateFlow(records.filter { it.conversationId == conversationId }.take(limit))
        override suspend fun getRecent(conversationId: String, limit: Int): List<ConversationMessageEntity> =
            records.filter { it.conversationId == conversationId }.takeLast(limit)
        override suspend fun insertAll(messages: List<ConversationMessageEntity>) {
            records += messages
        }
    }

    private class FakeInferenceEngine : LocalInferenceEngine {
        override var loadedModelPath: String? = null
            private set
        var generationCalls = 0
        override suspend fun load(model: LocalModel) {
            loadedModelPath = model.file.absolutePath
        }
        override suspend fun generate(prompt: String, onToken: (String) -> Unit) {
            generationCalls++
            val text = "Jawaban $generationCalls"
            onToken(text)
        }
        override fun cancel() = Unit
        override suspend fun unload() {
            loadedModelPath = null
        }
    }

    private companion object {
        const val MIB = 1024L * 1024L
        var nextId = 0
    }
}
