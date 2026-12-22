package dev.hfw.app

import dev.hfw.state.Op
import dev.hfw.state.StateData
import dev.hfw.state.neutralState
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupManagerTest {
    private fun <T> withDirs(n: Int, block: (List<File>) -> T): T {
        val dirs = List(n) { Files.createTempDirectory("hfw-t").toFile() }
        try { return block(dirs) } finally { dirs.forEach { it.deleteRecursively() } }
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, bytes) in entries) { zos.putNextEntry(ZipEntry(name)); zos.write(bytes); zos.closeEntry() }
        }
        return out.toByteArray()
    }

    @Test fun exportAndImportRoundTrip() = withDirs(2) { (srcDir, dstDir) ->
        val src = RuleStore(srcDir)
        val png = byteArrayOf(1, 2, 3, 4)
        assertTrue(src.apply(listOf(
            Op.Hide(10, "com.hidden", true),
            Op.Name("com.app", "Custom", user = 10),
            Op.Icon("com.app", 42L, user = 10),
        ), "10:com.app" to png))

        val zipOut = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, zipOut).ok)

        val dst = RuleStore(dstDir)
        val result = BackupManager.importZip(dst, ByteArrayInputStream(zipOut.toByteArray())) { true }
        assertTrue(result.ok)
        assertEquals(0, result.droppedIcons)
        assertEquals(src.hash(), dst.hash())
        assertEquals("Custom", dst.state.labelOf("com.app", 10))
        assertArrayEquals(png, dst.iconBytes("com.app", 10)?.first)
    }

    @Test fun exportWritesAManifest() = withDirs(1) { (dir) ->
        val src = RuleStore(dir)
        assertTrue(src.apply(listOf(Op.Hide(0, "com.x", true))))
        val out = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, out, appVersion = "9.9", now = 1234L).ok)
        var manifest: JSONObject? = null
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (e.name == "manifest.json") manifest = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
            }
        }
        assertNotNull(manifest)
        assertEquals("9.9", manifest!!.getString("app"))
        assertEquals(1234L, manifest!!.getLong("created"))
        assertEquals(1, manifest!!.getInt("schema"))
    }

    @Test fun rejectsZipSlipAndMissingRules() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val slip = BackupManager.importZip(store, ByteArrayInputStream(zipOf("../evil.txt" to "nope".toByteArray()))) { true }
        assertEquals(ImportFailure.NOT_A_BACKUP, slip.failure)

        val noRules = BackupManager.importZip(store, ByteArrayInputStream(zipOf("icons/0_com.app.png" to byteArrayOf(1, 2)))) { true }
        assertEquals(ImportFailure.NOT_A_BACKUP, noRules.failure)
    }

    @Test fun anIconThatIsMissingOrUnreadableIsReportedNotHidden() = withDirs(2) { (srcDir, dstDir) ->
        val src = RuleStore(srcDir)
        assertTrue(src.apply(listOf(Op.Name("com.keep", "Keep"), Op.Icon("com.keep", 5L)), "com.keep" to byteArrayOf(1, 2, 3)))
        assertTrue(src.apply(listOf(Op.Name("com.bad", "Bad"), Op.Icon("com.bad", 6L)), "com.bad" to byteArrayOf(9, 9, 9)))
        val out = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, out).ok)

        val dst = RuleStore(dstDir)
        // the second icon fails validation on import
        val result = BackupManager.importZip(dst, ByteArrayInputStream(out.toByteArray())) { it[0] == 1.toByte() }
        assertTrue(result.ok)
        assertEquals(1, result.droppedIcons)
        assertEquals("Bad", dst.state.apps["com.bad"]?.label) // the name survives
        assertEquals(0L, dst.state.apps["com.bad"]?.iconRev)
        assertNotNull(dst.iconBytes("com.keep"))
        assertNull(dst.iconBytes("com.bad"))
    }

    @Test fun aBackupFromANewerSchemaSaysSo() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val newer = JSONObject().put("schema", 99).put("autoHide", true).toString().toByteArray()
        val result = BackupManager.importZip(store, ByteArrayInputStream(zipOf("rules.json" to newer))) { true }
        assertEquals(ImportFailure.NEWER_VERSION, result.failure)
    }

    @Test fun garbageRulesIsJustNotABackup() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val result = BackupManager.importZip(store, ByteArrayInputStream(zipOf("rules.json" to "not json".toByteArray()))) { true }
        assertEquals(ImportFailure.NOT_A_BACKUP, result.failure)
    }

    @Test fun anOversizedActiveIconFailsTheExportInsteadOfBeingDropped() = withDirs(1) { (dir) ->
        val src = RuleStore(dir)
        assertTrue(src.apply(listOf(Op.Name("com.big", "Big"), Op.Icon("com.big", 5L)), "com.big" to byteArrayOf(1, 2, 3)))
        // grow the stored icon past the limit behind the store's back
        File(File(dir, "icons"), "com.big.png").writeBytes(ByteArray(dev.hfw.state.Limits.MAX_ICON_BYTES + 1))
        val result = BackupManager.exportZip(src, ByteArrayOutputStream())
        assertEquals(ExportFailure.ICON_TOO_LARGE, result.failure)
    }

    @Test fun exportFailsWhenAnActiveIconFileIsMissing() = withDirs(1) { (dir) ->
        val src = RuleStore(dir)
        assertTrue(src.apply(listOf(Op.Icon("com.missing", 5L)), "com.missing" to byteArrayOf(1, 2, 3)))
        assertTrue(File(dir, "icons/com.missing.png").delete())

        val result = BackupManager.exportZip(src, ByteArrayOutputStream())
        assertEquals(ExportFailure.IO, result.failure)
    }

    @Test fun exportFailsWhenAnActiveProfileIconFileIsMissing() = withDirs(1) { (dir) ->
        val src = RuleStore(dir)
        assertTrue(src.apply(listOf(Op.Icon("com.profile", 5L, user = 10)), "10:com.profile" to byteArrayOf(1, 2, 3)))
        assertTrue(File(dir, "icons/10_com.profile.png").delete())

        val result = BackupManager.exportZip(src, ByteArrayOutputStream())
        assertEquals(ExportFailure.IO, result.failure)
    }

    private fun stagingDirs(dir: File) = dir.listFiles().orEmpty().filter { it.name.startsWith("staging-") }

    private fun icon(seed: Int) = ByteArray(dev.hfw.state.Limits.MAX_ICON_BYTES) { seed.toByte() }

    private fun storeWithLargeIcons(dir: File, count: Int): RuleStore {
        val store = RuleStore(dir)
        repeat(count) { index ->
            val pkg = "com.big.$index"
            assertTrue(store.apply(listOf(Op.Icon(pkg, index + 1L)), pkg to icon(index)))
        }
        return store
    }

    @Test fun iconsBeyondTheFormerSixteenMegabyteLimitRoundTrip() = withDirs(2) { (srcDir, dstDir) ->
        val src = storeWithLargeIcons(srcDir, 28)
        val out = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, out).ok)

        val dst = RuleStore(dstDir)
        assertTrue(BackupManager.importZip(dst, ByteArrayInputStream(out.toByteArray())) { true }.ok)
        assertEquals(src.hash(), dst.hash())
        for (index in 0 until 28) assertArrayEquals(icon(index), dst.iconBytes("com.big.$index")?.first)
        assertTrue(stagingDirs(srcDir).isEmpty())
        assertTrue(stagingDirs(dstDir).isEmpty())
    }

    @Test fun exportAndImportStopAtTheTotalByteBudget() = withDirs(2) { (srcDir, dstDir) ->
        val src = storeWithLargeIcons(srcDir, 3)
        val budget = 2 * dev.hfw.state.Limits.MAX_ICON_BYTES
        val refused = ByteArrayOutputStream()
        assertEquals(ExportFailure.TOO_LARGE, BackupManager.exportZip(src, refused, maxTotalBytes = budget).failure)
        assertEquals(0, refused.size())

        val out = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, out).ok)
        val dst = RuleStore(dstDir)
        val result = BackupManager.importZip(dst, ByteArrayInputStream(out.toByteArray()), budget) { true }
        assertEquals(ImportFailure.TOO_LARGE, result.failure)
        assertEquals(StateData(), dst.state)
        assertTrue(stagingDirs(srcDir).isEmpty())
        assertTrue(stagingDirs(dstDir).isEmpty())
    }

    @Test fun aSnapshotKeepsItsIconsWhenTheStoreChanges() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        assertTrue(store.apply(listOf(Op.Icon("com.app", 1L)), "com.app" to byteArrayOf(1)))
        store.exportSnapshot().use { snap ->
            assertTrue(store.apply(listOf(Op.Icon("com.app", 2L)), "com.app" to byteArrayOf(2)))
            assertArrayEquals(byteArrayOf(1), snap.icons.getValue("com.app.png").readBytes())
            assertEquals(1L, snap.state.apps["com.app"]?.iconRev)
        }
        assertTrue(stagingDirs(dir).isEmpty())
    }

    @Test fun aFailedRestoreLeavesTheOldIconsAndNoStagingFiles() = withDirs(2) { (srcDir, dstDir) ->
        val src = RuleStore(srcDir)
        assertTrue(src.apply(listOf(Op.Icon("com.app", 9L)), "com.app" to byteArrayOf(9)))
        assertTrue(src.apply(listOf(Op.Icon("com.new", 9L)), "com.new" to byteArrayOf(8)))
        val out = ByteArrayOutputStream()
        assertTrue(BackupManager.exportZip(src, out).ok)

        val dst = RuleStore(dstDir)
        assertTrue(dst.apply(listOf(Op.Icon("com.app", 1L)), "com.app" to byteArrayOf(1)))
        val before = dst.hash()
        assertTrue(File(dstDir, "rules.json.tmp").mkdir()) // makes the rules write fail after the icons moved
        val result = BackupManager.importZip(dst, ByteArrayInputStream(out.toByteArray())) { true }

        assertEquals(ImportFailure.WRITE_FAILED, result.failure)
        assertEquals(before, dst.hash())
        assertArrayEquals(byteArrayOf(1), dst.iconBytes("com.app")?.first)
        assertFalse(File(dstDir, "icons/com.new.png").exists())
        assertFalse(File(dstDir, "restore-undo").exists())
        assertTrue(stagingDirs(dstDir).isEmpty())
    }

    @Test fun theBudgetAlsoCoversABackupWithoutIcons() = withDirs(1) { (dir) ->
        val out = ByteArrayOutputStream()
        assertEquals(ExportFailure.TOO_LARGE, BackupManager.exportZip(RuleStore(dir), out, maxTotalBytes = 1).failure)
        assertEquals(0, out.size())
    }

    /** A store with an old icon, plus the undo log and new icon files of a restore that has replaced them. */
    private fun interruptRestore(dir: File): RestoreUndo {
        assertTrue(RuleStore(dir).apply(listOf(Op.Icon("com.app", 1L)), "com.app" to byteArrayOf(1)))
        val undo = RestoreUndo(File(dir, "restore-undo"), File(dir, "icons"))
        undo.begin("restore-1", listOf("com.app.png", "com.new.png"))
        File(dir, "icons/com.app.png").writeBytes(byteArrayOf(9))
        File(dir, "icons/com.new.png").writeBytes(byteArrayOf(8))
        return undo
    }

    @Test fun aRestoreInterruptedBeforeTheRulesWereWrittenIsUndone() = withDirs(1) { (dir) ->
        interruptRestore(dir)
        val store = RuleStore(dir)
        assertArrayEquals(byteArrayOf(1), store.iconBytes("com.app")?.first)
        assertFalse(File(dir, "icons/com.new.png").exists())
        assertFalse(File(dir, "restore-undo").exists())
    }

    @Test fun anInterruptedUndoCanBeRepeated() = withDirs(1) { (dir) ->
        interruptRestore(dir).rollBack() // died before the journal was deleted
        assertArrayEquals(byteArrayOf(1), RuleStore(dir).iconBytes("com.app")?.first)
        assertFalse(File(dir, "restore-undo").exists())
    }

    @Test fun aRestoreInterruptedAfterTheRulesWereWrittenIsKept() = withDirs(1) { (dir) ->
        interruptRestore(dir)
        val rules = File(dir, "rules.json")
        rules.writeText(JSONObject(rules.readText()).put("restore", "restore-1").toString())
        val store = RuleStore(dir)
        assertArrayEquals(byteArrayOf(9), store.iconBytes("com.app")?.first)
        assertFalse(File(dir, "icons/com.new.png").exists()) // not referenced by these rules
        assertFalse(File(dir, "restore-undo").exists())
    }

    @Test fun aSyncKeepsACompletedRestoreWhoseJournalCannotBeDeleted() = withDirs(1) { (dir) ->
        interruptRestore(dir)
        val rules = File(dir, "rules.json")
        rules.writeText(JSONObject(rules.readText()).put("restore", "restore-1").toString())
        val undoDir = File(dir, "restore-undo")
        undoDir.setWritable(false)
        try {
            val store = RuleStore(dir)
            assumeTrue(File(undoDir, "journal.json").exists()) // root ignores the permission
            assertTrue(store.ack(store.batch(10, 10_000)))
            assertEquals(0, store.pendingCount)
            assertArrayEquals(byteArrayOf(9), RuleStore(dir).iconBytes("com.app")?.first)
        } finally {
            undoDir.setWritable(true)
        }
    }

    @Test fun anUndoLogWithoutAJournalIsDropped() = withDirs(1) { (dir) ->
        interruptRestore(dir)
        assertTrue(File(dir, "restore-undo/journal.json").delete())
        assertArrayEquals(byteArrayOf(9), RuleStore(dir).iconBytes("com.app")?.first)
        assertFalse(File(dir, "restore-undo").exists())
    }

    @Test fun stagingLeftByADeadProcessIsRemoved() = withDirs(1) { (dir) ->
        val leftover = File(dir, "staging-old").apply { mkdirs() }
        File(leftover, "com.app.png").writeBytes(byteArrayOf(1))
        RuleStore(dir)
        assertFalse(leftover.exists())
    }

    @Test fun smallUnknownZipEntriesRemainBoundedAndCompatible() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val rules = dev.hfw.state.StateCodec.encodeText(neutralState()).toByteArray()
        val zip = zipOf("rules.json" to rules, "unknown.bin" to ByteArray(128))
        assertTrue(BackupManager.importZip(store, ByteArrayInputStream(zip)) { true }.ok)
    }

    @Test fun unknownZipEntriesCannotBypassTheTotalDecompressionBudget() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val rules = dev.hfw.state.StateCodec.encodeText(neutralState()).toByteArray()
        val zip = zipOf("rules.json" to rules, "unknown.bin" to ByteArray(64 * 1024 + 1))
        assertEquals(
            ImportFailure.TOO_LARGE,
            BackupManager.importZip(store, ByteArrayInputStream(zip), 64 * 1024) { true }.failure,
        )
    }

    @Test fun oversizedIconsAreRejectedBeforeTheirRemainderIsDrained() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        val rules = dev.hfw.state.StateCodec.encodeText(neutralState()).toByteArray()
        val zip = zipOf(
            "rules.json" to rules,
            "icons/com.app.png" to ByteArray(dev.hfw.state.Limits.MAX_ICON_BYTES + 1),
        )
        assertEquals(
            ImportFailure.TOO_LARGE,
            BackupManager.importZip(store, ByteArrayInputStream(zip)) { true }.failure,
        )
    }

    @Test fun wipeLocalLeavesTheSameNeutralStateAsTheHook() = withDirs(1) { (dir) ->
        val store = RuleStore(dir)
        assertTrue(store.apply(listOf(Op.Hide(0, "com.h", true), Op.Name("com.n", "N"), Op.Icon("com.n", 3L)), "com.n" to byteArrayOf(1, 2, 3)))
        assertTrue(store.pendingCount > 0)
        assertTrue(store.wipeLocal())
        assertEquals(0, store.pendingCount)
        assertEquals(neutralState(), store.state)
        assertEquals(dev.hfw.state.Canonical.hash(neutralState()), store.hash())
        assertTrue(File(dir, "icons").listFiles().orEmpty().isEmpty())
        // a fresh start from disk sees the neutral state too, not the old rules
        assertEquals(neutralState(), RuleStore(dir).state)
        assertFalse(neutralState() == StateData())
    }
}
