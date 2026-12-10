package dev.hfw.app

import dev.hfw.TestStates
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.StateCodec
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RuleStoreTest {
    @Test fun restoreRejectsRulesThatCannotFitTheHookBeforeCommitting() {
        val dir = Files.createTempDirectory("hfw-rules-limit").toFile()
        try {
            val store = RuleStore(dir)
            assertTrue(store.apply(listOf(Op.Name("com.keep", "Keep"))))
            val before = store.hash()
            val pending = store.pendingCount
            val imported = TestStates.oversized()
            assertTrue(StateCodec.encodeText(imported, includeRuntime = false).toByteArray().size > Limits.MAX_RULES_BYTES)

            assertNull(store.restoreBackup(imported, emptyMap()))
            assertEquals(before, store.hash())
            assertEquals(pending, store.pendingCount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun stateAndQueueAreLoadedFromTheSameAtomicFile() {
        val dir = Files.createTempDirectory("hfw-combined-store").toFile()
        try {
            val store = RuleStore(dir)
            assertTrue(store.apply(listOf(Op.Name("com.example", "Example"))))
            assertEquals(1, JSONObject(File(dir, "rules.json").readText()).getJSONArray("pending").length())
            assertTrue(File(dir, "pending.json").delete())

            val reloaded = RuleStore(dir)
            assertEquals("Example", reloaded.state.apps["com.example"]?.label)
            assertEquals(1, reloaded.pendingCount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun existingOversizedStoreCanShrinkInsteadOfBeingTrapped() {
        val dir = Files.createTempDirectory("hfw-rules-shrink").toFile()
        try {
            val imported = TestStates.oversized()
            File(dir, "rules.json").writeText(StateCodec.encodeText(imported, includeRuntime = false))
            File(dir, "pending.json").writeText("{\"ops\":[]}")
            val store = RuleStore(dir)
            val before = StateCodec.encodeText(store.state, includeRuntime = false).toByteArray().size
            val pkg = store.state.hide.getValue(0).keys.first()
            assertTrue(before > Limits.MAX_RULES_BYTES)

            assertTrue(store.apply(listOf(Op.Hide(0, pkg, null))))
            val after = StateCodec.encodeText(store.state, includeRuntime = false).toByteArray().size
            assertTrue(after < before)
            assertTrue(store.pendingCount > 0)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun acknowledgmentIsDurableForAnExistingOversizedStore() {
        val dir = Files.createTempDirectory("hfw-ack-limit").toFile()
        try {
            val imported = TestStates.oversized()
            File(dir, "rules.json").writeText(StateCodec.encodeText(imported, includeRuntime = false))
            val pending = JSONObject().put("ops", OpCodec.encodeOps(listOf(Op.Name("com.done", "Done")))).toString()
            File(dir, "pending.json").writeText(pending)
            val store = RuleStore(dir)
            val batch = store.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            assertEquals(1, batch.size)

            assertTrue(store.ack(batch))
            assertEquals(0, store.pendingCount)
            assertArrayEquals(File(dir, "rules.json").readBytes(), File(dir, "rules.json.bak").readBytes())
            val saved = JSONObject(File(dir, "pending.json").readText()).getJSONArray("ops")
            assertEquals(0, OpCodec.decodeOps(saved)?.size)
            assertEquals(0, JSONObject(File(dir, "rules.json").readText()).getJSONArray("pending").length())

            // A stale downgrade mirror cannot replay an acknowledged edit: the combined primary is authoritative.
            File(dir, "pending.json").writeText(pending)
            assertEquals(0, RuleStore(dir).pendingCount)
        } finally {
            dir.deleteRecursively()
        }
    }
}
