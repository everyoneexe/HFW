package dev.hfw.app

import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.PendingQueue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LegacyQueueOverflowTest {
    @Test fun refreshSurvivesPendingQueueOverflowFallback() {
        val dir = Files.createTempDirectory("hfw-refresh-overflow").toFile()
        try {
            val store = RuleStore(dir)
            val edits = (0 until 512).map { Op.Hide(0, "com.app$it", true) }
            assertTrue(store.apply(edits))
            assertTrue(store.apply(listOf(Op.Refresh(listOf("com.app"), true))))

            val queued = store.batch(1_000, 2_000_000)
            assertTrue(queued.any { it is Op.Replace })
            assertTrue(queued.any { it is Op.Refresh && it.force && "com.app" in it.pkgs })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fallbackThatStillExceedsTheQueueLimitIsRefusedAtomically() {
        val dir = Files.createTempDirectory("hfw-refresh-overflow-refusal").toFile()
        try {
            val store = RuleStore(dir)
            val oldPng = byteArrayOf(1, 2, 3)
            assertTrue(store.apply(listOf(Op.Icon("com.keep", 7L)), "com.keep" to oldPng))
            assertTrue(store.ack(store.batch(Limits.MAX_OPS, Limits.MAX_PAYLOAD_CHARS)))
            val before = store.hash()
            val pending = store.pendingCount
            val pkgs = (0..PendingQueue.MAX * Limits.MAX_OPS).map { "com.refresh$it" }
            val newPng = byteArrayOf(9, 8, 7)

            assertFalse(store.apply(
                listOf(Op.Icon("com.keep", 8L), Op.Refresh(pkgs, true)),
                "com.keep" to newPng,
            ))
            assertEquals(before, store.hash())
            assertEquals(pending, store.pendingCount)
            assertArrayEquals(oldPng, store.iconBytes("com.keep")?.first)

            val reloaded = RuleStore(dir)
            assertEquals(before, reloaded.hash())
            assertEquals(pending, reloaded.pendingCount)
            assertArrayEquals(oldPng, reloaded.iconBytes("com.keep")?.first)
            assertArrayEquals(oldPng, File(dir, "icons/com.keep.png").readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }
}
