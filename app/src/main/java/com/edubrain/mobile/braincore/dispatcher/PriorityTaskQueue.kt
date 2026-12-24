package com.edubrain.mobile.braincore.dispatcher

import java.util.PriorityQueue

enum class TaskPriority {
    LOW, NORMAL, HIGH, CRITICAL;

    val weight: Int
        get() = RustDispatcherCore.priorityRank(ordinal)
}

enum class TaskState { QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED }

data class BrainTask(
    val id: String,
    val description: String,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val dependencies: Set<String> = emptySet(),
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    val maxRetries: Int = DEFAULT_MAX_RETRIES,
) {
    init {
        require(id.isNotBlank()) { "ID tugas tidak boleh kosong." }
        require(RustDispatcherCore.timeoutIsValid(timeoutMillis)) {
            "Timeout harus lebih besar dari nol."
        }
        require(maxRetries >= 0) { "Jumlah retry tidak boleh negatif." }
        require(id !in dependencies) { "Tugas tidak boleh bergantung pada dirinya sendiri." }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 120_000L
        const val DEFAULT_MAX_RETRIES = 1
    }
}

/**
 * Antrian tugas Dispatcher (Phase 1: hanya antrian, belum ada eksekusi).
 * Urutan: prioritas tertinggi dulu; prioritas sama mengikuti urutan masuk (FIFO).
 * Aman dipakai dari beberapa thread.
 */
class PriorityTaskQueue {
    private class Entry(val seq: Long, val task: BrainTask)

    private val lock = Any()
    private var counter = 0L
    private val order: Comparator<Entry> =
        compareByDescending<Entry> { it.task.priority.weight }.thenBy { it.seq }
    private val heap = PriorityQueue<Entry>(11, order)

    /** Menambahkan pekerjaan. ID harus unik di antrian. */
    fun enqueue(task: BrainTask) = synchronized(lock) {
        require(heap.none { it.task.id == task.id }) { "ID tugas sudah ada: ${task.id}" }
        heap.add(Entry(counter++, task))
        Unit
    }

    /** Mengambil tugas prioritas tertinggi yang dependensinya selesai. */
    fun pollNext(completedIds: Set<String> = emptySet()): BrainTask? = synchronized(lock) {
        val entries = heap.toList()
        if (entries.isEmpty()) return@synchronized null

        val ready = BooleanArray(entries.size) { index ->
            completedIds.containsAll(entries[index].task.dependencies)
        }
        val selectedIndex = RustDispatcherCore.selectNextReady(
            priorities = IntArray(entries.size) { entries[it].task.priority.weight },
            sequences = LongArray(entries.size) { entries[it].seq },
            ready = ready,
        )
        if (selectedIndex !in entries.indices) return@synchronized null

        val selected = entries[selectedIndex]
        heap.remove(selected)
        selected.task
    }

    fun hasBlockedTasks(completedIds: Set<String> = emptySet()): Boolean =
        synchronized(lock) { heap.any { !completedIds.containsAll(it.task.dependencies) } }

    /** Menghapus pekerjaan yang belum dijalankan. True jika ditemukan. */
    fun cancel(id: String): Boolean = synchronized(lock) { heap.removeIf { it.task.id == id } }

    fun size(): Int = synchronized(lock) { heap.size }

    fun isEmpty(): Boolean = synchronized(lock) { heap.isEmpty() }

    /** Mengosongkan antrian; mengembalikan jumlah yang dihapus. */
    fun clear(): Int = synchronized(lock) {
        val n = heap.size
        heap.clear()
        n
    }

    /** Isi antrian dalam urutan eksekusi. */
    fun snapshot(): List<BrainTask> = synchronized(lock) {
        heap.sortedWith(order).map { it.task }
    }
}
