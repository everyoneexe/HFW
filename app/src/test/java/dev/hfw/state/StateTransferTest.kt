package dev.hfw.state

import dev.hfw.TestStates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateTransferTest {
    @Test fun largeStateRoundTripsThroughBoundedPages() {
        val wanted = TestStates.large()
        val text = StateCodec.encodeText(wanted)
        assertTrue(text.length > Limits.MAX_REPLY_CHARS)
        val hash = Canonical.hash(wanted)
        val assembled = StringBuilder(text.length)
        var offset = 0
        var pages = 0
        while (true) {
            val json = StateTransfer.statePage(text, 7L, hash, offset)
            assertTrue(json.toString().length <= Limits.MAX_PAYLOAD_CHARS)
            val page = StateTransfer.parsePage(json)!!
            assertEquals(offset, page.offset)
            assertEquals(text.length, page.total)
            assembled.append(page.chunk)
            pages++
            assertTrue(pages <= Limits.MAX_STATE_PAGES)
            if (page.next == -1) break
            offset = page.next
        }

        val decoded = StateCodec.decodeText(assembled.toString(), strict = true)
        assertNotNull(decoded)
        assertEquals(hash, Canonical.hash(decoded!!))
    }

    @Test fun jsonEscapingCannotMakeAPageExceedTheIpcLimit() {
        val text = "\\".repeat(Limits.STATE_PAGE_CHARS)
        val json = StateTransfer.statePage(text, 1L, "hash", 0)
        assertTrue(json.toString().length <= Limits.MAX_PAYLOAD_CHARS)
        assertEquals(text, StateTransfer.parsePage(json)!!.chunk)
    }

    @Test fun managerRulesLimitIsCheckedBeforeTransport() {
        assertTrue(StateTransfer.rulesWithinLimit(TestStates.large()))
        assertFalse(StateTransfer.rulesWithinLimit(TestStates.oversized()))
    }

    @Test fun malformedPageOffsetsAreRejected() {
        val page = StateTransfer.statePage("abcdef", 1L, "hash", 0).put("next", 0)
        assertNull(StateTransfer.parsePage(page))
        assertNull(StateTransfer.parsePage(StateTransfer.statePage("abcdef", 1L, "hash", 2).put("chunk", "too much")))
    }
}
