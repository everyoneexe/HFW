package dev.hfw.app

import dev.hfw.Identity
import dev.hfw.TestStates
import dev.hfw.core.RequestAssembler
import dev.hfw.state.AppRule
import dev.hfw.state.Canonical
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.Reducer
import dev.hfw.state.Request
import dev.hfw.state.StateData
import dev.hfw.state.StateTransfer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class SyncerTest {
    private class FakeHook : HookTransport {
        var state = StateData()
        var chunkedUploads = 0
        var maxWireChars = 0
        var nextResult: HookClient.UpdateResult? = null
        var stateGetAvailable = true

        override fun ping(): HookClient.Ping = HookClient.Ping(
            Identity.PROTOCOL, Identity.SCHEMA, 1, state.rev, Canonical.hash(state), null,
        )

        override fun status(): JSONObject? = null
        override fun uninstall(): HookClient.RemoveReply = HookClient.RemoveReply.Refused
        override fun stateGet(): StateData? = if (stateGetAvailable) state else null

        override fun update(req: Request): HookClient.UpdateResult {
            val forced = nextResult
            if (forced != null) {
                nextResult = null
                return forced
            }
            val payload = OpCodec.encode(req)
            val decoded = if (payload.length <= Limits.MAX_PAYLOAD_CHARS) {
                maxWireChars = maxOf(maxWireChars, payload.length)
                OpCodec.decode(payload)
            } else {
                val parts = StateTransfer.requestParts(payload) ?: return HookClient.UpdateResult.TooLarge
                chunkedUploads++
                val assembler = RequestAssembler()
                var complete: String? = null
                for ((index, part) in parts.withIndex()) {
                    maxWireChars = maxOf(maxWireChars, part.length + 128)
                    val result = assembler.add(1, "test-session", index, parts.size, part)
                    if (result.status == RequestAssembler.Status.REJECTED) return HookClient.UpdateResult.Rejected
                    if (result.status == RequestAssembler.Status.COMPLETE) complete = result.payload
                }
                OpCodec.decode(complete ?: return HookClient.UpdateResult.Rejected, Limits.MAX_CHUNKED_PAYLOAD_CHARS)
            } ?: return HookClient.UpdateResult.Rejected
            state = Reducer.reduce(state, decoded.ops, 1L).data.copy(rev = state.rev + 1)
            return HookClient.UpdateResult.Ok(state.rev, Canonical.hash(state))
        }
    }

    private fun withStore(block: (RuleStore, FakeHook, Syncer) -> Unit) {
        val dir = Files.createTempDirectory("hfw-sync").toFile()
        try {
            val store = RuleStore(dir)
            val hook = FakeHook()
            block(store, hook, Syncer(store, hook))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun largeRestoreReplaysThroughBoundedChunks() = withStore { store, hook, syncer ->
        val wanted = TestStates.large()
        assertEquals(0, store.restoreBackup(wanted, emptyMap()))
        runBlocking { syncer.sync() }
        assertEquals(store.hash(), Canonical.hash(hook.state))
        assertEquals(0, store.pendingCount)
        assertTrue(hook.chunkedUploads > 0)
        assertTrue(hook.maxWireChars <= Limits.MAX_PAYLOAD_CHARS)
        assertEquals(Syncer.Link.ONLINE, syncer.link.value)
    }

    @Test fun largeHashReconciliationAlsoUsesBoundedChunks() = withStore { store, hook, syncer ->
        val wanted = TestStates.large()
        assertEquals(0, store.restoreBackup(wanted, emptyMap()))
        while (true) {
            val batch = store.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            if (batch.isEmpty()) break
            assertTrue(store.ack(batch))
        }
        runBlocking { syncer.sync() }
        assertEquals(store.hash(), Canonical.hash(hook.state))
        assertTrue(hook.chunkedUploads > 0)
        assertTrue(hook.maxWireChars <= Limits.MAX_PAYLOAD_CHARS)
    }

    @Test fun failedAdoptionDoesNotPublishOrMarkTheStoreSynchronized() = withStore { store, hook, syncer ->
        val before = store.hash()
        hook.state = TestStates.oversized()
        runBlocking { syncer.sync() }
        assertEquals(before, store.hash())
        assertFalse(store.everSynced)
        assertEquals(Syncer.Link.REJECTED, syncer.link.value)
    }

    @Test fun retryDuringRestoreKeepsLocalStateAndQueue() = withStore { store, hook, syncer ->
        val wanted = TestStates.large()
        assertEquals(0, store.restoreBackup(wanted, emptyMap()))
        val before = store.hash()
        val pending = store.pendingCount
        hook.nextResult = HookClient.UpdateResult.Retry

        runBlocking { syncer.sync() }
        assertEquals(before, store.hash())
        assertEquals(pending, store.pendingCount)
        assertTrue(hook.state.apps.isEmpty())
        assertFalse(store.everSynced)
        assertEquals(Syncer.Link.OFFLINE, syncer.link.value)
    }

    @Test fun tooLargeResultKeepsLocalStateAndQueue() = withStore { store, hook, syncer ->
        val wanted = TestStates.large()
        assertEquals(0, store.restoreBackup(wanted, emptyMap()))
        val before = store.hash()
        val pending = store.pendingCount
        hook.nextResult = HookClient.UpdateResult.TooLarge

        runBlocking { syncer.sync() }
        assertEquals(before, store.hash())
        assertEquals(pending, store.pendingCount)
        assertTrue(hook.state.apps.isEmpty())
        assertEquals(Syncer.Link.REJECTED, syncer.link.value)
    }

    @Test fun rejectedHashReplaceKeepsLocalStateForRetry() = withStore { store, hook, syncer ->
        hook.state = StateData(apps = mapOf("com.app" to AppRule(label = "Remote")))
        assertTrue(store.apply(listOf(Op.Name("com.app", "Local"))))
        while (true) {
            val batch = store.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            if (batch.isEmpty()) break
            assertTrue(store.ack(batch))
        }
        hook.nextResult = HookClient.UpdateResult.Rejected

        runBlocking { syncer.sync() }
        assertEquals("Local", store.state.apps["com.app"]?.label)
        assertEquals(0, syncer.reverted.value)
        assertEquals(0, store.pendingCount)
        assertFalse(store.everSynced)
        assertEquals(Syncer.Link.REJECTED, syncer.link.value)
    }

    @Test fun failedStateFetchIsOfflineNotRejected() = withStore { store, hook, syncer ->
        val before = store.hash()
        hook.state = StateData(autoHide = false)
        hook.stateGetAvailable = false
        runBlocking { syncer.sync() }
        assertEquals(before, store.hash())
        assertFalse(store.everSynced)
        assertEquals(Syncer.Link.OFFLINE, syncer.link.value)
    }
}
