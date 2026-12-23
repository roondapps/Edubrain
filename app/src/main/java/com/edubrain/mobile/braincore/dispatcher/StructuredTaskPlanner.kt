package com.edubrain.mobile.braincore.dispatcher

import java.util.UUID

class StructuredTaskPlanner(
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) : TaskPlanningEngine {
    override fun plan(command: String, intent: TaskIntent): TaskPlan {
        require(command.isNotBlank()) { "Perintah tidak boleh kosong." }
        val steps = splitSteps(command)
        val subtasks = steps.mapIndexed { index, step ->
            PlannedSubtask(
                id = idFactory(),
                title = "Langkah ${index + 1}",
                input = step,
                expectedOutput = "Hasil untuk: $step",
                successCriteria = "Jawaban relevan, lengkap, dan tidak kosong.",
                dependencies = emptySet(),
            )
        }.toMutableList()
        for (index in 1 until subtasks.size) {
            subtasks[index] = subtasks[index].copy(
                dependencies = setOf(subtasks[index - 1].id),
            )
        }
        return TaskPlan(
            summary = "Rencana ${intent.category.name.lowercase().replace('_', ' ')}: ${subtasks.size} langkah.",
            subtasks = subtasks,
        )
    }

    private fun splitSteps(command: String): List<String> {
        val explicitLines = command.lines()
            .map { it.trim().replace(Regex("""^(?:[-*•]|\d+[.)])\s*"""), "") }
            .filter(String::isNotBlank)
        val candidates = if (explicitLines.size > 1) {
            explicitLines
        } else {
            command.split(Regex("""(?i)\s*(?:;\s*|\s+(?:kemudian|lalu|setelah itu)\s+)"""))
        }
        return candidates.map(String::trim).filter(String::isNotBlank).ifEmpty { listOf(command.trim()) }
    }
}
