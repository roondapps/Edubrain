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
}

private object RustDispatcherCoreNative {
    init {
        System.loadLibrary("edubrain_rust_core")
    }

    external fun abiVersion(): Int
    external fun priorityRank(priority: Int): Int
    external fun timeoutIsValid(timeoutMillis: Long): Boolean
}
