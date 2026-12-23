package com.edubrain.mobile.braincore

import com.edubrain.mobile.braincore.dispatcher.BrainTask
import com.edubrain.mobile.braincore.dispatcher.PriorityTaskQueue
import com.edubrain.mobile.braincore.dispatcher.TaskPriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriorityTaskQueueTest {
    private fun task(id: String, p: TaskPriority) = BrainTask(id, id, p)

    @Test fun higherPriorityRunsFirst() {
        val q = PriorityTaskQueue()
        q.enqueue(task("low", TaskPriority.LOW))
        q.enqueue(task("crit", TaskPriority.CRITICAL))
        q.enqueue(task("norm", TaskPriority.NORMAL))
        assertEquals("crit", q.pollNext()?.id)
        assertEquals("norm", q.pollNext()?.id)
        assertEquals("low", q.pollNext()?.id)
    }

    @Test fun samePriorityFollowsInsertionOrder() {
        val q = PriorityTaskQueue()
        q.enqueue(task("first", TaskPriority.NORMAL))
        q.enqueue(task("second", TaskPriority.NORMAL))
        q.enqueue(task("third", TaskPriority.NORMAL))
        assertEquals("first", q.pollNext()?.id)
        assertEquals("second", q.pollNext()?.id)
        assertEquals("third", q.pollNext()?.id)
    }

    @Test fun taskCanBeRemovedFromQueue() {
        val q = PriorityTaskQueue()
        q.enqueue(task("x", TaskPriority.HIGH))
        q.enqueue(task("y", TaskPriority.LOW))
        assertTrue(q.cancel("x"))
        assertFalse(q.cancel("x"))
        assertEquals(1, q.size())
        assertEquals("y", q.pollNext()?.id)
    }

    @Test fun emptyQueueReportsEmptyState() {
        val q = PriorityTaskQueue()
        assertTrue(q.isEmpty())
        assertEquals(0, q.size())
        assertNull(q.pollNext())
    }

    @Test fun clearEmptiesQueue() {
        val q = PriorityTaskQueue()
        q.enqueue(task("a", TaskPriority.LOW))
        q.enqueue(task("b", TaskPriority.HIGH))
        assertEquals(2, q.clear())
        assertTrue(q.isEmpty())
    }

    @Test fun dependencyMustCompleteBeforeTaskCanBePolled() {
        val q = PriorityTaskQueue()
        q.enqueue(BrainTask("first", "first"))
        q.enqueue(BrainTask("second", "second", dependencies = setOf("first")))
        assertEquals("first", q.pollNext()?.id)
        assertNull(q.pollNext())
        assertTrue(q.hasBlockedTasks())
        assertEquals("second", q.pollNext(setOf("first"))?.id)
        assertFalse(q.hasBlockedTasks(setOf("first")))
    }

    @Test fun queuedTasksCanBeCancelledEvenWhenTheyHaveDependencies() {
        val q = PriorityTaskQueue()
        q.enqueue(BrainTask("dependent", "dependent", dependencies = setOf("missing")))
        assertTrue(q.cancel("dependent"))
        assertTrue(q.isEmpty())
    }

    @Test fun invalidTimeoutRetryAndSelfDependencyAreRejected() {
        assertInvalid { BrainTask("bad-timeout", "bad", timeoutMillis = 0) }
        assertInvalid { BrainTask("bad-retry", "bad", maxRetries = -1) }
        assertInvalid { BrainTask("self", "self", dependencies = setOf("self")) }
    }

    private fun assertInvalid(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected invalid task to be rejected.")
        } catch (_: IllegalArgumentException) {
            Unit
        }
    }
}
