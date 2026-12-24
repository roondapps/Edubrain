package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.LlamaCppNative

/**
 * Small, defensive Kotlin boundary for the Rust dispatcher core.
 * JVM unit tests and local builds without the Rust archive retain identical
 * Kotlin fallback semantics; CI Android builds link the real Rust library.
 */
internal object RustDispatcherCore {
    fun abiVersion(): Int = try {
        LlamaCppNative.rustAbiVersion()
    } catch (_: LinkageError) {
        0
    }

    fun priorityRank(priority: Int): Int {
        val fallback = priority.coerceIn(0, 3)
        return try {
            LlamaCppNative.rustPriorityRank(fallback).coerceIn(0, 3)
        } catch (_: LinkageError) {
            fallback
        }
    }

    fun timeoutIsValid(timeoutMillis: Long): Boolean = try {
        LlamaCppNative.rustTimeoutIsValid(timeoutMillis)
    } catch (_: LinkageError) {
        timeoutMillis > 0
    }
}
