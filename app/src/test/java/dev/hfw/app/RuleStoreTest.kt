package dev.hfw.app

import dev.hfw.TestStates
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.PendingQueue
import dev.hfw.state.Reducer
import dev.hfw.state.StateCodec
import dev.hfw.state.StateData
import dev.hfw.state.StateTransfer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun malformedEmbeddedQueueDoesNotCrashOrUseTheStaleMirror() {
        val dir = Files.createTempDirectory("hfw-malformed-queue").toFile()
        try {
            File(dir, "rules.json").writeText("""{"schema":1,"apps":{},"pending":[{"k":"h","u":0,"p":123}]}""")
            val stale = JSONObject().put("ops", OpCodec.encodeOps(listOf(Op.Name("com.stale", "Stale")))).toString()
            File(dir, "pending.json").writeText(stale)

            val store = RuleStore(dir)
            assertEquals(0, store.pendingCount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun ackUsesRecoveredStateInsteadOfANewerSchemaPrimary() {
        val dir = Files.createTempDirectory("hfw-recovered-ack").toFile()
        try {
            File(dir, "rules.json").writeText("""{"schema":99,"apps":{"bad":{"l":"Bad"}},"pending":[]}""")
            val recovered = JSONObject("""{"schema":1,"apps":{"com.good":{"l":"Good"}}}""")
            recovered.put("pending", OpCodec.encodeOps(listOf(Op.Name("com.good", "Good"))))
            File(dir, "rules.json.bak").writeText(recovered.toString())
            val store = RuleStore(dir)
            val batch = store.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            assertEquals(1, batch.size)

            assertTrue(store.ack(batch))
            val primary = JSONObject(File(dir, "rules.json").readText())
            assertEquals(1, primary.getInt("schema"))
            assertEquals("Good", primary.getJSONObject("apps").getJSONObject("com.good").getString("l"))
            assertFalse(primary.getJSONObject("apps").has("bad"))
            assertArrayEquals(primary.toString().toByteArray(), File(dir, "rules.json.bak").readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun failedWriteAfterBackupRecoveryDoesNotDestroyTheValidBackup() {
        val dir = Files.createTempDirectory("hfw-rules-backup-recovery").toFile()
        try {
            File(dir, "rules.json").writeText("{ broken")
            File(dir, "rules.json.bak").writeText(
                """{"schema":1,"apps":{"com.good":{"l":"Good"}},"pending":[]}""",
            )
            val store = RuleStore(dir)
            assertEquals("Good", store.state.apps["com.good"]?.label)
            assertTrue(File(dir, "rules.json.tmp").mkdir())

            assertFalse(store.apply(listOf(Op.Name("com.new", "New"))))
            val backup = StateCodec.decodeText(File(dir, "rules.json.bak").readText(), strict = true)
            assertEquals("Good", backup?.apps?.get("com.good")?.label)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun staleOversizedReplaceIsRebuiltFromCurrentRules() {
        val dir = Files.createTempDirectory("hfw-recover-replace").toFile()
        try {
            val store = RuleStore(dir)
            assertTrue(store.apply(listOf(Op.Name("com.keep", "Keep"))))
            val root = StateCodec.toJson(store.state, includeRuntime = false)
            root.put("pending", OpCodec.encodeOps(listOf(Op.Replace(TestStates.oversized()))))
            File(dir, "rules.json").writeText(root.toString())
            val recovered = RuleStore(dir)
            val before = recovered.hash()

            assertTrue(recovered.recoverOversizedQueue())
            assertEquals(before, recovered.hash())
            val batch = recovered.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            assertEquals(1, batch.size)
            assertTrue(StateTransfer.rulesWithinLimit((batch.single() as Op.Replace).data))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun autoRestartLauncherFromABatchReachesTheHookState() {
        val dir = Files.createTempDirectory("hfw-rules-autorestart").toFile()
        try {
            val store = RuleStore(dir)
            assertTrue(store.apply(listOf(Op.Auto(null, null, autoRestartLauncher = true))))
            val batch = store.batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)
            val hookState = Reducer.reduce(StateData(), batch, 1_000L).data
            assertTrue(hookState.autoRestartLauncher)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun withStore(block: (RuleStore) -> Unit) {
        val dir = Files.createTempDirectory("hfw-ack-race").toFile()
        try { block(RuleStore(dir)) } finally { dir.deleteRecursively() }
    }

    private fun RuleStore.send() = batch(Limits.MAX_OPS, Limits.IPC_CHUNK_CHARS)

    @Test fun ackKeepsASameKeyEditMadeInFlight() = withStore { store ->
        assertTrue(store.apply(listOf(Op.Hide(0, "a.b", true))))
        val sent = store.send()
        assertTrue(store.apply(listOf(Op.Hide(0, "a.b", false))))

        assertTrue(store.ack(sent))
        assertEquals(listOf(Op.Hide(0, "a.b", false)), store.send())
    }

    @Test fun ackKeepsAContentEqualEditQueuedAgainInFlight() = withStore { store ->
        val hide = Op.Hide(0, "a.b", true)
        assertTrue(store.apply(listOf(hide)))
        val sent = store.send()
        assertTrue(store.apply(listOf(Op.Hide(0, "a.b", false))))
        assertTrue(store.apply(listOf(hide))) // even the very same instance

        assertTrue(store.ack(sent))
        assertEquals(listOf(hide), store.send())
    }

    @Test fun ackRemovesOnlyTheSentOpsWhenAnotherKeyIsEditedInFlight() = withStore { store ->
        assertTrue(store.apply(listOf(Op.Hide(0, "a.b", true), Op.Auto(autoHide = true, autoHideClone = null), Op.Refresh(listOf("a.b"), true))))
        val sent = store.send()
        assertTrue(store.apply(listOf(Op.Hide(0, "c.d", true))))

        assertTrue(store.ack(sent))
        assertEquals(listOf(Op.Hide(0, "c.d", true)), store.send())
    }

    @Test fun ackKeepsAutoAndRefreshMergedInFlight() = withStore { store ->
        assertTrue(store.apply(listOf(Op.Auto(autoHide = true, autoHideClone = null), Op.Refresh(listOf("a.b"), false))))
        val sent = store.send()
        assertTrue(store.apply(listOf(Op.Auto(autoHide = null, autoHideClone = true), Op.Refresh(listOf("c.d"), true))))

        assertTrue(store.ack(sent))
        assertEquals(
            listOf(Op.Auto(autoHide = true, autoHideClone = true), Op.Refresh(listOf("a.b", "c.d"), true)),
            store.send(),
        )
    }

    @Test fun ackKeepsTheReplaceThatAnOverflowCreatedInFlight() = withStore { store ->
        assertTrue(store.apply(listOf(Op.Hide(0, "a.b", true))))
        val sent = store.send()
        assertTrue(store.apply((0 until PendingQueue.MAX).map { Op.Hide(0, "p.n$it", true) }))
        assertEquals(1, store.pendingCount)

        assertTrue(store.ack(sent))
        assertEquals(1, store.pendingCount)
        assertTrue(store.send().single() is Op.Replace)
        assertTrue(store.ack(store.send()))
        assertEquals(0, store.pendingCount)
    }
}
