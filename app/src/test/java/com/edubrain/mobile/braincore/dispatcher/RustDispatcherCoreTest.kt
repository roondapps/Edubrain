package com.edubrain.mobile.braincore.dispatcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RustDispatcherCoreTest {
    @Test
    fun priorityRanksRemainStableAcrossTheRustBoundary() {
        assertEquals(0, TaskPriority.LOW.weight)
        assertEquals(1, TaskPriority.NORMAL.weight)
        assertEquals(2, TaskPriority.HIGH.weight)
        assertEquals(3, TaskPriority.CRITICAL.weight)
    }

    @Test
    fun timeoutValidationKeepsExistingContract() {
        assertFalse(RustDispatcherCore.timeoutIsValid(0))
        assertFalse(RustDispatcherCore.timeoutIsValid(-1))
        assertTrue(RustDispatcherCore.timeoutIsValid(1))
        assertTrue(RustDispatcherCore.timeoutIsValid(120_000))
    }

    @Test
    fun nativeAbiIsOptionalForJvmUnitTests() {
        assertTrue(RustDispatcherCore.abiVersion() == 0 || RustDispatcherCore.abiVersion() == 1)
    }
}
