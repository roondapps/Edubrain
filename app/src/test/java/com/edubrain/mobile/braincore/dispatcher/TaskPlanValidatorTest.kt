package com.edubrain.mobile.braincore.dispatcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskPlanValidatorTest {
    @Test
    fun acceptsIndependentAndOrderedTasks() {
        TaskPlanValidator.validate(
            TaskPlan(
                summary = "valid",
                subtasks = listOf(
                    subtask("a"),
                    subtask("b", setOf("a")),
                    subtask("c", setOf("a", "b")),
                    subtask("d"),
                ),
            ),
        )
    }

    @Test
    fun rejectsDuplicateIds() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            TaskPlanValidator.validate(
                TaskPlan("duplicate", listOf(subtask("a"), subtask("a"))),
            )
        }
        assertEquals("ID subtask harus unik.", error.message)
    }

    @Test
    fun rejectsUnknownDependencies() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            TaskPlanValidator.validate(TaskPlan("unknown", listOf(subtask("a", setOf("missing")))))
        }
        assertEquals("Dependensi subtask tidak ditemukan.", error.message)
    }

    @Test
    fun rejectsSelfDependency() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            TaskPlanValidator.validate(TaskPlan("self", listOf(subtask("a", setOf("a")))))
        }
        assertEquals("Subtask tidak boleh bergantung pada dirinya sendiri.", error.message)
    }

    @Test
    fun rejectsIndirectDependencyCycle() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            TaskPlanValidator.validate(
                TaskPlan(
                    "cycle",
                    listOf(
                        subtask("a", setOf("c")),
                        subtask("b", setOf("a")),
                        subtask("c", setOf("b")),
                    ),
                ),
            )
        }
        assertEquals("Rencana memiliki siklus dependensi; periksa urutan langkah.", error.message)
    }

    private fun subtask(id: String, dependencies: Set<String> = emptySet()) = PlannedSubtask(
        id = id,
        title = id,
        input = id,
        expectedOutput = id,
        successCriteria = "non-empty",
        dependencies = dependencies,
    )
}
