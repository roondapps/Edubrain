package com.edubrain.mobile.braincore.dispatcher

enum class TaskCategory {
    QUESTION,
    RESEARCH,
    WRITING,
    ANALYSIS,
    CODING,
    PLANNING,
    CREATIVE,
    EDUCATION,
    PROJECT_MANAGEMENT,
}

enum class DispatcherTaskStatus {
    PENDING,
    PLANNING,
    QUEUED,
    RUNNING,
    WAITING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class TaskIntent(
    val category: TaskCategory,
    val priority: TaskPriority,
    val language: String = "id",
    val confidence: Float,
)

data class PlannedSubtask(
    val id: String,
    val title: String,
    val input: String,
    val expectedOutput: String,
    val successCriteria: String,
    val dependencies: Set<String>,
)

data class TaskPlan(
    val summary: String,
    val subtasks: List<PlannedSubtask>,
)

data class ValidationResult(
    val isValid: Boolean,
    val result: String?,
    val warnings: List<String> = emptyList(),
    val error: String? = null,
)

data class TaskProgress(
    val taskId: String,
    val subtaskId: String?,
    val status: DispatcherTaskStatus,
    val streamedOutput: String = "",
    val message: String? = null,
)

interface IntentUnderstandingEngine {
    fun understand(command: String): TaskIntent
}

interface TaskPlanningEngine {
    fun plan(command: String, intent: TaskIntent): TaskPlan
}

interface ResultValidator {
    fun validate(result: String, intent: TaskIntent): ValidationResult
}
