package com.edubrain.mobile.braincore.dispatcher

import java.util.PriorityQueue

enum class TaskPriority(val weight: Int) { LOW(0), NORMAL(1), HIGH(2), CRITICAL(3) }

enum class TaskState { QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED }

data class BrainTask(
    val id: String,
    val description: String,
    val priority: TaskPriority = TaskPriority.NORMAL,
)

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

    /** Mengambil dan menghapus pekerjaan berikutnya, atau null jika kosong. */
    fun pollNext(): BrainTask? = synchronized(lock) { heap.poll()?.task }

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
