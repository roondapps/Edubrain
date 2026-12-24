package com.edubrain.mobile.braincore.dispatcher

/**
 * Defensive Kotlin boundary for the small Rust Dispatcher runtime.
 * JVM tests and local builds without Rust use the exact legacy rules.
 */
internal object RustDispatcherCore {
    fun abiVersion(): Int = try {
        RustDispatcherCoreNative.abiVersion()
    } catch (_: LinkageError) {
        0
    }

    fun priorityRank(priority: Int): Int {
        val fallback = priority.coerceIn(0, 3)
        return try {
            RustDispatcherCoreNative.priorityRank(fallback).coerceIn(0, 3)
        } catch (_: LinkageError) {
            fallback
        }
    }

    fun timeoutIsValid(timeoutMillis: Long): Boolean = try {
        RustDispatcherCoreNative.timeoutIsValid(timeoutMillis)
    } catch (_: LinkageError) {
        timeoutMillis > 0
    }

    /**
     * Returns the index of the highest-priority ready task, preserving FIFO
     * order for equal priorities. -1 means no task is ready.
     */
    fun selectNextReady(
        priorities: IntArray,
        sequences: LongArray,
        ready: BooleanArray,
    ): Int {
        if (priorities.isEmpty() || priorities.size != sequences.size ||
            priorities.size != ready.size
        ) return -1

        val safePriorities = IntArray(priorities.size) { priorities[it].coerceIn(0, 3) }
        return try {
            RustDispatcherCoreNative.selectNextReady(safePriorities, sequences, ready)
                .takeIf { it in safePriorities.indices } ?: -1
        } catch (_: LinkageError) {
            var selected = -1
            for (index in safePriorities.indices) {
                if (!ready[index]) continue
                if (selected < 0 ||
                    safePriorities[index] > safePriorities[selected] ||
                    (safePriorities[index] == safePriorities[selected] &&
                        sequences[index] < sequences[selected])
                ) selected = index
            }
            selected
        }
    }
}

private object RustDispatcherCoreNative {
    init {
        System.loadLibrary("edubrain_rust_core")
    }

    external fun abiVersion(): Int
    external fun priorityRank(priority: Int): Int
    external fun timeoutIsValid(timeoutMillis: Long): Boolean
    external fun selectNextReady(
        priorities: IntArray,
        sequences: LongArray,
        ready: BooleanArray,
    ): Int
}
