package com.edubrain.mobile.braincore.dispatcher

/**
 * Validates a planner's dependency graph before any task is persisted or queued.
 * This prevents malformed plans from leaving orphaned queued tasks in Room.
 */
object TaskPlanValidator {
    fun validate(plan: TaskPlan) {
        val ids = plan.subtasks.map { it.id }.toSet()
        require(ids.size == plan.subtasks.size) { "ID subtask harus unik." }

        plan.subtasks.forEach { subtask ->
            require(subtask.dependencies.all(ids::contains)) {
                "Dependensi subtask tidak ditemukan."
            }
            require(subtask.id !in subtask.dependencies) {
                "Subtask tidak boleh bergantung pada dirinya sendiri."
            }
        }

        val byId = plan.subtasks.associateBy { it.id }
        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()

        fun visit(id: String) {
            if (id in visited) return
            require(visiting.add(id)) {
                "Rencana memiliki siklus dependensi; periksa urutan langkah."
            }
            byId.getValue(id).dependencies.forEach(::visit)
            visiting.remove(id)
            visited.add(id)
        }

        ids.forEach(::visit)
    }
}
