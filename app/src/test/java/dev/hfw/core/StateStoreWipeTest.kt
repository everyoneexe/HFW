package dev.hfw.core

import dev.hfw.state.AppRule
import dev.hfw.state.HideScope
import dev.hfw.state.Op
import dev.hfw.state.Overlay
import dev.hfw.state.StateCodec
import dev.hfw.state.StateData
import dev.hfw.state.neutralState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.nio.file.Files

/** The store is a singleton and "wiped" is deliberately one-way within a process, so the order is fixed: the removal test runs last. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class StateStoreWipeTest {
    @Test fun a0_profileUninstallClearsEveryRuleForThatProfile() {
        val dir = Files.createTempDirectory("hfw-hook-profile-forget").toFile()
        try {
            val initial = StateData(
                hide = mapOf(
                    0 to mapOf("com.app" to false),
                    10 to mapOf("com.app" to true),
                    11 to mapOf("com.app" to true),
                ),
                hideScopes = mapOf(
                    10 to mapOf("com.app" to HideScope.ALL),
                    11 to mapOf("com.app" to HideScope.LAUNCHER),
                ),
                apps = mapOf("com.app" to AppRule(label = "Global", iconRev = 6L)),
                labels = mapOf(
                    10 to mapOf("com.app" to "Work"),
                    11 to mapOf("com.app" to "Other"),
                ),
                icons = mapOf(
                    10 to mapOf("com.app" to AppRule(iconRev = 7L)),
                    11 to mapOf("com.app" to AppRule(iconRev = 8L)),
                ),
            )
            File(dir, "state").writeText(StateCodec.encodeText(initial))
            StateStore.dir = dir.path
            StateStore.load()

            assertNotNull(StateStore.forget("com.app", 10))
            assertNull(StateStore.snapshot.hide[10]?.get("com.app"))
            assertNull(StateStore.snapshot.hideScopes[10]?.get("com.app"))
            assertNull(StateStore.snapshot.labels[10]?.get("com.app"))
            assertNull(StateStore.snapshot.icons[10]?.get("com.app"))
            StateStore.load()
            assertNull(StateStore.snapshot.hideScopes[10]?.get("com.app"))
            assertEquals(false, StateStore.snapshot.hide[0]?.get("com.app"))
            assertEquals(true, StateStore.snapshot.hide[11]?.get("com.app"))
            assertEquals(HideScope.LAUNCHER, StateStore.snapshot.hideScopes[11]?.get("com.app"))
            assertEquals("Global", StateStore.snapshot.apps["com.app"]?.label)
            assertEquals(6L, StateStore.snapshot.apps["com.app"]?.iconRev)
            assertEquals("Other", StateStore.snapshot.labels[11]?.get("com.app"))
            assertEquals(8L, StateStore.snapshot.icons[11]?.get("com.app")?.iconRev)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun a1_failedWriteAfterBackupRecoveryDoesNotDestroyTheValidBackup() {
        val dir = Files.createTempDirectory("hfw-hook-backup-recovery").toFile()
        try {
            val recovered = StateData(apps = mapOf("com.good" to AppRule(label = "Good")))
            File(dir, "state").writeText("{ broken")
            File(dir, "state.bak").writeText(StateCodec.encodeText(recovered))
            StateStore.dir = dir.path
            StateStore.load()
            assertEquals("state.bak", StateStore.loadedFrom)
            assertTrue(File(dir, "state.tmp").mkdir())

            assertNull(StateStore.update(listOf(Op.Name("com.new", "New"))))
            val backup = StateCodec.decodeText(File(dir, "state.bak").readText(), strict = true)
            assertEquals("Good", backup?.apps?.get("com.good")?.label)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun a2_explicitResetSurvivesOverlayLedgerRemoval() {
        val dir = Files.createTempDirectory("hfw-hook-reset-ledger-clear").toFile()
        try {
            val initial = StateData(
                apps = mapOf("com.app" to AppRule(iconRev = 7L)),
                icons = mapOf(0 to mapOf(
                    "com.app" to AppRule(iconRev = 0L, changedAt = 100L, overlayRev = 5L, overlayStatus = Overlay.OK),
                )),
            )
            File(dir, "state").writeText(StateCodec.encodeText(initial))
            StateStore.dir = dir.path
            StateStore.load()

            assertTrue(StateStore.recordOverlay("com.app", 0L, Overlay.NONE, userId = 0))
            val reset = StateStore.snapshot.icons[0]?.get("com.app")
            assertEquals(0L, reset?.iconRev)
            assertEquals(100L, reset?.changedAt)
            assertEquals(0L, reset?.overlayRev)
            StateStore.load()
            assertEquals(100L, StateStore.snapshot.icons[0]?.get("com.app")?.changedAt)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun a3_batchedOverlayRecordsCommitOnceOntoTheCurrentState() {
        val dir = Files.createTempDirectory("hfw-hook-batch").toFile()
        try {
            val initial = StateData(
                apps = mapOf("com.a" to AppRule(iconRev = 3L), "com.gone" to AppRule(iconRev = 1L)),
                icons = mapOf(10 to mapOf("com.b" to AppRule(iconRev = 0L, overlayRev = 2L, overlayStatus = Overlay.OK))),
            )
            File(dir, "state").writeText(StateCodec.encodeText(initial))
            StateStore.dir = dir.path
            StateStore.load()
            // an update that lands while the job is still collecting must survive the commit
            assertNotNull(StateStore.update(listOf(Op.Name("com.a", "New"), Op.Forget("com.gone"))))
            val rev = StateStore.snapshot.rev

            val records = listOf(
                OverlayRecord("com.a", 3L, Overlay.OK),
                OverlayRecord("com.gone", 1L, Overlay.OK),
                OverlayRecord("com.b", 0L, Overlay.NONE, userId = 10),
                OverlayRecord("com.unknown", 1L, Overlay.OK, userId = 11),
            )
            assertTrue(StateStore.recordOverlays(records))
            assertEquals(rev + 1, StateStore.snapshot.rev)
            assertEquals("New", StateStore.snapshot.apps["com.a"]?.label)
            assertEquals(3L, StateStore.snapshot.apps["com.a"]?.overlayRev)
            assertNull(StateStore.snapshot.apps["com.gone"])
            assertTrue(StateStore.snapshot.icons.isEmpty()) // the emptied rule and its user map are gone
            StateStore.load()
            assertEquals(Overlay.OK, StateStore.snapshot.apps["com.a"]?.overlayStatus)

            val written = File(dir, "state").readText()
            val backup = File(dir, "state.bak").readText()
            assertTrue(StateStore.recordOverlays(records))
            assertEquals(rev + 1, StateStore.snapshot.rev)
            assertEquals(written, File(dir, "state").readText())
            assertEquals(backup, File(dir, "state.bak").readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun a_unreadableStateAndBackupStartFromDefaultsAndKeepTheBrokenFiles() {
        val dir = Files.createTempDirectory("hfw-hook-bad").toFile()
        try {
            StateStore.dir = dir.path
            File(dir, "state").writeText("{ not json")
            File(dir, "state.bak").writeText("also broken")
            val loaded = StateStore.load()
            assertEquals("default", StateStore.loadedFrom)
            assertTrue(loaded.hide.isEmpty())
            // nothing is overwritten with defaults: the broken files stay around for inspection
            assertTrue(File(dir, "state.corrupt").isFile)
            assertTrue(File(dir, "state.bak.corrupt").isFile)
            assertFalse(File(dir, "state").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun b_removalPublishesNeutralStateThenDeletesEverythingButTheModuleMarkers() {
        val dir = Files.createTempDirectory("hfw-hook").toFile()
        try {
            StateStore.dir = dir.path
            File(dir, "icons").mkdirs()
            File(dir, "icons/a.png").writeBytes(byteArrayOf(1))
            File(dir, "icons/10_b.png").writeBytes(byteArrayOf(2))
            File(dir, "modcache.txt").writeText("x")
            File(dir, "sepolicy_ready").writeText("3:boot")
            File(dir, "sepolicy_installed").writeText("3:boot")
            StateStore.load()
            assertNotNull(StateStore.update(listOf(Op.Hide(0, "com.h", true), Op.Name("com.n", "N"))))
            assertTrue(File(dir, "state").isFile)

            val u = StateStore.neutralize()
            assertNotNull(u)
            assertEquals(neutralState().autoHide, StateStore.snapshot.autoHide)
            assertTrue(StateStore.snapshot.hide.isEmpty())
            assertFalse(StateStore.snapshot.shouldHide("any.module", 0, isModule = true)) // nothing is hidden any more

            val (deleted, left) = StateStore.wipeFiles()
            assertEquals(0, left)
            assertTrue(deleted >= 5) // state, state.bak, two icons, the icons dir, modcache
            assertEquals(setOf("sepolicy_ready", "sepolicy_installed"), dir.list()!!.toSet())

            // nothing may write into the directory again, and a reload must not bring the defaults back
            StateStore.update(listOf(Op.Name("com.n2", "N2")))
            StateStore.load()
            assertNull(StateStore.snapshot.apps["com.n2"])
            assertEquals(setOf("sepolicy_ready", "sepolicy_installed"), dir.list()!!.toSet())
            assertFalse(StateStore.snapshot.autoHide)
            assertTrue(StateStore.wiped)

            // A partially successful removal can be retried without reopening normal edits.
            File(dir, "leftover").writeText("stale")
            assertNotNull(StateStore.neutralize())
            StateStore.wipeFiles()
            assertEquals(setOf("sepolicy_ready", "sepolicy_installed"), dir.list()!!.toSet())
            assertNull(StateStore.update(listOf(Op.Name("com.n3", "N3"))))
        } finally {
            dir.deleteRecursively()
        }
    }
}
