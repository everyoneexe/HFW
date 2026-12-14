package dev.hfw.app

import dev.hfw.state.AppRule
import dev.hfw.state.Op
import dev.hfw.state.Reducer
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LegacyResetPersistenceTest {
    @Test fun explicitProfileResetSurvivesRestartAndAcceptedRemoteReplace() {
        withStore("hfw-legacy-reset") { dir, store ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 7L, null)), "com.app" to byteArrayOf(1, 2, 3)))
            assertTrue(store.apply(listOf(Op.Icon("com.app", 0L, 0))))
            assertEquals(0L, store.state.icons[0]?.get("com.app")?.iconRev)

            val restarted = RuleStore(dir)
            assertEquals(0L, restarted.state.icons[0]?.get("com.app")?.iconRev)
            assertTrue((restarted.state.icons[0]?.get("com.app")?.changedAt ?: 0L) > 0L)

            val replacement = Reducer.reduce(StateData(), listOf(Op.Replace(restarted.state)), System.currentTimeMillis())
            assertTrue(restarted.adopt(replacement.data))
            assertEquals(0L, restarted.state.icons[0]?.get("com.app")?.iconRev)
        }
    }

    @Test fun rejectedResetAdoptsRemoteInsteadOfReinsertingLocalMarker() {
        withStore("hfw-legacy-rejected") { _, store ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 7L, null)), "com.app" to byteArrayOf(1)))
            assertTrue(store.apply(listOf(Op.Icon("com.app", 0L, 0))))
            assertTrue(store.adopt(StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))))
            assertNull(store.state.icons[0]?.get("com.app"))
        }
    }

    @Test fun backupRestoreKeepsResetWhenGlobalIconIsRestored() {
        withStore("hfw-legacy-backup") { _, store ->
            val imported = StateData(
                apps = mapOf("com.app" to AppRule(iconRev = 7L)),
                icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))),
            )
            assertEquals(0, store.restoreBackup(imported, mapOf("com.app.png" to byteArrayOf(1, 2, 3))))
            assertEquals(0L, store.state.icons[0]?.get("com.app")?.iconRev)
            assertEquals(100L, store.state.icons[0]?.get("com.app")?.changedAt)
        }
    }

    @Test fun missingProfilePngDoesNotFallBackToGlobal() {
        withStore("hfw-legacy-missing-png") { dir, store ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 7L, null)), "com.app" to byteArrayOf(1)))
            assertTrue(store.apply(listOf(Op.Icon("com.app", 8L, 0)), "0:com.app" to byteArrayOf(2)))
            assertTrue(File(dir, "icons/0_com.app.png").delete())
            assertNull(LegacyIconLookup.resolve(store, "com.app", 0))
            assertTrue(LegacyIconLookup.resolve(store, "com.app", 10) != null)
        }
    }

    @Test fun explicitResetDoesNotExpireWhileGlobalIconIsActive() {
        val base = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 1L))),
        )
        val edited = Reducer.reduce(base, listOf(Op.Refresh(emptyList(), false)), System.currentTimeMillis())
        assertEquals(0L, edited.data.icons[0]?.get("com.app")?.iconRev)

        val globalReset = Reducer.reduce(edited.data, listOf(Op.Icon("com.app", 0L, null), Op.Refresh(emptyList(), false)), System.currentTimeMillis())
        assertNull(globalReset.data.icons[0]?.get("com.app"))
    }

    @Test fun removalOnlyLedgerDoesNotSuppressGlobalFallback() {
        val global = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val before = global.copy(
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 0L, overlayRev = 5L))),
        )
        val replaced = Reducer.reduce(before, listOf(Op.Replace(global)), System.currentTimeMillis())
        val ledger = replaced.data.icons[0]?.get("com.app")!!
        assertEquals(0L, ledger.changedAt)
        assertTrue(!dev.hfw.core.LegacyIconTransitions.isExplicitReset(ledger))
    }

    @Test fun explicitResetAfterRemovalOnlyLedgerBecomesDurable() {
        val before = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 0L, overlayRev = 5L))),
        )
        val reduced = Reducer.reduce(before, listOf(Op.Icon("com.app", 0L, 0)), 1_234L)
        val reset = reduced.data.icons[0]?.get("com.app")
        assertEquals(1_234L, reset?.changedAt)
        assertEquals(5L, reset?.overlayRev)
        assertEquals(setOf(0 to "com.app"), reduced.overlayRemoveUsers)
    }

    @Test fun removalOnlyLedgerCanStillUseGlobalFallback() {
        withStore("hfw-legacy-ledger-fallback") { _, store ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 7L, null)), "com.app" to byteArrayOf(1)))
            val global = store.state
            val withLedger = global.copy(
                icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 0L, overlayRev = 5L))),
            )
            assertTrue(store.adopt(withLedger))
            assertTrue(LegacyIconLookup.resolve(store, "com.app", 0) != null)
        }
    }

    @Test fun activeRuleWithZeroTimestampDoesNotFallbackWhenPngMissing() {
        withStore("hfw-legacy-zero-timestamp") { dir, store ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 7L, null)), "com.app" to byteArrayOf(1)))
            assertTrue(store.apply(listOf(Op.Icon("com.app", 8L, 0)), "0:com.app" to byteArrayOf(2)))
            val active = store.state.copy(
                icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 8L, changedAt = 0L))),
            )
            assertTrue(store.adopt(active))
            assertTrue(File(dir, "icons/0_com.app.png").delete())
            assertNull(LegacyIconLookup.resolve(store, "com.app", 0))
        }
    }

    @Test fun resetTombstoneDoesNotBreakPristineDetection() {
        withStore("hfw-legacy-pristine") { _, store ->
            val ops = listOf(Op.Icon("com.app", 0L, 0))
            assertTrue(store.apply(ops))
            assertTrue(store.ack(ops))
            assertTrue(store.isPristine())
        }
    }

    private fun withStore(prefix: String, test: (java.io.File, RuleStore) -> Unit) {
        val dir = Files.createTempDirectory(prefix).toFile()
        try {
            test(dir, RuleStore(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
