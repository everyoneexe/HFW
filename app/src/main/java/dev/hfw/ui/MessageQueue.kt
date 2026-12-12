package dev.hfw.ui

data class QueuedMessage(val id: Long, val resource: Int)

/** FIFO for one-shot resource messages; completed items are removed only after their snackbar finishes. */
class MessageQueue {
    private var nextId = 0L
    private val items = ArrayDeque<QueuedMessage>()

    val size: Int get() = items.size

    fun add(resource: Int): QueuedMessage {
        val event = QueuedMessage(nextId++, resource)
        items.addLast(event)
        return event
    }

    fun peek(): QueuedMessage? = items.firstOrNull()

    fun removeCompleted(): QueuedMessage? = if (items.isEmpty()) null else items.removeFirst()
}
