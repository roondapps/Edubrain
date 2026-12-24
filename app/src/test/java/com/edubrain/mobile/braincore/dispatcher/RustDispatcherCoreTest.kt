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
    fun readySelectionPrefersHighestPriorityAndPreservesFifo() {
        val selected = RustDispatcherCore.selectNextReady(
            priorities = intArrayOf(1, 3, 3, 2),
            sequences = longArrayOf(0, 9, 4, 1),
            ready = booleanArrayOf(true, true, true, true),
        )
        assertEquals(2, selected)
    }

    @Test
    fun readySelectionSkipsBlockedTasks() {
        val selected = RustDispatcherCore.selectNextReady(
            priorities = intArrayOf(3, 2, 1),
            sequences = longArrayOf(0, 1, 2),
            ready = booleanArrayOf(false, true, true),
        )
        assertEquals(1, selected)
    }

    @Test
    fun readySelectionReturnsMinusOneWhenNoTaskIsReadyOrArraysMismatch() {
        assertEquals(
            -1,
            RustDispatcherCore.selectNextReady(
                intArrayOf(3, 2),
                longArrayOf(0, 1),
                booleanArrayOf(false, false),
            ),
        )
        assertEquals(
            -1,
            RustDispatcherCore.selectNextReady(
                intArrayOf(3),
                longArrayOf(),
                booleanArrayOf(true),
            ),
        )
    }

    @Test
    fun nativeAbiIsOptionalForJvmUnitTests() {
        assertTrue(RustDispatcherCore.abiVersion() == 0 || RustDispatcherCore.abiVersion() == 1)
    }
}
