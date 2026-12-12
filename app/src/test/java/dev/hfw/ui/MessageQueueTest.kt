package dev.hfw.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageQueueTest {
    @Test fun messagesStayQueuedUntilEachCompletedItemIsRemoved() {
        val queue = MessageQueue()
        val first = queue.add(101)
        val second = queue.add(102)
        val third = queue.add(103)

        assertEquals(first, queue.peek())
        assertEquals(3, queue.size)

        assertEquals(first, queue.removeCompleted())
        assertEquals(second, queue.peek())
        assertEquals(2, queue.size)

        assertEquals(second, queue.removeCompleted())
        assertEquals(third, queue.peek())
        assertEquals(third, queue.removeCompleted())
        assertNull(queue.peek())
        assertNull(queue.removeCompleted())
    }

    @Test fun everyMessageGetsADistinctEffectId() {
        val queue = MessageQueue()
        val first = queue.add(55)
        val second = queue.add(55)
        assert(first.id < second.id)
        assertEquals(first.resource, second.resource)
    }
}
