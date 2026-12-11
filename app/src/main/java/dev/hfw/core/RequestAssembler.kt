package dev.hfw.core

import dev.hfw.state.Limits

/** Reassembles bounded uploads independently per caller. Incomplete data is never passed to the reducer. */
internal class RequestAssembler {
    enum class Status { PART, COMPLETE, REJECTED }
    data class Result(val status: Status, val payload: String? = null)

    private data class Pending(val session: String, val total: Int, var touched: Long) {
        val parts = arrayOfNulls<String>(total)
        var next = 0
        var chars = 0
    }

    private val pending = HashMap<Int, Pending>()

    @Synchronized
    fun add(caller: Int, session: String, index: Int, total: Int, part: String, now: Long = System.nanoTime() / 1_000_000): Result {
        pruneExpired(now)

        if (!SESSION.matches(session) || total !in 2..Limits.MAX_REQUEST_CHUNKS || index !in 0 until total ||
            part.isEmpty() || part.length > Limits.IPC_CHUNK_CHARS
        ) {
            pending.remove(caller)
            return Result(Status.REJECTED)
        }
        if (index == 0) {
            if (caller !in pending && pending.size >= MAX_CALLERS) return Result(Status.REJECTED)
            pending[caller] = Pending(session, total, now)
        }
        val p = pending[caller]
        if (p == null || p.session != session || p.total != total || index != p.next || p.chars + part.length > Limits.MAX_CHUNKED_PAYLOAD_CHARS) {
            pending.remove(caller)
            return Result(Status.REJECTED)
        }
        p.parts[index] = part
        p.next++
        p.chars += part.length
        p.touched = now
        if (p.next < p.total) return Result(Status.PART)
        pending.remove(caller)
        val payload = StringBuilder(p.chars)
        for (partText in p.parts) {
            if (partText == null) return Result(Status.REJECTED)
            payload.append(partText)
        }
        return Result(Status.COMPLETE, payload.toString())
    }

    @Synchronized
    fun pruneExpired(now: Long = System.nanoTime() / 1_000_000) {
        pending.entries.removeAll { now - it.value.touched >= STALE_UPLOAD_MS }
    }

    @Synchronized
    fun clear() {
        pending.clear()
    }

    companion object {
        internal const val MAX_CALLERS = 4
        internal const val STALE_UPLOAD_MS = 2 * 60 * 1000L
        private val SESSION = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
