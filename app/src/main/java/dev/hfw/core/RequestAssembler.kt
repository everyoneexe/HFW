package dev.hfw.core

import dev.hfw.state.Limits

/** Reassembles one bounded upload. Incomplete data is never passed to the reducer. */
internal class RequestAssembler {
    enum class Status { PART, COMPLETE, REJECTED }
    data class Result(val status: Status, val payload: String? = null)

    private data class Pending(val session: String, val total: Int) {
        val parts = arrayOfNulls<String>(total)
        var next = 0
        var chars = 0
    }

    private var pending: Pending? = null

    @Synchronized
    fun add(session: String, index: Int, total: Int, part: String): Result {
        if (!SESSION.matches(session) || total !in 2..Limits.MAX_REQUEST_CHUNKS || index !in 0 until total ||
            part.isEmpty() || part.length > Limits.IPC_CHUNK_CHARS
        ) {
            pending = null
            return Result(Status.REJECTED)
        }
        if (index == 0) pending = Pending(session, total)
        val p = pending
        if (p == null || p.session != session || p.total != total || index != p.next || p.chars + part.length > Limits.MAX_CHUNKED_PAYLOAD_CHARS) {
            pending = null
            return Result(Status.REJECTED)
        }
        p.parts[index] = part
        p.next++
        p.chars += part.length
        if (p.next < p.total) return Result(Status.PART)
        pending = null
        val payload = StringBuilder(p.chars)
        for (partText in p.parts) {
            if (partText == null) return Result(Status.REJECTED)
            payload.append(partText)
        }
        return Result(Status.COMPLETE, payload.toString())
    }

    private companion object {
        val SESSION = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
