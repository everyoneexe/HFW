package dev.hfw.ui

data class QueuedMessage(val id: Long, val resource: Int, val formatArgs: Array<out Any> = emptyArray()) {
    override fun equals(other: Any?): Boolean =
        other is QueuedMessage && id == other.id && resource == other.resource && formatArgs.contentEquals(other.formatArgs)
    override fun hashCode(): Int = id.hashCode()
}

/** FIFO for one-shot resource messages; completed items are removed only after their snackbar finishes. */
class MessageQueue {
    private var nextId = 0L
    private val items = ArrayDeque<QueuedMessage>()

    val size: Int get() = items.size

    fun add(resource: Int, vararg formatArgs: Any): QueuedMessage {
        val event = QueuedMessage(nextId++, resource, formatArgs)
        items.addLast(event)
        return event
    }

    fun peek(): QueuedMessage? = items.firstOrNull()

    fun removeCompleted(): QueuedMessage? = if (items.isEmpty()) null else items.removeFirst()
}
