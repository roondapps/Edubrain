package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.ConversationManager
import com.edubrain.mobile.database.DispatcherDao
import com.edubrain.mobile.database.DispatcherMemoryType
import com.edubrain.mobile.database.DispatcherTaskEntity
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class DispatcherExecutionEngine(
    private val intentEngine: IntentUnderstandingEngine,
    private val planner: TaskPlanningEngine,
    private val queueFactory: () -> PriorityTaskQueue,
    private val router: DispatcherModelRouter,
    private val contextManager: DispatcherContextManager,
    private val memoryManager: DispatcherMemoryManager,
    private val validator: ResultValidator,
    private val taskDao: DispatcherDao,
    private val conversationManager: ConversationManager,
) {
    fun execute(command: String): Flow<TaskProgress> = callbackFlow {
        require(command.isNotBlank()) { "Perintah tidak boleh kosong." }
        val taskId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        var taskRecord: DispatcherTaskEntity? = null
        var activeSubtaskId: String? = null
        var taskFinished = false
        val taskJob = launch {
            try {
                trySend(TaskProgress(taskId, null, DispatcherTaskStatus.PLANNING, message = "Memahami perintah..."))
                val intent = intentEngine.understand(command)
                val plan = planner.plan(command, intent)
                require(plan.subtasks.isNotEmpty()) { "Perencana tidak menghasilkan langkah kerja." }
                validatePlan(plan)
                taskRecord = DispatcherTaskEntity(
                    id = taskId,
                    taskId = taskId,
                    subtaskId = null,
                    title = plan.summary,
                    input = command,
                    output = null,
                    status = DispatcherTaskStatus.QUEUED.name,
                    category = intent.category.name,
                    priority = intent.priority.name,
                    dependencies = "",
                    timeoutMillis = DEFAULT_TIMEOUT_MILLIS,
                    modelName = null,
                    createdAt = now,
                    updatedAt = now,
                    error = null,
                )
                taskDao.upsert(taskRecord!!)
                val queued = plan.subtasks.map { subtask ->
                    val brainTask = BrainTask(
                        id = subtask.id,
                        description = subtask.title,
                        priority = intent.priority,
                        dependencies = subtask.dependencies,
                        timeoutMillis = DEFAULT_TIMEOUT_MILLIS,
                        maxRetries = DEFAULT_RETRIES,
                    )
                    DispatcherTaskEntity(
                        id = subtask.id,
                        taskId = taskId,
                        subtaskId = subtask.id,
                        title = subtask.title,
                        input = subtask.input,
                        output = null,
                        status = DispatcherTaskStatus.QUEUED.name,
                        category = intent.category.name,
                        priority = intent.priority.name,
                        dependencies = subtask.dependencies.joinToString(","),
                        timeoutMillis = brainTask.timeoutMillis,
                        modelName = null,
                        createdAt = now,
                        updatedAt = now,
                        error = null,
                    )
                }
                taskDao.upsertAll(queued)
                trySend(TaskProgress(taskId, null, DispatcherTaskStatus.QUEUED, message = plan.summary))
                val queue = queueFactory()
                val byId = plan.subtasks.associateBy { it.id }
                plan.subtasks.forEach { subtask ->
                    queue.enqueue(
                        BrainTask(
                            id = subtask.id,
                            description = subtask.title,
                            priority = intent.priority,
                            dependencies = subtask.dependencies,
                            timeoutMillis = DEFAULT_TIMEOUT_MILLIS,
                            maxRetries = DEFAULT_RETRIES,
                        ),
                    )
                }

                val completed = mutableSetOf<String>()
                val results = mutableListOf<String>()
                val modelName = router.availableModels().firstOrNull {
                    it.file.absolutePath == router.loadedModelPath
                }?.fileName ?: router.availableModels().firstOrNull()?.fileName
                taskDao.upsert(
                    taskRecord!!.copy(
                        status = DispatcherTaskStatus.RUNNING.name,
                        updatedAt = System.currentTimeMillis(),
                        modelName = modelName,
                    ),
                )
                trySend(TaskProgress(taskId, null, DispatcherTaskStatus.RUNNING))

                while (!queue.isEmpty()) {
                    val task = queue.pollNext(completed)
                        ?: throw IllegalStateException("Rencana memiliki dependensi yang tidak dapat dipenuhi.")
                    val step = checkNotNull(byId[task.id])
                    activeSubtaskId = task.id
                    trySend(TaskProgress(taskId, task.id, DispatcherTaskStatus.RUNNING, message = step.title))
                    taskDao.updateResult(
                        id = task.id,
                        status = DispatcherTaskStatus.RUNNING.name,
                        output = null,
                        modelName = modelName,
                        updatedAt = System.currentTimeMillis(),
                        error = null,
                        warnings = "",
                    )
                    val memories = memoryManager.retrieve(step.input)
                    val history = conversationManager.recentMessages()
                    val prompt = contextManager.buildPrompt(command, intent, step, memories, results, history)
                    var attempt = 0
                    var answer: String? = null
                    while (answer == null) {
                        try {
                            answer = router.generate(
                                prompt = prompt,
                                timeoutMillis = task.timeoutMillis,
                            ) { token ->
                                trySend(
                                    TaskProgress(
                                        taskId,
                                        task.id,
                                        DispatcherTaskStatus.RUNNING,
                                        streamedOutput = token,
                                    ),
                                )
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            if (attempt++ >= task.maxRetries || error is InsufficientMemoryException) throw error
                            trySend(
                                TaskProgress(
                                    taskId,
                                    task.id,
                                    DispatcherTaskStatus.WAITING,
                                    message = "Percobaan ulang ${attempt}/${task.maxRetries}",
                                ),
                            )
                        }
                    }
                    val checked = validator.validate(checkNotNull(answer), intent)
                    if (!checked.isValid || checked.result == null) {
                        throw IOException(checked.error ?: "Hasil langkah tidak lolos pemeriksaan.")
                    }
                    results += checked.result
                    completed += task.id
                    taskDao.updateResult(
                        id = task.id,
                        status = DispatcherTaskStatus.COMPLETED.name,
                        output = checked.result,
                        modelName = modelName,
                        updatedAt = System.currentTimeMillis(),
                        error = null,
                        warnings = checked.warnings.joinToString("\n"),
                    )
                    activeSubtaskId = null
                    trySend(
                        TaskProgress(
                            taskId,
                            task.id,
                            DispatcherTaskStatus.COMPLETED,
                            message = checked.warnings.takeIf { it.isNotEmpty() }?.joinToString(" "),
                        ),
                    )
                }
                if (queue.hasBlockedTasks(completed)) {
                    throw IllegalStateException("Ada pekerjaan dengan dependensi yang belum selesai.")
                }
                val finalResult = results.joinToString("\n\n")
                val finalValidation = validator.validate(finalResult, intent)
                if (!finalValidation.isValid || finalValidation.result == null) {
                    throw IOException(finalValidation.error ?: "Jawaban akhir tidak lolos pemeriksaan.")
                }
                taskDao.updateResult(
                    id = taskId,
                    status = DispatcherTaskStatus.COMPLETED.name,
                    output = finalValidation.result,
                    modelName = modelName,
                    updatedAt = System.currentTimeMillis(),
                    error = null,
                    warnings = finalValidation.warnings.joinToString("\n"),
                )
                conversationManager.saveTurn(command, finalValidation.result)
                memoryManager.remember(
                    DispatcherMemoryType.TASK,
                    "Perintah: $command\nHasil: ${finalValidation.result}",
                )
                memoryManager.remember(
                    DispatcherMemoryType.CONVERSATION,
                    "Pengguna: $command\nEDU BRAIN: ${finalValidation.result}",
                )
                trySend(
                    TaskProgress(
                        taskId,
                        null,
                        DispatcherTaskStatus.COMPLETED,
                        streamedOutput = finalValidation.result,
                        message = finalValidation.warnings.takeIf { it.isNotEmpty() }?.joinToString(" "),
                    ),
                )
            } catch (error: CancellationException) {
                router.cancel()
                withContext(NonCancellable) {
                    activeSubtaskId?.let { subtaskId ->
                        taskDao.updateResult(
                            id = subtaskId,
                            status = DispatcherTaskStatus.CANCELLED.name,
                            output = null,
                            modelName = null,
                            updatedAt = System.currentTimeMillis(),
                            error = "Pekerjaan dibatalkan.",
                            warnings = "",
                        )
                    }
                    taskRecord?.let {
                        taskDao.updateResult(
                            id = it.id,
                            status = DispatcherTaskStatus.CANCELLED.name,
                            output = null,
                            modelName = null,
                            updatedAt = System.currentTimeMillis(),
                            error = "Pekerjaan dibatalkan.",
                            warnings = "",
                        )
                        taskDao.updateQueuedSubtasks(
                            it.taskId,
                            DispatcherTaskStatus.CANCELLED.name,
                            System.currentTimeMillis(),
                            "Pekerjaan dibatalkan.",
                        )
                    }
                }
                trySend(TaskProgress(taskId, null, DispatcherTaskStatus.CANCELLED, message = "Pekerjaan dibatalkan."))
                throw error
            } catch (error: Exception) {
                activeSubtaskId?.let { subtaskId ->
                    taskDao.updateResult(
                        id = subtaskId,
                        status = DispatcherTaskStatus.FAILED.name,
                        output = null,
                        modelName = null,
                        updatedAt = System.currentTimeMillis(),
                        error = error.message ?: error.javaClass.simpleName,
                        warnings = "",
                    )
                }
                taskRecord?.let {
                    taskDao.updateResult(
                        id = it.id,
                        status = DispatcherTaskStatus.FAILED.name,
                        output = null,
                        modelName = null,
                        updatedAt = System.currentTimeMillis(),
                        error = error.message ?: error.javaClass.simpleName,
                        warnings = "",
                    )
                    taskDao.updateQueuedSubtasks(
                        it.taskId,
                        DispatcherTaskStatus.CANCELLED.name,
                        System.currentTimeMillis(),
                        "Tidak dijalankan karena pekerjaan utama gagal.",
                    )
                }
                trySend(
                    TaskProgress(
                        taskId,
                        null,
                        DispatcherTaskStatus.FAILED,
                        message = error.message ?: "Pekerjaan gagal.",
                    ),
                )
            } finally {
                taskFinished = true
                close()
            }
        }
        awaitClose {
            if (!taskFinished) {
                taskJob.cancel()
                router.cancel()
            }
        }
    }

    private fun validatePlan(plan: TaskPlan) {
        val ids = plan.subtasks.map { it.id }.toSet()
        require(ids.size == plan.subtasks.size) { "ID subtask harus unik." }
        plan.subtasks.forEach { subtask ->
            require(subtask.dependencies.all(ids::contains)) { "Dependensi subtask tidak ditemukan." }
            require(subtask.id !in subtask.dependencies) { "Subtask tidak boleh bergantung pada dirinya sendiri." }
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 120_000L
        const val DEFAULT_RETRIES = 1
    }
}
