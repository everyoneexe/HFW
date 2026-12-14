package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HookClientResponseTest {
    @Test fun successfulResponseKeepsRevisionAndHash() {
        val result = parseHookUpdateResponse("""{"ok":true,"id":"request-1","rev":42,"hash":"abc"}""", "request-1")
        assertTrue(result is HookClient.UpdateResult.Ok)
        result as HookClient.UpdateResult.Ok
        assertEquals(42L, result.rev)
        assertEquals("abc", result.hash)
    }

    @Test fun appliedStateWithFailedSideEffectsRetriesInsteadOfReverting() {
        val result = parseHookUpdateResponse(
            """{"ok":false,"error":"side_effects","stateApplied":true,"id":"request-1","rev":42,"hash":"abc"}""",
            "request-1",
        )
        assertEquals(HookClient.UpdateResult.Retry, result)
    }

    @Test fun explicitRejectionAndMalformedResponseRemainDistinct() {
        assertEquals(
            HookClient.UpdateResult.Rejected,
            parseHookUpdateResponse("""{"ok":false,"error":"stale_state"}""", "request-1"),
        )
        assertEquals(HookClient.UpdateResult.Retry, parseHookUpdateResponse("not-json", "request-1"))
    }
}
