package dev.hfw.state

import org.json.JSONObject

/** Bounded wire chunks for oversized updates and paged state replies. */
object StateTransfer {
    data class Page(
        val chunk: String,
        val offset: Int,
        val next: Int,
        val total: Int,
        val rev: Long,
        val hash: String,
    )

    fun rulesWithinLimit(data: StateData): Boolean =
        StateCodec.encodeText(data, includeRuntime = false).toByteArray(Charsets.UTF_8).size <= Limits.MAX_RULES_BYTES

    fun requestParts(payload: String): List<String>? {
        if (payload.isEmpty() || payload.length > Limits.MAX_CHUNKED_PAYLOAD_CHARS) return null
        return payload.chunked(Limits.IPC_CHUNK_CHARS).takeIf { it.size <= Limits.MAX_REQUEST_CHUNKS }
    }

    fun statePage(text: String, rev: Long, hash: String, offset: Int): JSONObject {
        require(offset >= 0 && offset <= text.length)
        val end = minOf(offset + Limits.STATE_PAGE_CHARS, text.length)
        return JSONObject()
            .put("chunk", text.substring(offset, end))
            .put("offset", offset)
            .put("next", if (end == text.length) -1 else end)
            .put("total", text.length)
            .put("rev", rev)
            .put("hash", hash)
    }

    fun parsePage(o: JSONObject): Page? = try {
        val page = Page(
            chunk = o.getString("chunk"),
            offset = o.getInt("offset"),
            next = o.getInt("next"),
            total = o.getInt("total"),
            rev = o.getLong("rev"),
            hash = o.getString("hash"),
        )
        val end = if (page.next == -1) page.total else page.next
        val valid = page.total in 0..Limits.MAX_STATE_FILE_BYTES &&
            page.offset in 0..page.total && page.rev >= 0L && page.hash.isNotEmpty() &&
            (page.next == -1 || page.next > page.offset && page.next <= page.total) &&
            end >= page.offset && end - page.offset == page.chunk.length &&
            page.chunk.length <= Limits.STATE_PAGE_CHARS
        page.takeIf { valid }
    } catch (_: Throwable) {
        null
    }
}
