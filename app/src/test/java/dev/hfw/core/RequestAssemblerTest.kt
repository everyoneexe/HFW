package dev.hfw.core

import dev.hfw.TestStates
import dev.hfw.state.Canonical
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.Reducer
import dev.hfw.state.Request
import dev.hfw.state.StateData
import dev.hfw.state.StateTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestAssemblerTest {
    @Test fun largeReplaceIsBoundedInTransitAndAppliedAtomically() {
        val wanted = TestStates.large()
        val encoded = OpCodec.encode(Request("replace-1", listOf(Op.Replace(wanted))))
        assertTrue(encoded.length > Limits.MAX_PAYLOAD_CHARS)
        assertTrue(encoded.length <= Limits.MAX_CHUNKED_PAYLOAD_CHARS)
        val parts = StateTransfer.requestParts(encoded)!!
        assertTrue(parts.size > 1)

        val assembler = RequestAssembler()
        var completed: String? = null
        for ((index, part) in parts.withIndex()) {
            assertTrue(part.length + 128 <= Limits.MAX_PAYLOAD_CHARS)
            val result = assembler.add(1, "session-1", index, parts.size, part)
            if (index + 1 == parts.size) {
                assertEquals(RequestAssembler.Status.COMPLETE, result.status)
                completed = result.payload
            } else {
                assertEquals(RequestAssembler.Status.PART, result.status)
            }
        }

        val decoded = OpCodec.decode(completed!!, Limits.MAX_CHUNKED_PAYLOAD_CHARS)
        assertNotNull(decoded)
        val applied = Reducer.reduce(StateData(), decoded!!.ops, 1L).data
        assertEquals(Canonical.hash(wanted), Canonical.hash(applied))
    }

    @Test fun interruptedOrOversizedUploadsAreRejectedAsAWhole() {
        val assembler = RequestAssembler()
        assertEquals(RequestAssembler.Status.PART, assembler.add(1, "one", 0, 2, "first").status)
        assertEquals(RequestAssembler.Status.REJECTED, assembler.add(1, "two", 1, 2, "wrong session").status)
        assertEquals(RequestAssembler.Status.REJECTED, assembler.add(1, "one", 1, 2, "cannot continue").status)
        assertEquals(
            RequestAssembler.Status.REJECTED,
            assembler.add(1, "three", 0, 2, "x".repeat(Limits.IPC_CHUNK_CHARS + 1)).status,
        )
    }

    @Test fun concurrentCallersDoNotReplaceEachOthersUploads() {
        val assembler = RequestAssembler()
        assertEquals(RequestAssembler.Status.PART, assembler.add(1, "one", 0, 2, "left").status)
        assertEquals(RequestAssembler.Status.PART, assembler.add(2, "two", 0, 2, "right").status)
        assertEquals("left-done", assembler.add(1, "one", 1, 2, "-done").payload)
        assertEquals("right-done", assembler.add(2, "two", 1, 2, "-done").payload)
    }

    @Test fun uploadSlotsAreBoundedWithoutEvictingActiveCallers() {
        val assembler = RequestAssembler()
        repeat(RequestAssembler.MAX_CALLERS) { caller ->
            assertEquals(RequestAssembler.Status.PART, assembler.add(caller, "s$caller", 0, 2, "first").status)
        }
        assertEquals(RequestAssembler.Status.REJECTED, assembler.add(99, "s99", 0, 2, "first").status)
        assertEquals("first-done", assembler.add(0, "s0", 1, 2, "-done").payload)
        assertEquals("first-done", assembler.add(1, "s1", 1, 2, "-done").payload)
        assertEquals(RequestAssembler.Status.PART, assembler.add(99, "s99", 0, 2, "first").status)
    }

    @Test fun staleUploadCanBePrunedWithoutAnotherChunk() {
        val assembler = RequestAssembler()
        assertEquals(RequestAssembler.Status.PART, assembler.add(1, "one", 0, 2, "first", now = 0L).status)
        assembler.pruneExpired(now = RequestAssembler.STALE_UPLOAD_MS + 1L)
        assertEquals(
            RequestAssembler.Status.REJECTED,
            assembler.add(1, "one", 1, 2, "-done", now = RequestAssembler.STALE_UPLOAD_MS + 2L).status,
        )
    }
}
